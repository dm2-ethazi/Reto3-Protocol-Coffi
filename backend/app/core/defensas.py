"""Defensas contra el abuso: límite de peticiones y tamaño máximo de cuerpo (§6.1).

La cuota de acceso se cuenta por dirección de conexión. Las demás peticiones con
Bearer se cuentan tanto por dirección como por huella del token, antes de validarlo.
El tamaño se verifica por ruta y se limita el anidamiento de los cuerpos JSON.
"""

import hashlib
import ipaddress
import time
from collections.abc import Callable

from starlette.responses import JSONResponse
from starlette.types import ASGIApp, Message, Receive, Scope, Send

from app.core.context import get_request_id

#: El cuerpo de video llega por trozos de 5 MB: 16 MB da aire a un retrato de 8 MB y a
#: una cabecera multipart, sin abrir la puerta a un cuerpo gigante.
#: IP del visitante según nuestro Worker; este descarta la que envíe el propio visitante.
CABECERA_IP_RELEVO = b"x-coffi-ip"
#: Un aula entera comparte IP pública, así que la cuota conjunta es mayor que la de un cliente.
CLIENTES_POR_IP = 10
RUTAS_MEDIA = ("/media", "/portrait", "/video", "/uploads")


def json_profundo(datos: bytes | bytearray) -> bool:
    """Limita el anidamiento antes del decodificador e ignora los delimitadores en cadenas."""
    nivel = 0
    cadena = escape = False
    for byte in datos:
        if escape:
            escape = False
        elif cadena and byte == ord("\\"):
            escape = True
        elif byte == ord('"'):
            cadena = not cadena
        elif not cadena:
            if byte in b"[{":
                nivel += 1
                if nivel > 64:
                    return True
            elif byte in b"]}":
                nivel -= 1
    return False


class RateLimitMiddleware:
    """Ventana fija por cliente: si se pasa, responde 429 con `Retry-After`.

    La memoria está acotada: las ventanas caducadas se purgan y, si el número de clientes
    distintos crece por encima del tope, se rechazan nuevas claves. Un atacante con IPs rotativas no
    puede hacer crecer el proceso sin límite.
    """

    def __init__(
        self,
        app: ASGIApp,
        *,
        limite: int = 600,
        limite_anonimo: int | None = None,
        limite_auth: int = 10,
        ventana_s: float = 60.0,
        max_claves: int = 20_000,
        confiar_relevo: bool = False,
        reloj: Callable[[], float] = time.monotonic,
    ) -> None:
        """Guarda los límites de peticiones y prepara los contadores."""
        self.app = app
        self._confiar_relevo = confiar_relevo
        self._limite = limite
        self._limite_anonimo = limite if limite_anonimo is None else limite_anonimo
        self._limite_auth = limite_auth
        self._ventana = ventana_s
        self._max_claves = max_claves
        self._reloj = reloj
        self._ventanas: dict[str, tuple[float, int]] = {}

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        """Aplica las cuotas antes de pasar la petición; `/health` queda fuera."""
        if scope["type"] != "http" or scope["path"] == "/health":
            await self.app(scope, receive, send)
            return

        es_auth = scope["path"].endswith("/auth/token")
        clave, autenticado = self._clave(scope, es_auth)
        if es_auth:
            limite = self._limite_auth
        else:
            limite = self._limite if autenticado else self._limite_anonimo
        permitido, espera = self._consumir(clave, limite)
        if permitido and autenticado:
            # La cabecera aún no se ha verificado. Rotarla no renueva el presupuesto de la IP.
            permitido, espera = self._consumir(
                "bearer:" + self._ip(scope), self._limite * CLIENTES_POR_IP
            )
        if not permitido:
            respuesta = JSONResponse(
                {
                    "code": "RATE_LIMITED",
                    "message": (
                        "Demasiadas peticiones seguidas; espera unos segundos y vuelve a intentarlo"
                    ),
                    "request_id": get_request_id(),
                },
                status_code=429,
                headers={"Retry-After": str(espera)},
            )
            await respuesta(scope, receive, send)
            return
        await self.app(scope, receive, send)

    def _clave(self, scope: Scope, es_auth: bool) -> tuple[str, bool]:
        """Identidad del cubo y si viene de un token.

        Con token, la clave es su hash; sin token (o en `/auth/token`), la IP. El segundo
        valor decide la cuota: un cliente autenticado carga retratos y páginas, una IP
        anónima solo intenta adivinar tokens.
        """

        if not es_auth:
            for nombre, valor in scope.get("headers", []):
                if nombre == b"authorization":
                    token = valor.removeprefix(b"Bearer ").strip()
                    if token:
                        return "token:" + hashlib.sha256(token).hexdigest()[:32], True
        return ("auth:" if es_auth else "ip:") + self._ip(scope), False

    def _ip(self, scope: Scope) -> str:
        """IP del visitante: la del relevo si se confía en él; si no, la de la conexión."""

        if self._confiar_relevo:
            valores = [v for n, v in scope.get("headers", []) if n == CABECERA_IP_RELEVO]
            if len(valores) == 1:
                try:
                    return str(ipaddress.ip_address(valores[0].decode("ascii")))
                except ValueError:
                    pass
        cliente = scope.get("client")
        return cliente[0] if cliente else "desconocida"

    def _consumir(self, clave: str, limite: int) -> tuple[bool, int]:
        """Suma una petición al cubo y dice si pasa; la espera va en segundos."""

        ahora = self._reloj()
        inicio, cuenta = self._ventanas.get(clave, (ahora, 0))
        if ahora - inicio >= self._ventana:
            inicio, cuenta = ahora, 0
        cuenta += 1
        if len(self._ventanas) >= self._max_claves and clave not in self._ventanas:
            self._purgar(ahora)
            if len(self._ventanas) >= self._max_claves:
                return False, max(1, round(self._ventana))
        self._ventanas[clave] = (inicio, cuenta)
        if cuenta > limite:
            return False, max(1, round(self._ventana - (ahora - inicio)))
        return True, 0

    def _purgar(self, ahora: float) -> None:
        """Quita las ventanas que ya caducaron; conserva las activas."""

        self._ventanas = {
            clave: valor
            for clave, valor in self._ventanas.items()
            if ahora - valor[0] < self._ventana
        }


class BodyLimitMiddleware:
    """Corta un cuerpo mayor que el tope de su ruta, con o sin `Content-Length`.

    Se comprueba la cabecera, que es lo barato, y además se cuentan los bytes que llegan:
    un cliente que mande `Transfer-Encoding: chunked` tampoco puede colar un cuerpo
    gigante. Las rutas de medios tienen su propio tope porque un retrato pesa más que un
    JSON; el vídeo entra por trozos.
    """

    def __init__(
        self,
        app: ASGIApp,
        *,
        limite: int = 1_048_576,
        limite_media: int = 16_777_216,
    ) -> None:
        """Guarda los tamaños máximos del cuerpo."""
        self.app = app
        self._limite = limite
        self._limite_media = limite_media

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        """Rechaza los cuerpos demasiado grandes antes de que lleguen a la ruta."""
        if scope["type"] != "http":
            await self.app(scope, receive, send)
            return

        limite = self._tope(scope["path"])
        cabecera = self._largo_declarado(scope)
        if cabecera is not None and cabecera > limite:
            await self._rechazar(scope, receive, send)
            return

        if scope["method"] in ("GET", "HEAD", "OPTIONS"):
            await self.app(scope, receive, send)
            return

        # Verifica también cuerpos por trozos antes de que FastAPI intente interpretarlos.
        cuerpo = bytearray()
        while True:
            mensaje = await receive()
            if mensaje["type"] == "http.disconnect":
                return
            trozo = mensaje.get("body", b"")
            if len(cuerpo) + len(trozo) > limite:
                await self._rechazar(scope, receive, send)
                return
            cuerpo.extend(trozo)
            if not mensaje.get("more_body"):
                break
        tipo = dict(scope["headers"]).get(b"content-type", b"").lower()
        if not tipo and limite == self._limite:
            tipo = b"application/json"
        if b"json" in tipo and (0 in cuerpo or json_profundo(cuerpo)):
            await JSONResponse(
                {
                    "code": "VALIDATION_ERROR",
                    "message": "JSON inválido o demasiado profundo",
                    "request_id": get_request_id(),
                },
                status_code=400,
            )(scope, receive, send)
            return
        enviado = False

        async def reproducir() -> Message:
            """Entrega una vez el cuerpo ya leído y después sigue con el canal original."""
            nonlocal enviado
            if enviado:
                return await receive()
            enviado = True
            return {"type": "http.request", "body": bytes(cuerpo), "more_body": False}

        await self.app(scope, reproducir, send)

    def _tope(self, ruta: str) -> int:
        """Límite de bytes de la ruta: los medios admiten más."""
        return self._limite_media if any(parte in ruta for parte in RUTAS_MEDIA) else self._limite

    @staticmethod
    def _largo_declarado(scope: Scope) -> int | None:
        """Content-Length de la petición; None si falta o no es un número."""
        for nombre, valor in scope.get("headers", []):
            if nombre == b"content-length":
                try:
                    return int(valor)
                except ValueError:
                    return None
        return None

    @staticmethod
    async def _rechazar(scope: Scope, receive: Receive, send: Send) -> None:
        """Responde 413 con el formato de error común."""
        respuesta = JSONResponse(
            {
                "code": "PAYLOAD_TOO_LARGE",
                "message": "El cuerpo de la petición es demasiado grande para esta ruta",
                "request_id": get_request_id(),
            },
            status_code=413,
            headers={"Connection": "close"},
        )
        await respuesta(scope, receive, send)
