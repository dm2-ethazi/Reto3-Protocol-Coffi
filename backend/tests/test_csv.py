"""Pruebas del CSV de 23 columnas y de su importación (contrato §4.3, issue #9)."""

import csv
import io
import json
from datetime import UTC, datetime
from uuid import UUID

import pytest

from app.core.errors import ValidationFailedError
from app.models.csv import COLUMNAS_CSV, NULO, FichaCsv
from app.models.personaje import CampoEditado, Personaje, Ubicacion, Varita
from app.services.csv import ServicioCsv

IMPORT_ID = UUID("00000000-0000-4000-8000-000000000001")
AUTOR = "desktop"


def personaje(**cambios: object) -> Personaje:
    """Fila completa de `personaje`, con compuestos, array y una marca."""

    base: dict[str, object] = {
        "id": 1,
        "slug": "harry-potter",
        "potterdb_id": "3f1c0f9e-0000-4000-8000-000000000001",
        "nombre": "Harry Potter",
        "nombre_original": None,
        "especie": "human",
        "genero": "male",
        "casa": "Gryffindor",
        "rol": "Estudiante",
        "descripcion": "El niño que vivió",
        "patronus": "ciervo",
        "vivo": True,
        "alias": ["The Boy Who Lived", "Harry"],
        "varita": Varita(madera="Holly", nucleo="Phoenix feather", longitud_cm=27.9),
        "ubicacion": Ubicacion(
            latitud=42.846718, longitud=-2.671635, nombre_lugar="Vitoria-Gasteiz"
        ),
        "retrato_ref": None,
        "video_ref": None,
        "video_duracion_s": None,
        "import_id": IMPORT_ID,
        "actualizado_en": datetime(2026, 11, 26, 9, 0, tzinfo=UTC),
        "row_hash": "a" * 64,
        "borrado_en": None,
        "campos_editados": [CampoEditado(campo="rol", autor=AUTOR)],
    }
    base.update(cambios)
    return Personaje(**base)


class RepositorioFalso:
    """Doble del repositorio: recuerda lo escrito y no toca PostgreSQL."""

    def __init__(
        self, personas: list[Personaje] | None = None, existentes: list[Personaje] | None = None
    ) -> None:
        self.personas = list(personas or [])
        self.existentes = {fila.slug: fila for fila in existentes or []}
        self.escritas: list[tuple[FichaCsv, UUID]] = []
        self.vaciados = 0
        self.iniciadas: list[UUID] = []
        self.cerradas: list[tuple[UUID, dict[str, object]]] = []

    def personajes(self) -> object:
        return iter(self.personas)

    def vaciar_personajes(self) -> None:
        self.vaciados += 1
        self.personas = []

    def buscar_para_csv(self, slug: str, potterdb_id: str | None = None) -> Personaje | None:
        return self.existentes.get(slug)

    def guardar_csv(self, fila: FichaCsv, *, import_id: UUID) -> None:
        self.escritas.append((fila, import_id))

    def iniciar_importacion(self, import_id: UUID) -> None:
        self.iniciadas.append(import_id)

    def cerrar_importacion(self, import_id: UUID, **datos: object) -> None:
        self.cerradas.append((import_id, datos))


def exportado(*personas: Personaje) -> tuple[str, list[list[str]]]:
    """Texto y celdas de una exportación con las filas dadas."""

    texto = "".join(ServicioCsv(RepositorioFalso(personas=list(personas))).exportar())
    return texto, list(csv.reader(io.StringIO(texto, newline="")))


def crudo(filas: list[list[str]]) -> bytes:
    """Celdas → CSV RFC 4180, como llegaría por HTTP."""

    buffer = io.StringIO()
    csv.writer(buffer, lineterminator="\r\n").writerows(filas)
    return buffer.getvalue().encode("utf-8")


def con_cambios(filas: list[list[str]], **cambios: str) -> bytes:
    """Cambia celdas de la segunda fila manteniendo la cabecera."""

    celdas = dict(zip(filas[0], filas[1], strict=True))
    celdas.update(cambios)
    return crudo([filas[0], [celdas[columna] for columna in filas[0]]])


# --------------------------------------------------------------------------- #
# Exportación
# --------------------------------------------------------------------------- #


def test_exporta_las_23_columnas_en_el_orden_del_contrato() -> None:
    _, filas = exportado(personaje())

    assert len(COLUMNAS_CSV) == 23
    assert filas[0] == list(COLUMNAS_CSV)
    assert len(filas[1]) == 23


def test_exporta_nulos_json_y_booleanos_explicitos() -> None:
    _, filas = exportado(personaje())

    celdas = dict(zip(filas[0], filas[1], strict=True))
    assert celdas["nombre_original"] == NULO
    assert celdas["video_duracion_s"] == NULO
    assert celdas["vivo"] == "true"
    assert json.loads(celdas["alias"]) == ["The Boy Who Lived", "Harry"]
    assert json.loads(celdas["varita"]) == {
        "madera": "Holly",
        "nucleo": "Phoenix feather",
        "longitud_cm": 27.9,
    }
    assert json.loads(celdas["ubicacion"]) == {
        "latitud": 42.846718,
        "longitud": -2.671635,
        "nombre_lugar": "Vitoria-Gasteiz",
    }
    assert json.loads(celdas["campos_editados"]) == [{"campo": "rol", "autor": AUTOR}]
    assert celdas["actualizado_en"] == "2026-11-26T09:00:00+00:00"


def test_alias_con_coma_comilla_y_salto_no_rompe_el_campo() -> None:
    raro = ["Uno, con coma", 'Otro "entre comillas"', "Salto\nde línea"]

    texto, filas = exportado(personaje(alias=raro))

    assert len(filas) == 2
    assert json.loads(dict(zip(filas[0], filas[1], strict=True))["alias"]) == raro
    assert texto.count("\r\n") == 2


def test_exportacion_vacia_solo_lleva_cabecera() -> None:
    texto, filas = exportado()

    assert filas == [list(COLUMNAS_CSV)]
    assert texto.endswith("\r\n")


# --------------------------------------------------------------------------- #
# Lectura y validación
# --------------------------------------------------------------------------- #


def test_ida_y_vuelta_conserva_row_hash_y_valores() -> None:
    original = personaje()
    _, filas = exportado(original)

    fichas = ServicioCsv(RepositorioFalso()).leer(crudo(filas))

    assert len(fichas) == 1
    ficha = fichas[0]
    assert ficha.slug == original.slug
    assert ficha.row_hash == original.row_hash
    assert ficha.alias == original.alias
    assert ficha.varita == original.varita
    assert ficha.ubicacion == original.ubicacion
    assert ficha.actualizado_en == original.actualizado_en
    assert [marca.campo for marca in ficha.campos_editados] == ["rol"]


def test_csv_vacio() -> None:
    with pytest.raises(ValidationFailedError, match="vacío"):
        ServicioCsv(RepositorioFalso()).leer(b"")


def test_fichero_sin_utf8() -> None:
    with pytest.raises(ValidationFailedError, match="UTF-8"):
        ServicioCsv(RepositorioFalso()).leer(b"\xff\xfe")


def test_faltan_columnas_en_la_cabecera() -> None:
    _, filas = exportado(personaje())

    with pytest.raises(ValidationFailedError, match="Faltan columnas"):
        ServicioCsv(RepositorioFalso()).leer(crudo([filas[0][:22]]))


def test_fila_con_columnas_de_mas() -> None:
    _, filas = exportado(personaje())

    with pytest.raises(ValidationFailedError, match="fila 2"):
        ServicioCsv(RepositorioFalso()).leer(crudo([filas[0], filas[1] + ["extra"]]))


def test_fila_en_blanco_se_ignora() -> None:
    _, filas = exportado(personaje())

    fichas = ServicioCsv(RepositorioFalso()).leer(crudo([filas[0], filas[1], ["", ""]]))

    assert len(fichas) == 1


def test_vivo_no_es_booleano_explicito() -> None:
    _, filas = exportado(personaje())

    with pytest.raises(ValidationFailedError, match="vivo"):
        ServicioCsv(RepositorioFalso()).leer(con_cambios(filas, vivo="quizá"))


def test_json_invalido_en_la_varita() -> None:
    _, filas = exportado(personaje())

    with pytest.raises(ValidationFailedError, match="varita"):
        ServicioCsv(RepositorioFalso()).leer(con_cambios(filas, varita="{roto"))


def test_slug_se_normaliza_en_el_csv() -> None:
    _, filas = exportado(personaje())

    leidas = ServicioCsv(RepositorioFalso()).leer(con_cambios(filas, slug="Harry Potter"))

    assert leidas[0].slug == "harry-potter"


def test_alias_con_elemento_vacio_se_depura() -> None:
    _, filas = exportado(personaje())

    leidas = ServicioCsv(RepositorioFalso()).leer(
        con_cambios(filas, alias='["", "  ", "Harry", "harry", "null"]')
    )

    assert leidas[0].alias == ["Harry"]


def test_fecha_fuera_de_iso_8601() -> None:
    _, filas = exportado(personaje())

    with pytest.raises(ValidationFailedError, match="ISO 8601"):
        ServicioCsv(RepositorioFalso()).leer(con_cambios(filas, actualizado_en="ayer"))


def test_ubicacion_fuera_de_rango() -> None:
    _, filas = exportado(personaje())
    fuera = json.dumps({"latitud": 120, "longitud": 0, "nombre_lugar": "X"})

    with pytest.raises(ValidationFailedError, match="fila 2"):
        ServicioCsv(RepositorioFalso()).leer(con_cambios(filas, ubicacion=fuera))


def test_varias_filas_malas_se_informan_juntas() -> None:
    _, filas = exportado(personaje())

    datos = con_cambios(filas, vivo="quizá")
    with pytest.raises(ValidationFailedError) as error:
        ServicioCsv(RepositorioFalso()).leer(datos + datos.split(b"\r\n")[1])

    assert "fila 2" in str(error.value)
    assert "fila 3" in str(error.value)


# --------------------------------------------------------------------------- #
# Importación
# --------------------------------------------------------------------------- #


def test_merge_da_de_alta_con_el_import_id_del_servidor() -> None:
    _, filas = exportado(personaje())
    repo = RepositorioFalso()
    servicio = ServicioCsv(repo)

    informe = servicio.importar(servicio.leer(crudo(filas)), modo="merge")

    assert informe.filas == 1
    assert informe.altas == 1
    assert informe.sin_cambios == 0
    assert informe.duracion_ms >= 0
    assert repo.iniciadas == [informe.import_id]
    assert repo.escritas[0][1] == informe.import_id
    assert repo.cerradas[0][0] == informe.import_id


def test_merge_sin_cambios_no_escribe() -> None:
    existente = personaje()
    _, filas = exportado(existente)
    repo = RepositorioFalso(existentes=[existente])
    servicio = ServicioCsv(repo)

    informe = servicio.importar(servicio.leer(crudo(filas)), modo="merge")

    assert informe.sin_cambios == 1
    assert informe.altas == 0
    assert repo.escritas == []


def test_merge_conserva_el_campo_marcado_y_su_marca() -> None:
    existente = personaje(
        nombre="Harry J. Potter",
        row_hash="b" * 64,
        campos_editados=[CampoEditado(campo="nombre", autor=AUTOR)],
    )
    _, filas = exportado(personaje(row_hash="c" * 64))
    repo = RepositorioFalso(existentes=[existente])
    servicio = ServicioCsv(repo)

    informe = servicio.importar(servicio.leer(crudo(filas)), modo="merge")

    assert informe.actualizaciones == 1
    assert informe.conservados_por_edicion == 1
    escrita = repo.escritas[0][0]
    assert escrita.nombre == "Harry J. Potter"
    assert {marca.campo for marca in escrita.campos_editados} == {"nombre", "rol"}


def test_modo_empty_vacia_antes_de_cargar() -> None:
    repo = RepositorioFalso(personas=[personaje()])
    servicio = ServicioCsv(repo)
    _, filas = exportado(personaje())

    informe = servicio.importar(servicio.leer(crudo(filas)), modo="empty")

    assert repo.vaciados == 1
    assert informe.altas == 1


def test_dry_run_informa_del_modo_sin_decidir_la_transaccion() -> None:
    repo = RepositorioFalso()
    servicio = ServicioCsv(repo)
    _, filas = exportado(personaje())

    informe = servicio.importar(servicio.leer(crudo(filas)), modo="dry-run")

    assert informe.modo == "dry-run"
    assert repo.escritas != []


def test_retrato_fuera_de_media_se_rechaza() -> None:
    _, filas = exportado(personaje())

    with pytest.raises(ValidationFailedError, match="fila 2"):
        ServicioCsv(RepositorioFalso()).leer(con_cambios(filas, retrato_ref="../fuera.jpg"))


def test_retrato_sin_fichero_queda_en_null(tmp_path: object) -> None:
    from pathlib import Path

    _, filas = exportado(personaje())
    repo = RepositorioFalso()
    servicio = ServicioCsv(repo, media_dir=Path(str(tmp_path)) / "media")  # type: ignore[arg-type]
    leidas = servicio.leer(con_cambios(filas, retrato_ref="media/harry-potter/retrato.jpg"))

    servicio.importar(leidas, modo="merge")

    assert repo.escritas[0][0].retrato_ref is None
