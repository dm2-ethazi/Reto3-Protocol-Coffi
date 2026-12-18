"""Logs en JSON, una línea por evento, con el `request_id` siempre presente (§6.3).

Todo pasa por `RedactionFilter`: las claves sensibles se enmascaran y los valores de tokens o
contraseñas se sustituyen por `***` antes de escribir en consola o en el fichero rotado.
"""

import json
import logging
import os
import sys
from collections.abc import Mapping, Sequence
from logging.handlers import RotatingFileHandler
from typing import Any

from app.core.config import Settings
from app.core.context import get_request_id

SENSITIVE_KEYS = frozenset(
    {
        "authorization",
        "token",
        "access_token",
        "api_token",
        "password",
        "postgres_password",
        "basex_password",
        "secret",
    }
)

_RESERVED = frozenset(
    {
        "args",
        "asctime",
        "created",
        "exc_info",
        "exc_text",
        "filename",
        "funcName",
        "levelname",
        "levelno",
        "lineno",
        "module",
        "msecs",
        "message",
        "msg",
        "name",
        "pathname",
        "process",
        "processName",
        "relativeCreated",
        "stack_info",
        "thread",
        "threadName",
        "taskName",
    }
)


def _redact_text(value: str, secrets: Sequence[str]) -> str:
    """Sustituye por `***` cualquier secreto conocido que aparezca dentro de un texto."""
    redacted = value
    for secret in secrets:
        if secret:
            redacted = redacted.replace(secret, "***")
    return redacted


class RedactionFilter(logging.Filter):
    """Enmascara claves sensibles y valores de tokens o contraseñas."""

    def __init__(self, secrets: Sequence[str] = ()) -> None:
        """Ignora secretos de menos de 4 caracteres: enmascararlos destrozaría el mensaje."""
        super().__init__()
        self._secrets = tuple(secret for secret in secrets if secret and len(secret) >= 4)

    def _redact_value(self, key: str, value: Any) -> Any:
        """Enmascara por nombre de clave y, si es texto, también por contenido."""
        if key.lower() in SENSITIVE_KEYS:
            return "***"
        if isinstance(value, str):
            return _redact_text(value, self._secrets)
        return value

    def filter(self, record: logging.LogRecord) -> bool:
        """Limpia mensaje, argumentos y campos `extra` del registro; nunca descarta eventos."""
        record.msg = _redact_text(str(record.msg), self._secrets)
        if isinstance(record.args, Mapping):
            record.args = {
                key: self._redact_value(str(key), value) for key, value in record.args.items()
            }
        elif record.args:
            record.args = tuple(self._redact_value("", value) for value in record.args)

        for key, value in list(record.__dict__.items()):
            if key.lower() in SENSITIVE_KEYS:
                setattr(record, key, "***")
            elif isinstance(value, str):
                setattr(record, key, _redact_text(value, self._secrets))
        return True


class JsonFormatter(logging.Formatter):
    """Una línea JSON por evento, con request_id siempre presente."""

    def format(self, record: logging.LogRecord) -> str:
        """Serializa el evento a una línea JSON añadiendo los campos de `extra`."""
        payload: dict[str, Any] = {
            "timestamp": self.formatTime(record, "%Y-%m-%dT%H:%M:%S%z"),
            "level": record.levelname,
            "logger": record.name,
            "message": record.getMessage(),
            "request_id": get_request_id(),
        }
        for key, value in record.__dict__.items():
            if key in _RESERVED or key.startswith("_"):
                continue
            payload[key] = value
        if record.exc_info:
            payload["exception"] = self.formatException(record.exc_info)
        return json.dumps(payload, ensure_ascii=True, default=str)


def configure_logging(settings: Settings) -> None:
    """Configura consola y fichero rotado; nunca registra secretos."""

    level = getattr(logging, settings.log_level.upper(), logging.INFO)
    secrets = [
        *settings.api_tokens.values(),
        settings.admin_inicial_password.get_secret_value()
        if settings.admin_inicial_password
        else "",
        settings.database_url or "",
        os.getenv("POSTGRES_PASSWORD", ""),
        os.getenv("BASEX_PASSWORD", ""),
        # Leída de .env por pydantic: no siempre está en el entorno del proceso.
        settings.basex_password.get_secret_value() if settings.basex_password else "",
        (
            settings.admin_protegido_password.get_secret_value()
            if settings.admin_protegido_password
            else ""
        ),
    ]
    formatter = JsonFormatter()
    redaction = RedactionFilter(secrets)

    root = logging.getLogger()
    for handler in root.handlers:
        handler.close()
    root.handlers.clear()
    root.setLevel(level)

    console = logging.StreamHandler(sys.stdout)
    console.setFormatter(formatter)
    console.addFilter(redaction)
    root.addHandler(console)

    try:
        settings.log_dir.mkdir(parents=True, exist_ok=True)
        rotating = RotatingFileHandler(
            settings.log_dir / "api.log",
            maxBytes=10 * 1024 * 1024,
            backupCount=5,
            encoding="utf-8",
        )
        rotating.setFormatter(formatter)
        rotating.addFilter(redaction)
        root.addHandler(rotating)
    except OSError:
        root.warning("No se pudo abrir el fichero de log; se usa solo la consola")
