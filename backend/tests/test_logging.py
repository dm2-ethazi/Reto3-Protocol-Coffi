import logging
from pathlib import Path

from fastapi.testclient import TestClient

from app.core.config import Settings
from app.core.logging import RedactionFilter


def test_redaction_filter_hides_token() -> None:
    record = logging.LogRecord(
        name="test",
        level=logging.INFO,
        pathname=__file__,
        lineno=1,
        msg="token=super-secreto",
        args=(),
        exc_info=None,
    )
    record.token = "super-secreto"

    assert RedactionFilter(["super-secreto"]).filter(record) is True
    assert "super-secreto" not in record.getMessage()
    assert record.token == "***"


def test_request_log_has_id_and_no_token(
    client: TestClient,
    settings: Settings,
    auth_headers: dict[str, str],
) -> None:
    client.get("/api/v1/characters/harry-potter/trace", headers=auth_headers)

    log_file = Path(settings.log_dir) / "api.log"
    content = log_file.read_text(encoding="utf-8")
    assert "http_request" in content
    assert "request_id" in content
    assert "test-token" not in content


def test_usuario_token_de_env_se_enmascara(tmp_path: Path) -> None:
    from app.core.logging import configure_logging

    configure_logging(
        Settings(
            log_dir=tmp_path / "logs",
            api_tokens={},
            api_users={
                "jairo": {
                    "password_hash": "x",
                    "token": "token-usuario-1234",
                    "scopes": ["read"],
                }
            },
        )
    )
    logging.getLogger("anuario.prueba").warning("token token-usuario-1234")
    for handler in logging.getLogger().handlers:
        handler.flush()
    contenido = (tmp_path / "logs" / "api.log").read_text(encoding="utf-8")
    assert "token-usuario-1234" not in contenido
    assert "token ***" in contenido


def test_basex_password_de_env_se_enmascara(tmp_path: Path) -> None:
    from app.core.logging import configure_logging

    configure_logging(
        Settings(log_dir=tmp_path / "logs", basex_password="clave-basex-1234", api_tokens={})
    )
    logging.getLogger("anuario.prueba").warning("conectando con clave-basex-1234")
    for handler in logging.getLogger().handlers:
        handler.flush()
    contenido = (tmp_path / "logs" / "api.log").read_text(encoding="utf-8")
    assert "clave-basex-1234" not in contenido
    assert "conectando con ***" in contenido
