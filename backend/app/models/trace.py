from pydantic import BaseModel, Field


class LayerTrace(BaseModel):
    """Presencia y huella de un personaje en una capa."""

    capa: str = Field(description="postgresql, basex o anr1")
    presente: bool
    checksum: str | None = None
    tamano: int | None = None


class TraceResponse(BaseModel):
    """Traza de un personaje en las capas con almacenamiento propio."""

    slug: str
    capas: list[LayerTrace]
