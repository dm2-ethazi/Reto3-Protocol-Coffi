package com.dm2.anuario.desktop.log;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;
import java.util.logging.Formatter;
import java.util.logging.LogRecord;

/**
 * Formateador JSON por línea para {@code java.util.logging}.
 *
 * <p>Aplica de forma obligatoria {@link FiltroSecretos} sobre cada campo de texto antes de
 * escapar y emitir la línea JSON.</p>
 */
public final class JsonLogFormatter extends Formatter {

    /** Límite de líneas de traza por evento para mantener los registros compactos (§8.1). */
    public static final int MAX_STACK_LINES = 10;

    private final Supplier<Collection<String>> tokenSupplier;

    /** Crea el formateador consultando dinámicamente los tokens activos para enmascararlos. */
    public JsonLogFormatter(Supplier<Collection<String>> tokenSupplier) {
        this.tokenSupplier = tokenSupplier;
    }

    /** Formatea un {@link LogRecord} como un único objeto JSON acabado en salto de línea. */
    @Override
    public String format(LogRecord record) {
        Collection<String> tokens = tokenSupplier == null ? List.of() : tokenSupplier.get();
        StringBuilder json = new StringBuilder(256);
        json.append('{');
        appendStringField(json, "ts", Instant.ofEpochMilli(record.getMillis()).toString(), false);
        appendStringField(json, "level", record.getLevel().getName(), true);
        appendStringField(json, "logger", sanitize(record.getLoggerName(), tokens), true);
        appendStringField(json, "msg", sanitize(extractMessage(record), tokens), true);

        DetallesLog detalles = extractDetalles(record);
        if (detalles != null) {
            if (hasText(detalles.requestId())) {
                appendStringField(json, "request_id", sanitize(detalles.requestId(), tokens), true);
            }
            if (hasText(detalles.code())) {
                appendStringField(json, "code", sanitize(detalles.code(), tokens), true);
            }
            if (hasText(detalles.method())) {
                appendStringField(json, "method", sanitize(detalles.method(), tokens), true);
            }
            if (hasText(detalles.path())) {
                appendStringField(json, "path", sanitize(detalles.path(), tokens), true);
            }
            if (detalles.status() != null) {
                appendNumberField(json, "status", detalles.status());
            }
            if (detalles.durationMs() != null) {
                appendNumberField(json, "duration_ms", detalles.durationMs());
            }
        }

        if (record.getThrown() != null) {
            appendException(json, record.getThrown(), tokens);
        }

        json.append("}\n");
        return json.toString();
    }

    /** Extrae el mensaje con los parámetros del registro. */
    private String extractMessage(LogRecord record) {
        String raw = record.getMessage();
        if (raw == null) {
            return "";
        }
        Object[] params = record.getParameters();
        if (params == null || params.length == 0 || (params.length == 1 && params[0] instanceof DetallesLog)) {
            return raw;
        }
        return formatMessage(record);
    }

    /** Recupera los detalles estructurados asociados al evento. */
    private static DetallesLog extractDetalles(LogRecord record) {
        Object[] params = record.getParameters();
        if (params == null) {
            return null;
        }
        for (Object param : params) {
            if (param instanceof DetallesLog detalles) {
                return detalles;
            }
        }
        return null;
    }

    /** Escribe la excepción saneada en la salida JSON. */
    private static void appendException(StringBuilder json, Throwable thrown, Collection<String> tokens) {
        json.append(",\"exception\":{");
        appendStringField(json, "class", thrown.getClass().getName(), false);
        String message = thrown.getMessage() == null ? "" : sanitize(thrown.getMessage(), tokens);
        appendStringField(json, "message", message, true);
        List<String> lines = collectStackLines(thrown, tokens);
        json.append(",\"stack\":[");
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            appendQuoted(json, lines.get(i));
        }
        json.append("]}");
    }

    /** Recorre las líneas de la traza y oculta los valores sensibles. */
    private static List<String> collectStackLines(Throwable thrown, Collection<String> tokens) {
        List<String> lines = new ArrayList<>(MAX_STACK_LINES);
        Throwable current = thrown;
        boolean root = true;
        while (current != null && lines.size() < MAX_STACK_LINES) {
            if (!root) {
                String msg = current.getMessage() == null ? "" : ": " + sanitize(current.getMessage(), tokens);
                lines.add("Caused by: " + current.getClass().getName() + msg);
            }
            for (StackTraceElement frame : current.getStackTrace()) {
                if (lines.size() >= MAX_STACK_LINES) {
                    break;
                }
                lines.add(sanitize("at " + frame, tokens));
            }
            current = current.getCause();
            root = false;
        }
        return lines;
    }

    /** Limpia el texto antes de escribirlo. */
    private static String sanitize(String value, Collection<String> tokens) {
        return value == null ? "" : FiltroSecretos.limpiar(value, tokens);
    }

    /** Comprueba si hay texto distinto de espacios. */
    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    /** Añade un campo JSON de texto con el separador indicado. */
    private static void appendStringField(StringBuilder json, String key, String value, boolean comma) {
        if (comma) {
            json.append(',');
        }
        appendQuoted(json, key);
        json.append(':');
        appendQuoted(json, value);
    }

    /** Añade un campo numérico al JSON. */
    private static void appendNumberField(StringBuilder json, String key, Number value) {
        json.append(',');
        appendQuoted(json, key);
        json.append(':').append(value);
    }

    /** Escapa comillas, barras invertidas y caracteres de control según RFC 8259. */
    static void appendQuoted(StringBuilder out, String value) {
        out.append('"');
        if (value != null) {
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                switch (c) {
                    case '"' -> out.append("\\\"");
                    case '\\' -> out.append("\\\\");
                    case '\b' -> out.append("\\b");
                    case '\f' -> out.append("\\f");
                    case '\n' -> out.append("\\n");
                    case '\r' -> out.append("\\r");
                    case '\t' -> out.append("\\t");
                    default -> {
                        if (c < 0x20) {
                            out.append(String.format("\\u%04x", (int) c));
                        } else {
                            out.append(c);
                        }
                    }
                }
            }
        }
        out.append('"');
    }
}
