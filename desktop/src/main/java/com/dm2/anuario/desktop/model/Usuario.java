package com.dm2.anuario.desktop.model;

import com.fasterxml.jackson.databind.JsonNode;

/** Cuenta con contraseña que devuelve `/auth/users` (sin token ni contraseña). */
public record Usuario(String nombre, String rol, boolean activo) {

    /** Traduce una fila de la API: {@code {usuario, rol, activo}}. */
    public static Usuario from(JsonNode node) {
        return new Usuario(
                node.path("usuario").asText(""),
                node.path("rol").asText("basico"),
                node.path("activo").asBoolean(true));
    }

    /** Texto de la fila en la lista: «usuario · rol · activo/inactivo». */
    public String etiqueta(String tAdmin, String tBasico, String tActivo, String tInactivo) {
        String etiquetaRol = "admin".equalsIgnoreCase(rol) ? tAdmin : tBasico;
        return nombre + "  ·  " + etiquetaRol + "  ·  " + (activo ? tActivo : tInactivo);
    }
}
