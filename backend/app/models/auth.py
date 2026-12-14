"""Modelos de la autenticación opcional por usuario (extensión de `API_USERS`)."""

from pydantic import BaseModel, Field, SecretStr


class Credenciales(BaseModel):
    """Cuerpo de `POST /auth/token`; la contraseña no se escribe en logs."""

    usuario: str = Field(min_length=1, max_length=120)
    password: SecretStr


class TokenEmitido(BaseModel):
    """Token del usuario y los permisos que le corresponden."""

    token: str
    cliente: str
    scopes: list[str]
