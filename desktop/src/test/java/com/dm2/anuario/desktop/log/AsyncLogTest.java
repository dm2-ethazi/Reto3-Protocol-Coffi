package com.dm2.anuario.desktop.log;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.api.ApiException;
import com.dm2.anuario.desktop.api.Json;
import com.dm2.anuario.desktop.config.AppConfig;
import com.dm2.anuario.desktop.ui.Async;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.testfx.framework.junit5.ApplicationExtension;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Verifica que {@link Async} registra los fallos inesperados sin duplicar errores ya anotados. */
@ExtendWith(ApplicationExtension.class)
final class AsyncLogTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void tearDown() {
        RegistroCliente.cerrar();
    }

    @Test
    void asyncRegistraExcepcionesNoControladasYSaltaLasYaRegistradasPorApiClient() throws Exception {
        AppConfig config = new AppConfig(tempDir.resolve("config.properties"));
        config.baseUrl("http://127.0.0.1:1/api/v1");
        RegistroCliente registro = RegistroCliente.instalar(config);

        CountDownLatch latch = new CountDownLatch(2);
        AtomicReference<Throwable> falloInesperado = new AtomicReference<>();
        AtomicReference<Throwable> falloApi = new AtomicReference<>();

        Async.run(() -> {
            throw new IllegalStateException("Fallo en tarea asincrona");
        }, ignored -> latch.countDown(), error -> {
            falloInesperado.set(error);
            latch.countDown();
        });

        ApiClient client = new ApiClient(config);
        Async.run(client::health, ignored -> latch.countDown(), error -> {
            falloApi.set(error);
            latch.countDown();
        });

        assertTrue(latch.await(5, TimeUnit.SECONDS));
        assertInstanceOf(IllegalStateException.class, falloInesperado.get());
        assertInstanceOf(ApiException.class, falloApi.get());

        RegistroCliente.cerrar();

        List<String> lineas = leerLineas(registro.directorioLogs().resolve("anuario-desktop.0.log"));
        assertEquals(2, lineas.size());
        boolean tieneAsync = false;
        boolean tieneRed = false;
        for (String linea : lineas) {
            JsonNode nodo = Json.mapper().readTree(linea);
            if (nodo.get("msg").asText().contains("asincrona")) {
                tieneAsync = true;
                assertEquals("SEVERE", nodo.get("level").asText());
                assertEquals("java.lang.IllegalStateException", nodo.get("exception").get("class").asText());
            } else if ("NETWORK_ERROR".equals(nodo.path("code").asText())) {
                tieneRed = true;
            }
        }
        assertTrue(tieneAsync);
        assertTrue(tieneRed);
    }

    private static List<String> leerLineas(Path fichero) throws IOException {
        return Files.readAllLines(fichero, StandardCharsets.UTF_8).stream()
                .filter(l -> !l.isBlank())
                .toList();
    }
}
