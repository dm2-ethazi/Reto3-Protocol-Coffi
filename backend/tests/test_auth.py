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
    """El token de Unity conserva la lectura."""

    response = client.get("/api/v1/characters/harry-potter/trace", headers=UNITY)

    assert response.status_code == 404
    assert response.json()["code"] == "CHARACTER_NOT_FOUND"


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
    """Sin API_SCOPES para 'desktop' conserva todos los permisos: no es 403."""

    response = client.delete(
        "/api/v1/sources/binary/characters/harry-potter?tipo=video",
        headers=auth_headers,
    )

    assert response.status_code != 403


def test_login_devuelve_el_token_y_los_scopes(client: TestClient) -> None:
    respuesta = client.post("/api/v1/auth/token", json=CREDENCIALES)

    assert respuesta.status_code == 200
    assert respuesta.json() == {
        "token": "test-jairo",
        "cliente": "jairo",
        "scopes": ["read"],
        "rol": "basico",
    }
    assert "secreto" not in respuesta.text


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


def test_token_de_usuario_lee(client: TestClient) -> None:
    """El token emitido vale como Bearer en las rutas de negocio."""

    respuesta = client.get("/api/v1/characters/harry-potter/trace", headers=JAIRO)

    assert respuesta.status_code == 404
    assert respuesta.json()["code"] == "CHARACTER_NOT_FOUND"


def test_token_de_usuario_respeta_sus_scopes(client: TestClient) -> None:
    respuesta = client.delete(
        "/api/v1/sources/binary/characters/harry-potter?tipo=video",
        headers=JAIRO,
    )

    assert respuesta.status_code == 403
    assert respuesta.json()["code"] == "FORBIDDEN"


def test_api_users_acepta_el_json_del_entorno() -> None:
    from app.core.config import Settings

    settings = Settings(
        api_tokens={},
        api_users='{"jairo": {"password_hash": "x", "token": "t", "scopes": ["read"]}}',
    )

    assert settings.api_users["jairo"].scopes == ["read"]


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
