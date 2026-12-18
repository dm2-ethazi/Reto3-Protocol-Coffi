package com.dm2.anuario.desktop.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Pruebas de lectura, normalización y guardado de {@link AppConfig}. */
final class AppConfigTest {

    @Test
    void defaultsAndPersistenceRoundTrip(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("nested").resolve("config.properties");
        AppConfig initial = new AppConfig(file);

        assertEquals(file, initial.file());
        assertEquals(tempDir.resolve("nested"), initial.directory());
        assertEquals(Path.of("."), new AppConfig(Path.of("config.properties")).directory());
        assertEquals("", initial.token());
        assertEquals("", initial.usuario());
        assertEquals("", initial.rol());
        assertEquals(AppConfig.DEFAULT_LANGUAGE, initial.language());
        assertEquals(AppConfig.DEFAULT_THEME, initial.theme());
        assertFalse(initial.haySesion());

        initial.token("  tok-123  ");
        initial.usuario("  admin  ");
        initial.rol("  ADMIN ");
        initial.language("EN");
        initial.theme("DARK");
        assertTrue(initial.haySesion());

        initial.save();
        assertTrue(Files.isRegularFile(file));

        AppConfig reloaded = new AppConfig(file);
        assertEquals("", reloaded.token());
        assertEquals("", reloaded.usuario());
        assertEquals("", reloaded.rol());
        assertEquals("en", reloaded.language());
        assertEquals("dark", reloaded.theme());
        assertFalse(reloaded.haySesion());
    }

    @Test
    void normalizationFallbacksAndCerrarSesion(@TempDir Path tempDir) {
        Path file = tempDir.resolve("config.properties");
        AppConfig config = new AppConfig(file);

        config.language("xx");
        assertEquals(AppConfig.DEFAULT_LANGUAGE, config.language());

        config.theme("sepia");
        assertEquals(AppConfig.DEFAULT_THEME, config.theme());

        config.token("abc");
        config.usuario("hermione");
        config.rol("basico");
        config.cerrarSesion();
        assertFalse(config.haySesion());
        assertEquals("", config.token());
        assertEquals("", config.usuario());
        assertEquals("", config.rol());

        config.token(null);
        config.usuario(null);
        config.rol(null);
        assertEquals("", config.token());
        assertEquals("", config.usuario());
        assertEquals("", config.rol());
    }

    @Test
    void startupRemovesLegacyCredentials(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("config.properties");
        Files.writeString(file, "baseUrl=http://127.0.0.1\ntoken=legacy\nusuario=test\nrol=admin\nlanguage=fr\n");
        AppConfig config = new AppConfig(file);
        assertFalse(config.haySesion());
        assertEquals("fr", config.language());
        for (String key : new String[]{"baseUrl", "token", "usuario", "rol"}) {
            assertFalse(Files.readString(file).contains(key + "="));
        }
    }

    @Test
    void corruptedConfigDirectoryDoesNotCrashLoad(@TempDir Path tempDir) throws IOException {
        Path dirAsFile = tempDir.resolve("config.properties");
        Files.createDirectories(dirAsFile);
        assertDoesNotThrow(() -> new AppConfig(dirAsFile));
        assertNotNull(AppConfig.defaultFile());
    }
}
