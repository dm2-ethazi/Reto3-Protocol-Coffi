from fastapi.testclient import TestClient

from app.core.security import Scope, scope_requerido

UNITY = {"Authorization": "Bearer test-unity"}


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


def test_scope_requerido_por_metodo_y_ruta() -> None:
    assert scope_requerido("GET", "/api/v1/characters") is Scope.READ
    assert scope_requerido("DELETE", "/api/v1/sources/binary/characters/x") is Scope.WRITE
    assert scope_requerido("POST", "/api/v1/uploads") is Scope.WRITE
    assert scope_requerido("POST", "/api/v1/imports") is Scope.ADMIN
    assert scope_requerido("POST", "/api/v1/snapshots") is Scope.ADMIN
    assert scope_requerido("POST", "/api/v1/persistence/run") is Scope.ADMIN
    assert scope_requerido("GET", "/api/v1/persistence/run/abc") is Scope.READ
