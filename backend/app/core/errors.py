"""Catálogo de errores de la API (contrato §3.1).

Cada error de negocio hereda de `AnuarioError` y lleva su `code` estable y su estado HTTP.
Los manejadores registrados aquí traducen todo —errores de negocio, validaciones de pydantic
y fallos no previstos— al mismo JSON `{code, message, request_id}`.
"""

import logging
from collections.abc import Sequence
from enum import StrEnum
from typing import Any

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from starlette.exceptions import HTTPException as StarletteHTTPException

from app.core.context import get_request_id

logger = logging.getLogger("anuario.errors")


class ErrorCode(StrEnum):
    """Códigos estables que consume el cliente."""

    UNAUTHORIZED = "UNAUTHORIZED"
    FORBIDDEN = "FORBIDDEN"
    VALIDATION_ERROR = "VALIDATION_ERROR"
    QUERY_NOT_ALLOWED = "QUERY_NOT_ALLOWED"
    LOCATION_OUT_OF_RANGE = "LOCATION_OUT_OF_RANGE"
    CHARACTER_NOT_FOUND = "CHARACTER_NOT_FOUND"
    HOUSE_NOT_FOUND = "HOUSE_NOT_FOUND"
    MEDIA_NOT_FOUND = "MEDIA_NOT_FOUND"
    SLUG_ALREADY_EXISTS = "SLUG_ALREADY_EXISTS"
    IMPORT_IN_PROGRESS = "IMPORT_IN_PROGRESS"
    LAYER_READ_ONLY = "LAYER_READ_ONLY"
    PERSISTENCE_INCOMPLETE = "PERSISTENCE_INCOMPLETE"
    DB_INTEGRITY_ERROR = "DB_INTEGRITY_ERROR"
    MEDIA_TOO_LARGE = "MEDIA_TOO_LARGE"
    PAYLOAD_TOO_LARGE = "PAYLOAD_TOO_LARGE"
    RATE_LIMITED = "RATE_LIMITED"
    MEDIA_TYPE_UNSUPPORTED = "MEDIA_TYPE_UNSUPPORTED"
    XML_VALIDATION_FAILED = "XML_VALIDATION_FAILED"
    VIDEO_TOO_LONG = "VIDEO_TOO_LONG"
    VIDEO_UNREADABLE = "VIDEO_UNREADABLE"
    BINARY_CORRUPTED = "BINARY_CORRUPTED"
    POTTERDB_UNAVAILABLE = "POTTERDB_UNAVAILABLE"
    XML_UPDATE_FAILED = "XML_UPDATE_FAILED"
    XML_FIELD_READ_ONLY = "XML_FIELD_READ_ONLY"
    BASEX_UNAVAILABLE = "BASEX_UNAVAILABLE"
    SNAPSHOT_NOT_FOUND = "SNAPSHOT_NOT_FOUND"
    SNAPSHOT_IN_PROGRESS = "SNAPSHOT_IN_PROGRESS"
    SOURCE_NOT_IMPORTED = "SOURCE_NOT_IMPORTED"
    NOT_FOUND = "NOT_FOUND"
    USER_ALREADY_EXISTS = "USER_ALREADY_EXISTS"
    USER_NOT_FOUND = "USER_NOT_FOUND"
    USER_PROTECTED = "USER_PROTECTED"
    METHOD_NOT_ALLOWED = "METHOD_NOT_ALLOWED"
    HTTP_ERROR = "HTTP_ERROR"
    INTERNAL_ERROR = "INTERNAL_ERROR"


ERROR_STATUS: dict[ErrorCode, int] = {
    ErrorCode.UNAUTHORIZED: 401,
    ErrorCode.FORBIDDEN: 403,
    ErrorCode.VALIDATION_ERROR: 400,
    ErrorCode.QUERY_NOT_ALLOWED: 400,
    ErrorCode.LOCATION_OUT_OF_RANGE: 400,
    ErrorCode.CHARACTER_NOT_FOUND: 404,
    ErrorCode.HOUSE_NOT_FOUND: 404,
    ErrorCode.MEDIA_NOT_FOUND: 404,
    ErrorCode.SLUG_ALREADY_EXISTS: 409,
    ErrorCode.IMPORT_IN_PROGRESS: 409,
    ErrorCode.LAYER_READ_ONLY: 409,
    ErrorCode.PERSISTENCE_INCOMPLETE: 409,
    ErrorCode.DB_INTEGRITY_ERROR: 409,
    ErrorCode.MEDIA_TOO_LARGE: 413,
    ErrorCode.PAYLOAD_TOO_LARGE: 413,
    ErrorCode.RATE_LIMITED: 429,
    ErrorCode.MEDIA_TYPE_UNSUPPORTED: 415,
    ErrorCode.XML_VALIDATION_FAILED: 422,
    ErrorCode.VIDEO_TOO_LONG: 422,
    ErrorCode.VIDEO_UNREADABLE: 422,
    ErrorCode.BINARY_CORRUPTED: 422,
    ErrorCode.POTTERDB_UNAVAILABLE: 502,
    ErrorCode.XML_UPDATE_FAILED: 500,
    ErrorCode.XML_FIELD_READ_ONLY: 409,
    ErrorCode.BASEX_UNAVAILABLE: 503,
    ErrorCode.SNAPSHOT_NOT_FOUND: 404,
    ErrorCode.SNAPSHOT_IN_PROGRESS: 409,
    ErrorCode.SOURCE_NOT_IMPORTED: 409,
    ErrorCode.NOT_FOUND: 404,
    ErrorCode.USER_ALREADY_EXISTS: 409,
    ErrorCode.USER_NOT_FOUND: 404,
    ErrorCode.USER_PROTECTED: 403,
    ErrorCode.METHOD_NOT_ALLOWED: 405,
    ErrorCode.HTTP_ERROR: 400,
    ErrorCode.INTERNAL_ERROR: 500,
}

DEFAULT_MESSAGES: dict[ErrorCode, str] = {
    ErrorCode.UNAUTHORIZED: "Token ausente, incorrecto o revocado",
    ErrorCode.FORBIDDEN: "El token de ese cliente no tiene permiso para esta operación",
    ErrorCode.VALIDATION_ERROR: "La petición no es válida",
    ErrorCode.CHARACTER_NOT_FOUND: "El personaje no existe",
    ErrorCode.DB_INTEGRITY_ERROR: "La operación rompe una restricción de la base de datos",
    ErrorCode.SOURCE_NOT_IMPORTED: "No hay una importación previa",
    ErrorCode.PAYLOAD_TOO_LARGE: "El cuerpo de la petición es demasiado grande para esta ruta",
    ErrorCode.RATE_LIMITED: (
        "Demasiadas peticiones seguidas; espera unos segundos y vuelve a intentarlo"
    ),
    ErrorCode.IMPORT_IN_PROGRESS: "Ya hay una importación en curso",
    ErrorCode.POTTERDB_UNAVAILABLE: ("PotterDB no responde o devuelve un JSON inesperado"),
    ErrorCode.SLUG_ALREADY_EXISTS: "Ya existe un personaje con ese slug",
    ErrorCode.PERSISTENCE_INCOMPLETE: "La persistencia no está completa",
    ErrorCode.BINARY_CORRUPTED: "El snapshot ANR1 está dañado",
    ErrorCode.BASEX_UNAVAILABLE: "BaseX no está disponible",
    ErrorCode.XML_UPDATE_FAILED: "La modificación XML no se ha aplicado",
    ErrorCode.SNAPSHOT_NOT_FOUND: "El snapshot no existe",
    ErrorCode.SNAPSHOT_IN_PROGRESS: "Ya hay un snapshot en curso",
    ErrorCode.QUERY_NOT_ALLOWED: "Consulta XML fuera del catálogo Q1–Q6 o sin parámetros",
    ErrorCode.XML_FIELD_READ_ONLY: "Ese campo no se escribe desde la capa XML",
    ErrorCode.NOT_FOUND: "El recurso no existe",
    ErrorCode.USER_ALREADY_EXISTS: "Ya existe un usuario con ese nombre",
    ErrorCode.USER_NOT_FOUND: "El usuario no existe",
    ErrorCode.USER_PROTECTED: "La cuenta de administrador protegida no se puede modificar",
    ErrorCode.INTERNAL_ERROR: "Error interno",
}


class AnuarioError(Exception):
    """Error de negocio con código estable y estado HTTP."""

    code: ErrorCode = ErrorCode.INTERNAL_ERROR
    status_code: int = 500

    def __init__(self, message: str | None = None) -> None:
        """Usa el mensaje recibido o el del catálogo para su propio código."""
        self.message = message or DEFAULT_MESSAGES.get(self.code, "Error interno")
        super().__init__(self.message)


class UnauthorizedError(AnuarioError):
    """Token ausente, incorrecto o revocado (401)."""

    code = ErrorCode.UNAUTHORIZED
    status_code = 401


class ScopeRequiredError(AnuarioError):
    """Token válido pero sin el permiso que exige la ruta (403 FORBIDDEN)."""

    code = ErrorCode.FORBIDDEN
    status_code = 403

    def __init__(self, cliente: str, scope: str) -> None:
        """Explica qué permiso le falta al cliente."""
        super().__init__(f"El token de {cliente} no tiene el permiso '{scope}' para esta operación")


class CharacterNotFoundError(AnuarioError):
    """El slug no existe o está borrado: 404, no una lista vacía."""

    code = ErrorCode.CHARACTER_NOT_FOUND
    status_code = 404


class DBIntegrityError(AnuarioError):
    """Violación de CHECK, FK o UNIQUE traducida al catálogo de errores."""

    code = ErrorCode.DB_INTEGRITY_ERROR
    status_code = 409


class SlugAlreadyExistsError(AnuarioError):
    """Alta con un slug que ya existe: 409 sin tocar la fila existente."""

    code = ErrorCode.SLUG_ALREADY_EXISTS
    status_code = 409


class SourceNotImportedError(AnuarioError):
    """Se pide algo que depende de una importación que aún no se ha hecho."""

    code = ErrorCode.SOURCE_NOT_IMPORTED
    status_code = 409


class ImportInProgressError(AnuarioError):
    """Escritor único: una segunda importación simultánea se rechaza, no se encola."""

    code = ErrorCode.IMPORT_IN_PROGRESS
    status_code = 409


class ImportNotFoundError(AnuarioError):
    """El id de importación consultado no existe en la tabla `importacion`."""

    code = ErrorCode.NOT_FOUND
    status_code = 404


class PotterDbUnavailableError(AnuarioError):
    """PotterDB no responde o devuelve un JSON inesperado: 502 sin escribir nada."""

    code = ErrorCode.POTTERDB_UNAVAILABLE
    status_code = 502


class LayerReadOnlyError(AnuarioError):
    """Escritura en una capa que solo se importa (CSV, ANR1), no se edita a mano."""

    code = ErrorCode.LAYER_READ_ONLY
    status_code = 409


class PersistenceIncompleteError(AnuarioError):
    """Falta una pieza de persistencia (por ejemplo, DATABASE_URL sin configurar)."""

    code = ErrorCode.PERSISTENCE_INCOMPLETE
    status_code = 409


class ValidationFailedError(AnuarioError):
    """Regla de negocio que la validación de Pydantic no puede expresar sola."""

    code = ErrorCode.VALIDATION_ERROR
    status_code = 400


class HouseNotFoundError(AnuarioError):
    """Casa que no está entre las cuatro del dominio: 404."""

    code = ErrorCode.HOUSE_NOT_FOUND
    status_code = 404


class XmlValidationFailedError(AnuarioError):
    """El documento no cumple anuario.xsd; el mensaje lleva el nodo y la regla."""

    code = ErrorCode.XML_VALIDATION_FAILED
    status_code = 422


class XmlUpdateFailedError(AnuarioError):
    """BaseX respondió, pero el documento no quedó como se pidió."""

    code = ErrorCode.XML_UPDATE_FAILED
    status_code = 500


class BaseXUnavailableError(AnuarioError):
    """BaseX no responde o rechaza las credenciales; la operación no se aplica."""

    code = ErrorCode.BASEX_UNAVAILABLE
    status_code = 503


class BinaryCorruptedError(AnuarioError):
    """Cabecera, índice o entrada de ANR1 que no cuadra con su CRC32 o sha256."""

    code = ErrorCode.BINARY_CORRUPTED
    status_code = 422


class SnapshotNotFoundError(AnuarioError):
    """No hay ningún snapshot con ese id en `data/anr1`."""

    code = ErrorCode.SNAPSHOT_NOT_FOUND
    status_code = 404


class SnapshotInProgressError(AnuarioError):
    """Escritor único: un segundo snapshot simultáneo se rechaza, no se encola."""

    code = ErrorCode.SNAPSHOT_IN_PROGRESS
    status_code = 409


class QueryNotAllowedError(AnuarioError):
    """Consulta fuera del catálogo Q1–Q6, sin sus parámetros o con parámetros de más."""

    code = ErrorCode.QUERY_NOT_ALLOWED
    status_code = 400


class XmlFieldReadOnlyError(AnuarioError):
    """Escritura en /sources/xml de nombre, alias, casa u otra clave copiada (§4.4)."""

    code = ErrorCode.XML_FIELD_READ_ONLY
    status_code = 409


class UserAlreadyExistsError(AnuarioError):
    """409 USER_ALREADY_EXISTS: el nombre de usuario ya está registrado."""

    code = ErrorCode.USER_ALREADY_EXISTS
    status_code = 409


class UserNotFoundError(AnuarioError):
    """404 USER_NOT_FOUND: el usuario indicado no existe."""

    code = ErrorCode.USER_NOT_FOUND
    status_code = 404


class UserProtectedError(AnuarioError):
    """403 USER_PROTECTED: la cuenta protegida no se edita, rota ni borra desde la API."""

    code = ErrorCode.USER_PROTECTED
    status_code = 403


class PersistenceRunNotFoundError(AnuarioError):
    """No hay ninguna ejecución de /persistence/run con ese run_id."""

    code = ErrorCode.NOT_FOUND
    status_code = 404


class MediaNotFoundError(AnuarioError):
    """El personaje no tiene ese medio o el fichero no está en data/media."""

    code = ErrorCode.MEDIA_NOT_FOUND
    status_code = 404


class MediaTooLargeError(AnuarioError):
    """Retrato de más de 8 MB, vídeo de más de 200 MB o resultado de más de 64 MB."""

    code = ErrorCode.MEDIA_TOO_LARGE
    status_code = 413


class MediaTypeUnsupportedError(AnuarioError):
    """El contenido real no es JPEG/PNG (retrato) o no es un vídeo legible."""

    code = ErrorCode.MEDIA_TYPE_UNSUPPORTED
    status_code = 415


class VideoTooLongError(AnuarioError):
    """ffprobe mide más de 60 s: el cliente no es de confianza (§6.1)."""

    code = ErrorCode.VIDEO_TOO_LONG
    status_code = 422


class VideoUnreadableError(AnuarioError):
    """El fichero no se puede sondear o no tiene pista de vídeo."""

    code = ErrorCode.VIDEO_UNREADABLE
    status_code = 422


class LocationOutOfRangeError(AnuarioError):
    """Latitud o longitud fuera de rango (§4.6)."""

    code = ErrorCode.LOCATION_OUT_OF_RANGE
    status_code = 400


def _payload(
    code: ErrorCode,
    message: str,
    extra: dict[str, str] | None = None,
) -> dict[str, str]:
    """Cuerpo JSON común de todos los errores, con el request_id de la petición."""

    payload = {
        "code": code.value,
        "message": message,
        "request_id": get_request_id(),
    }
    if extra:
        payload.update(extra)
    return payload


def register_exception_handlers(app: FastAPI) -> None:
    """Registra la traducción común de excepciones a JSON."""

    @app.exception_handler(AnuarioError)
    async def _handle_anuario(_: Request, exc: AnuarioError) -> JSONResponse:
        """Error de negocio: se registra con su código y se devuelve tal cual."""
        logger.warning(
            "api_error",
            extra={
                "code": exc.code.value,
                "status": exc.status_code,
                "detail": exc.message,
            },
        )
        return JSONResponse(status_code=exc.status_code, content=_payload(exc.code, exc.message))

    @app.exception_handler(RequestValidationError)
    async def _handle_validation(request: Request, exc: RequestValidationError) -> JSONResponse:
        """Validación de pydantic: 400 con el campo culpable, no el 422 por defecto."""
        errors: Sequence[Any] = exc.errors()
        if request.scope["path"].endswith("/location") and any(
            error["loc"] in (("body", "latitud"), ("body", "longitud"))
            and error["type"] in ("less_than_equal", "greater_than_equal", "finite_number")
            for error in errors
        ):
            return await _handle_anuario(
                request, LocationOutOfRangeError("Latitud o longitud fuera de rango")
            )
        first: dict[str, Any] = dict(errors[0]) if errors else {}
        location = ".".join(str(part) for part in first.get("loc", []))
        location = location.removeprefix("body.") or location
        motivo = str(first.get("msg") or "")
        if location:
            message = f"Campo inválido: {location}"
            if motivo:
                message = f"{message} ({motivo})"
        else:
            message = "Petición inválida"
        logger.warning(
            "validation_error",
            extra={"code": ErrorCode.VALIDATION_ERROR.value, "campo": location},
        )
        return JSONResponse(
            status_code=400,
            content=_payload(
                ErrorCode.VALIDATION_ERROR,
                message,
                {"campo": location} if location else None,
            ),
        )

    @app.exception_handler(StarletteHTTPException)
    async def _handle_http(_: Request, exc: StarletteHTTPException) -> JSONResponse:
        """Errores del propio framework (404, 405…) con el catálogo de la API."""
        mapping = {
            400: ErrorCode.VALIDATION_ERROR,
            401: ErrorCode.UNAUTHORIZED,
            404: ErrorCode.NOT_FOUND,
            405: ErrorCode.METHOD_NOT_ALLOWED,
        }
        code = mapping.get(
            exc.status_code,
            ErrorCode.INTERNAL_ERROR if exc.status_code >= 500 else ErrorCode.HTTP_ERROR,
        )
        message = exc.detail if isinstance(exc.detail, str) else code.value
        if exc.status_code >= 500:
            message = "Error interno"
        return JSONResponse(status_code=exc.status_code, content=_payload(code, message))

    @app.exception_handler(Exception)
    async def _handle_unexpected(_: Request, exc: Exception) -> JSONResponse:
        """Red de seguridad: nunca se filtra un mensaje interno al cliente."""
        logger.exception(
            "unhandled_error",
            extra={"code": ErrorCode.INTERNAL_ERROR.value},
        )
        return JSONResponse(
            status_code=500,
            content=_payload(ErrorCode.INTERNAL_ERROR, "Error interno"),
        )
