package com.dm2.anuario.desktop.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Pruebas de {@link Json} y {@link ApiException}. */
final class JsonTest {

    @Test
    void mapperSerializesIndentedAndPrettyHandlesNull() throws Exception {
        ObjectNode node = Json.mapper().createObjectNode();
        node.put("nombre", "Harry Potter");
        node.put("casa", "Gryffindor");

        String pretty = Json.pretty(node);
        assertTrue(pretty.contains("\"nombre\" : \"Harry Potter\"")
                || pretty.contains("\"nombre\": \"Harry Potter\""));
        assertTrue(pretty.contains("\n"));

        JsonNode parsed = Json.mapper().readTree(pretty);
        assertEquals("Harry Potter", parsed.path("nombre").asText());
        assertEquals("null", Json.pretty(null));
    }

    @Test
    void apiExceptionExposesFields() {
        ApiException ex = new ApiException("CHARACTER_NOT_FOUND", "No existe", 404, "req-42");
        assertEquals("CHARACTER_NOT_FOUND", ex.code());
        assertEquals("No existe", ex.getMessage());
        assertEquals(404, ex.status());
        assertEquals("req-42", ex.requestId());
    }
}
