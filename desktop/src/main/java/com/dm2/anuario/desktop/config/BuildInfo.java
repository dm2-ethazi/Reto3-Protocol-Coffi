package com.dm2.anuario.desktop.config;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * Datos fijados al compilar. La dirección de la API se pasa a Maven con
 * {@code -Danuario.api.url=...}, se filtra dentro de {@code build.properties} y no se puede
 * cambiar después desde la aplicación.
 */
public final class BuildInfo {

    /** Dirección usada si el recurso no se pudo filtrar (ejecución desde un IDE sin Maven). */
    static final String FALLBACK_API_URL = "https://coffi-relay.coffi-anuario.workers.dev/api/v1";

    /** Recurso filtrado por Maven con los datos de la compilación. */
    private static final String RESOURCE = "/build.properties";

    /** Valor ya resuelto; se calcula una sola vez. */
    private static final String API_URL = read();

    /** Clase de utilidad: no se instancia. */
    private BuildInfo() {
    }

    /** Dirección base de la API fijada al compilar; nunca se muestra ni se registra. */
    public static String apiUrl() {
        return API_URL;
    }

    /** Lee la dirección del recurso filtrado y cae a la de por defecto si falta o quedó sin resolver. */
    private static String read() {
        try (InputStream in = BuildInfo.class.getResourceAsStream(RESOURCE)) {
            if (in != null) {
                Properties properties = new Properties();
                properties.load(in);
                String value = properties.getProperty("api.url", "").trim();
                if (!value.isBlank() && !value.contains("${")) {
                    return value;
                }
            }
        } catch (IOException ignored) {
            // Sin recurso legible se usa la dirección de por defecto.
        }
        return FALLBACK_API_URL;
    }
}
