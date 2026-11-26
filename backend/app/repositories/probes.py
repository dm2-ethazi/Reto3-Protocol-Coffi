from app.models.trace import LayerTrace


class UnavailableProbe:
    """Capa no configurada: responde ausente sin inventar datos."""

    def __init__(self, capa: str) -> None:
        self.capa = capa

    def consultar(self, slug: str) -> LayerTrace:
        """No hay almacén todavía; el slug no se usa."""

        del slug
        return LayerTrace(capa=self.capa, presente=False)
