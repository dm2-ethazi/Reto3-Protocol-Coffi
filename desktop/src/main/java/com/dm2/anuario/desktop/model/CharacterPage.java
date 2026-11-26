package com.dm2.anuario.desktop.model;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/** Página del contrato: {@code {items, page, size, total}} (§3). */
public record CharacterPage(List<Character> items, int page, int size, long total) {

    public static CharacterPage empty(int page, int size) {
        return new CharacterPage(List.of(), page, size, 0);
    }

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

    public int pages() {
        if (size <= 0) {
            return 1;
        }
        return Math.max(1, (int) Math.ceil((double) total / size));
    }

    public boolean hasPrevious() {
        return page > 1;
    }

    public boolean hasNext() {
        return page < pages();
    }
}
