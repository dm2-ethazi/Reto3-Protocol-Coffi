package com.dm2.anuario.desktop.model;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Copia de seguridad binaria ({@code .anr}) tal como la devuelve {@code GET /snapshots}.
 *
 * @param id identificador de la copia ({@code snapshot_id})
 * @param creadoEn fecha de creación en ISO 8601
 * @param bytes tamaño del fichero
 * @param estado {@code en_curso}, {@code ok} o {@code error}
 * @param entradas número de entradas (personajes, documentos y medios) que contiene
 * @param incluyeMedios si la copia lleva retratos y vídeos
 * @param sha256 huella del conjunto, útil para comprobar la integridad
 * @param error motivo del fallo si el estado es {@code error}; vacío en otro caso
 */
public record Copia(String id, String creadoEn, long bytes, String estado, int entradas,
                    boolean incluyeMedios, String sha256, String error) {

    /** Estado de una copia lista para descargarse y verificarse. */
    public static final String OK = "ok";

    /** Estado de una operación que sigue en marcha. */
    public static final String EN_CURSO = "en_curso";

    /** Estado de una operación que ha fallado. */
    public static final String ERROR = "error";

    /** Traduce un elemento de la lista; los campos que falten quedan en su valor neutro. */
    public static Copia from(JsonNode node) {
        return new Copia(
                node.path("snapshot_id").asText(""),
                node.path("creado_en").asText(""),
                node.path("bytes").asLong(0),
                node.path("estado").asText(EN_CURSO),
                node.path("entradas").asInt(0),
                node.path("incluye_medios").asBoolean(false),
                node.path("sha256_conjunto").asText(""),
                node.path("error").isNull() ? "" : node.path("error").asText(""));
    }

    /** Traduce la respuesta {@code {items:[...]}} (o un array directo) a una lista. */
    public static List<Copia> listFrom(JsonNode root) {
        List<Copia> copias = new ArrayList<>();
        JsonNode items = root == null ? null : root.isArray() ? root : root.get("items");
        if (items != null && items.isArray()) {
            for (JsonNode item : items) {
                copias.add(from(item));
            }
        }
        return copias;
    }

    /** ¿La copia está terminada y sin errores? Solo entonces se puede verificar o descargar. */
    public boolean lista() {
        return OK.equals(estado);
    }
}
