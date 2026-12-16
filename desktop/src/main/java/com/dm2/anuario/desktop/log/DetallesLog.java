package com.dm2.anuario.desktop.log;

/**
 * Metadatos estructurados que acompañan a un evento de log HTTP o de red.
 *
 * @param requestId identificador devuelto por la API para correlacionar logs
 * @param code código de error del contrato o {@code NETWORK_ERROR}
 * @param method método HTTP de la petición
 * @param path ruta invocada sin datos sensibles
 * @param status código HTTP cuando hubo respuesta
 * @param durationMs duración de la petición en milisegundos
 */
public record DetallesLog(
        String requestId,
        String code,
        String method,
        String path,
        Integer status,
        Long durationMs
) {
}
