package com.dm2.anuario.desktop.api;

/**
 * Error del servidor con el catálogo del contrato (§3.1): {@code {code, message, request_id}}.
 *
 * <p>La interfaz decide qué mostrar por {@code code}; {@code message} solo se usa como detalle y
 * nunca contiene tokens ni rutas internas.</p>
 */
public final class ApiException extends RuntimeException {

    /** Código del catálogo (§3.1) o {@code NETWORK_ERROR}/{@code HTTP_nnn}. */
    private final String code;

    /** Código HTTP de la respuesta; 0 cuando la petición no llegó a responder. */
    private final int status;

    /** {@code request_id} del servidor para cruzar con sus logs; puede ser nulo. */
    private final String requestId;

    /** Indica si este fallo ya se escribió en el registro local para evitar duplicados. */
    private boolean registrada;

    /** Un 401 recibido con la sesión abierta: la sesión caducó o se revocó en el servidor. */
    private boolean sesionCaducada;

    /**
     * @param code código del catálogo (§3.1) o {@code NETWORK_ERROR}/{@code HTTP_nnn}
     * @param message detalle para el usuario; nunca lleva tokens ni rutas internas
     * @param status código HTTP, 0 si la petición no llegó a responder
     * @param requestId identificador de la petición para poder rastrearla en los logs
     */
    public ApiException(String code, String message, int status, String requestId) {
        this(code, message, status, requestId, null);
    }

    /**
     * @param code código del catálogo (§3.1) o {@code NETWORK_ERROR}/{@code HTTP_nnn}
     * @param message detalle para el usuario; nunca lleva tokens ni rutas internas
     * @param status código HTTP, 0 si la petición no llegó a responder
     * @param requestId identificador de la petición para poder rastrearla en los logs
     * @param cause excepción original en fallos de transporte o lectura
     */
    public ApiException(String code, String message, int status, String requestId, Throwable cause) {
        super(message, cause);
        this.code = code;
        this.status = status;
        this.requestId = requestId;
    }

    /** Código estable del contrato: es lo que la interfaz usa para decidir el mensaje. */
    public String code() {
        return code;
    }

    /** Código HTTP de la respuesta, o 0 cuando el fallo fue de red. */
    public int status() {
        return status;
    }

    /** {@code request_id} del servidor, útil para cruzar con sus logs; puede ser nulo. */
    public String requestId() {
        return requestId;
    }

    /** Marca la excepción como registrada en el log para que {@code Async} no la duplique. */
    public void marcarRegistrada() {
        this.registrada = true;
    }

    /** Indica si esta excepción ya quedó anotada en el log. */
    public boolean registrada() {
        return registrada;
    }

    /** Marca el fallo como un 401 con sesión abierta: hay que volver al inicio de sesión. */
    public void marcarSesionCaducada() {
        this.sesionCaducada = true;
    }

    /** ¿Es un 401 con sesión abierta (caducada o revocada)? */
    public boolean sesionCaducada() {
        return sesionCaducada;
    }
}
