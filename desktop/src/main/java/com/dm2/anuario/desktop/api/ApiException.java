package com.dm2.anuario.desktop.api;

/**
 * Error del servidor con el catálogo del contrato (§3.1): {@code {code, message, request_id}}.
 *
 * <p>La interfaz decide qué mostrar por {@code code}; {@code message} solo se usa como detalle y
 * nunca contiene tokens ni rutas internas.</p>
 */
public final class ApiException extends RuntimeException {

    private final String code;
    private final int status;
    private final String requestId;

    /**
     * @param code código del catálogo (§3.1) o {@code NETWORK_ERROR}/{@code HTTP_nnn}
     * @param message detalle para el usuario; nunca lleva tokens ni rutas internas
     * @param status código HTTP, 0 si la petición no llegó a responder
     * @param requestId identificador de la petición para poder rastrearla en los logs
     */
    public ApiException(String code, String message, int status, String requestId) {
        super(message);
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
}
