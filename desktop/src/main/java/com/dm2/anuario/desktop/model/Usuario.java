package com.dm2.anuario.desktop.model;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Cuenta con contraseña que devuelve `/auth/users` (sin token ni contraseña).
 *
 * <p>{@code protegido} marca la cuenta de administrador que define el servidor en su `.env`:
 * no se edita, rota ni borra desde la API.</p>
 */
public record Usuario(String nombre, String rol, boolean activo, boolean protegido) {

    /** Cuenta normal: no protegida. */
    public Usuario(String nombre, String rol, boolean activo) {
        this(nombre, rol, activo, false);
    }

    /** Traduce una fila de la API; si falta {@code protegido} (servidor antiguo) es falso. */
    public static Usuario from(JsonNode node) {
        return new Usuario(
                node.path("usuario").asText(""),
                node.path("rol").asText("basico"),
                node.path("activo").asBoolean(true),
                node.path("protegido").asBoolean(false));
    }

    /** Texto de la fila en la lista: «usuario · rol · activo/inactivo». */
    public String etiqueta(String tAdmin, String tBasico, String tActivo, String tInactivo) {
        String etiquetaRol = "admin".equalsIgnoreCase(rol) ? tAdmin : tBasico;
        return nombre + "  ·  " + etiquetaRol + "  ·  " + (activo ? tActivo : tInactivo);
    }

    /** Como {@link #etiqueta(String, String, String, String)}, y añade «Protegido» si lo es. */
    public String etiqueta(String tAdmin, String tBasico, String tActivo, String tInactivo,
            String tProtegido) {
        String base = etiqueta(tAdmin, tBasico, tActivo, tInactivo);
        return protegido ? base + "  ·  " + tProtegido : base;
    }
}
