package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.config.AppConfig;
import com.dm2.anuario.desktop.i18n.I18n;
import com.dm2.anuario.desktop.model.Character;
import com.sun.net.httpserver.HttpServer;
import net.sf.jasperreports.engine.JasperPrint;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureElement;
import org.apache.pdfbox.pdmodel.documentinterchange.logicalstructure.PDStructureNode;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

/** Pruebas de generación y verificación PDF con JasperReports y PDFBox en {@link InformePdf}. */
final class InformePdfTest {

    /** Comprueba el texto exportado, incluido el título que puede desbordar la cabecera. */
    @Test
    void localizedHeadingsSurvivePdfExport() throws Exception {
        for (String lang : List.of("ja", "zh", "ru", "es", "en")) {
            I18n i = new I18n(lang);
            var rows = new ArrayList<InformePdf.Entry>();
            for (int n = 0; n < 2; n++) {
                rows.add(new InformePdf.Entry(sampleCharacter(n, false), null));
                var print = InformePdf.fill(rows, i);
                try (PDDocument doc = Loader.loadPDF(InformePdf.export(print))) {
                    String text = normalize(new PDFTextStripper().getText(doc));
                    for (var entry : rows) {
                        String alt = i.t("ficha.noPortrait") + " · " + entry.person().nombre;
                        assertTrue(print.getPages().stream()
                                .anyMatch(sheet -> VistaPreviaInforme.pageText(sheet).contains(alt)), alt);
                        assertTrue(hasAlternativeText(doc.getDocumentCatalog().getStructureTreeRoot(), alt), alt);
                    }
                    for (String key : List.of(n == 0 ? "report.ficha" : "report.title",
                            n == 0 ? "ficha.review" : "anuario.col.name", "report.footer")) {
                        assertTrue(text.contains(normalize(i.t(key))), lang + " / " + key + " / " + text);
                    }
                }
            }
        }
    }

    /** Busca la descripción de una imagen en las etiquetas de accesibilidad del PDF. */
    private static boolean hasAlternativeText(PDStructureNode node, String expected) {
        for (Object child : node.getKids()) {
            if (child instanceof PDStructureElement element
                    && (expected.equals(element.getAlternateDescription()) || hasAlternativeText(element, expected))) {
                return true;
            }
        }
        return false;
    }

    @Test
    void zeroPeopleThrowsDefinedExceptionWithoutGeneratingPdf() {
        I18n i18n = new I18n("es");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> InformePdf.fill(List.of(), i18n));
        assertEquals(i18n.t("report.empty"), ex.getMessage());
    }

    @Test
    void onePersonProducesValidSinglePagePdfWithFooter() throws Exception {
        I18n i18n = new I18n("es");
        Character c = sampleCharacter(0, false);
        c.inmortal = false;
        c.retratoRef = "media/0.png";
        c.videoRef = "media/0.mp4";
        c.videoDuracionS = 12;
        c.potterdbId = "pdb-0";
        c.importId = "imp-0";
        c.rowHash = "hash-0";
        c.borradoEn = "2026-04-01";
        c.camposEditados = List.of("nombre");

        JasperPrint print = InformePdf.fill(List.of(new InformePdf.Entry(c, sampleImage(120))), i18n);
        byte[] pdf = InformePdf.export(print);

        assertTrue(pdf.length > 100);
        assertEquals("%PDF", new String(pdf, 0, 4, StandardCharsets.US_ASCII));

        try (PDDocument doc = Loader.loadPDF(pdf)) {
            int pages = doc.getNumberOfPages();
            assertEquals(print.getPages().size(), pages);
            assertTrue(pages >= 1);
            String fullText = normalize(new PDFTextStripper().getText(doc));
            assertTrue(fullText.contains("Harry Potter 1"), fullText);
            PDFTextStripper stripper = new PDFTextStripper();
            for (int p = 1; p <= pages; p++) {
                stripper.setStartPage(p);
                stripper.setEndPage(p);
                String pageText = normalize(stripper.getText(doc));
                assertTrue(pageText.contains("Página " + p + " de " + pages), pageText);
            }
        }
    }

    @Test
    void twoHundredPeopleProducesMultiPageGroupedPdfWithPageXofYFooter() throws Exception {
        I18n i18n = new I18n("es");
        List<InformePdf.Entry> entries = new ArrayList<>();
        BufferedImage thumb = sampleImage(48);
        for (int idx = 0; idx < 200; idx++) {
            entries.add(new InformePdf.Entry(sampleCharacter(idx, true), idx % 4 == 0 ? null : thumb));
        }

        JasperPrint print = InformePdf.fill(entries, i18n);
        byte[] pdf = InformePdf.export(print);

        assertEquals("%PDF", new String(pdf, 0, 4, StandardCharsets.US_ASCII));

        try (PDDocument doc = Loader.loadPDF(pdf)) {
            int pages = doc.getNumberOfPages();
            assertEquals(print.getPages().size(), pages);
            assertTrue(pages >= 5, "Se esperaban varias páginas para 200 personajes, hubo " + pages);

            PDFTextStripper stripper = new PDFTextStripper();
            for (int p = 1; p <= pages; p++) {
                stripper.setStartPage(p);
                stripper.setEndPage(p);
                String pageText = normalize(stripper.getText(doc));
                String expectedFooter = "Página " + p + " de " + pages;
                assertTrue(pageText.contains(expectedFooter),
                        "Falta pie «" + expectedFooter + "» en página " + p + ": " + pageText);
            }
        }
    }

    @Test
    void helperMethodsScaleFileNamePatronusAndRetrato(@TempDir Path tempDir) throws Exception {
        I18n i18n = new I18n("es");

        assertEquals("Harry Potter.pdf", InformePdf.fileName("Harry:Potter?", i18n));
        assertEquals(i18n.t("report.ficha") + ".pdf", InformePdf.fileName("   ", i18n));
        assertEquals(i18n.t("report.ficha") + ".pdf", InformePdf.fileName("///", i18n));
        assertEquals("Ciervo", InformePdf.patronus("Stag", i18n));
        assertEquals("Dragón", InformePdf.patronus("Dragón", i18n));
        assertEquals("", InformePdf.patronus(null, i18n));

        assertNull(InformePdf.scale(null, 100));
        assertNull(InformePdf.scale(new byte[]{1, 2, 3}, 100));

        ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
        ImageIO.write(sampleImage(200), "png", pngOut);
        byte[] pngBytes = pngOut.toByteArray();
        BufferedImage scaled = InformePdf.scale(pngBytes, 50);
        assertNotNull(scaled);
        assertEquals(50, scaled.getWidth());

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v1/characters/ok/media/retrato", exchange -> {
            exchange.sendResponseHeaders(200, pngBytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(pngBytes);
            }
        });
        server.createContext("/api/v1/characters/fail/media/retrato", exchange -> {
            exchange.sendResponseHeaders(404, 0);
            exchange.close();
        });
        server.start();
        try {
            AppConfig cfg = new AppConfig(tempDir.resolve("cfg.properties"), "http://127.0.0.1:" + server.getAddress().getPort() + "/api/v1");

            ApiClient api = new ApiClient(cfg);

            assertNull(InformePdf.retrato(api, null));
            Character noRef = new Character();
            noRef.slug = "ok";
            assertNull(InformePdf.retrato(api, noRef));

            Character ok = new Character();
            ok.slug = "ok";
            ok.retratoRef = "media/ok.png";
            assertArrayEquals(pngBytes, InformePdf.retrato(api, ok));

            Character fail = new Character();
            fail.slug = "fail";
            fail.retratoRef = "media/fail.png";
            assertNull(InformePdf.retrato(api, fail));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void fileNameIsAlwaysValidOnWindows(@TempDir Path dir) throws Exception {
        I18n i18n = new I18n("es");
        assertEquals("_CON.pdf", InformePdf.fileName("CON", i18n));
        assertEquals("_lpt1.txt.pdf", InformePdf.fileName("lpt1.txt", i18n));
        assertEquals("Connor.pdf", InformePdf.fileName("Connor", i18n));
        assertEquals("a b c.pdf", InformePdf.fileName("a\u0001b\tc. ", i18n));
        assertEquals(64, InformePdf.fileName("a".repeat(64), i18n).length() - 4);
        assertEquals(180, InformePdf.fileName("a".repeat(400), i18n).length() - 4);
        assertEquals(60, InformePdf.fileName("\u5b57".repeat(400), i18n).length() - 4);

        assertEquals(dir.resolve("ficha.PDF"), InformePdf.pdfPath(dir.resolve("ficha.PDF")));
        assertEquals(dir.resolve("ficha.pdf"), InformePdf.pdfPath(dir.resolve("ficha")));
        Files.writeString(dir.resolve("ficha.pdf"), "previo");
        assertEquals(dir.resolve("ficha (2).pdf"), InformePdf.pdfPath(dir.resolve("ficha")));
    }

    @Test
    void headerCarriesTheLocalizedSelectionCriterion() throws Exception {
        I18n i18n = new I18n("es");
        List<Character> rows = new ArrayList<>();
        for (int n = 0; n < 8; n++) rows.add(sampleCharacter(n, false));
        Map<String, Predicate<Character>> applied = new LinkedHashMap<>();
        applied.put("Casa: Gryffindor", c -> "Gryffindor".equals(c.casa));
        List<Character> house = rows.stream().filter(c -> "Gryffindor".equals(c.casa)).toList();

        assertEquals("Casa: Gryffindor", InformePdf.criterion(house, rows, applied, i18n));
        assertEquals("Selección manual (1)", InformePdf.criterion(house.subList(0, 1), rows, applied, i18n));
        List<Character> extra = new ArrayList<>(house);
        extra.add(rows.get(1));
        assertEquals("Selección manual (3)", InformePdf.criterion(extra, rows, applied, i18n));
        assertEquals("Selección manual (2)", InformePdf.criterion(house, rows, Map.of(), i18n));

        var entries = house.stream().map(c -> new InformePdf.Entry(c, null)).toList();
        try (PDDocument doc = Loader.loadPDF(InformePdf.export(
                InformePdf.fill(entries, i18n, "Casa: Gryffindor")))) {
            assertTrue(normalize(new PDFTextStripper().getText(doc)).contains("Casa: Gryffindor"));
        }
    }

    private static String normalize(String text) {
        return text.replaceAll("\\s+", " ").trim();
    }

    private static Character sampleCharacter(int index, boolean includeNullHouse) {
        Character c = new Character();
        c.slug = "char-" + index;
        c.nombre = "Harry Potter " + (index + 1);
        c.nombreOriginal = c.nombre;
        c.casa = switch (index % (includeNullHouse ? 5 : 4)) {
            case 0 -> "Gryffindor";
            case 1 -> "Slytherin";
            case 2 -> "Ravenclaw";
            case 3 -> "Hufflepuff";
            default -> null;
        };
        c.rol = Character.ROLES.get(index % Character.ROLES.size());
        c.especie = "Human";
        c.genero = index % 2 == 0 ? "Male" : "Female";
        c.patronus = "Stag";
        c.vivo = index % 2 == 0;
        c.alias = List.of("Elegido");
        c.varitas = List.of("Acebo · Fénix · 28 cm");
        c.nombreLugar = "Londres";
        c.latitud = 51.5;
        c.longitud = -0.1;
        c.muggle = true;
        c.familia = List.of("James Potter");
        c.puestos = List.of("Auror");
        c.titulos = List.of("Buscador");
        c.nacimiento = "1980-07-31";
        c.muerte = "desconocida";
        c.descripcion = "Personaje de prueba para el informe.";
        c.resena = "Reseña de prueba.";
        c.actualizadoEn = "2026-03-20";
        return c;
    }

    private static BufferedImage sampleImage(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var g = img.createGraphics();
        g.setColor(new Color(0x1E3B2F));
        g.fillRect(0, 0, size, size);
        g.dispose();
        return img;
    }
}
