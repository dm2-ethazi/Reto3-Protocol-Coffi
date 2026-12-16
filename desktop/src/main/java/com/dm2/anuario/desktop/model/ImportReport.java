package com.dm2.anuario.desktop.model;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Informe de una importación de PotterDB ({@code GET /imports/{id}}, contrato §4.2). Los
 * contadores ausentes quedan a {@code null}: no es lo mismo «cero» que «el servidor no lo dice».
 */
public record ImportReport(String importId, String estado, String iniciadaEn, String terminadaEn,
                           Long paginas, Long altas, Long actualizaciones, Long conservados,
                           Long conservadosPostgres, Long conservadosXml, Long descartes,
                           Long lapidas, Long duracionMs, String error) {

    /** Lee el informe; admite el total de conservados como número o desglosado por almacén. */
    public static ImportReport from(JsonNode node) {
        JsonNode kept = node.path("conservados_por_edicion");
        JsonNode split = kept.isObject() ? kept : node.path("conservados_por_almacen");
        Long postgres = number(split, "relational");
        if (postgres == null) {
            postgres = number(split, "postgres");
        }
        Long xml = number(split, "xml");
        Long total = kept.isNumber() ? Long.valueOf(kept.asLong()) : number(kept, "total");
        if (total == null && (postgres != null || xml != null)) {
            total = (postgres == null ? 0 : postgres) + (xml == null ? 0 : xml);
        }
        Long updated = number(node, "actualizaciones");
        return new ImportReport(
                text(node, "import_id"), text(node, "estado"),
                text(node, "iniciada_en"), text(node, "terminada_en"),
                number(node, "paginas"), number(node, "altas"),
                updated != null ? updated : number(node, "actualizados"),
                total, postgres, xml,
                number(node, "descartes"), number(node, "lapidas"),
                number(node, "duracion_ms"), text(node, "error"));
    }

    /** Número de un campo, o {@code null} si no viene. */
    private static Long number(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isNumber() ? value.asLong() : null;
    }

    /** Texto de un campo, o {@code null} si no viene. */
    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isTextual() && !value.asText().isBlank() ? value.asText() : null;
    }
}
