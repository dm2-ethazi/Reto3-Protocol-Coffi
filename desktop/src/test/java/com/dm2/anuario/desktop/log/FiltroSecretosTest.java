package com.dm2.anuario.desktop.log;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** Casos de la revisión: cualquier esquema de Authorization y sin corchetes sobrantes. */
class FiltroSecretosTest {

    @Test
    void ocultaCredencialesDeCualquierEsquema() {
        String limpio = FiltroSecretos.limpiar("Authorization: Basic dXNlcjpwYXNz", List.of());
        assertFalse(limpio.contains("dXNlcjpwYXNz"), limpio);
        assertEquals("Authorization: [REDACTED]", limpio);
    }

    @Test
    void bearerQuedaUnaSolaVezSinCorcheteDeMas() {
        assertEquals("Authorization: [REDACTED]",
                FiltroSecretos.limpiar("Authorization: Bearer xyz", List.of()));
    }

    @Test
    void parametroDeConsultaSinCorcheteDeMas() {
        assertEquals("GET /x?token=[REDACTED]", FiltroSecretos.limpiar("GET /x?token=abc", List.of()));
    }

    @Test
    void tokenConocidoDentroDeUnaClaveValor() {
        String limpio = FiltroSecretos.limpiar("token=secreto123 fallo", List.of("secreto123"));
        assertEquals("token=[REDACTED] fallo", limpio);
    }
}
