from fastapi.testclient import TestClient


def test_health_is_public(client: TestClient) -> None:
    response = client.get("/health")

    assert response.status_code == 200
    body = response.json()
    assert body["estado"] == "degraded"
    assert body["version"] == "test"
    assert set(body["capas"]) == {"json", "csv", "xml", "binary", "relational"}
    assert all(capa["estado"] == "not_configured" for capa in body["capas"].values())
