"""Middleware que da identidad a cada petición (§6.3).

Reutiliza el `X-Request-ID` del cliente si tiene forma válida; si no, genera uno. El id
viaja en el contexto, en la respuesta y en cada línea de log de esa petición.
"""

import logging
import re
from time import perf_counter
from uuid import uuid4

from fastapi import Request, Response
from starlette.middleware.base import BaseHTTPMiddleware, RequestResponseEndpoint

from app.core.context import reset_request_id, set_request_id

logger = logging.getLogger("anuario.request")
_REQUEST_ID = re.compile(r"^[A-Za-z0-9._-]{1,64}$")


class RequestContextMiddleware(BaseHTTPMiddleware):
    """Asigna request_id, lo devuelve en la respuesta y registra la petición."""

    async def dispatch(
        self,
        request: Request,
        call_next: RequestResponseEndpoint,
    ) -> Response:
        """Fija el request_id, mide la petición y la registra al terminar."""

        ruta = request.scope["path"].rstrip("/")
        if (
            ruta in {"/docs", "/redoc", "/openapi.json", "/docs/oauth2-redirect"}
            and not request.app.state.settings.api_docs_publicas
            and any(
                k.startswith("x-forwarded-") or k in {"forwarded", "x-real-ip", "cf-connecting-ip"}
                for k in request.headers
            )
        ):
            return Response(status_code=404)
        for nombre in ("host", "x-forwarded-host"):
            if nombre in request.headers and not re.fullmatch(
                r"(?:[a-zA-Z0-9._-]+|\[[0-9a-fA-F:]+\])(?::[0-9]{1,5})?", request.headers[nombre]
            ):
                return Response(status_code=400)
        if request.headers.get("x-forwarded-proto", "http") not in {"http", "https"}:
            return Response(status_code=400)
        incoming = request.headers.get("X-Request-ID", "").strip()
        request_id = incoming if _REQUEST_ID.fullmatch(incoming) else uuid4().hex
        token = set_request_id(request_id)
        started = perf_counter()
        status_code = 500

        try:
            response = await call_next(request)
            status_code = response.status_code
            response.headers["X-Request-ID"] = request_id
            return response
        finally:
            duration_ms = round((perf_counter() - started) * 1000, 2)
            logger.info(
                "http_request",
                extra={
                    "method": request.method,
                    "path": request.scope["path"],
                    "status": status_code,
                    "duration_ms": duration_ms,
                    "client": getattr(request.state, "client", "anonymous"),
                },
            )
            reset_request_id(token)
