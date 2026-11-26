from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.models.trace import LayerTrace
from app.services.trace import TraceService


class FakeProbe:
    def __init__(
        self,
        capa: str,
        presente: bool,
        checksum: str | None = None,
        tamano: int | None = None,
    ) -> None:
        self.capa = capa
        self.presente = presente
        self.checksum = checksum
        self.tamano = tamano

    def consultar(self, slug: str) -> LayerTrace:
        return LayerTrace(
            capa=self.capa,
            presente=self.presente,
            checksum=self.checksum if self.presente else None,
            tamano=self.tamano if self.presente else None,
        )


def test_trace_returns_three_layers(
    app: FastAPI,
    client: TestClient,
    auth_headers: dict[str, str],
) -> None:
    app.state.trace_service = TraceService(
        [
            FakeProbe("postgresql", True, "sha256:pg", 120),
            FakeProbe("basex", True, "sha256:xml", 80),
            FakeProbe("anr1", False),
        ]
    )

    response = client.get("/api/v1/characters/harry-potter/trace", headers=auth_headers)

    assert response.status_code == 200
    body = response.json()
    assert body["slug"] == "harry-potter"
    assert [capa["capa"] for capa in body["capas"]] == ["postgresql", "basex", "anr1"]
    assert body["capas"][0] == {
        "capa": "postgresql",
        "presente": True,
        "checksum": "sha256:pg",
        "tamano": 120,
    }
    assert body["capas"][2]["presente"] is False
