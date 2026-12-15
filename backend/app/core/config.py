"""Configuración de la API leída de variables de entorno y del `.env` (§6.1).

Todo lo que cambia entre máquinas se define aquí; los secretos van como `SecretStr` para que
no se impriman por accidente, y las rutas de datos cuelgan siempre de `data_dir`.
"""

import json
from functools import lru_cache
from pathlib import Path
from typing import Annotated

from pydantic import BaseModel, Field, SecretStr, field_validator
from pydantic_settings import BaseSettings, NoDecode, SettingsConfigDict


class UsuarioApi(BaseModel):
    """Usuario opcional de `API_USERS`: canjea contraseña por su token.

    Es una extensión apagada por defecto. El contrato §2.4 deja fuera las cuentas con
    registro y contraseña, así que `API_TOKENS` sigue siendo la vía principal.
    """

    password_hash: str = Field(min_length=1)
    token: SecretStr
    scopes: list[str] = Field(default_factory=lambda: ["read", "write", "admin"])

    @field_validator("scopes")
    @classmethod
    def _scopes_conocidos(cls, valor: list[str]) -> list[str]:
        """Rechaza permisos con nombre desconocido ya al arrancar."""

        permitidos = {"read", "write", "admin"}
        desconocidos = set(valor) - permitidos
        if desconocidos:
            raise ValueError(
                f"permisos desconocidos {sorted(desconocidos)}; válidos: read, write, admin"
            )
        return valor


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
    #: URL pública con la que se construyen `retrato_url` y `video_url`. Vacía = la
    #: del propio request (`request.base_url`), que es lo correcto detrás del relevo.
    public_base_url: str | None = None
    database_url: str | None = None
    db_timeout_s: int = 3
    api_tokens: dict[str, str] = Field(default_factory=dict)
    api_scopes: dict[str, list[str]] = Field(default_factory=dict)
    #: Usuarios opcionales con contraseña. Vacío = solo tokens por cliente.
    api_users: Annotated[dict[str, UsuarioApi], NoDecode] = Field(default_factory=dict)
    log_level: str = "INFO"
    log_dir: Path = Path("data/logs")
    data_dir: Path = Path("data")
    basex_url: str = "http://127.0.0.1:8984"
    basex_user: str = "admin"
    basex_password: SecretStr | None = None
    basex_timeout_s: float = 10.0
    potterdb_url: str = "https://api.potterdb.com/v1"
    potterdb_timeout_s: float = 10.0
    potterdb_reintentos: int = 3
    potterdb_espera_s: float = 0.5
    ffmpeg_bin: str = "ffmpeg"
    ffprobe_bin: str = "ffprobe"
    media_max_retrato_bytes: int = 8 * 1024 * 1024
    media_max_video_origen_bytes: int = 200 * 1024 * 1024
    media_max_video_final_bytes: int = 64 * 1024 * 1024
    media_max_lado_px: int = 2048
    video_max_s: int = 60
    upload_chunk_bytes: int = 5 * 1024 * 1024
    #: Defensas (§6.1): cuota por cliente e IP, y tope de cuerpo por ruta.
    api_rate_limit_requests: int = 600
    api_rate_limit_anonymous: int = 120
    api_rate_limit_auth_requests: int = 10
    api_rate_limit_window_s: float = 60.0
    api_max_body_bytes: int = 1024 * 1024
    api_max_body_media_bytes: int = 16 * 1024 * 1024

    @field_validator("api_users", mode="before")
    @classmethod
    def _usuarios_vacios(cls, valor: object) -> object:
        """Acepta la variable vacía como «sin usuarios», igual que API_SCOPES."""

        if valor is None or valor == "":
            return {}
        if isinstance(valor, str):
            try:
                return json.loads(valor)
            except json.JSONDecodeError as exc:
                raise ValueError("API_USERS debe ser un objeto JSON") from exc
        return valor

    @field_validator("api_scopes", mode="before")
    @classmethod
    def _scopes_conocidos(cls, valor: object) -> object:
        """Rechaza permisos con nombre desconocido y acepta la variable vacía como vacío."""

        if valor is None or valor == "":
            return {}
        permitidos = {"read", "write", "admin"}
        if isinstance(valor, dict):
            for cliente, scopes in valor.items():
                desconocidos = set(scopes) - permitidos
                if desconocidos:
                    raise ValueError(
                        f"API_SCOPES de {cliente}: permisos desconocidos "
                        f"{sorted(desconocidos)}; válidos: read, write, admin"
                    )
        return valor

    @property
    def anr1_dir(self) -> Path:
        """Snapshots ANR1 v2 (contrato §4.5); nunca se sirven por la API pública."""

        return self.data_dir / "anr1"

    @property
    def media_dir(self) -> Path:
        """Retratos y vídeos; las referencias guardadas son relativas a `data_dir`."""

        return self.data_dir / "media"

    @property
    def uploads_dir(self) -> Path:
        """Sesiones de subida por trozos (§4.7); se borran al cerrar la sesión."""

        return self.data_dir / "uploads"

    @property
    def persistence_dir(self) -> Path:
        """Estado de cada ejecución de /persistence/run (#15), uno por run_id."""

        return self.data_dir / "persistence"

    @property
    def potterdb_dir(self) -> Path:
        """Evidencia cruda de PotterDB (§4.2 paso 1): páginas JSON con su sha256."""

        return self.data_dir / "raw" / "potterdb"

    @property
    def restored_dir(self) -> Path:
        """Único destino de una restauración; cada ruta se confina aquí."""

        return self.data_dir / "restored"


@lru_cache
def get_settings() -> Settings:
    """Devuelve la configuración una sola vez por proceso."""

    return Settings()
