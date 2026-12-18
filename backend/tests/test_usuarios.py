"""Pruebas de los usuarios con contraseña y de la pantalla de administración."""

from datetime import UTC, datetime
from typing import Any

import pytest
from fastapi.testclient import TestClient

from app.api.v1.routes import auth as auth_routes
from app.core.errors import UserAlreadyExistsError, UserNotFoundError, ValidationFailedError
from app.core.security import hash_password, verificar_password
from app.models.auth import UsuarioCambio, UsuarioGuardado, UsuarioNuevo
from app.services.usuarios import ServicioUsuarios, rol_de_scopes, scopes_de_rol

AHORA = datetime(2026, 12, 15, 12, 0, tzinfo=UTC)
ADMIN = {"Authorization": "Bearer test-token"}
UNITY = {"Authorization": "Bearer test-unity"}


class RepoFalso:
    """Repositorio en memoria con la misma interfaz que `RepositorioUsuarios`."""

    def __init__(self) -> None:
        self.datos: dict[str, dict[str, Any]] = {}

    def _guardado(self, nombre: str) -> UsuarioGuardado:
        fila = self.datos[nombre]
        return UsuarioGuardado(
            usuario=nombre,
            rol=fila["rol"],
            activo=fila["activo"],
            creado_en=AHORA,
            actualizado_en=AHORA,
        )

    def por_nombre(self, usuario: str) -> UsuarioGuardado | None:
        for nombre in self.datos:
            if nombre.casefold() == usuario.casefold():
                return self._guardado(nombre)
        return None

    def hash_de(self, usuario: str) -> str | None:
        for nombre, fila in self.datos.items():
            if nombre.casefold() == usuario.casefold():
                return str(fila["password_hash"])
        return None

    def guardar_sesion(self, usuario, almacenado, huella, duracion):
        """Simula una inserción con la cuenta activa."""
        if self.datos[usuario]["activo"]:
            self.datos[usuario]["huella"] = huella
            return AHORA + duracion
        return None

    def purgar(self):
        """Simula la purga."""

    def revocar(self, usuario):
        """Elimina la sesión de prueba."""
        self.datos[usuario].pop("huella", None)
        return True

    def listar(self) -> list[UsuarioGuardado]:
        return [self._guardado(nombre) for nombre in sorted(self.datos)]

    def contar(self) -> int:
        return len(self.datos)

    def contar_admins_activos(self) -> int:
        return sum(1 for fila in self.datos.values() if fila["rol"] == "admin" and fila["activo"])

    def crear(
        self,
        *,
        usuario: str,
        password_hash: str,
        rol: str,
        creado_en: datetime | None = None,
    ) -> UsuarioGuardado:
        if self.por_nombre(usuario) is not None:
            raise UserAlreadyExistsError()
        self.datos[usuario] = {
            "rol": rol,
            "activo": True,
            "password_hash": password_hash,
        }
        return self._guardado(usuario)

    def actualizar(self, usuario: str, cambios: dict[str, Any]) -> UsuarioGuardado | None:
        for nombre, fila in self.datos.items():
            if nombre.casefold() == usuario.casefold():
                fila.update(cambios)
                return self._guardado(nombre)
        return None

    def borrar(self, usuario: str) -> str | None:
        for nombre in list(self.datos):
            if nombre.casefold() == usuario.casefold():
                del self.datos[nombre]
                return nombre
        return None


class ConexionFalsa:
    """Solo cuentan commit y rollback."""

    def __init__(self) -> None:
        self.commits = 0
        self.rollbacks = 0

    def commit(self) -> None:
        self.commits += 1

    def rollback(self) -> None:
        self.rollbacks += 1

    def cursor(self) -> Any:
        raise AssertionError("no se usa en estas pruebas")


def _servicio() -> tuple[ServicioUsuarios, RepoFalso]:
    servicio = ServicioUsuarios(ConexionFalsa())  # type: ignore[arg-type]
    repo = RepoFalso()
    servicio._repo = repo  # type: ignore[assignment]
    repo.datos["admin"] = {
        "rol": "admin",
        "activo": True,
        "password_hash": hash_password("admln", iterations=1000),
    }
    return servicio, repo


def test_roles_y_scopes() -> None:
    assert scopes_de_rol("admin") == ["read", "write", "admin"]
    assert scopes_de_rol("basico") == ["read", "write"]
    assert scopes_de_rol("otro") == ["read"]
    assert rol_de_scopes(["read", "write", "admin"]) == "admin"
    assert rol_de_scopes(["read"]) == "basico"


def test_iniciar_sesion_verifica_password_y_estado() -> None:
    servicio, repo = _servicio()

    assert servicio.iniciar_sesion("admin", "admln") is None
    repo.datos["admin"]["password_hash"] = hash_password("nueva", iterations=1000)
    assert servicio.iniciar_sesion("admin", "nueva") is not None
    assert servicio.iniciar_sesion("admin", "mala") is None
    assert servicio.iniciar_sesion("nadie", "admln") is None
    repo.datos["admin"]["activo"] = False
    assert servicio.iniciar_sesion("admin", "nueva") is None


def test_crear_guarda_hash_sin_token_y_duplica_da_409() -> None:
    servicio, repo = _servicio()

    creado = servicio.crear(UsuarioNuevo(usuario="jairo", password="secreto123", rol="basico"))

    assert (
        creado.usuario == "jairo" and creado.rol == "basico" and "token" not in creado.model_dump()
    )
    assert verificar_password("secreto123", repo.datos["jairo"]["password_hash"])
    with pytest.raises(UserAlreadyExistsError):
        servicio.crear(UsuarioNuevo(usuario="jairo", password="secreto123", rol="basico"))


def test_crear_pide_minimo_ocho_caracteres() -> None:
    from pydantic import ValidationError

    with pytest.raises(ValidationError):
        UsuarioNuevo(usuario="corto", password="1234567", rol="basico")


def test_actualizar_cambia_password_rol_y_estado() -> None:
    servicio, repo = _servicio()
    servicio.crear(UsuarioNuevo(usuario="ana", password="secreto123", rol="basico"))

    actualizado = servicio.actualizar(
        "ana", UsuarioCambio(password="nuevaclave1", rol="admin", activo=False)
    )

    assert actualizado.rol == "admin" and actualizado.activo is False
    assert verificar_password("nuevaclave1", repo.datos["ana"]["password_hash"])
    with pytest.raises(UserNotFoundError):
        servicio.actualizar("fantasma", UsuarioCambio(rol="basico"))
    with pytest.raises(ValidationFailedError):
        servicio.actualizar("ana", UsuarioCambio())


def test_no_deja_quedarse_sin_admin_activo() -> None:
    servicio, _ = _servicio()

    with pytest.raises(ValidationFailedError):
        servicio.actualizar("admin", UsuarioCambio(rol="basico"), actor="admin")
    with pytest.raises(ValidationFailedError):
        servicio.borrar("admin", actor="admin")


def test_revoca_sesiones():
    """Una cuenta puede quedarse sin sesiones."""
    servicio, repo = _servicio()
    repo.datos["admin"]["huella"] = "prueba"
    servicio.revocar("admin")
    assert "huella" not in repo.datos["admin"]


def test_borrar_cuenta() -> None:
    servicio, repo = _servicio()
    servicio.crear(UsuarioNuevo(usuario="ana", password="secreto123", rol="basico"))

    servicio.borrar("ana", actor="admin")

    assert "ana" not in repo.datos
    assert "admin" in repo.datos


# --- API ------------------------------------------------------------------------------


@pytest.fixture
def servicio_api(client: TestClient) -> tuple[ServicioUsuarios, RepoFalso]:
    servicio, repo = _servicio()
    app = client.app
    app.dependency_overrides[auth_routes.get_servicio_usuarios] = lambda: servicio
    app.dependency_overrides[auth_routes.get_conexion_auth] = lambda: ConexionFalsa()
    yield servicio, repo
    app.dependency_overrides.clear()


def test_un_basico_no_puede_gestionar_usuarios(client: TestClient) -> None:
    respuesta = client.get("/api/v1/auth/users", headers=UNITY)

    assert respuesta.status_code == 403
    assert respuesta.json()["code"] == "FORBIDDEN"


def test_admin_lista_crea_cambia_y_borra_usuarios(
    client: TestClient, servicio_api: tuple[ServicioUsuarios, RepoFalso]
) -> None:
    servicio, repo = servicio_api

    assert client.get("/api/v1/auth/users", headers=ADMIN).status_code == 200

    creada = client.post(
        "/api/v1/auth/users",
        headers=ADMIN,
        json={"usuario": "jairo", "password": "secreto123", "rol": "basico"},
    )
    assert creada.status_code == 201
    assert creada.json()["usuario"] == "jairo" and "token" not in creada.json()
    assert "password" not in creada.json()

    cambio = client.patch("/api/v1/auth/users/jairo", headers=ADMIN, json={"rol": "admin"})
    assert cambio.status_code == 200 and cambio.json()["rol"] == "admin"

    rotado = client.post("/api/v1/auth/users/jairo/token", headers=ADMIN)
    assert rotado.status_code == 404
    assert client.delete("/api/v1/auth/users/jairo/sessions", headers=ADMIN).status_code == 204

    lista = client.get("/api/v1/auth/users", headers=ADMIN)
    assert [u["usuario"] for u in lista.json()] == ["admin", "jairo"]

    borrado = client.delete("/api/v1/auth/users/jairo", headers=ADMIN)
    assert borrado.status_code == 204
    assert "jairo" not in repo.datos


def test_api_valida_password_corta_y_usuario_repetido(
    client: TestClient, servicio_api: tuple[ServicioUsuarios, RepoFalso]
) -> None:
    corta = client.post(
        "/api/v1/auth/users",
        headers=ADMIN,
        json={"usuario": "ana", "password": "corta", "rol": "basico"},
    )
    assert corta.status_code == 400
    assert corta.json()["code"] == "VALIDATION_ERROR"

    repetida = client.post(
        "/api/v1/auth/users",
        headers=ADMIN,
        json={"usuario": "admin", "password": "secreto123", "rol": "basico"},
    )
    assert repetida.status_code == 409
    assert repetida.json()["code"] == "USER_ALREADY_EXISTS"
