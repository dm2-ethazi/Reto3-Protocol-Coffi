package com.protocolcoffi.anuario

import com.protocolcoffi.anuario.data.CapaEstado
import com.protocolcoffi.anuario.data.Ubicacion
import com.protocolcoffi.anuario.data.Varita
import com.protocolcoffi.anuario.data.parseHealth
import com.protocolcoffi.anuario.data.parsePersonaje
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ModelsParsingTest {
    @Test fun parsesCompleteCharacterAndNormalizesAlias() {
        val character = parsePersonaje(JSONObject("""
            {"slug":"harry","nombre":"Harry Potter","nombre_original":"Harry Potter","especie":"Humano",
             "genero":"M","casa":"gryffindor","rol":"Estudiante","descripcion":"Un mago",
             "patronus":"Ciervo","vivo":true,"alias":[" El Elegido ","",null,"El Elegido","Harry"],
             "varita":{"madera":"Acebo","nucleo":"Fénix","longitud_cm":"28"},
             "ubicacion_favorita":{"latitud":51.5,"longitud":-0.1,"nombre_lugar":"Londres"},
             "retrato_ref":"portrait","retrato_origen":"camara","retrato_sha256":"abc",
             "video_ref":"video","video_duracion_s":45,"actualizado_en":"2026-01-02T03:04:05Z"}
        """.trimIndent()))
        assertEquals("harry", character.slug)
        assertEquals("Harry Potter", character.nombre)
        assertEquals("Harry Potter", character.nombreOriginal)
        assertEquals("Humano", character.especie)
        assertEquals("M", character.genero)
        assertEquals("Gryffindor", character.casa)
        assertEquals("Estudiante", character.rol)
        assertEquals("Un mago", character.descripcion)
        assertEquals("Ciervo", character.patronus)
        assertEquals(true, character.vivo)
        assertEquals(listOf("El Elegido", "Harry"), character.alias)
        assertEquals(Varita("Acebo", "Fénix", 28.0), character.varita)
        assertEquals(Ubicacion(51.5, -0.1, "Londres"), character.ubicacion)
        assertEquals("portrait", character.retratoRef)
        assertEquals("camara", character.retratoOrigen)
        assertEquals("abc", character.retratoSha256)
        assertEquals("video", character.videoRef)
        assertEquals(45, character.videoDuracionS)
        assertEquals("2026-01-02T03:04:05Z", character.actualizadoEn)
        assertTrue(character.tieneRetrato)
        assertTrue(character.tieneVideo)
    }

    @Test fun preservesNullableFieldsAndReadsLegacyFlatData() {
        val empty = parsePersonaje(JSONObject("""{"id":"dobby","name":"Dobby","casa":null,"vivo":null,
            "varita":null,"ubicacion_favorita":null,"alias":null,"retrato_ref":null,"video_ref":null}"""))
        assertEquals("dobby", empty.slug)
        assertEquals("Dobby", empty.nombre)
        assertNull(empty.casa)
        assertNull(empty.vivo)
        assertNull(empty.varita)
        assertNull(empty.ubicacion)
        assertTrue(empty.alias.isEmpty())
        assertFalse(empty.tieneRetrato)
        assertFalse(empty.tieneVideo)

        val flat = parsePersonaje(JSONObject("""{"vivo":"no","alias_names":[" Dobby "],
            "varita_madera":"Tejo","varita_nucleo":"Fénix","varita_longitud_cm":34.5,
            "latitud":"-33.8","longitud":151.2,"nombre_lugar":"Sídney"}"""))
        assertEquals(false, flat.vivo)
        assertEquals(listOf("Dobby"), flat.alias)
        assertEquals(Varita("Tejo", "Fénix", 34.5), flat.varita)
        assertEquals(Ubicacion(-33.8, 151.2, "Sídney"), flat.ubicacion)
        assertEquals(Varita(null, "Fénix", null),
            parsePersonaje(JSONObject("""{"varita_nucleo":"Fénix"}""")).varita)
    }

    @Test fun parsesContractHealthAndLegacyHealth() {
        val health = parseHealth(JSONObject("""{"estado":"degradado","version":"3.5",
            "capas":{"json":{"estado":"ok"},"xml":{"estado":"down","detalle":"No responde"}}}"""))
        assertEquals("degradado", health.estado)
        assertEquals("3.5", health.version)
        assertEquals(setOf(CapaEstado("json", "ok", null), CapaEstado("xml", "down", "No responde")),
            health.capas.toSet())

        val legacy = parseHealth(JSONObject("""{"status":"ok","capas":{"json":true,"xml":false}}"""))
        assertEquals("ok", legacy.estado)
        assertNull(legacy.version)
        assertEquals(setOf(CapaEstado("json", "ok", null), CapaEstado("xml", "down", null)), legacy.capas.toSet())
        assertEquals(listOf(CapaEstado("json", "ok", null)),
            parseHealth(JSONObject("""{"capas":["json"]}""")).capas)
    }

    @Test fun ignoresBlankOrInvalidSlugsAndOutOfRangeLocations() {
        val page = com.protocolcoffi.anuario.data.parseCharacterPage(JSONObject("""
            {"page":1,"size":25,"total":3,"items":[
              {"slug":"","nombre":"Broken"},
              {"slug":"../escape","nombre":"Malicious"},
              {"slug":"cedric","nombre":"Cedric Diggory","ubicacion_favorita":{"latitud":999,"longitud":-999,"nombre_lugar":"Bad"}}
            ]}
        """.trimIndent()))
        assertEquals(1, page.items.size)
        assertEquals("cedric", page.items.single().slug)
        assertNull(page.items.single().ubicacion)
    }
}
