package com.dm2.anuario.desktop.log;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.api.ApiException;
import com.dm2.anuario.desktop.api.Json;
import com.dm2.anuario.desktop.config.AppConfig;
import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Pruebas del registro JSON en disco, rotación, errores HTTP/red y protección de secretos. */
final class RegistroClienteTest {

    @TempDir
    Path tempDir;

    private AppConfig config;
    private HttpServer server;

    @BeforeEach
    void setUp() throws IOException {
        config = new AppConfig(tempDir.resolve("config.properties"));
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    }

    @AfterEach
    void tearDown() {
        RegistroCliente.cerrar();
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void arranqueRegistraInfoConJsonValidoYSinHost() throws IOException {
        config = new AppConfig(config.file(), "https://usuario:clave@hogwarts.example.org:8443/api/v1?token=secreto");
        config.language("fr");

        RegistroCliente registro = RegistroCliente.instalar(config);
        assertNotNull(registro);
        assertEquals(tempDir.resolve("logs").toAbsolutePath(), registro.directorioLogs());
        assertEquals(1024 * 1024, RegistroCliente.LIMITE_BYTES);
        assertEquals(5, RegistroCliente.ARCHIVOS_ROTACION);

        registro.registrarArranque();
        RegistroCliente.cerrar();

        List<JsonNode> eventos = leerTodosLosEventos(registro.directorioLogs());
        assertEquals(1, eventos.size());
        JsonNode arranque = eventos.getFirst();
        assertDoesNotThrow(() -> Instant.parse(arranque.get("ts").asText()));
        assertEquals("INFO", arranque.get("level").asText());
        assertEquals(RegistroCliente.LOGGER_NAME, arranque.get("logger").asText());
        String msg = arranque.get("msg").asText();
        assertFalse(msg.contains("hogwarts.example.org"));
        assertTrue(msg.contains("idioma=fr"));
        assertFalse(msg.contains("usuario"));
        assertFalse(msg.contains("clave"));
        assertFalse(msg.contains("/api/v1"));
        assertFalse(msg.contains("secreto"));
    }

    @Test
    void registraErrores4xxY5xxConRequestIdYFallosDeRed() throws IOException {
        server.createContext("/api/v1/characters/missing", exchange -> {
            exchange.getResponseHeaders().add("X-Request-ID", "req-404-xyz");
            respond(exchange, 404, "{\"code\":\"CHARACTER_NOT_FOUND\",\"message\":\"No existe\"}");
        });
        server.createContext("/api/v1/sources/xml/characters/harry", exchange ->
                respond(exchange, 503,
                        "{\"code\":\"BASEX_UNAVAILABLE\",\"message\":\"BaseX caido\",\"request_id\":\"req-503-abc\"}"));
        server.createContext("/api/v1/characters", exchange ->
                respond(exchange, 400, "{\"code\":\"VALIDATION_ERROR\",\"message\":\"Falta parametro\"}"));
        server.start();

        int port = server.getAddress().getPort();
        config = new AppConfig(config.file(), "http://127.0.0.1:" + port + "/api/v1");
        RegistroCliente registro = RegistroCliente.instalar(config);
        ApiClient client = new ApiClient(config);

        assertThrows(ApiException.class, () -> client.character("missing"));
        assertThrows(ApiException.class, () -> client.updateResena("harry", "texto"));
        // Consulta con parametro sensible: debe omitirse la query completa en el log.
        assertThrows(ApiException.class, () -> client.get("/characters", Map.of("token", "tok-query-999")));

        server.stop(0);
        server = null;
        assertThrows(ApiException.class, client::health);

        RegistroCliente.cerrar();

        List<JsonNode> eventos = leerTodosLosEventos(registro.directorioLogs());
        assertEquals(4, eventos.size());

        JsonNode e404 = eventos.get(0);
        assertEquals("WARNING", e404.get("level").asText());
        assertEquals("GET", e404.get("method").asText());
        assertEquals("/api/v1/characters/missing", e404.get("path").asText());
        assertEquals(404, e404.get("status").asInt());
        assertEquals("CHARACTER_NOT_FOUND", e404.get("code").asText());
        assertEquals("req-404-xyz", e404.get("request_id").asText());
        assertTrue(e404.has("duration_ms"));

        JsonNode e503 = eventos.get(1);
        assertEquals("SEVERE", e503.get("level").asText());
        assertEquals("PUT", e503.get("method").asText());
        assertEquals("/api/v1/sources/xml/characters/harry", e503.get("path").asText());
        assertEquals(503, e503.get("status").asInt());
        assertEquals("BASEX_UNAVAILABLE", e503.get("code").asText());
        assertEquals("req-503-abc", e503.get("request_id").asText());

        JsonNode eQuerySensible = eventos.get(2);
        assertEquals("/api/v1/characters", eQuerySensible.get("path").asText());
        assertFalse(eQuerySensible.toString().contains("tok-query-999"));

        JsonNode eRed = eventos.get(3);
        assertEquals("SEVERE", eRed.get("level").asText());
        assertEquals("GET", eRed.get("method").asText());
        assertEquals("/health", eRed.get("path").asText());
        assertEquals("NETWORK_ERROR", eRed.get("code").asText());
        assertFalse(eRed.has("status"));
        assertTrue(eRed.has("exception"));
        assertTrue(eRed.get("exception").get("stack").size() <= JsonLogFormatter.MAX_STACK_LINES);
    }

    @Test
    void loginYErroresConTokenConocidoNuncaVuelcanTokenPasswordNiBearer() throws IOException {
        String tokenConocido = "tok-super-secreto-987654";
        String passwordConocida = "ContrasenaMuySecreta!42";

        server.createContext("/api/v1/auth/token", exchange ->
                respond(exchange, 200, "{\"token\":\"" + tokenConocido + "\",\"rol\":\"admin\"}"));
        server.createContext("/api/v1/characters", exchange -> {
            exchange.getResponseHeaders().add("X-Request-ID", "req-err-auth");
            // Simula un mensaje que intenta filtrar la cabecera y la contraseña en la respuesta o query.
            respond(exchange, 401, "{\"code\":\"UNAUTHORIZED\",\"message\":\"Fallo con Bearer "
                    + tokenConocido + " y password=" + passwordConocida + "\"}");
        });
        server.start();

        int port = server.getAddress().getPort();
        config = new AppConfig(config.file(), "http://127.0.0.1:" + port + "/api/v1");
        RegistroCliente registro = RegistroCliente.instalar(config);
        ApiClient client = new ApiClient(config);

        JsonNode login = client.login("hermione", passwordConocida);
        config.token(login.path("token").asText());

        assertThrows(ApiException.class, () -> client.characters(null, null, null, 1, 10, null));
        assertThrows(ApiException.class, () -> client.get("/characters",
                Map.of("password", passwordConocida, "token", tokenConocido)));

        // También forzamos un fallo con el token, Bearer y la contraseña dentro de una excepción no capturada.
        RuntimeException conSecretos = new RuntimeException(
                "Authorization: Bearer " + tokenConocido + " password=" + passwordConocida + " raw=" + tokenConocido);
        RegistroCliente.errorNoCapturado(Thread.currentThread(), conSecretos);

        // Si el usuario cierra sesión después, los tokens vistos siguen enmascarados.
        config.cerrarSesion();
        RegistroCliente.errorAsync(new IllegalStateException("Fuga tardia " + tokenConocido + " Bearer algo"));

        RegistroCliente.cerrar();

        List<Path> ficheros = listarFicherosLog(registro.directorioLogs());
        assertFalse(ficheros.isEmpty());
        for (Path fichero : ficheros) {
            String contenido = Files.readString(fichero, StandardCharsets.UTF_8);
            assertFalse(contenido.contains(tokenConocido), "El log volcó el token en " + fichero);
            assertFalse(contenido.contains(passwordConocida), "El log volcó la contraseña en " + fichero);
            assertFalse(contenido.contains("Bearer "), "El log volcó 'Bearer ' en " + fichero);
            for (String linea : Files.readAllLines(fichero, StandardCharsets.UTF_8)) {
                if (!linea.isBlank()) {
                    assertDoesNotThrow(() -> Json.mapper().readTree(linea));
                }
            }
        }
    }

    @Test
    void rotacionDeLogsCreaVariosFicherosYRespetaElLimite() throws IOException {
        RegistroCliente registro = RegistroCliente.abrir(config, 1024, 5);
        for (int i = 0; i < 40; i++) {
            registro.registrarErrorHttp("GET", "/api/v1/characters/item-" + i, 500,
                    "INTERNAL_ERROR", "req-rot-" + i + "-relleno-para-superar-un-kilobyte-rapido", 12L);
        }
        RegistroCliente.cerrar();

        List<Path> ficheros = listarFicherosLog(registro.directorioLogs());
        assertTrue(ficheros.size() >= 2, "Se esperaba rotación en al menos 2 ficheros, encontrados: " + ficheros);
        assertTrue(ficheros.size() <= 5, "No deben superarse 5 ficheros rotados, encontrados: " + ficheros);
        for (Path fichero : ficheros) {
            for (String linea : Files.readAllLines(fichero, StandardCharsets.UTF_8)) {
                if (!linea.isBlank()) {
                    JsonNode nodo = assertDoesNotThrow(() -> Json.mapper().readTree(linea));
                    assertEquals("SEVERE", nodo.get("level").asText());
                }
            }
        }
    }

    @Test
    void manejadorGlobalDeHilosNoCapturadosRegistraExcepcion() throws Exception {
        RegistroCliente registro = RegistroCliente.instalar(config);
        Thread.UncaughtExceptionHandler previo = Thread.getDefaultUncaughtExceptionHandler();
        try {
            Thread.setDefaultUncaughtExceptionHandler(RegistroCliente::errorNoCapturado);
            Thread worker = new Thread(() -> {
                throw new IllegalStateException("Fallo inesperado en hilo secundario");
            }, "hilo-prueba-log");
            worker.start();
            worker.join(3000);
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previo);
            RegistroCliente.cerrar();
        }

        List<JsonNode> eventos = leerTodosLosEventos(registro.directorioLogs());
        assertEquals(1, eventos.size());
        JsonNode evento = eventos.getFirst();
        assertEquals("SEVERE", evento.get("level").asText());
        assertTrue(evento.get("msg").asText().contains("hilo-prueba-log"));
        assertEquals("java.lang.IllegalStateException", evento.get("exception").get("class").asText());
        assertEquals("Fallo inesperado en hilo secundario", evento.get("exception").get("message").asText());
    }

    @Test
    void formatterEscapaJsonRecortaTrazaYRedondeaCoordenadas() throws IOException {
        JsonLogFormatter formatter = new JsonLogFormatter(() -> List.of("tok-999"));
        Throwable profunda = crearExcepcionProfunda(16);
        LogRecord record = new LogRecord(Level.WARNING,
                "Texto con \"comillas\", \\barra\\, salto\ny\tcontrol\u0007 latitud=55.95321 longitud=-3.18945");
        record.setLoggerName("com.dm2.anuario.desktop.test");
        record.setThrown(profunda);

        String linea = formatter.format(record);
        assertTrue(linea.endsWith("\n"));
        JsonNode nodo = Json.mapper().readTree(linea);
        String msg = nodo.get("msg").asText();
        assertTrue(msg.contains("\"comillas\""));
        assertTrue(msg.contains("\\barra\\"));
        assertTrue(msg.contains("latitud=55.95"));
        assertTrue(msg.contains("longitud=-3.19"));
        assertFalse(msg.contains("55.95321"));

        JsonNode stack = nodo.get("exception").get("stack");
        assertEquals(JsonLogFormatter.MAX_STACK_LINES, stack.size());

        assertEquals("coord=51.51,-0.13",
                FiltroSecretos.limpiar("coord=51.5074,-0.1278", List.of()));
        assertEquals("/api/v1/characters?page=2&size=10",
                FiltroSecretos.sanitizarRuta(URI.create("http://localhost:8000/api/v1/characters?page=2&size=10"), ""));
        assertEquals("", FiltroSecretos.soloHost("  "));
        assertEquals("example.org", FiltroSecretos.soloHost("example.org:8080/api/v1"));
    }

    private static Throwable crearExcepcionProfunda(int niveles) {
        if (niveles <= 0) {
            return new IllegalArgumentException("Causa raiz");
        }
        return new RuntimeException("Nivel " + niveles, crearExcepcionProfunda(niveles - 1));
    }

    private static List<Path> listarFicherosLog(Path logsDir) throws IOException {
        if (!Files.isDirectory(logsDir)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.list(logsDir)) {
            return stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().startsWith("anuario-desktop.")
                            && p.getFileName().toString().endsWith(".log"))
                    .sorted()
                    .toList();
        }
    }

    private static List<JsonNode> leerTodosLosEventos(Path logsDir) throws IOException {
        List<JsonNode> eventos = new ArrayList<>();
        for (Path fichero : listarFicherosLog(logsDir)) {
            for (String linea : Files.readAllLines(fichero, StandardCharsets.UTF_8)) {
                if (!linea.isBlank()) {
                    eventos.add(Json.mapper().readTree(linea));
                }
            }
        }
        return eventos;
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
