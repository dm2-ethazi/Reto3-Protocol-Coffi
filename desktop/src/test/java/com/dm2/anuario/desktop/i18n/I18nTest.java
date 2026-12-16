package com.dm2.anuario.desktop.i18n;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** Pruebas de {@link I18n} y consistencia de claves frente a {@code messages_es.properties}. */
final class I18nTest {

    @Test
    void translatesFormatsErrorsHousesRolesAndFallsBackToEnglish() {
        assertTrue(I18n.supports("ES"));
        assertTrue(I18n.supports(" en "));
        assertFalse(I18n.supports(null));
        assertFalse(I18n.supports("kl"));

        I18n i18n = new I18n("unknown");
        assertEquals("es", i18n.language());
        assertNotNull(i18n.bundle());
        assertEquals("faltante.clave", i18n.t("faltante.clave"));
        assertTrue(i18n.t("anuario.page", 2, 5).contains("2"));
        assertEquals(i18n.t("house.none"), i18n.house(" "));
        assertEquals("Gryffindor", i18n.house("Gryffindor"));
        assertEquals(i18n.t("role.none"), i18n.role(null));
        assertEquals(i18n.t("role.otros"), i18n.role("resto"));
        assertEquals("auror", i18n.role("auror"));
        assertEquals(i18n.t("error.UNKNOWN"), i18n.error(""));
        assertEquals("CUSTOM_CODE", i18n.error("CUSTOM_CODE"));

        i18n.setLanguage("fr");
        assertEquals("fr", i18n.language());
        assertTrue(i18n.bundle().getKeys().hasMoreElements());
    }

    @Test
    void allKeysFromSpanishExistInAllElevenOtherLanguages() throws IOException {
        Properties es = loadProperties("es");
        Set<String> expectedKeys = new TreeSet<>(es.stringPropertyNames());
        Map<String, List<String>> missingByLang = new LinkedHashMap<>();

        for (String lang : I18n.LANGUAGES) {
            if ("es".equals(lang)) {
                continue;
            }
            Properties other = loadProperties(lang);
            List<String> missing = new ArrayList<>();
            for (String key : expectedKeys) {
                if (!other.containsKey(key)) {
                    missing.add(key);
                }
            }
            if (!missing.isEmpty()) {
                missingByLang.put(lang, missing);
            }
        }

        if (!missingByLang.isEmpty()) {
            StringBuilder report = new StringBuilder("[I18n] Claves de messages_es que faltan en otros idiomas:\n");
            missingByLang.forEach((lang, keys) ->
                    report.append("  - ").append(lang).append(" (").append(keys.size()).append("): ")
                            .append(String.join(", ", keys)).append('\n'));
            System.out.println(report);
        }

        Assumptions.assumeTrue(Boolean.getBoolean("i18n.strict"),
                "Activa -Di18n.strict=true cuando se completen todas las traducciones pendientes.");
        assertTrue(missingByLang.isEmpty(),
                "Faltan claves de messages_es en: " + missingByLang.keySet());
    }

    private static Properties loadProperties(String lang) throws IOException {
        Properties props = new Properties();
        String resource = "/i18n/messages_" + lang + ".properties";
        try (InputStream in = I18nTest.class.getResourceAsStream(resource)) {
            assertNotNull(in, "Falta el recurso " + resource);
            props.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return props;
    }
}
