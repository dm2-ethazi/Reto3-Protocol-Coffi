package com.dm2.anuario.desktop.api;

import com.dm2.anuario.desktop.config.AppConfig;
import com.dm2.anuario.desktop.log.FiltroSecretos;
import com.dm2.anuario.desktop.log.RegistroCliente;
import com.dm2.anuario.desktop.model.Character;
import com.dm2.anuario.desktop.model.CharacterPage;
import com.dm2.anuario.desktop.model.House;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.DoubleConsumer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cliente HTTP del contrato (§3). Todos los clientes hablan el mismo JSON; el escritorio no
 * conoce PostgreSQL, BaseX ni ANR1.
 */
public final class ApiClient {

    /** Tiempo máximo para abrir la conexión con la API. */
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    /** Tiempo máximo de la petición completa; el CSV y los documentos grandes caben de sobra. */
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(20);

    /** {@code Content-Type}/{@code Accept} de todo lo que viaja como JSON. */
    private static final String JSON = "application/json";
    /** Prefijo de las rutas de negocio; /health cuelga de la raíz del servicio (§3). */
    private static final String PREFIX = "/api/v1";

    /** Configuración local de la que se leen la URL base y el token en cada petición. */
    private final AppConfig config;

    /** Registro local opcional; si es nulo se usa la instancia global instalada al arrancar. */
    private final RegistroCliente registro;

    /**
     * Cliente HTTP compartido: reutiliza conexiones y sigue las redirecciones normales. Se fija
     * HTTP/1.1 porque Uvicorn rechaza los POST que piden pasar a HTTP/2 en texto claro.
     */
    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /** Crea el cliente; cada petición lee de la configuración la URL y el token vigentes. */
    public ApiClient(AppConfig config) {
        this(config, null);
    }

    /** Crea el cliente asociando un registro explícito, útil para pruebas aisladas. */
    public ApiClient(AppConfig config, RegistroCliente registro) {
        this.config = config;
        this.registro = registro;
    }

    /** Cuerpo sin interpretar: el CSV, el XML y los medios no son JSON. */
    public record Raw(String contentType, byte[] body) {

        /** Cuerpo como texto UTF-8; lo usan el CSV y los documentos XML. */
        public String text() {
            return new String(body, StandardCharsets.UTF_8);
        }
    }

    // --- Personajes ---------------------------------------------------------------------

    /**
     * {@code GET /characters?q&house&role&page&size&sort}.
     *
     * <p>El orden se pide con {@code sort=columna} o {@code sort=-columna}; es la convención que
     * el backend de #6/#7 debe respetar para que el escritorio no reordene solo la página actual.</p>
     */
    public CharacterPage characters(String q, String house, String role, int page, int size, String sort) {
        Map<String, String> query = new LinkedHashMap<>();
        putIfPresent(query, "q", q);
        putIfPresent(query, "house", house);
        putIfPresent(query, "role", role);
        query.put("page", String.valueOf(Math.max(1, page)));
        query.put("size", String.valueOf(size));
        putIfPresent(query, "sort", sort);
        return CharacterPage.from(get("/characters", query));
    }

    /** {@code GET /characters/{slug}}: ficha completa; un slug inexistente lanza 404. */
    public Character character(String slug) {
        return Character.from(get("/characters/" + segment(slug), Map.of()));
    }

    /** {@code POST /characters}: alta con el cuerpo de escritura y ficha creada como respuesta. */
    public Character create(Character character) {
        return Character.from(post("/characters", character.toWriteJson(true)));
    }

    /** {@code PATCH /characters/{slug}}: escribe solo los campos que vienen en {@code cambios}. */
    public Character update(String slug, ObjectNode cambios) {
        return Character.from(patch("/characters/" + segment(slug), cambios));
    }

    /** {@code DELETE /characters/{slug}}: el servidor deja la lápida y responde 204. */
    public void delete(String slug) {
        sendJson(request("/characters/" + segment(slug), Map.of()).DELETE().build());
    }

    /** {@code GET /houses}: las casas con su número de personajes. */
    public List<House> houses() {
        JsonNode root = get("/houses", Map.of());
        List<House> houses = new ArrayList<>();
        JsonNode array = root.isArray() ? root : root.get("items");
        if (array != null && array.isArray()) {
            for (JsonNode item : array) {
                houses.add(House.from(item));
            }
        }
        return houses;
    }

    /** {@code GET /characters/{slug}/trace}: procedencia de cada campo (PostgreSQL, BaseX, ANR1). */
    public JsonNode trace(String slug) {
        return get("/characters/" + segment(slug) + "/trace", Map.of());
    }

    /** {@code GET /characters/{slug}/media/{tipo}}: bytes del retrato o del vídeo. */
    public byte[] media(String slug, String tipo) {
        return bytes("/characters/" + segment(slug) + "/media/" + segment(tipo), "*/*");
    }

    /** Publica los bytes originales; el servidor valida y convierte la imagen. */
    public void uploadPortrait(String slug, Path file) throws IOException {
        checkSize(file, 8);
        send(binary("/characters/" + segment(slug) + "/portrait", Map.of())
                .PUT(HttpRequest.BodyPublishers.ofFile(file)).build());
    }

    /** Abre la sesión, envía cada trozo confirmado y pide la transcodificación. */
    public void uploadVideo(String slug, Path file, DoubleConsumer progress) throws IOException {
        long size = checkSize(file, 200);
        JsonNode session = post("/uploads", Map.of("slug", slug, "tipo", "video", "bytes_total", size));
        String id = session.path("subida_id").asText("");
        if (id.isBlank()) {
            throw new ApiException("VALIDATION_ERROR", "", 0, null);
        }
        String path = "/uploads/" + segment(id);
        try (var input = Files.newInputStream(file)) {
            int chunk = Math.min(5 * 1024 * 1024, session.path("chunk_size").asInt());
            if (chunk <= 0 || size == 0) {
                throw new ApiException("VIDEO_UNREADABLE", "", 0, null);
            }
            long offset = 0;
            while (offset < size) {
                byte[] data = input.readNBytes((int) Math.min(chunk, size - offset));
                if (data.length == 0) {
                    throw new ApiException("VIDEO_UNREADABLE", "", 0, null);
                }
                JsonNode result = sendJson(binary(path, Map.of("offset", Long.toString(offset)))
                        .PUT(HttpRequest.BodyPublishers.ofByteArray(data)).build());
                offset += data.length;
                if (result.path("recibido").asLong(-1) != offset) {
                    throw new ApiException("VALIDATION_ERROR", "", 0, null);
                }
                progress.accept((double) offset / size);
            }
            send(request("/characters/" + segment(slug) + "/video", Map.of())
                    .timeout(Duration.ofMinutes(5)).header("Content-Type", JSON)
                    .PUT(jsonBody(Map.of("subida_id", id))).build());
        } catch (IOException | RuntimeException failure) {
            boolean interrupted = Thread.interrupted();
            try {
                deleteJson(path);
            } catch (ApiException cleanup) {
                failure.addSuppressed(cleanup);
            } finally {
                if (interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
            throw failure;
        }
    }

    /** Evita enviar ficheros que ya exceden el límite de origen. */
    private static long checkSize(Path file, int limit) throws IOException {
        long size = Files.size(file);
        if (size > limit * 1024L * 1024) {
            throw new ApiException("MEDIA_TOO_LARGE", "", 0, null);
        }
        return size;
    }

    /** Petición autenticada con cuerpo binario. */
    private HttpRequest.Builder binary(String path, Map<String, String> query) {
        return request(path, query).timeout(Duration.ofMinutes(2))
                .header("Content-Type", "application/octet-stream");
    }

    /** Retira el retrato o el vídeo publicado. */
    public void deleteMedia(String slug, String type) {
        deleteJson("/characters/" + segment(slug) + "/media/" + segment(type));
    }

    /** {@code GET /sources/csv/characters}: el CSV de 23 columnas sin pasar por JSON. */
    public byte[] csv() {
        return bytes("/exports/csv/characters", "text/csv");
    }

    /** Documento de BaseX tal cual: el XML del personaje con sus seis campos documentales. */
    public Raw xmlDocument(String slug) {
        return raw("/sources/xml/characters/" + segment(slug));
    }

    /**
     * {@code PUT /sources/xml/characters/{slug}} con solo los campos que cambian. El contrato
     * admite los seis campos documentales; nombre, alias y casa responden XML_FIELD_READ_ONLY.
     */
    public JsonNode updateDocumental(String slug, Map<String, Object> campos) {
        ObjectNode body = Json.mapper().createObjectNode();
        for (Map.Entry<String, Object> entry : campos.entrySet()) {
            Object value = entry.getValue();
            if (value instanceof List<?> list) {
                ArrayNode array = body.putArray(entry.getKey());
                for (Object item : list) {
                    if (item != null && !String.valueOf(item).isBlank()) {
                        array.add(String.valueOf(item).trim());
                    }
                }
            } else if (value != null) {
                body.put(entry.getKey(), String.valueOf(value));
            }
        }
        return put("/sources/xml/characters/" + segment(slug), body);
    }

    /** XML: la reseña se edita por la ruta del documento. */
    public JsonNode updateResena(String slug, String resena) {
        ObjectNode body = Json.mapper().createObjectNode();
        body.put("resena", resena == null ? "" : resena);
        return put("/sources/xml/characters/" + segment(slug), body);
    }

    // --- Capas y consultas --------------------------------------------------------------

    /** {@code GET /sources/{capa}/characters[/{slug}]}: documento de la capa como texto. */
    public Raw source(String capa, String slug) {
        String path = "/sources/" + segment(capa) + "/characters";
        if (slug != null && !slug.isBlank()) {
            path += "/" + segment(slug);
        }
        return raw(path);
    }

    /** {@code POST /sources/xml/query}: XQuery con variables enlazadas para la pestaña Capas. */
    public JsonNode xquery(String query, Map<String, String> variables) {
        ObjectNode body = Json.mapper().createObjectNode();
        body.put("query", query);
        ObjectNode vars = body.putObject("variables");
        variables.forEach(vars::put);
        return post("/sources/xml/query", body);
    }

    /** {@code GET /imports}: informes de importación; la ruta puede no estar publicada. */
    public JsonNode imports() {
        return get("/imports", Map.of());
    }

    /** {@code GET /imports/{import_id}}: estado y contadores de una importación. */
    public JsonNode importReport(String importId) {
        return get("/imports/" + segment(importId), Map.of());
    }

    /**
     * {@code POST /characters/{slug}/restore-source}: quita la marca de edición de los campos,
     * en PostgreSQL o en BaseX, y devuelve el valor de PotterDB (§4.2.2).
     */
    public JsonNode restoreSource(String slug, List<String> campos) {
        ObjectNode body = Json.mapper().createObjectNode();
        ArrayNode array = body.putArray("campos");
        campos.forEach(array::add);
        return post("/characters/" + segment(slug) + "/restore-source", body);
    }

    /** {@code GET /health}: estado de PostgreSQL, BaseX y el almacén de medios. */
    public JsonNode health() {
        return sendJson(HttpRequest.newBuilder(URI.create(serviceRoot() + "/health"))
                .timeout(REQUEST_TIMEOUT)
                .header("Accept", JSON)
                .GET()
                .build());
    }

    // --- Autenticación y usuarios -------------------------------------------------------

    /** POST /auth/token: canjea usuario y contraseña por el token fijo, el rol y los scopes. */
    public JsonNode login(String usuario, String password) {
        ObjectNode body = Json.mapper().createObjectNode();
        body.put("usuario", usuario);
        body.put("password", password);
        return post("/auth/token", body);
    }

    /** GET /auth/users: todas las cuentas sin contraseña ni token (solo admin). */
    public JsonNode usuarios() {
        return get("/auth/users", Map.of());
    }

    /** POST /auth/users: crea una cuenta con contraseña y rol y devuelve su token fijo una vez. */
    public JsonNode crearUsuario(String usuario, String password, String rol) {
        ObjectNode body = Json.mapper().createObjectNode();
        body.put("usuario", usuario);
        body.put("password", password);
        body.put("rol", rol);
        return post("/auth/users", body);
    }

    /** PATCH /auth/users/{usuario}: cambia contraseña, rol o estado; los nulos no se envían. */
    public JsonNode cambiarUsuario(String usuario, String password, String rol, Boolean activo) {
        ObjectNode body = Json.mapper().createObjectNode();
        if (password != null) {
            body.put("password", password);
        }
        if (rol != null) {
            body.put("rol", rol);
        }
        if (activo != null) {
            body.put("activo", activo);
        }
        return patch("/auth/users/" + segment(usuario), body);
    }

    /** POST /auth/users/{usuario}/token: rota el token fijo y lo devuelve en claro una vez. */
    public JsonNode rotarToken(String usuario) {
        return post("/auth/users/" + segment(usuario) + "/token", Map.of());
    }

    /** DELETE /auth/users/{usuario}: borra la cuenta y deja su token sin valor. */
    public void borrarUsuario(String usuario) {
        sendJson(request("/auth/users/" + segment(usuario), Map.of()).DELETE().build());
    }

    // --- Transporte ---------------------------------------------------------------------

    /** GET genérico; la query vacía no añade «?» a la URL. */
    public JsonNode get(String path, Map<String, String> query) {
        return sendJson(request(path, query).GET().build());
    }

    /** POST con cuerpo JSON serializado por Jackson. */
    public JsonNode post(String path, Object body) {
        return sendJson(request(path, Map.of())
                .header("Content-Type", JSON)
                .POST(jsonBody(body))
                .build());
    }

    /** PUT con cuerpo JSON; lo usa la reseña de la capa documental. */
    public JsonNode put(String path, Object body) {
        return sendJson(request(path, Map.of())
                .header("Content-Type", JSON)
                .PUT(jsonBody(body))
                .build());
    }

    /** PATCH con cuerpo JSON (java.net.http no trae atajo como GET/POST). */
    public JsonNode patch(String path, Object body) {
        return sendJson(request(path, Map.of())
                .header("Content-Type", JSON)
                .method("PATCH", jsonBody(body))
                .build());
    }

    /** DELETE con respuesta JSON; {@link #delete(String)} usa la variante sin cuerpo. */
    private JsonNode deleteJson(String path) {
        return sendJson(request(path, Map.of()).DELETE().build());
    }

    /** GET que devuelve cuerpo y Content-Type sin interpretarlos. */
    public Raw raw(String path) {
        HttpResponse<byte[]> response = send(request(path, Map.of()).GET().build());
        String contentType = response.headers().firstValue("Content-Type").orElse("");
        return new Raw(contentType, response.body());
    }

    /** GET binario anunciando el tipo aceptado (CSV, imágenes o vídeo). */
    public byte[] bytes(String path, String accept) {
        HttpResponse<byte[]> response = send(request(path, Map.of())
                .header("Accept", accept)
                .GET()
                .build());
        return response.body();
    }

    /** Respuesta JSON; cuerpo vacío o no-JSON se devuelve como objeto vacío. */
    private JsonNode sendJson(HttpRequest request) {
        HttpResponse<byte[]> response = send(request);
        if (response.body().length == 0) {
            return Json.mapper().createObjectNode();
        }
        try {
            return Json.mapper().readTree(response.body());
        } catch (IOException exception) {
            return Json.mapper().createObjectNode();
        }
    }

    /**
     * Transporte común de todas las peticiones: un fallo de red se convierte en
     * {@code NETWORK_ERROR} y cualquier 4xx/5xx en {@link ApiException} con el catálogo del §3.1.
     */
    private HttpResponse<byte[]> send(HttpRequest request) {
        long startNanos = System.nanoTime();
        String method = request.method();
        String path = FiltroSecretos.sanitizarRuta(request.uri(), config.token());
        HttpResponse<byte[]> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (IOException exception) {
            long durationMs = elapsedMillis(startNanos);
            ApiException apiException = new ApiException("NETWORK_ERROR", exception.getMessage(), 0, null, exception);
            RegistroCliente log = registroActivo();
            if (log != null) {
                log.registrarErrorRed(method, path, "NETWORK_ERROR", durationMs, exception);
                apiException.marcarRegistrada();
            }
            throw apiException;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            long durationMs = elapsedMillis(startNanos);
            ApiException apiException = new ApiException("NETWORK_ERROR", interrupted.getMessage(), 0, null, interrupted);
            RegistroCliente log = registroActivo();
            if (log != null) {
                log.registrarErrorRed(method, path, "NETWORK_ERROR", durationMs, interrupted);
                apiException.marcarRegistrada();
            }
            throw apiException;
        }
        if (response.statusCode() >= 400) {
            long durationMs = elapsedMillis(startNanos);
            ApiException apiException = error(response);
            RegistroCliente log = registroActivo();
            if (log != null) {
                log.registrarErrorHttp(method, path, apiException.status(), apiException.code(),
                        apiException.requestId(), durationMs);
                apiException.marcarRegistrada();
            }
            throw apiException;
        }
        return response;
    }

    private RegistroCliente registroActivo() {
        return registro != null ? registro : RegistroCliente.actual();
    }

    private static long elapsedMillis(long startNanos) {
        return Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
    }

    /** Lee {code, message, request_id} del error para que la interfaz muestre el código del contrato. */
    private ApiException error(HttpResponse<byte[]> response) {
        String code = "HTTP_" + response.statusCode();
        String message = "";
        String requestId = response.headers().firstValue("request_id")
                .or(() -> response.headers().firstValue("X-Request-ID"))
                .orElse(null);
        try {
            JsonNode body = Json.mapper().readTree(response.body());
            if (body != null && body.isObject()) {
                code = body.path("code").asText(code);
                message = body.path("message").asText("");
                if (body.hasNonNull("request_id")) {
                    requestId = body.path("request_id").asText(requestId);
                }
            }
        } catch (IOException ignored) {
            message = new String(response.body(), StandardCharsets.UTF_8);
        }
        return new ApiException(code, message, response.statusCode(), requestId);
    }

    /** Monta URL, Accept, timeout y el {@code Authorization: Bearer} si hay token. */
    private HttpRequest.Builder request(String path, Map<String, String> query) {
        StringBuilder url = new StringBuilder(config.normalizedBaseUrl()).append(path);
        if (!query.isEmpty()) {
            url.append('?');
            boolean first = true;
            for (Map.Entry<String, String> entry : query.entrySet()) {
                if (entry.getValue() == null || entry.getValue().isBlank()) {
                    continue;
                }
                if (!first) {
                    url.append('&');
                }
                url.append(encode(entry.getKey())).append('=').append(encode(entry.getValue()));
                first = false;
            }
        }
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url.toString()))
                .timeout(REQUEST_TIMEOUT)
                .header("Accept", JSON);
        if (!config.token().isBlank()) {
            builder.header("Authorization", "Bearer " + config.token());
        }
        return builder;
    }

    /** Serializa el cuerpo a JSON UTF-8; fallar aquí es un error de programación, no de red. */
    private static HttpRequest.BodyPublisher jsonBody(Object body) {
        try {
            return HttpRequest.BodyPublishers.ofString(Json.mapper().writeValueAsString(body), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    /** Ignora valores nulos o en blanco: el backend interpreta ausente como «sin filtro». */
    private static void putIfPresent(Map<String, String> query, String key, String value) {
        if (value != null && !value.isBlank()) {
            query.put(key, value.trim());
        }
    }

    /** Raíz del servicio sin el prefijo de negocio: /health, /docs y /openapi.json (§3). */
    private String serviceRoot() {
        String base = config.normalizedBaseUrl();
        return base.endsWith(PREFIX) ? base.substring(0, base.length() - PREFIX.length()) : base;
    }

    /** Codifica un valor de ruta dejando el espacio como %20 (el «+» no vale en un path). */
    private static String segment(String value) {
        return encode(value == null ? "" : value).replace("+", "%20");
    }

    /** Percent-encoding UTF-8 compartido por query y ruta. */
    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
