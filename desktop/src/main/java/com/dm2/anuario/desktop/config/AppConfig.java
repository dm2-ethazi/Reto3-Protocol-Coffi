package com.dm2.anuario.desktop.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

/**
 * Configuración local del escritorio (contrato §6.2, pantalla Ajustes).
 *
 * <p>La URL y el token se configuran, no se compilan. El fichero vive en el perfil del usuario y
 * nunca se versiona; el token no se registra en logs ni se muestra en la interfaz.</p>
 */
public final class AppConfig {

    /** URL de la API por defecto: el backend local del contrato. */
    public static final String DEFAULT_BASE_URL = "http://localhost:8000/api/v1";

    /** Idioma por defecto del escritorio. */
    public static final String DEFAULT_LANGUAGE = "es";

    /** Tema por defecto: pergamino claro. */
    public static final String DEFAULT_THEME = "light";

    /** Nombre del fichero de configuración dentro del perfil del usuario. */
    private static final String FILE_NAME = "config.properties";

    /** Fichero del que se lee y en el que se guarda la configuración. */
    private final Path file;

    /** Ajustes en memoria; se escriben en disco solo cuando el usuario pulsa Guardar. */
    private String baseUrl = DEFAULT_BASE_URL;
    /** Token Bearer de las peticiones; vacío si no hay sesión abierta. */
    private String token = "";

    /** Nombre de la cuenta con la que se inició sesión; vacío si no hay sesión. */
    private String usuario = "";

    /** Rol de la cuenta: {@code admin} o {@code basico}; vacío si no hay sesión. */
    private String rol = "";

    /** Idioma activo: uno de los códigos de {@link com.dm2.anuario.desktop.i18n.I18n#LANGUAGES}. */
    private String language = DEFAULT_LANGUAGE;

    /** Tema activo: {@code light} o {@code dark}. */
    private String theme = DEFAULT_THEME;

    /** Tamaño de letra en tanto por ciento: 100, 115 o 130. */
    private int textScale = 100;

    /** Sin transiciones ni indicadores animados. */
    private boolean reduceMotion;

    /** Configuración del perfil del usuario ({@code ~/.anuario-desktop/config.properties}). */
    public AppConfig() {
        this(defaultFile());
    }

    /** Permite apuntar a otro fichero: pruebas y perfiles alternativos. */
    public AppConfig(Path file) {
        this.file = file;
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

    /** URL base tal cual la escribió el usuario (ver {@link #normalizedBaseUrl()} para usarla). */
    public String baseUrl() {
        return baseUrl;
    }

    /** Un valor vacío vuelve a la URL por defecto del contrato. */
    public void baseUrl(String value) {
        this.baseUrl = value == null || value.isBlank() ? DEFAULT_BASE_URL : value.trim();
    }

    /** Token Bearer de las peticiones; nunca se muestra en la interfaz ni se registra en logs. */
    public String token() {
        return token;
    }

    /**
     * Guarda el token; {@code null} se trata como cadena vacía. Se quitan espacios y caracteres
     * que no caben en una cabecera HTTP: el error de Java repetiría el token en su mensaje.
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

    /** Tamaño de letra en tanto por ciento. */
    public int textScale() {
        return textScale;
    }

    /** Solo se admiten 115 y 130; cualquier otro valor vuelve a 100. */
    public void textScale(int value) {
        this.textScale = value == 115 || value == 130 ? value : 100;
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

    /** URL base sin barra final, con el prefijo /api/v1 si el usuario escribió solo el host. */
    public String normalizedBaseUrl() {
        String value = baseUrl == null || baseUrl.isBlank() ? DEFAULT_BASE_URL : baseUrl.trim();
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        int scheme = value.indexOf("://");
        String host = scheme >= 0 ? value.substring(scheme + 3) : value;
        // Si el usuario escribió solo el host, faltan las rutas de negocio: se añade /api/v1.
        return host.indexOf('/') < 0 ? value + "/api/v1" : value;
    }

    /** Lee el fichero si existe; si falla, se queda con los valores por defecto. */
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
        baseUrl(properties.getProperty("baseUrl"));
        token(properties.getProperty("token"));
        usuario(properties.getProperty("usuario"));
        rol(properties.getProperty("rol"));
        language(properties.getProperty("language"));
        theme(properties.getProperty("theme"));
        String scale = properties.getProperty("textScale", "100").trim();
        textScale(scale.matches("\\d{1,3}") ? Integer.parseInt(scale) : 100);
        reduceMotion(Boolean.parseBoolean(properties.getProperty("reduceMotion")));
    }

    /**
     * Escribe primero un temporal y lo mueve encima al final: si el proceso muere a mitad, no
     * queda un fichero a medias ni se pierden token y URL.
     */
    public void save() throws IOException {
        Path parent = file.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Properties properties = new Properties();
        properties.setProperty("baseUrl", normalizedBaseUrl());
        properties.setProperty("token", token);
        properties.setProperty("usuario", usuario);
        properties.setProperty("rol", rol);
        properties.setProperty("language", language);
        properties.setProperty("theme", theme);
        properties.setProperty("textScale", Integer.toString(textScale));
        properties.setProperty("reduceMotion", Boolean.toString(reduceMotion));

        Path temporary = file.resolveSibling(FILE_NAME + ".tmp");
        try (OutputStream out = Files.newOutputStream(temporary)) {
            properties.store(out, "Anuario Digital - configuracion local (no versionar)");
        }
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
