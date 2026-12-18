"""Pruebas de autenticación y permisos."""

from fastapi.testclient import TestClient

from app.core.security import Scope, hash_password, scope_requerido, verificar_password

UNITY = {"Authorization": "Bearer test-unity"}
JAIRO = {"Authorization": "Bearer test-jairo"}
CREDENCIALES = {"usuario": "jairo", "password": "secreto"}


def test_trace_requires_token(client: TestClient) -> None:
    response = client.get("/api/v1/characters/harry-potter/trace")

    assert response.status_code == 401
    body = response.json()
    assert body["code"] == "UNAUTHORIZED"
    assert body["request_id"]
    assert response.headers["X-Request-ID"] == body["request_id"]


def test_trace_rejects_wrong_token(client: TestClient) -> None:
    response = client.get(
        "/api/v1/characters/harry-potter/trace",
        headers={"Authorization": "Bearer no-es-el-token"},
    )

    assert response.status_code == 401
    assert response.json()["code"] == "UNAUTHORIZED"


def test_trace_accepts_valid_token(client: TestClient, auth_headers: dict[str, str]) -> None:
    response = client.get("/api/v1/characters/harry-potter/trace", headers=auth_headers)

    assert response.status_code == 404
    assert response.json()["code"] == "CHARACTER_NOT_FOUND"


def test_unity_lee(client: TestClient) -> None:
    """Solo las fichas y los medios llegan hasta la dependencia de datos."""
    for ruta in ("characters", "characters/harry-potter", "characters/harry-potter/media/video"):
        assert client.get("/api/v1/" + ruta, headers=UNITY).status_code == 409
    assert client.get("/api/v1/characters/harry-potter/trace", headers=UNITY).status_code == 403


def test_unity_no_escribe(client: TestClient) -> None:
    """El token de Unity no puede borrar medios (necesita 'write')."""

    response = client.delete(
        "/api/v1/sources/binary/characters/harry-potter?tipo=video",
        headers=UNITY,
    )

    assert response.status_code == 403
    body = response.json()
    assert body["code"] == "FORBIDDEN"
    assert "unity" in body["message"]
    assert "write" in body["message"]


def test_unity_no_administra(client: TestClient) -> None:
    """El token de Unity no puede lanzar snapshots (necesita 'admin')."""

    response = client.post("/api/v1/snapshots", headers=UNITY, json={"modo": "export"})

    assert response.status_code == 403
    assert response.json()["code"] == "FORBIDDEN"


def test_desktop_sigue_escribiendo(client: TestClient, auth_headers: dict[str, str]) -> None:
    """Con permisos explícitos para desktop puede escribir: no es 403."""

    response = client.delete(
        "/api/v1/sources/binary/characters/harry-potter?tipo=video",
        headers=auth_headers,
    )

    assert response.status_code != 403


def test_login_sin_base_no_canjea_token_fijo(client: TestClient) -> None:
    """No hay cuentas de entorno."""
    assert client.post("/api/v1/auth/token", json=CREDENCIALES).status_code == 401


def test_login_con_password_incorrecta(client: TestClient) -> None:
    respuesta = client.post(
        "/api/v1/auth/token",
        json={"usuario": "jairo", "password": "no-es"},
    )

    assert respuesta.status_code == 401
    assert respuesta.json()["code"] == "UNAUTHORIZED"


def test_login_con_usuario_desconocido(client: TestClient) -> None:
    respuesta = client.post(
        "/api/v1/auth/token",
        json={"usuario": "nadie", "password": "secreto"},
    )

    assert respuesta.status_code == 401
    assert respuesta.json()["code"] == "UNAUTHORIZED"


def test_token_retirado(client: TestClient) -> None:
    """Los tokens antiguos ya no sirven para leer ni escribir."""
    for metodo in ("GET", "DELETE"):
        assert (
            client.request(metodo, "/api/v1/characters/harry-potter", headers=JAIRO).status_code
            == 401
        )


def test_api_users_ignorado(monkeypatch) -> None:
    """La variable antigua no se analiza ni impide arrancar."""
    from app.core.config import Settings

    monkeypatch.setenv("API_USERS", "obsoleto")
    assert not hasattr(Settings(), "api_users")


def test_hash_y_verificacion_de_password() -> None:
    almacenado = hash_password("secreto", iterations=1000)

    assert verificar_password("secreto", almacenado)
    assert not verificar_password("otra", almacenado)
    assert not verificar_password("secreto", "formato-invalido")


def test_scope_requerido_por_metodo_y_ruta() -> None:
    assert scope_requerido("GET", "/api/v1/characters") is Scope.READ
    assert scope_requerido("GET", "/api/v1/auth/users") is Scope.ADMIN
    assert scope_requerido("POST", "/api/v1/auth/users") is Scope.ADMIN
    assert scope_requerido("DELETE", "/api/v1/sources/binary/characters/x") is Scope.WRITE
    assert scope_requerido("POST", "/api/v1/uploads") is Scope.WRITE
    assert scope_requerido("POST", "/api/v1/imports") is Scope.ADMIN
    assert scope_requerido("POST", "/api/v1/snapshots") is Scope.ADMIN
    assert scope_requerido("POST", "/api/v1/persistence/run") is Scope.ADMIN
    assert scope_requerido("GET", "/api/v1/persistence/run/abc") is Scope.READ
