from fastapi.testclient import TestClient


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
