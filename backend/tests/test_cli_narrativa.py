"""CLI de carga de la narrativa desde páginas JSON de PotterDB (#12)."""

import json
from pathlib import Path

import httpx
import pytest

from app.repositories.basex import RepositorioBaseX
from tests.basex_falso import FIXTURE, XSD_TEXTO, BaseXFalso, repo_con


@pytest.fixture
def repo() -> RepositorioBaseX:
    cliente = httpx.Client(
        base_url="http://basex:8984", transport=httpx.MockTransport(BaseXFalso())
    )
    return RepositorioBaseX(cliente, XSD_TEXTO)


# --- CLI de carga ---------------------------------------------------------------------


def test_cli_carga_desde_directorio_y_fichero(
    tmp_path: Path,
    repo: RepositorioBaseX,
    monkeypatch: pytest.MonkeyPatch,
    capsys: pytest.CaptureFixture[str],
) -> None:
    from app.cli import narrativa

    carpeta = tmp_path / "raw"
    carpeta.mkdir()
    (carpeta / "pagina-1.json").write_text(FIXTURE.read_text(encoding="utf-8"), encoding="utf-8")
    suelto = tmp_path / "uno.json"
    suelto.write_text(
        json.dumps({"data": {"id": None, "attributes": {"slug": "neville", "name": "Neville"}}}),
        encoding="utf-8",
    )
    lista = tmp_path / "lista.json"
    lista.write_text(json.dumps([{"attributes": {"slug": "x", "name": "X", "house": "Mordor"}}]))
    monkeypatch.setattr(narrativa, "crear_repositorio_basex", lambda _s: repo)

    codigo = narrativa.main([str(carpeta), str(suelto), str(lista)])

    informe = json.loads(capsys.readouterr().out)
    assert codigo == 1  # una casa desconocida
    assert informe["paginas"] == 3
    assert informe["alta"] == 5 and informe["descartes"] == 1
    assert informe["errores"] == [{"slug": "x", "code": "HOUSE_NOT_FOUND"}]

    assert narrativa.main([str(carpeta)]) == 0
    assert json.loads(capsys.readouterr().out)["sin_cambios"] == 4


def test_cli_sin_configuracion_o_sin_basex(
    tmp_path: Path, monkeypatch: pytest.MonkeyPatch, capsys: pytest.CaptureFixture[str]
) -> None:
    from app.cli import narrativa

    monkeypatch.setattr(narrativa, "crear_repositorio_basex", lambda _s: None)
    assert narrativa.main([str(FIXTURE)]) == 2
    assert "BASEX_PASSWORD" in capsys.readouterr().err

    def caida(peticion: httpx.Request) -> httpx.Response:
        raise httpx.ConnectError("refused", request=peticion)

    monkeypatch.setattr(narrativa, "crear_repositorio_basex", lambda _s: repo_con(caida))
    assert narrativa.main([str(FIXTURE)]) == 1
    assert "BASEX_UNAVAILABLE" in capsys.readouterr().err
