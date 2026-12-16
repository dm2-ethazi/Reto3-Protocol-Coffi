package com.dm2.anuario.desktop.model;

import com.fasterxml.jackson.databind.JsonNode;

/** Casa con su número de personajes ({@code GET /houses}, contrato §3). */
public record House(String nombre, long personajes) {

    /**
     * Tolera las dos formas que puede devolver el servidor: {@code nombre}/{@code personajes} y su
     * alias {@code casa}/{@code total}.
     */
    public static House from(JsonNode node) {
        String nombre = node.path("nombre").asText(node.path("casa").asText(""));
        long total = node.path("personajes").asLong(node.path("total").asLong(0));
        return new House(nombre, total);
    }
}
