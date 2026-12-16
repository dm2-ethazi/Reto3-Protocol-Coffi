package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.config.AppConfig;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Servidor HTTP local para probar los controladores JavaFX sin backend real. */
final class FakeApiServer implements AutoCloseable {

    @FunctionalInterface
    interface RouteHandler {
        void handle(HttpExchange exchange) throws IOException;
    }

    private final HttpServer server;
    private final Map<String, RouteHandler> routes = new ConcurrentHashMap<>();
    final AtomicInteger requestCount = new AtomicInteger();

    FakeApiServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            requestCount.incrementAndGet();
            String key = exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath();
            RouteHandler handler = routes.get(key);
            if (handler == null) {
                handler = routes.get(exchange.getRequestURI().getPath());
            }
            if (handler != null) {
                handler.handle(exchange);
                return;
            }
            json(exchange, 404, "{\"code\":\"NOT_FOUND\",\"message\":\"No mock for " + key + "\"}");
        });
        server.start();
    }

    FakeApiServer on(String methodAndPath, RouteHandler handler) {
        routes.put(methodAndPath, handler);
        return this;
    }

    AppConfig newConfig(Path tempDir) {
        AppConfig config = new AppConfig(tempDir.resolve("config.properties"));
        config.baseUrl("http://127.0.0.1:" + server.getAddress().getPort() + "/api/v1");
        config.language("es");
        config.theme("light");
        return config;
    }

    ApiClient newClient(AppConfig config) {
        return new ApiClient(config);
    }

    static void json(HttpExchange exchange, int status, String jsonBody) throws IOException {
        respond(exchange, status, "application/json; charset=utf-8",
                jsonBody.getBytes(StandardCharsets.UTF_8));
    }

    static void text(HttpExchange exchange, int status, String contentType, String body) throws IOException {
        respond(exchange, status, contentType, body.getBytes(StandardCharsets.UTF_8));
    }

    static void respond(HttpExchange exchange, int status, String contentType, byte[] bytes) throws IOException {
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

    static String body(HttpExchange exchange) throws IOException {
        return new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
