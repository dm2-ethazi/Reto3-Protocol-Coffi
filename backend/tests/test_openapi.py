from fastapi.testclient import TestClient


def test_openapi_contains_health_trace_and_bearer(client: TestClient) -> None:
    response = client.get("/openapi.json")

    assert response.status_code == 200
    schema = response.json()
    assert "/health" in schema["paths"]
    assert "/api/v1/auth/token" in schema["paths"]
    assert "/api/v1/characters/{slug}/trace" in schema["paths"]
    assert schema["components"]["securitySchemes"]["BearerAuth"]["scheme"] == "bearer"
    assert "id" not in schema["components"]["schemas"]["Personaje"]["properties"]
