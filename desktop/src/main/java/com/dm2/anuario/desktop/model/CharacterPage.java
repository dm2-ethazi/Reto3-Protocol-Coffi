package com.dm2.anuario.desktop.model;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/** Página del contrato: {@code {items, page, size, total}} (§3). */
public record CharacterPage(List<Character> items, int page, int size, long total) {

    /** Página sin resultados pero con el tamaño pedido, para no perder el paginador al filtrar. */
    public static CharacterPage empty(int page, int size) {
        return new CharacterPage(List.of(), page, size, 0);
    }

    /** Lee {items, page, size, total} y convierte cada elemento en {@link Character}. */
    public static CharacterPage from(JsonNode node) {
        int page = node.path("page").asInt(1);
        int size = node.path("size").asInt(25);
        long total = node.path("total").asLong(0);
        List<Character> items = new ArrayList<>();
        JsonNode array = node.get("items");
        if (array != null && array.isArray()) {
            for (JsonNode item : array) {
                items.add(Character.from(item));
            }
        }
        return new CharacterPage(items, page, size, total);
    }

    /** Número de páginas que necesita el paginador; nunca baja de 1. */
    public int pages() {
        if (size <= 0) {
            return 1;
        }
        return Math.max(1, (int) Math.ceil((double) total / size));
    }

    /** Hay página anterior si no estamos en la primera. */
    public boolean hasPrevious() {
        return page > 1;
    }

    /** Hay página siguiente si no estamos en la última calculada. */
    public boolean hasNext() {
        return page < pages();
    }
}
