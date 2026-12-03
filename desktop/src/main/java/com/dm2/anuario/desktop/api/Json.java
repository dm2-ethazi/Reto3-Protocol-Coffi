package com.dm2.anuario.desktop.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

/** Mapper JSON compartido y utilidades de presentación. */
public final class Json {

    /** Mapper único del proceso, con la salida indentada para las vistas de Capas. */
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .enable(SerializationFeature.INDENT_OUTPUT);

    /** Utilidad estática: no se instancia. */
    private Json() {
    }

    /** Mapper único del proceso: crear uno por petición sería caro y rompería el formato. */
    public static ObjectMapper mapper() {
        return MAPPER;
    }

    /** JSON indentado para las vistas de Capas; si falla, se conforma con el toString. */
    public static String pretty(JsonNode node) {
        try {
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(node);
        } catch (Exception exception) {
            return String.valueOf(node);
        }
    }
}
