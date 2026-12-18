package com.dm2.anuario.desktop.log;

import com.dm2.anuario.desktop.config.AppConfig;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/**
 * Registro estructurado en JSON del cliente de escritorio (§8.1).
 *
 * <p>Escribe en {@code logs/anuario-desktop.%g.log} dentro del directorio de {@link AppConfig}
 * con rotación de 1 MB × 5 ficheros, usando únicamente {@code java.util.logging}.</p>
 */
public final class RegistroCliente implements AutoCloseable {

    /** Límite por fichero de log: 1 MB. */
    public static final int LIMITE_BYTES = 1024 * 1024;

    /** Número de ficheros en rotación. */
    public static final int ARCHIVOS_ROTACION = 5;

    /** Patrón de nombres dentro de {@code logs/}. */
    public static final String PATRON_ARCHIVO = "anuario-desktop.%g.log";

    /** Nombre del logger raíz del cliente de escritorio. */
    public static final String LOGGER_NAME = "com.dm2.anuario.desktop";

    private static final String POM_PROPERTIES =
            "/META-INF/maven/com.dm2.anuario/anuario-desktop/pom.properties";

    private static volatile RegistroCliente activo;

    private final AppConfig config;
    private final Path directorioLogs;
    private final Logger logger;
    private final FileHandler fileHandler;
    private final Set<String> tokensVistos = ConcurrentHashMap.newKeySet();

    /** Abre el registro con los límites de rotación indicados. */
    private RegistroCliente(AppConfig config, int limiteBytes, int archivosRotacion) throws IOException {
        this.config = config;
        this.directorioLogs = config.directory().resolve("logs").toAbsolutePath();
        Files.createDirectories(directorioLogs);

        String patron = directorioLogs.toString().replace('\\', '/').replace("%", "%%") + "/" + PATRON_ARCHIVO;
        this.fileHandler = new FileHandler(patron, limiteBytes, archivosRotacion, true);
        this.fileHandler.setEncoding(StandardCharsets.UTF_8.name());
        this.fileHandler.setLevel(Level.ALL);
        this.fileHandler.setFormatter(new JsonLogFormatter(this::tokensActivos));

        this.logger = Logger.getLogger(LOGGER_NAME);
        this.logger.setUseParentHandlers(false);
        this.logger.setLevel(Level.INFO);
        this.logger.addHandler(fileHandler);
    }

    /**
     * Instala el registro global para la configuración dada con rotación de 1 MB × 5. Si no se
     * puede abrir el fichero de log, deja la aplicación funcionando sin interrumpir el arranque.
     */
    public static synchronized RegistroCliente instalar(AppConfig config) {
        cerrar();
        try {
            activo = new RegistroCliente(config, LIMITE_BYTES, ARCHIVOS_ROTACION);
        } catch (IOException exception) {
            System.err.println("No se pudo inicializar el log en " + config.directory() + ": " + exception.getMessage());
            activo = null;
        }
        return activo;
    }

    /**
     * Abre un registro aislado con límites configurables (útil para probar rotación en JUnit) y lo
     * activa como instancia vigente.
     */
    public static synchronized RegistroCliente abrir(AppConfig config, int limiteBytes, int archivosRotacion)
            throws IOException {
        cerrar();
        activo = new RegistroCliente(config, limiteBytes, archivosRotacion);
        return activo;
    }

    /** Devuelve la instancia global instalada, o {@code null} si aún no se instaló. */
    public static RegistroCliente actual() {
        return activo;
    }

    /** Cierra el manejador de ficheros activo y libera sus bloqueos en disco. */
    public static synchronized void cerrar() {
        if (activo != null) {
            activo.close();
            activo = null;
        }
    }

    /** Registra el arranque en nivel INFO con versión del JAR e idioma; la dirección de la API no se anota. */
    public void registrarArranque() {
        String version = resolverVersionJar();
        String idioma = config.language();
        registrar(Level.INFO,
                "Arranque del cliente (version=" + version + ", idioma=" + idioma + ")",
                null, null);
    }

    /** Registra un error HTTP 4xx (WARNING) o 5xx (SEVERE) recibido desde la API. */
    public void registrarErrorHttp(String method, String path, int status, String code,
                                   String requestId, long durationMs) {
        Level level = status >= 500 ? Level.SEVERE : Level.WARNING;
        DetallesLog detalles = new DetallesLog(requestId, code, method, path, status, durationMs);
        registrar(level, "Error HTTP " + status + " (" + code + ") en " + method + " " + path, detalles, null);
    }

    /** Registra un fallo de red o interrupción en nivel SEVERE con la excepción capturada. */
    public void registrarErrorRed(String method, String path, String code, long durationMs, Throwable cause) {
        DetallesLog detalles = new DetallesLog(null, code, method, path, null, durationMs);
        registrar(Level.SEVERE, "Fallo de red (" + code + ") en " + method + " " + path, detalles, cause);
    }

    /** Registra una excepción no capturada recibida desde {@link Thread.UncaughtExceptionHandler}. */
    public static void errorNoCapturado(Thread thread, Throwable throwable) {
        RegistroCliente instancia = activo;
        if (instancia != null && throwable != null) {
            String hilo = thread != null ? thread.getName() : "desconocido";
            instancia.registrar(Level.SEVERE, "Excepcion no capturada en el hilo " + hilo, null, throwable);
        }
    }

    /**
     * Registra un rechazo que el propio cliente detecta antes de llamar a la API (fichero demasiado
     * grande, tipo no admitido…): es un aviso de uso, no un fallo, así que va sin traza.
     */
    public static void avisoCliente(com.dm2.anuario.desktop.api.ApiException error) {
        RegistroCliente instancia = activo;
        if (instancia != null && error != null) {
            instancia.registrar(Level.INFO, "Rechazo en el cliente: " + error.code(), null, null);
        }
    }

    /** Registra un fallo ocurrido dentro de una tarea ejecutada con {@code Async}. */
    public static void errorAsync(Throwable throwable) {
        RegistroCliente instancia = activo;
        if (instancia != null && throwable != null) {
            instancia.registrar(Level.SEVERE, "Excepcion en tarea asincrona", null, throwable);
        }
    }

    /** Directorio donde se escriben los ficheros de log rotados. */
    public Path directorioLogs() {
        return directorioLogs;
    }

    /** Vacía el búfer, desacopla el {@link FileHandler} del logger y cierra el fichero. */
    @Override
    public synchronized void close() {
        logger.removeHandler(fileHandler);
        fileHandler.flush();
        fileHandler.close();
    }

    /** Emite un evento de registro con sus detalles opcionales. */
    private void registrar(Level level, String message, DetallesLog detalles, Throwable thrown) {
        capturarTokenActual();
        LogRecord record = new LogRecord(level, message);
        record.setLoggerName(LOGGER_NAME);
        if (detalles != null) {
            record.setParameters(new Object[]{detalles});
        }
        if (thrown != null) {
            record.setThrown(thrown);
        }
        logger.log(record);
        fileHandler.flush();
    }

    /** Recoge los valores sensibles conocidos para filtrarlos del registro. */
    private Set<String> tokensActivos() {
        capturarTokenActual();
        return new LinkedHashSet<>(tokensVistos);
    }

    /**
     * Recuerda lo que nunca debe salir en el log: los tokens vistos y la dirección fija de la API
     * (entera y solo el host), por si una excepción de red la repite en su mensaje.
     */
    private void capturarTokenActual() {
        String token = config.token();
        if (token != null && !token.isBlank()) {
            tokensVistos.add(token);
        }
        String direccion = config.normalizedBaseUrl();
        tokensVistos.add(direccion);
        String host = FiltroSecretos.soloHost(direccion);
        if (!host.isBlank()) {
            tokensVistos.add(host);
        }
    }

    /** Lee la versión del manifiesto del JAR o de {@code pom.properties} si corre sin empaquetar. */
    static String resolverVersionJar() {
        Package pkg = RegistroCliente.class.getPackage();
        if (pkg != null && pkg.getImplementationVersion() != null && !pkg.getImplementationVersion().isBlank()) {
            return pkg.getImplementationVersion().trim();
        }
        try (InputStream in = RegistroCliente.class.getResourceAsStream(POM_PROPERTIES)) {
            if (in != null) {
                Properties props = new Properties();
                props.load(in);
                String version = props.getProperty("version", "").trim();
                if (!version.isBlank()) {
                    return version;
                }
            }
        } catch (IOException ignored) {
            // Si no está disponible el descriptor Maven, cae al identificador de desarrollo.
        }
        return "dev";
    }
}
