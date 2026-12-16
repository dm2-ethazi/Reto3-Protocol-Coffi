package com.dm2.anuario.desktop.model;

import com.dm2.anuario.desktop.api.Json;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Pruebas de {@link Character}, {@link CharacterPage}, {@link House}, {@link ImportReport} y {@link Usuario}. */
final class CharacterModelTest {

    @Test
    void characterFromSupportsNestedFlatSnakeCamelAndDocumentalFields() throws Exception {
        String json = """
                {
                  "slug": "harry-potter",
                  "name": "Harry Potter",
                  "nombreOriginal": "Harry James Potter",
                  "species": "Human",
                  "gender": "Male",
                  "house": "Gryffindor",
                  "role": "alumnado",
                  "description": "El niño que vivió",
                  "patronus": "Stag",
                  "alive": "true",
                  "alias": "The Boy Who Lived | The Chosen One; Lightning",
                  "retratoRef": "media/harry.png",
                  "video_ref": "media/harry.mp4",
                  "video_duracion_s": "45",
                  "potterdb_id": "pdb-1",
                  "importId": "imp-1",
                  "row_hash": "hash-1",
                  "actualizado_en": "2026-03-20T10:15:00Z",
                  "campos_editados": [{"campo": "nombre"}, "casa"],
                  "varitas": [
                    {"madera": "Acebo", "nucleo": "Pluma de fénix", "longitud_cm": "27,9"},
                    "Sauco · Pelo de Thestral"
                  ],
                  "ubicacion": {
                    "latitud": "51,5007",
                    "lon": -0.1246,
                    "nombre_lugar": "Londres",
                    "muggle": "true"
                  },
                  "documento": {
                    "born": "1980-07-31",
                    "died": "",
                    "birthplace": "Godric's Hollow",
                    "inmortal": false,
                    "familia": ["James Potter", "Lily Potter"],
                    "puestos": "Auror; Buscador",
                    "titulos": ["Elegido"],
                    "review": "Héroe del colegio"
                  }
                }
                """;
        Character c = Character.from(Json.mapper().readTree(json));
        assertEquals("harry-potter", c.slug);
        assertEquals("Harry Potter", c.nombre);
        assertEquals("Harry James Potter", c.nombreOriginal);
        assertEquals("Human", c.especie);
        assertEquals("Male", c.genero);
        assertEquals("Gryffindor", c.casa);
        assertEquals("alumnado", c.rol);
        assertEquals("Stag", c.patronus);
        assertTrue(c.vivo);
        assertEquals(List.of("The Boy Who Lived", "The Chosen One", "Lightning"), c.alias);
        assertEquals("media/harry.png", c.retratoRef);
        assertEquals("media/harry.mp4", c.videoRef);
        assertEquals(45, c.videoDuracionS);
        assertTrue(c.editado("nombre"));
        assertTrue(c.editado("casa"));
        assertFalse(c.editado("especie"));
        assertEquals("Acebo", c.varitaMadera);
        assertEquals("Pluma de fénix", c.varitaNucleo);
        assertEquals(27.9, c.varitaCm, 0.001);
        assertEquals(2, c.varitas.size());
        assertEquals("Acebo · Pluma de fénix · 27.9 cm", c.varitaTexto());
        assertTrue(c.tieneUbicacion());
        assertEquals(51.5007, c.latitud, 0.0001);
        assertEquals(-0.1246, c.longitud, 0.0001);
        assertEquals("Londres", c.nombreLugar);
        assertTrue(c.muggle);
        assertEquals("1980-07-31", c.nacimiento);
        assertEquals("Godric's Hollow", c.lugarNacimiento);
        assertFalse(c.inmortal);
        assertEquals(List.of("James Potter", "Lily Potter"), c.familia);
        assertEquals(List.of("Auror", "Buscador"), c.puestos);
        assertEquals(List.of("Elegido"), c.titulos);
        assertEquals("Héroe del colegio", c.resena);

        Character copy = c.copy();
        assertNotSame(c.alias, copy.alias);
        assertEquals(c.varitas, copy.varitas);
        assertEquals("Harry Potter", Character.fromUnknown(c).nombre);
        assertEquals("", Character.fromUnknown("no").nombre);
    }

    @Test
    void characterFromLegacyWandAndFlatLocationAndToWriteJson() throws Exception {
        String flat = """
                {
                  "slug": "hermione-granger",
                  "nombre": "Hermione Granger",
                  "vivo": "false",
                  "varita_madera": "Vid",
                  "varita_nucleo": "Fibra de corazón de dragón",
                  "varita_cm": 27.3,
                  "latitud": 51.5,
                  "longitud": -0.1,
                  "lugar_muggle": "false"
                }
                """;
        Character c = Character.from(Json.mapper().readTree(flat));
        assertFalse(c.vivo);
        assertEquals("Vid · Fibra de corazón de dragón · 27.3 cm", c.varitaTexto());
        assertFalse(c.muggle);

        c.alias = List.of(" Granger ", " ");
        c.casa = "Gryffindor";
        c.rol = "alumnado";
        c.nombreLugar = "Hampstead";
        ObjectNode createJson = c.toWriteJson(true);
        assertEquals("hermione-granger", createJson.get("slug").asText());
        assertEquals("Harry".length() > 0 ? "Hermione Granger" : "", createJson.get("nombre").asText());
        assertEquals("Vid", createJson.get("varita").get("madera").asText());
        assertEquals(51.5, createJson.get("ubicacion").get("latitud").asDouble(), 0.001);
        assertEquals(1, createJson.get("alias").size());

        ObjectNode patchJson = c.toWriteJson(false);
        assertFalse(patchJson.has("slug"));
        assertTrue(Character.from(null).slug.isEmpty());
    }

    @Test
    void characterPagePaginationHelpers() throws Exception {
        CharacterPage empty = CharacterPage.empty(1, 25);
        assertTrue(empty.items().isEmpty());
        assertEquals(1, empty.pages());
        assertFalse(empty.hasPrevious());
        assertFalse(empty.hasNext());

        CharacterPage zeroSize = new CharacterPage(List.of(), 1, 0, 10);
        assertEquals(1, zeroSize.pages());

        JsonNode node = Json.mapper().readTree("""
                {"items":[{"slug":"a","nombre":"A"},{"slug":"b","nombre":"B"}],"page":2,"size":2,"total":5}
                """);
        CharacterPage page = CharacterPage.from(node);
        assertEquals(2, page.items().size());
        assertEquals(3, page.pages());
        assertTrue(page.hasPrevious());
        assertTrue(page.hasNext());
    }

    @Test
    void houseImportReportAndUsuarioModels() throws Exception {
        House h1 = House.from(Json.mapper().readTree("{\"nombre\":\"Slytherin\",\"personajes\":12}"));
        House h2 = House.from(Json.mapper().readTree("{\"casa\":\"Hufflepuff\",\"total\":9}"));
        assertEquals("Slytherin", h1.nombre());
        assertEquals(12L, h1.personajes());
        assertEquals("Hufflepuff", h2.nombre());
        assertEquals(9L, h2.personajes());

        ImportReport splitReport = ImportReport.from(Json.mapper().readTree("""
                {
                  "import_id": "imp-9",
                  "estado": "ok",
                  "iniciada_en": "2026-03-01T10:00:00Z",
                  "terminada_en": "2026-03-01T10:01:00Z",
                  "paginas": 5,
                  "altas": 10,
                  "actualizados": 3,
                  "conservados_por_almacen": {"postgres": 2, "xml": 4},
                  "descartes": 1,
                  "lapidas": 0,
                  "duracion_ms": 1200
                }
                """));
        assertEquals("imp-9", splitReport.importId());
        assertEquals(3L, splitReport.actualizaciones());
        assertEquals(6L, splitReport.conservados());
        assertEquals(2L, splitReport.conservadosPostgres());
        assertEquals(4L, splitReport.conservadosXml());

        Usuario admin = Usuario.from(Json.mapper().readTree("{\"usuario\":\"dumbledore\",\"rol\":\"admin\",\"activo\":true}"));
        Usuario basico = Usuario.from(Json.mapper().readTree("{\"usuario\":\"filch\",\"rol\":\"basico\",\"activo\":false}"));
        assertTrue(admin.etiqueta("Admin", "Basico", "Activo", "Inactivo").contains("Admin"));
        assertTrue(basico.etiqueta("Admin", "Basico", "Activo", "Inactivo").contains("Inactivo"));
    }
    @Test
    void changesFromSendsOnlyWhatDiffers() {
        Character antes = new Character();
        antes.slug = "a";
        antes.nombre = "A";
        antes.casa = "Gryffindor";
        antes.genero = "Male";
        antes.alias = new java.util.ArrayList<>(List.of("Uno"));
        antes.latitud = 1.0;
        antes.longitud = 2.0;
        assertTrue(antes.copy().changesFrom(antes).isEmpty());

        Character renombrado = antes.copy();
        renombrado.nombre = "B";
        ObjectNode cambios = renombrado.changesFrom(antes);
        assertEquals(1, cambios.size());
        assertEquals("B", cambios.get("nombre").asText());

        Character vaciado = antes.copy();
        vaciado.casa = null;
        vaciado.alias = new java.util.ArrayList<>();
        vaciado.latitud = null;
        vaciado.longitud = null;
        ObjectNode borrados = vaciado.changesFrom(antes);
        assertEquals(3, borrados.size());
        assertTrue(borrados.get("casa").isNull());
        assertTrue(borrados.get("ubicacion").isNull());
        assertEquals(0, borrados.get("alias").size());
    }

    @Test
    void importReportReadsTheSplitByStore() throws Exception {
        ImportReport api = ImportReport.from(Json.mapper().readTree(
                "{\"conservados_por_edicion\":5,\"conservados_por_almacen\":{\"relational\":3,\"xml\":2}}"));
        assertEquals(3L, api.conservadosPostgres());
        assertEquals(2L, api.conservadosXml());
        assertEquals(5L, api.conservados());

        ImportReport alias = ImportReport.from(Json.mapper().readTree(
                "{\"conservados_por_almacen\":{\"postgres\":4,\"xml\":0}}"));
        assertEquals(4L, alias.conservadosPostgres());
    }

}
