from functools import lru_cache
from pathlib import Path

from pydantic import Field, SecretStr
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
    api_tokens: dict[str, str] = Field(default_factory=dict)
    log_level: str = "INFO"
    log_dir: Path = Path("data/logs")
    data_dir: Path = Path("data")
    basex_url: str = "http://127.0.0.1:8984"
    basex_user: str = "admin"
    basex_password: SecretStr | None = None
    basex_timeout_s: float = 10.0

    @property
    def anr1_dir(self) -> Path:
        """Snapshots ANR1 v2 (contrato §4.5); nunca se sirven por la API pública."""

        return self.data_dir / "anr1"

    @property
    def media_dir(self) -> Path:
        return self.data_dir / "media"

    @property
    def restored_dir(self) -> Path:
        """Único destino de una restauración; cada ruta se confina aquí."""

        return self.data_dir / "restored"


@lru_cache
def get_settings() -> Settings:
    """Devuelve la configuración una sola vez por proceso."""

    return Settings()
