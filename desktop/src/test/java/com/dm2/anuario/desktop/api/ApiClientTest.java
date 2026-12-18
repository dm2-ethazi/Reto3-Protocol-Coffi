package com.dm2.anuario.desktop.api;

import com.dm2.anuario.desktop.config.AppConfig;
import com.dm2.anuario.desktop.model.Character;
import com.dm2.anuario.desktop.model.CharacterPage;
import com.dm2.anuario.desktop.model.House;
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
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Pruebas de {@link ApiClient} frente a un {@link HttpServer} local simulado. */
final class ApiClientTest {

    private HttpServer server;
    private AppConfig config;
    private ApiClient client;

    private final AtomicReference<String> lastMethod = new AtomicReference<>();
    private final AtomicReference<String> lastPath = new AtomicReference<>();
    private final AtomicReference<String> lastQuery = new AtomicReference<>();
    private final AtomicReference<String> lastAuth = new AtomicReference<>();
    private final AtomicReference<String> lastAccept = new AtomicReference<>();
    private final AtomicReference<String> lastBody = new AtomicReference<>();

    @BeforeEach
    void setUp(@TempDir Path tempDir) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int port = server.getAddress().getPort();
        config = new AppConfig(tempDir.resolve("config.properties"), "http://127.0.0.1:" + port + "/api/v1");
        config.token("secret-token");
        client = new ApiClient(config);
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void charactersAndCharacterSendTokenAndParseResponse() {
        server.createContext("/api/v1/characters", exchange -> {
            recordRequest(exchange);
            String path = exchange.getRequestURI().getPath();
            if (path.endsWith("/harry-potter/trace")) {
                respond(exchange, 200, "application/json", "{\"origen\":\"postgres\"}");
                return;
            }
            if (path.endsWith("/harry-potter/media/retrato")) {
                respondBytes(exchange, 200, "image/png", new byte[]{1, 2, 3});
                return;
            }
            if (path.endsWith("/harry-potter/restore-source")) {
                respond(exchange, 200, "application/json", "{\"restaurados\":{\"postgres\":[\"nombre\"]}}");
                return;
            }
            if (path.endsWith("/harry-potter")) {
                if ("PATCH".equals(exchange.getRequestMethod())) {
                    respond(exchange, 200, "application/json",
                            "{\"slug\":\"harry-potter\",\"nombre\":\"Harry James Potter\"}");
                } else if ("DELETE".equals(exchange.getRequestMethod())) {
                    respondBytes(exchange, 204, "application/json", new byte[0]);
                } else {
                    respond(exchange, 200, "application/json",
                            "{\"slug\":\"harry-potter\",\"nombre\":\"Harry Potter\",\"casa\":\"Gryffindor\"}");
                }
                return;
            }
            if ("POST".equals(exchange.getRequestMethod())) {
                respond(exchange, 201, "application/json",
                        "{\"slug\":\"luna-lovegood\",\"nombre\":\"Luna Lovegood\"}");
                return;
            }
            respond(exchange, 200, "application/json",
                    "{\"items\":[{\"slug\":\"harry-potter\",\"nombre\":\"Harry Potter\"}],\"page\":2,\"size\":10,\"total\":15}");
        });
        server.start();

        CharacterPage page = client.characters("harry", "Gryffindor", null, 2, 10, "-nombre");
        assertEquals("GET", lastMethod.get());
        assertEquals("/api/v1/characters", lastPath.get());
        assertTrue(lastQuery.get().contains("q=harry"));
        assertTrue(lastQuery.get().contains("house=Gryffindor"));
        assertTrue(lastQuery.get().contains("page=2"));
        assertTrue(lastQuery.get().contains("size=10"));
        assertTrue(lastQuery.get().contains("sort=-nombre"));
        assertEquals("Bearer secret-token", lastAuth.get());
        assertEquals(1, page.items().size());
        assertEquals("Harry Potter", page.items().getFirst().nombre);

        Character one = client.character("harry-potter");
        assertEquals("harry-potter", one.slug);

        Character nuevo = new Character();
        nuevo.slug = "luna-lovegood";
        nuevo.nombre = "Luna Lovegood";
        assertEquals("luna-lovegood", client.create(nuevo).slug);

        nuevo.slug = "harry-potter";
        assertEquals("Harry James Potter", client.update("harry-potter", nuevo.toWriteJson(false)).nombre);
        assertEquals("PATCH", lastMethod.get());

        assertEquals("postgres", client.trace("harry-potter").path("origen").asText());
        assertArrayEquals(new byte[]{1, 2, 3}, client.media("harry-potter", "retrato"));
        assertTrue(lastAccept.get().contains("*/*"));

        JsonNode restored = client.restoreSource("harry-potter", List.of("nombre"));
        assertEquals("nombre", restored.path("restaurados").path("postgres").get(0).asText());

        client.delete("harry-potter");
        assertEquals("DELETE", lastMethod.get());
    }

    @Test
    void housesSourcesXQueryExportsImportsHealthAndAuthRoutes() {
        server.createContext("/api/v1/houses", exchange -> {
            recordRequest(exchange);
            respond(exchange, 200, "application/json", "[{\"nombre\":\"Gryffindor\",\"personajes\":40}]");
        });
        server.createContext("/api/v1/exports/csv/characters", exchange -> {
            recordRequest(exchange);
            respondBytes(exchange, 200, "text/csv", "slug,nombre\nharry,Harry\n".getBytes(StandardCharsets.UTF_8));
        });
        server.createContext("/api/v1/sources/", exchange -> {
            recordRequest(exchange);
            String path = exchange.getRequestURI().getPath();
            if (path.endsWith("/query")) {
                respond(exchange, 200, "application/json", "{\"total\":1,\"filas\":[{\"nombre\":\"Harry\"}]}");
                return;
            }
            if ("PUT".equals(exchange.getRequestMethod())) {
                respond(exchange, 200, "application/json", "{\"ok\":true}");
                return;
            }
            respond(exchange, 200, "application/xml", "<personaje><resena>Texto</resena></personaje>");
        });
        server.createContext("/api/v1/imports", exchange -> {
            recordRequest(exchange);
            respond(exchange, 200, "application/json", "{\"import_id\":\"imp-1\",\"estado\":\"ok\"}");
        });
        server.createContext("/api/v1/auth/", exchange -> {
            recordRequest(exchange);
            String path = exchange.getRequestURI().getPath();
            if ("DELETE".equals(exchange.getRequestMethod())) {
                respondBytes(exchange, 204, "application/json", new byte[0]);
                return;
            }
            if ("POST".equals(exchange.getRequestMethod()) && path.endsWith("/auth/users")) {
                respond(exchange, 201, "application/json", "{\"usuario\":\"bob\"}");
                return;
            }
            if ("GET".equals(exchange.getRequestMethod()) && path.endsWith("/auth/users")) {
                respond(exchange, 200, "application/json", "[{\"usuario\":\"alice\",\"rol\":\"admin\",\"activo\":true}]");
                return;
            }
            respond(exchange, 200, "application/json", "{\"token\":\"new-tok\",\"rol\":\"admin\"}");
        });
        server.createContext("/health", exchange -> {
            recordRequest(exchange);
            respond(exchange, 200, "application/json", "{\"status\":\"ok\"}");
        });
        server.start();

        List<House> houses = client.houses();
        assertEquals(1, houses.size());
        assertEquals("Gryffindor", houses.getFirst().nombre());

        String csv = new String(client.csv(), StandardCharsets.UTF_8);
        assertTrue(csv.contains("harry,Harry"));
        assertTrue(lastAccept.get().contains("text/csv"));

        ApiClient.Raw xml = client.xmlDocument("harry potter");
        assertEquals("/api/v1/sources/xml/characters/harry%20potter", lastPath.get());
        assertTrue(xml.text().contains("<resena>Texto</resena>"));

        client.updateDocumental("harry", Map.of("resena", "Nueva", "familia", List.of("Lily", " ")));
        assertTrue(lastBody.get().contains("\"resena\""));
        assertTrue(lastBody.get().contains("\"Lily\""));

        client.updateResena("harry", null);
        assertEquals("PUT", lastMethod.get());

        assertTrue(client.source("json", null).text().contains("Texto"));
        assertTrue(client.source("xml", "harry").text().contains("Texto"));

        JsonNode q = client.xquery("Q1", Map.of("casa", "Gryffindor"));
        assertEquals(1, q.path("total").asInt());

        assertEquals("imp-1", client.imports().path("import_id").asText());
        assertEquals("imp-1", client.importReport("imp-1").path("import_id").asText());

        config.token("");
        assertEquals("ok", client.health().path("status").asText());
        assertNull(lastAuth.get());

        assertEquals("new-tok", client.login("alice", "pw").path("token").asText());
        assertEquals("alice", client.usuarios().get(0).path("usuario").asText());
        assertFalse(client.crearUsuario("bob", "pw", "basico").has("token"));
        client.cambiarUsuario("bob", "pw2", "admin", false);
        assertEquals("PATCH", lastMethod.get());
        client.cerrarSesiones("bob");
        assertEquals("DELETE", lastMethod.get());
        assertEquals("/api/v1/auth/users/bob/sessions", lastPath.get());
        client.borrarUsuario("bob");
        assertEquals("DELETE", lastMethod.get());
    }

    @Test
    void translatesContractErrors404And503AndNetworkErrors() {
        server.createContext("/api/v1/characters/missing", exchange -> {
            exchange.getResponseHeaders().add("X-Request-ID", "req-404");
            respond(exchange, 404, "application/json",
                    "{\"code\":\"CHARACTER_NOT_FOUND\",\"message\":\"No existe ese slug\"}");
        });
        server.createContext("/api/v1/sources/xml/characters/harry", exchange -> respond(exchange, 503,
                "application/json",
                "{\"code\":\"BASEX_UNAVAILABLE\",\"message\":\"BaseX caido\",\"request_id\":\"req-503\"}"));
        server.createContext("/api/v1/plain-404", exchange ->
                respond(exchange, 404, "text/plain", "Not Found"));
        server.start();

        ApiException notFound = assertThrows(ApiException.class, () -> client.character("missing"));
        assertEquals("CHARACTER_NOT_FOUND", notFound.code());
        assertEquals(404, notFound.status());
        assertEquals("No existe ese slug", notFound.getMessage());
        assertEquals("req-404", notFound.requestId());

        ApiException unavailable = assertThrows(ApiException.class,
                () -> client.updateResena("harry", "texto"));
        assertEquals("BASEX_UNAVAILABLE", unavailable.code());
        assertEquals(503, unavailable.status());
        assertEquals("req-503", unavailable.requestId());

        ApiException plain404 = assertThrows(ApiException.class,
                () -> client.get("/plain-404", Map.of()));
        assertEquals("HTTP_404", plain404.code());
        assertEquals(404, plain404.status());
        assertEquals("Not Found", plain404.getMessage());

        server.stop(0);
        server = null;
        ApiException net = assertThrows(ApiException.class, () -> client.health());
        assertEquals("NETWORK_ERROR", net.code());
        assertEquals(0, net.status());
    }

    /** Comprueba la descarga, el progreso y que un fallo conserva el destino anterior. */
    @Test
    void snapshotDownloadReplacesOnlyWhenComplete(@TempDir Path dir) throws IOException {
        byte[] backup = new byte[150_000];
        new java.util.Random(23).nextBytes(backup);
        server.createContext("/api/v1/snapshots/example/file", exchange ->
                respondBytes(exchange, 200, "application/octet-stream", backup));
        server.createContext("/api/v1/snapshots/broken/file", exchange -> {
            exchange.sendResponseHeaders(200, 8);
            try {
                exchange.getResponseBody().write(new byte[]{1, 2, 3});
            } finally {
                exchange.close();
            }
        });
        server.start();
        Path destination = dir.resolve("backup.anr");
        var progress = new java.util.ArrayList<Double>();
        assertEquals(backup.length, client.descargarSnapshot("example", destination, progress::add));
        assertEquals(1.0, progress.getLast());
        assertArrayEquals(backup, java.nio.file.Files.readAllBytes(destination));
        Exception interrupted = assertThrows(Exception.class,
                () -> client.descargarSnapshot("broken", destination, null));
        assertTrue(interrupted instanceof IOException
                || interrupted instanceof ApiException error && "NETWORK_ERROR".equals(error.code()));
        assertArrayEquals(backup, java.nio.file.Files.readAllBytes(destination));
        try (var files = java.nio.file.Files.list(dir)) {
            assertEquals(List.of(destination), files.toList());
        }
    }

    /** Un 401 de negocio revoca la sesi?n local, mientras que el del acceso indica credenciales inv?lidas. */
    @Test
    void distinguishesUnauthorizedFromRejectedLoginAndSendsLogout() {
        server.createContext("/api/v1/auth/logout", exchange -> {
            recordRequest(exchange);
            respond(exchange, 204, "application/json", "");
        });
        server.createContext("/api/v1/", exchange -> respond(exchange, 401, "application/json",
                "{\"code\":\"UNAUTHORIZED\"}"));
        server.start();
        assertTrue(assertThrows(ApiException.class, client::snapshots).sesionCaducada());
        assertFalse(assertThrows(ApiException.class, () -> client.login("alice", "wrong")).sesionCaducada());
        client.logout();
        assertEquals("POST", lastMethod.get());
        assertEquals("/api/v1/auth/logout", lastPath.get());
        assertEquals("Bearer " + config.token(), lastAuth.get());
    }

    /** Comprueba bytes, desplazamientos, cierre, borrado y limpieza tras un error. */
    @Test
    void mediaCrud(@TempDir Path dir) throws IOException {
        var requests = new java.util.concurrent.CopyOnWriteArrayList<String>();
        server.createContext("/api/v1/", exchange -> {
            recordRequest(exchange);
            requests.add(lastMethod.get() + " " + exchange.getRequestURI() + " " + lastBody.get());
            String result = switch (exchange.getRequestURI().toString()) {
                case "/api/v1/uploads" -> "{\"subida_id\":\"abc\",\"chunk_size\":3}";
                case "/api/v1/uploads/abc?offset=0" -> "{\"recibido\":3}";
                case "/api/v1/uploads/abc?offset=3" -> "{\"recibido\":5}";
                default -> "{}";
            };
            respond(exchange, "DELETE".equals(lastMethod.get()) ? 204 : 200, "application/json", result);
        });
        server.start();
        Path file = java.nio.file.Files.writeString(dir.resolve("media"), "abcde");
        client.uploadPortrait("ana", file);
        var progress = new java.util.ArrayList<Double>();
        client.uploadVideo("ana", file, progress::add);
        client.deleteMedia("ana", "video");
        assertEquals(List.of(0.6, 1.0), progress);
        assertEquals("PUT /api/v1/characters/ana/portrait abcde", requests.get(0));
        assertEquals(5, Json.mapper().readTree(requests.get(1).split(" ", 3)[2]).get("bytes_total").asInt());
        assertEquals("PUT /api/v1/uploads/abc?offset=0 abc", requests.get(2));
        assertEquals("PUT /api/v1/uploads/abc?offset=3 de", requests.get(3));
        assertTrue(requests.get(4).startsWith("PUT /api/v1/characters/ana/video "));
        assertEquals("abc", Json.mapper().readTree(requests.get(4).split(" ", 3)[2]).get("subida_id").asText());
        assertEquals("DELETE /api/v1/characters/ana/media/video ", requests.get(5));
        assertThrows(java.util.concurrent.CancellationException.class, () ->
                client.uploadVideo("ana", file, value -> { throw new java.util.concurrent.CancellationException(); }));
        assertEquals("DELETE /api/v1/uploads/abc ", requests.getLast());
    }

    @Test
    void loginTravelsAsPlainHttp11WithoutUpgrade() {
        var protocol = new AtomicReference<String>();
        var upgrade = new AtomicReference<String>();
        server.createContext("/api/v1/auth/token", exchange -> {
            recordRequest(exchange);
            protocol.set(exchange.getProtocol());
            upgrade.set(exchange.getRequestHeaders().getFirst("Upgrade"));
            respond(exchange, 200, "application/json", "{\"access_token\":\"abc\",\"rol\":\"admin\"}");
        });
        server.start();

        JsonNode session = client.login("admin", "clave");

        assertEquals("abc", session.path("access_token").asText());
        assertEquals("POST", lastMethod.get());
        assertEquals("HTTP/1.1", protocol.get());
        // Con HTTP/2 por defecto el POST pide el cambio de protocolo y Uvicorn responde 400.
        assertNull(upgrade.get());
    }

    private void recordRequest(HttpExchange exchange) throws IOException {
        lastMethod.set(exchange.getRequestMethod());
        lastPath.set(exchange.getRequestURI().getRawPath());
        lastQuery.set(exchange.getRequestURI().getRawQuery());
        lastAuth.set(exchange.getRequestHeaders().getFirst("Authorization"));
        lastAccept.set(String.join(",", exchange.getRequestHeaders().getOrDefault("Accept", List.of())));
        lastBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
    }

    private static void respond(HttpExchange exchange, int status, String contentType, String body)
            throws IOException {
        respondBytes(exchange, status, contentType, body.getBytes(StandardCharsets.UTF_8));
    }

    private static void respondBytes(HttpExchange exchange, int status, String contentType, byte[] bytes)
            throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        if (status == 204) {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
            return;
        }
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
