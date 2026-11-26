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

    public ApiException(String code, String message, int status, String requestId) {
        super(message);
        this.code = code;
        this.status = status;
        this.requestId = requestId;
    }

    public String code() {
        return code;
    }

    public int status() {
        return status;
    }

    public String requestId() {
        return requestId;
    }
}
