from functools import lru_cache
from pathlib import Path

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    """Configuración de la API, leída de variables de entorno y .env."""

    model_config = SettingsConfigDict(
        env_file=(".env", "../.env"),
        env_file_encoding="utf-8",
        extra="ignore",
        case_sensitive=False,
    )

    app_name: str = "Anuario Digital de Hogwarts API"
    app_version: str = "0.1.0"
    environment: str = "local"
    database_url: str | None = None
    db_timeout_s: int = 3
    api_tokens: dict[str, str] = Field(default_factory=dict)
    log_level: str = "INFO"
    log_dir: Path = Path("data/logs")


@lru_cache
def get_settings() -> Settings:
    """Devuelve la configuración una sola vez por proceso."""

    return Settings()
