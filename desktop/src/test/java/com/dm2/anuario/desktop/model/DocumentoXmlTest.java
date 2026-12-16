package com.dm2.anuario.desktop.model;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Pruebas de lectura XML y JSON de {@link DocumentoXml}. */
final class DocumentoXmlTest {

    @Test
    void parsesXmlWithListsAndEditMarksAndAppliesToCharacter() {
        String xml = """
                <personaje xmlns="urn:anuario">
                  <nacimiento>1980-07-31</nacimiento>
                  <muerte>  </muerte>
                  <familia>
                    <familiar>James Potter</familiar>
                    <familiar>Lily Potter</familiar>
                  </familia>
                  <puestos>Buscador | Auror</puestos>
                  <titulos><titulo>Elegido</titulo></titulos>
                  <resena>Reseña guardada</resena>
                  <campo nombre="resena" editado="true"/>
                  <campo nombre="familia" editado="false"/>
                </personaje>
                """;
        DocumentoXml.Documento doc = DocumentoXml.parse(xml, "application/xml");
        assertEquals("1980-07-31", doc.nacimiento());
        assertNull(doc.muerte());
        assertEquals(List.of("James Potter", "Lily Potter"), doc.familia());
        assertEquals(List.of("Buscador", "Auror"), doc.puestos());
        assertEquals(List.of("Elegido"), doc.titulos());
        assertEquals("Reseña guardada", doc.resena());
        assertEquals(Set.of("resena"), doc.editados());

        Character c = new Character();
        c.camposEditados.add("nombre");
        doc.aplicarA(c);
        assertEquals("1980-07-31", c.nacimiento);
        assertEquals("Reseña guardada", c.resena);
        assertEquals(List.of("nombre", "resena"), c.camposEditados);
    }

    @Test
    void parsesJsonVariantsAndHandlesMalformedInputs() {
        String wrappedXml = """
                {
                  "xml": "<doc><nacimiento>1979</nacimiento><resena>Texto</resena><campo nombre='nacimiento' editado='true'/></doc>",
                  "campos_editados": ["resena"]
                }
                """;
        DocumentoXml.Documento d1 = DocumentoXml.parse(wrappedXml, "application/json");
        assertEquals("1979", d1.nacimiento());
        assertEquals("Texto", d1.resena());
        assertEquals(Set.of("nacimiento", "resena"), d1.editados());

        String nestedJson = """
                {
                  "documento": {
                    "nacimiento": "1950",
                    "muerte": "2000",
                    "familia": ["A", "B"],
                    "puestos": "Director, Profesor",
                    "titulos": [],
                    "resena": "Nota",
                    "campos_editados": ["puestos"]
                  }
                }
                """;
        DocumentoXml.Documento d2 = DocumentoXml.parse(nestedJson, null);
        assertEquals("1950", d2.nacimiento());
        assertEquals("2000", d2.muerte());
        assertEquals(List.of("A", "B"), d2.familia());
        assertEquals(List.of("Director", "Profesor"), d2.puestos());
        assertEquals(Set.of("puestos"), d2.editados());

        assertEquals(DocumentoXml.vacio(), DocumentoXml.parse("", "text/plain"));
        assertEquals(DocumentoXml.vacio(), DocumentoXml.parse("{malformed", "application/json"));
        assertEquals(DocumentoXml.vacio(), DocumentoXml.parse("<broken", "application/xml"));
    }
}
