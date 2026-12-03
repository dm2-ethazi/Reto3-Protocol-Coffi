"""`request_id` de la petición en un `ContextVar`.

El middleware lo fija al entrar y lo restaura al salir; los logs y el catálogo de errores lo
leen sin tener que arrastrarlo como parámetro por toda la pila.
"""

from contextvars import ContextVar, Token

_request_id: ContextVar[str] = ContextVar("request_id", default="-")


def set_request_id(value: str) -> Token[str]:
    """Fija el request_id de la petición en el contexto actual."""

    return _request_id.set(value)


def reset_request_id(token: Token[str]) -> None:
    """Restaura el request_id anterior."""

    _request_id.reset(token)


def get_request_id() -> str:
    """Devuelve el request_id actual o '-' fuera de una petición."""

    return _request_id.get()
