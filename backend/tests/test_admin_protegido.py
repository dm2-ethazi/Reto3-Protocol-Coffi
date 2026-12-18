"""Administrador protegido: arranque (crear, reparar, adoptar) y 403 en la API."""

import logging
from datetime import UTC, datetime
from typing import Any

import pytest
from fastapi.testclient import TestClient
from pydantic import ValidationError

from app.api.v1.routes import auth as auth_routes
from app.core.config import Settings
from app.core.errors import UserAlreadyExistsError, UserProtectedError
from app.core.security import hash_password, verificar_password
from app.models.auth import UsuarioCambio, UsuarioGuardado
from app.services import usuarios as servicio_usuarios
from app.services.usuarios import ServicioUsuarios, asegurar_admin_protegido

AHORA = datetime(2026, 12, 18, 12, 0, tzinfo=UTC)
ADMIN = {"Authorization": "Bearer test-token"}
PASSWORD = "clave-del-director-1"


class RepoFalso:
    """Repositorio en memoria con las operaciones que usan el servicio y el arranque."""

    def __init__(self) -> None:
        self.datos: dict[str, dict[str, Any]] = {}
        self.cerrojos = 0
        self.ajustes = 0

    def _guardado(self, nombre: str) -> UsuarioGuardado:
        fila = self.datos[nombre]
        return UsuarioGuardado(
            usuario=nombre,
            rol=fila["rol"],
            activo=fila["activo"],
            token=fila["token"],
            creado_en=AHORA,
            actualizado_en=AHORA,
            protegido=fila.get("protegido", False),
        )

    def _nombre(self, usuario: str) -> str | None:
        return next((n for n in self.datos if n.casefold() == usuario.casefold()), None)

    def por_nombre(self, usuario: str) -> UsuarioGuardado | None:
        nombre = self._nombre(usuario)
        return None if nombre is None else self._guardado(nombre)

    def hash_de(self, usuario: str) -> str | None:
        nombre = self._nombre(usuario)
        return None if nombre is None else str(self.datos[nombre]["password_hash"])

    def protegida(self) -> UsuarioGuardado | None:
        return next((self._guardado(n) for n, f in self.datos.items() if f.get("protegido")), None)

    def bloquear_arranque(self) -> None:
        self.cerrojos += 1

    def permitir_cuenta_protegida(self) -> None:
        self.ajustes += 1

    def listar(self) -> list[UsuarioGuardado]:
        return [self._guardado(nombre) for nombre in sorted(self.datos)]

    def contar(self) -> int:
        return len(self.datos)

    def contar_admins_activos(self) -> int:
        return sum(1 for f in self.datos.values() if f["rol"] == "admin" and f["activo"])

    def crear(
        self,
        *,
        usuario: str,
        password_hash: str,
        token: str,
        rol: str,
        creado_en: datetime | None = None,
        protegido: bool = False,
    ) -> UsuarioGuardado:
        if self._nombre(usuario) is not None:
            raise UserAlreadyExistsError()
        self.datos[usuario] = {
            "rol": rol,
            "activo": True,
            "token": token,
            "password_hash": password_hash,
            "protegido": protegido,
        }
        return self._guardado(usuario)

    def actualizar(self, usuario: str, cambios: dict[str, Any]) -> UsuarioGuardado | None:
        nombre = self._nombre(usuario)
        if nombre is None:
            return None
        self.datos[nombre].update(cambios)
        return self._guardado(nombre)

    def borrar(self, usuario: str) -> str | None:
        nombre = self._nombre(usuario)
        if nombre is not None:
            del self.datos[nombre]
        return nombre


class ConexionFalsa:
    """Registra commit, rollback y cierre."""

    def __init__(self) -> None:
        self.commits = 0
        self.rollbacks = 0
        self.cerrada = False

    def commit(self) -> None:
        self.commits += 1

    def rollback(self) -> None:
        self.rollbacks += 1

    def close(self) -> None:
        self.cerrada = True

    def cursor(self) -> Any:
        raise AssertionError("no se usa")


@pytest.fixture
def entorno(monkeypatch: pytest.MonkeyPatch) -> tuple[RepoFalso, ConexionFalsa, list[int]]:
    """Sustituye la conexión y el repositorio del servicio; cuenta los hashes calculados."""

    repo = RepoFalso()
    conexion = ConexionFalsa()
    calculados: list[int] = []

    def hash_rapido(password: str, **_: Any) -> str:
        calculados.append(1)
        return hash_password(password, iterations=1000)

    monkeypatch.setattr(servicio_usuarios, "conectar", lambda _dsn: conexion)
    monkeypatch.setattr(servicio_usuarios, "RepositorioUsuarios", lambda _c: repo)
    monkeypatch.setattr(servicio_usuarios, "hash_password", hash_rapido)
    return repo, conexion, calculados


def _settings(**extra: Any) -> Settings:
    return Settings(
        database_url="postgresql://x/y",
        api_tokens={},
        admin_protegido_password=PASSWORD,
        **extra,
    )


def test_crea_la_cuenta_protegida_admin_y_activa(entorno: Any) -> None:
    repo, conexion, _ = entorno

    resultado = asegurar_admin_protegido(_settings())

    fila = repo.datos["director"]
    assert resultado == "creada"
    assert fila["rol"] == "admin" and fila["activo"] and fila["protegido"]
    assert verificar_password(PASSWORD, fila["password_hash"])
    assert (repo.cerrojos, repo.ajustes, conexion.commits) == (1, 1, 1)
    assert conexion.cerrada


def test_es_idempotente_y_conserva_token_sin_rehacer_el_hash(entorno: Any) -> None:
    repo, _, calculados = entorno
    asegurar_admin_protegido(_settings())
    token = repo.datos["director"]["token"]
    antes = len(calculados)

    assert asegurar_admin_protegido(_settings()) == "sin_cambios"

    assert repo.datos["director"]["token"] == token
    assert len(calculados) == antes


def test_repara_rol_estado_y_contrasena_sin_cambiar_el_token(entorno: Any) -> None:
    repo, _, _ = entorno
    asegurar_admin_protegido(_settings())
    token = repo.datos["director"]["token"]
    repo.datos["director"].update(rol="basico", activo=False)
    repo.datos["director"]["password_hash"] = hash_password("otra-clave-cualquiera", iterations=10)

    assert asegurar_admin_protegido(_settings()) == "reparada"

    fila = repo.datos["director"]
    assert fila["rol"] == "admin" and fila["activo"] and fila["protegido"]
    assert verificar_password(PASSWORD, fila["password_hash"])
    assert fila["token"] == token


def test_sin_contrasena_avisa_y_no_crea(entorno: Any, caplog: pytest.LogCaptureFixture) -> None:
    repo, conexion, _ = entorno
    ajustes = Settings(database_url="postgresql://x/y", api_tokens={})

    with caplog.at_level(logging.WARNING, logger="anuario.usuarios"):
        assert asegurar_admin_protegido(ajustes) == "omitida"

    assert repo.datos == {} and conexion.commits == 0
    assert "admin_protegido_sin_password" in caplog.text


def test_sin_base_de_datos_no_hace_nada(entorno: Any) -> None:
    ajustes = Settings(api_tokens={}, admin_protegido_password=PASSWORD)

    assert asegurar_admin_protegido(ajustes) == "omitida"


@pytest.mark.parametrize("valor", ["corta", "12345678901"])
def test_contrasena_corta_impide_arrancar_sin_mostrarla(valor: str) -> None:
    with pytest.raises(ValidationError) as error:
        Settings(admin_protegido_password=valor)

    assert "al menos 12" in str(error.value)
    assert valor not in str(error.value)


def test_contrasena_vacia_equivale_a_no_configurada() -> None:
    assert Settings(admin_protegido_password="").admin_protegido_password is None


def test_nombre_ocupado_por_cuenta_normal_rota_token_y_pone_la_contrasena(
    entorno: Any, caplog: pytest.LogCaptureFixture
) -> None:
    repo, _, _ = entorno
    repo.crear(
        usuario="director",
        password_hash=hash_password("la-de-siempre", iterations=10),
        token="token-viejo",
        rol="basico",
    )

    with caplog.at_level(logging.WARNING, logger="anuario.usuarios"):
        assert asegurar_admin_protegido(_settings()) == "adoptada"

    fila = repo.datos["director"]
    assert fila["token"] != "token-viejo"
    assert verificar_password(PASSWORD, fila["password_hash"])
    assert fila["rol"] == "admin" and fila["protegido"]
    assert "admin_protegido_cuenta_existente_adoptada" in caplog.text
    assert PASSWORD not in caplog.text


def test_cambiar_el_nombre_desprotege_y_desactiva_la_anterior(entorno: Any) -> None:
    repo, _, _ = entorno
    asegurar_admin_protegido(_settings())

    assert asegurar_admin_protegido(_settings(admin_protegido_usuario="rectora")) == "creada"

    assert repo.datos["director"]["protegido"] is False
    assert repo.datos["director"]["activo"] is False
    assert repo.datos["rectora"]["protegido"] is True
    assert [n for n, f in repo.datos.items() if f["protegido"]] == ["rectora"]


def test_un_fallo_hace_rollback_y_cierra(entorno: Any, monkeypatch: pytest.MonkeyPatch) -> None:
    repo, conexion, _ = entorno

    def roto(**_: Any) -> None:
        raise RuntimeError("sin espacio")

    monkeypatch.setattr(repo, "crear", roto)

    with pytest.raises(RuntimeError):
        asegurar_admin_protegido(_settings())

    assert conexion.rollbacks == 1 and conexion.commits == 0 and conexion.cerrada


def test_el_inicial_sigue_creandose_solo_con_la_tabla_vacia(entorno: Any) -> None:
    repo, _, _ = entorno

    assert servicio_usuarios.asegurar_admin_inicial(_settings()) is True
    asegurar_admin_protegido(_settings())
    assert sorted(repo.datos) == ["admin", "director"]
    assert servicio_usuarios.asegurar_admin_inicial(_settings()) is False
    assert repo.cerrojos == 3


# --- Servicio y API -------------------------------------------------------------------


def _servicio_con_protegida() -> tuple[ServicioUsuarios, RepoFalso]:
    servicio = ServicioUsuarios(ConexionFalsa())  # type: ignore[arg-type]
    repo = RepoFalso()
    servicio._repo = repo  # type: ignore[assignment]
    repo.crear(usuario="admin", password_hash="h", token="t-admin", rol="admin")
    repo.crear(
        usuario="director", password_hash="h", token="t-director", rol="admin", protegido=True
    )
    return servicio, repo


@pytest.mark.parametrize("actor", [None, "admin", "director"])
def test_servicio_rechaza_tocar_la_protegida(actor: str | None) -> None:
    servicio, repo = _servicio_con_protegida()

    with pytest.raises(UserProtectedError):
        servicio.actualizar("Director", UsuarioCambio(rol="basico"), actor=actor)
    with pytest.raises(UserProtectedError):
        servicio.rotar_token("director", actor=actor)
    with pytest.raises(UserProtectedError):
        servicio.borrar("director", actor=actor)

    assert repo.datos["director"]["rol"] == "admin" and repo.datos["director"]["token"]


def test_el_listado_incluye_protegido() -> None:
    servicio, _ = _servicio_con_protegida()

    assert {u.usuario: u.protegido for u in servicio.listar()} == {
        "admin": False,
        "director": True,
    }


@pytest.fixture
def api(client: TestClient) -> Any:
    servicio, repo = _servicio_con_protegida()
    client.app.dependency_overrides[auth_routes.get_servicio_usuarios] = lambda: servicio
    client.app.dependency_overrides[auth_routes.get_conexion_auth] = lambda: ConexionFalsa()
    yield client, repo
    client.app.dependency_overrides.clear()


def _comprobar_403(respuesta: Any) -> None:
    assert respuesta.status_code == 403
    assert respuesta.json()["code"] == "USER_PROTECTED"


def test_api_403_en_patch_token_y_delete(api: Any) -> None:
    client, repo = api

    _comprobar_403(
        client.patch("/api/v1/auth/users/director", headers=ADMIN, json={"activo": False})
    )
    _comprobar_403(
        client.patch(
            "/api/v1/auth/users/director", headers=ADMIN, json={"password": "otra-clave-123"}
        )
    )
    _comprobar_403(client.post("/api/v1/auth/users/director/token", headers=ADMIN))
    _comprobar_403(client.delete("/api/v1/auth/users/director", headers=ADMIN))

    assert repo.datos["director"]["token"] == "t-director" and repo.datos["director"]["activo"]


def test_api_403_tambien_si_lo_pide_la_propia_cuenta(api: Any, monkeypatch: Any) -> None:
    client, _ = api
    propio = {"Authorization": "Bearer t-director"}
    cliente = auth_routes.ClientIdentity(
        name="director", scopes=frozenset({auth_routes.Scope.ADMIN})
    )
    client.app.dependency_overrides[auth_routes.get_current_client] = lambda: cliente

    _comprobar_403(
        client.patch("/api/v1/auth/users/director", headers=propio, json={"rol": "basico"})
    )
    _comprobar_403(client.post("/api/v1/auth/users/director/token", headers=propio))
    _comprobar_403(client.delete("/api/v1/auth/users/director", headers=propio))


def test_api_lista_con_protegido_y_no_deja_crear_protegidas(api: Any) -> None:
    client, repo = api

    lista = client.get("/api/v1/auth/users", headers=ADMIN).json()
    assert {u["usuario"]: u["protegido"] for u in lista} == {"admin": False, "director": True}

    intento = client.post(
        "/api/v1/auth/users",
        headers=ADMIN,
        json={"usuario": "otro", "password": "secreto123", "rol": "admin", "protegido": True},
    )
    assert intento.status_code == 400 and "otro" not in repo.datos

    repetido = client.post(
        "/api/v1/auth/users",
        headers=ADMIN,
        json={"usuario": "director", "password": "secreto123", "rol": "basico"},
    )
    assert repetido.status_code == 409

    normal = client.post(
        "/api/v1/auth/users",
        headers=ADMIN,
        json={"usuario": "ana", "password": "secreto123", "rol": "basico"},
    )
    assert normal.status_code == 201 and normal.json()["protegido"] is False
