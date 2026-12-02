"""Doble de BaseX para las pruebas: imita las consultas del catálogo de RepositorioBaseX."""

import json
import xml.etree.ElementTree as ET
from collections.abc import Callable
from datetime import datetime
from pathlib import Path

import httpx
from lxml import etree

from app.models.documento import CampoControl
from app.repositories.basex import REST_NS, RepositorioBaseX
from app.repositories.xml_documento import a_xml, desde_xml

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
        catalogo = self._catalogo(texto, var)
        if catalogo is not None:
            return catalogo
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

    # --- Catálogo Q1–Q5 (#13): misma semántica que la XQuery, en Python ------------------

    def _personajes(self, prefijo: str = "") -> list[tuple[str, ET.Element]]:
        return [
            (ruta, ET.fromstring(xml))
            for ruta, xml in sorted(self.docs.items())
            if ruta.startswith(prefijo)
        ]

    def _ruta(self, slug: str) -> str | None:
        return next((r for r in self.docs if r.endswith(f"/{slug}.xml")), None)

    def _catalogo(self, texto: str, var: dict[str, str]) -> httpx.Response | None:
        if "collection('anuario/' || $casa)" in texto:
            filas = [
                {
                    "slug": p.get("slug"),
                    "nombre": p.findtext("nombre"),
                    "nacimiento": p.findtext("nacimiento"),
                    "muerte": p.findtext("muerte"),
                }
                for _, p in self._personajes(f"{var['casa']}/")
            ]
            filas.sort(key=lambda f: ((f["nombre"] or "").lower(), f["slug"]))
            return httpx.Response(200, text=json.dumps(filas))
        if "$en_nombre" in texto:
            t = var["texto"].lower()
            filas = []
            for ruta, p in self._personajes():
                alias = [a.text or "" for a in p.findall("alias")]
                en_nombre = t in (p.findtext("nombre") or "").lower()
                if en_nombre or any(t in a.lower() for a in alias):
                    filas.append(
                        {
                            "slug": p.get("slug"),
                            "nombre": p.findtext("nombre"),
                            "casa": ruta.split("/")[0],
                            "alias": alias,
                            "coincide_en": "nombre" if en_nombre else "alias",
                        }
                    )
            filas.sort(key=lambda f: (str(f["nombre"]).lower(), str(f["slug"])))
            return httpx.Response(200, text=json.dumps(filas))
        if "'total': count(" in texto:
            casas = ("gryffindor", "hufflepuff", "ravenclaw", "slytherin", "sin-casa")
            filas = [{"casa": c, "total": len(self._personajes(f"{c}/"))} for c in casas]
            return httpx.Response(200, text=json.dumps(filas))
        if "$marcar" in texto:
            return self._q4(var)
        if "validate:xsd-report($p" in texto:
            ruta = self._ruta(var["slug"])
            if ruta is None:
                return httpx.Response(200, text="")
            valido = XSD.validate(etree.fromstring(self.docs[ruta].encode()))
            return httpx.Response(
                200,
                text="<report><status>valid</status></report>"
                if valido
                else "<report><status>invalid</status><message line='1' column='1'>"
                f"{XSD.error_log.last_error.message}</message></report>",
            )
        return None

    def _q4(self, var: dict[str, str]) -> httpx.Response:
        ruta = self._ruta(var["slug"])
        if ruta is None:
            return httpx.Response(200, text="")
        doc = desde_xml(self.docs[ruta])
        campo = var["campo"]
        momento = datetime.fromisoformat(var["ahora"])
        valor: object
        if campo in ("familia", "puestos", "titulos"):
            valor = json.loads(var["valores"])
        else:
            valor = var["valor"] or None
        control = doc.control
        if var["marcar"] == "true":
            control = [c for c in control if c.nombre != campo] + [
                CampoControl.model_validate(
                    {"nombre": campo, "editado": True, "actualizado_en": momento}
                )
            ]
        nuevo = a_xml(
            doc.model_copy(update={campo: valor, "actualizado_en": momento, "control": control})
        )
        valido = XSD.validate(etree.fromstring(nuevo.encode()))
        informe = (
            "<report><status>valid</status></report>"
            if valido
            else "<report><status>invalid</status><message line='1' column='1'>"
            f"{XSD.error_log.last_error.message}</message></report>"
        )
        if valido:
            self.docs[ruta] = nuevo
        return httpx.Response(200, text=json.dumps({"ruta": ruta, "informe": informe}))


def repo_con(manejador: Callable[[httpx.Request], httpx.Response]) -> RepositorioBaseX:
    cliente = httpx.Client(base_url="http://basex:8984", transport=httpx.MockTransport(manejador))
    return RepositorioBaseX(cliente, XSD_TEXTO)
