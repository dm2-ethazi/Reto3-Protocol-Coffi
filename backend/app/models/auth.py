"""Modelos de autenticación: login por usuario y contraseña y gestión de usuarios.

`POST /auth/token` canjea credenciales por el token fijo del usuario. Los usuarios viven
en PostgreSQL (tabla `usuario`, migración 013) y `API_USERS` sigue valiendo como
compatibilidad para configuraciones antiguas.
"""

from datetime import datetime
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field, SecretStr, field_validator

RolUsuario = Literal["admin", "basico"]


class Credenciales(BaseModel):
    """Cuerpo de `POST /auth/token`; la contraseña no se escribe en logs."""

    usuario: str = Field(min_length=1, max_length=120)
    password: SecretStr


class TokenEmitido(BaseModel):
    """Token del usuario, su rol y los permisos que le corresponden."""

    token: str
    cliente: str
    scopes: list[str]
    rol: str | None = None


class UsuarioGuardado(BaseModel):
    """Fila completa de `usuario` tal y como la usa el servicio (incluye el token)."""

    usuario: str
    rol: str
    activo: bool
    token: str
    creado_en: datetime
    actualizado_en: datetime
    protegido: bool = False


class UsuarioPublico(BaseModel):
    """Cuenta que se devuelve por la API: nunca incluye contraseña ni token."""

    usuario: str
    rol: str
    activo: bool
    creado_en: datetime
    actualizado_en: datetime
    protegido: bool = False


class UsuarioCreado(UsuarioPublico):
    """Alta de usuario: incluye el token fijo una sola vez para entregarlo a la persona."""

    token: str


class UsuarioNuevo(BaseModel):
    """Cuerpo de `POST /auth/users`: nombre, contraseña y rol.

    No admite más campos: en particular `protegido`, que solo pone el arranque de la API.
    """

    model_config = ConfigDict(extra="forbid")

    usuario: str = Field(min_length=1, max_length=120)
    password: SecretStr = Field(min_length=8)
    rol: RolUsuario = "basico"

    @field_validator("usuario")
    @classmethod
    def _nombre_valido(cls, valor: str) -> str:
        """Sin espacios alrededor ni caracteres de control; el resto es libre."""

        limpio = valor.strip()
        if not limpio or any(caracter.isspace() for caracter in limpio):
            raise ValueError("el usuario no puede estar vacío ni llevar espacios")
        return limpio


class UsuarioCambio(BaseModel):
    """Cuerpo de `PATCH /auth/users/{usuario}`: todo opcional, al menos un campo."""

    password: SecretStr | None = Field(default=None, min_length=8)
    rol: RolUsuario | None = None
    activo: bool | None = None
