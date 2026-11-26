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
