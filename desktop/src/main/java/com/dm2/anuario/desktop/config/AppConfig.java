package com.dm2.anuario.desktop.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Properties;

/**
 * Configuración local del escritorio.
 *
 * <p>Solo se guardan en disco las preferencias de la persona usuaria: idioma, tema y movimiento
 * reducido. La dirección de la API se fija al compilar y la sesión (token, cuenta y rol) vive
 * únicamente en memoria: nunca se lee ni se escribe en {@code config.properties}. Si un fichero de
 * una versión anterior aún trae {@code baseUrl}, {@code token}, {@code usuario} o {@code rol}, se
 * borran al arrancar.</p>
 */
public final class AppConfig {

    /** Idioma por defecto del escritorio. */
    public static final String DEFAULT_LANGUAGE = "es";

    /** Tema por defecto: pergamino claro. */
    public static final String DEFAULT_THEME = "light";

    /** Nombre del fichero de configuración dentro del perfil del usuario. */
    private static final String FILE_NAME = "config.properties";

    /** Claves de versiones anteriores que ya no pueden vivir en el fichero. */
    private static final List<String> OBSOLETE_KEYS = List.of("baseUrl", "token", "usuario", "rol");

    /** Fichero del que se leen y en el que se guardan las preferencias. */
    private final Path file;

    /** Dirección de la API, fijada al compilar o inyectada por quien construye la configuración. */
    private final String baseUrl;

    /** Token de la sesión abierta; vacío si no hay sesión. Solo en memoria. */
    private String token = "";

    /** Nombre de la cuenta con la sesión abierta; vacío si no hay sesión. Solo en memoria. */
    private String usuario = "";

    /** Rol de la cuenta: {@code admin} o {@code basico}; vacío si no hay sesión. Solo en memoria. */
    private String rol = "";

    /** Idioma activo: uno de los códigos de {@link com.dm2.anuario.desktop.i18n.I18n#LANGUAGES}. */
    private String language = DEFAULT_LANGUAGE;

    /** Tema activo: {@code light} o {@code dark}. */
    private String theme = DEFAULT_THEME;

    /** Sin transiciones ni indicadores animados. */
    private boolean reduceMotion;

    /** Configuración del perfil del usuario ({@code ~/.anuario-desktop/config.properties}). */
    public AppConfig() {
        this(defaultFile());
    }

    /** Permite apuntar a otro fichero de preferencias; la API es la fijada al compilar. */
    public AppConfig(Path file) {
        this(file, BuildInfo.apiUrl());
    }

    /**
     * Construye la configuración con una dirección de API concreta. Es la única vía para cambiarla
     * y solo la usan las pruebas, que levantan su propio servidor local.
     *
     * @param file fichero de preferencias
     * @param baseUrl dirección base de la API ({@code .../api/v1})
     */
    public AppConfig(Path file, String baseUrl) {
        this.file = file;
        this.baseUrl = baseUrl == null || baseUrl.isBlank() ? BuildInfo.apiUrl() : baseUrl.trim();
        load();
    }

    /** Ruta del fichero de configuración dentro del perfil del usuario. */
    public static Path defaultFile() {
        return Path.of(System.getProperty("user.home"), ".anuario-desktop", FILE_NAME);
    }

    /** Fichero del que se lee y en el que se guarda. */
    public Path file() {
        return file;
    }

    /** Directorio donde viven la configuración y los ficheros de log locales. */
    public Path directory() {
        Path parent = file.getParent();
        return parent != null ? parent : Path.of(".");
    }

    /**
     * Token de la sesión actual; nunca se muestra en la interfaz, no se registra en logs y no se
     * guarda en disco.
     */
    public String token() {
        return token;
    }

    /**
     * Guarda el token de la sesión en memoria; {@code null} se trata como cadena vacía. Se quitan
     * espacios y caracteres que no caben en una cabecera HTTP: el error de Java repetiría el token
     * en su mensaje.
     */
    public void token(String value) {
        this.token = value == null ? "" : value.replaceAll("[^\\x21-\\x7E]", "");
    }

    /** Idioma activo: uno de los doce códigos soportados. */
    public String language() {
        return language;
    }

    /** Un código no soportado cae a español. */
    public void language(String value) {
        this.language = com.dm2.anuario.desktop.i18n.I18n.supports(value)
                ? value.trim().toLowerCase(java.util.Locale.ROOT) : DEFAULT_LANGUAGE;
    }

    /** Tema activo: {@code light} (pergamino) o {@code dark} (tinta). */
    public String theme() {
        return theme;
    }

    /** Cualquier valor que no sea oscuro cae al tema claro. */
    public void theme(String value) {
        this.theme = "dark".equalsIgnoreCase(value) ? "dark" : DEFAULT_THEME;
    }

    /** ¿Se ha pedido reducir el movimiento? */
    public boolean reduceMotion() {
        return reduceMotion;
    }

    /** Guarda la preferencia de movimiento reducido. */
    public void reduceMotion(boolean value) {
        this.reduceMotion = value;
    }

    /** Cuenta con la que se inició sesión; vacío si no hay sesión. */
    public String usuario() {
        return usuario;
    }

    /** Guarda el nombre de la cuenta sin espacios accidentales. */
    public void usuario(String value) {
        this.usuario = value == null ? "" : value.trim();
    }

    /** Rol de la cuenta: {@code admin} o {@code basico}. */
    public String rol() {
        return rol;
    }

    /** Guarda el rol; {@code null} se trata como cadena vacía. */
    public void rol(String value) {
        this.rol = value == null ? "" : value.trim().toLowerCase(java.util.Locale.ROOT);
    }

    /** Hay sesión cuando el token tiene texto. */
    public boolean haySesion() {
        return !token.isBlank();
    }

    /** Cierra la sesión en memoria: borra token, usuario y rol. */
    public void cerrarSesion() {
        token = "";
        usuario = "";
        rol = "";
    }

    /** Dirección base de la API sin barra final, para que {@code ApiClient} componga las rutas. */
    public String normalizedBaseUrl() {
        String value = baseUrl;
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        int scheme = value.indexOf("://");
        String host = scheme >= 0 ? value.substring(scheme + 3) : value;
        // Si solo trae el host, faltan las rutas de negocio: se añade /api/v1.
        return host.indexOf('/') < 0 ? value + "/api/v1" : value;
    }

    /**
     * Lee las preferencias si el fichero existe; si falla, se queda con los valores por defecto.
     * Si el fichero trae claves de versiones anteriores (dirección, token, cuenta o rol), las
     * descarta y reescribe el fichero sin ellas.
     */
    public void load() {
        if (!Files.isRegularFile(file)) {
            return;
        }
        Properties properties = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            properties.load(in);
        } catch (IOException ignored) {
            return;
        }
        language(properties.getProperty("language"));
        theme(properties.getProperty("theme"));
        reduceMotion(Boolean.parseBoolean(properties.getProperty("reduceMotion")));
        boolean obsolete = OBSOLETE_KEYS.stream().anyMatch(properties::containsKey);
        if (obsolete) {
            try {
                save();
            } catch (IOException ignored) {
                // Si no se puede reescribir, las claves antiguas quedan sin leer; se reintenta al guardar.
            }
        }
    }

    /**
     * Escribe primero un temporal y lo mueve encima al final: si el proceso muere a mitad, no
     * queda un fichero a medias. Solo contiene idioma, tema y movimiento reducido.
     */
    public void save() throws IOException {
        Path parent = file.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Properties properties = new Properties();
        properties.setProperty("language", language);
        properties.setProperty("theme", theme);
        properties.setProperty("reduceMotion", Boolean.toString(reduceMotion));

        Path temporary = file.resolveSibling(FILE_NAME + ".tmp");
        try (OutputStream out = Files.newOutputStream(temporary)) {
            properties.store(out, "Anuario Digital - preferencias locales (no versionar)");
        }
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
