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

    public static final String DEFAULT_BASE_URL = "http://localhost:8000/api/v1";
    public static final String DEFAULT_LANGUAGE = "es";
    public static final String DEFAULT_THEME = "light";

    private static final String FILE_NAME = "config.properties";

    private final Path file;

    private String baseUrl = DEFAULT_BASE_URL;
    private String token = "";
    private String language = DEFAULT_LANGUAGE;
    private String theme = DEFAULT_THEME;

    public AppConfig() {
        this(defaultFile());
    }

    public AppConfig(Path file) {
        this.file = file;
        load();
    }

    public static Path defaultFile() {
        return Path.of(System.getProperty("user.home"), ".anuario-desktop", FILE_NAME);
    }

    public Path file() {
        return file;
    }

    public String baseUrl() {
        return baseUrl;
    }

    public void baseUrl(String value) {
        this.baseUrl = value == null || value.isBlank() ? DEFAULT_BASE_URL : value.trim();
    }

    public String token() {
        return token;
    }

    public void token(String value) {
        this.token = value == null ? "" : value.trim();
    }

    public String language() {
        return language;
    }

    public void language(String value) {
        this.language = "en".equalsIgnoreCase(value) ? "en" : DEFAULT_LANGUAGE;
    }

    public String theme() {
        return theme;
    }

    public void theme(String value) {
        this.theme = "dark".equalsIgnoreCase(value) ? "dark" : DEFAULT_THEME;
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
        language(properties.getProperty("language"));
        theme(properties.getProperty("theme"));
    }

    public void save() throws IOException {
        Path parent = file.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Properties properties = new Properties();
        properties.setProperty("baseUrl", normalizedBaseUrl());
        properties.setProperty("token", token);
        properties.setProperty("language", language);
        properties.setProperty("theme", theme);

        Path temporary = file.resolveSibling(FILE_NAME + ".tmp");
        try (OutputStream out = Files.newOutputStream(temporary)) {
            properties.store(out, "Anuario Digital - configuracion local (no versionar)");
        }
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
    }
}
