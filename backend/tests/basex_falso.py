"""Doble de BaseX para las pruebas: imita las consultas del catálogo de RepositorioBaseX."""

import json
import xml.etree.ElementTree as ET
from collections.abc import Callable
from pathlib import Path

import httpx
from lxml import etree

from app.repositories.basex import REST_NS, RepositorioBaseX

FIXTURE = Path(__file__).parent / "fixtures" / "potterdb_pagina.json"
XSD_TEXTO = (Path(__file__).parents[1] / "schemas" / "anuario.xsd").read_text(encoding="utf-8")
XSD = etree.XMLSchema(etree.fromstring(XSD_TEXTO.encode()))


def _variables(peticion: httpx.Request) -> tuple[str, dict[str, str]]:
    raiz = ET.fromstring(peticion.content)
    texto = raiz.findtext(f"{{{REST_NS}}}text") or ""
    variables = {
        v.get("name", ""): v.get("value", "") for v in raiz.findall(f"{{{REST_NS}}}variable")
    }
    return texto, variables


class BaseXFalso:
    """Imita las consultas del catálogo sobre un diccionario ruta → xml."""

    def __init__(self) -> None:
        self.docs: dict[str, str] = {}
        self.consultas: list[str] = []

    def __call__(self, peticion: httpx.Request) -> httpx.Response:
        texto, var = _variables(peticion)
        self.consultas.append(texto)
        if texto.strip() == "1":
            return httpx.Response(200, text="1")
        if "db:create" in texto:
            return httpx.Response(200, text="")
        if "validate:xsd-report" in texto:
            valido = XSD.validate(etree.fromstring(var["doc"].encode()))
            informe = (
                "<report><status>valid</status></report>"
                if valido
                else "<report><status>invalid</status><message level='Error' line='1' "
                f"column='2'>{XSD.error_log.last_error.message}</message></report>"
            )
            if valido and "db:put" in texto:
                if var["anterior"] and var["anterior"] != var["ruta"]:
                    self.docs.pop(var["anterior"], None)
                self.docs[var["ruta"]] = var["doc"]
            return httpx.Response(200, text=informe)
        if "db:delete" in texto:
            borrar = [r for r in self.docs if r.endswith(f"/{var['slug']}.xml")]
            for ruta in borrar:
                del self.docs[ruta]
            return httpx.Response(200, text=str(len(borrar)))
        if "'potterdb_id'" in texto:
            filas = []
            for ruta, xml in sorted(self.docs.items()):
                raiz = ET.fromstring(xml)
                filas.append(
                    {
                        "slug": raiz.get("slug"),
                        "ruta": ruta,
                        "potterdb_id": raiz.get("potterdb-id", ""),
                    }
                )
            return httpx.Response(200, text=json.dumps(filas))
        if "'xml': serialize($p) })\n})" in texto or "array {" in texto:
            return httpx.Response(
                200, text=json.dumps([{"ruta": r, "xml": x} for r, x in sorted(self.docs.items())])
            )
        if "$slug" in texto:
            for ruta, xml in self.docs.items():
                if ruta.endswith(f"/{var['slug']}.xml"):
                    return httpx.Response(200, text=json.dumps({"ruta": ruta, "xml": xml}))
            return httpx.Response(200, text="")
        raise AssertionError(f"Consulta no esperada: {texto}")


def repo_con(manejador: Callable[[httpx.Request], httpx.Response]) -> RepositorioBaseX:
    cliente = httpx.Client(base_url="http://basex:8984", transport=httpx.MockTransport(manejador))
    return RepositorioBaseX(cliente, XSD_TEXTO)
