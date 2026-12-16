package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.i18n.I18n;
import com.dm2.anuario.desktop.model.Character;
import net.sf.jasperreports.engine.*;
import net.sf.jasperreports.engine.util.JRLoader;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import net.sf.jasperreports.engine.export.JRPdfExporter;
import net.sf.jasperreports.export.*;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/** Prepara el modelo imprimible y exporta exactamente las páginas revisadas. */
final class InformePdf {
    private static final Map<String, JasperReport> templates = new HashMap<>();
    private static BufferedImage watermark;
    private static final I18n EN = new I18n("en");

    /** Traducción de los controles nuevos mientras se completan los otros idiomas. */
    static String t(I18n i, String key, Object... args) {
        return (i.bundle().containsKey(key) ? i : EN).t(key, args);
    }

    /** Datos del índice y su retrato ya reducido. */
    record Entry(Character person, BufferedImage image) {}

    /** Carga el diseño compilado o compila el fuente al ejecutar desde el IDE. */
    private static synchronized JasperReport template(String name) throws Exception {
        if (!templates.containsKey(name)) {
            String base = "/reports/informe-" + name;
            try (var compiled = InformePdf.class.getResourceAsStream(base + ".jasper")) {
                if (compiled != null) {
                    templates.put(name, (JasperReport) JRLoader.loadObject(compiled));
                } else {
                    try (var source = InformePdf.class.getResourceAsStream(base + ".jrxml")) {
                        templates.put(name, JasperCompileManager.compileReport(source));
                    }
                }
            }
        }
        return templates.get(name);
    }

    /** Conserva el alfa original del escudo al atenuarlo. */
    private static synchronized BufferedImage background() throws IOException {
        if (watermark == null) {
            try (var in = InformePdf.class.getResourceAsStream("/reports/marca-agua.png")) {
                var src = ImageIO.read(in);
                var dst = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
                for (int y = 0; y < src.getHeight(); y++) {
                    for (int x = 0; x < src.getWidth(); x++) {
                        int rgb = src.getRGB(x, y);
                        dst.setRGB(x, y, (rgb & 0xffffff) | (Math.round((rgb >>> 24) * .07f) << 24));
                    }
                }
                watermark = dst;
            }
        }
        return watermark;
    }

    /** Limita la memoria antes de acumular los retratos del listado. */
    static BufferedImage scale(byte[] bytes, int limit) {
        if (bytes == null) return null;
        try {
            var src = ImageIO.read(new ByteArrayInputStream(bytes));
            if (src == null) return null;
            double ratio = Math.min(1, (double) limit / Math.max(src.getWidth(), src.getHeight()));
            int w = Math.max(1, (int) (src.getWidth() * ratio));
            int h = Math.max(1, (int) (src.getHeight() * ratio));
            var dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            var g = dst.createGraphics();
            g.drawImage(src.getScaledInstance(w, h, java.awt.Image.SCALE_AREA_AVERAGING), 0, 0, null);
            g.dispose();
            return dst;
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }

    /** Ordena por casa y calcula los recuentos antes de paginar. */
    static JasperPrint fill(List<Entry> entries, I18n i) throws Exception {
        if (entries.isEmpty()) throw new IllegalArgumentException(i.t("report.empty"));
        boolean single = entries.size() == 1;
        Character first = entries.getFirst().person();
        var counts = entries.stream().collect(Collectors.groupingBy(
                e -> i.house(e.person().casa), TreeMap::new, Collectors.counting()));
        Map<String, Object> p = new HashMap<>();
        p.put(JRParameter.REPORT_LOCALE, Locale.forLanguageTag(i.language()));
        p.put("title", i.t(single ? "report.ficha" : "report.title"));
        p.put("selection", single ? first.nombre : t(i, "pdf.selected", entries.size()));
        p.put("date", i.t("report.subtitle", LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))));
        p.put("watermark", background());
        p.put("brand", i.t("report.footer"));
        p.put("page", t(i, "pdf.page"));
        p.put("of", t(i, "pdf.of"));
        p.put("total", i.t("report.total", entries.size()));
        p.put("summary", counts.entrySet().stream().map(e -> e.getKey() + "  " + e.getValue())
                .collect(Collectors.joining("     ·     ")));
        String[] columns = {"anuario.col.name", "anuario.col.house", "anuario.col.role", "ficha.species", "ficha.patronus"};
        for (int n = 0; n < columns.length; n++) p.put("col" + n, i.t(columns[n]));
        List<Map<String, ?>> rows = new ArrayList<>();
        for (Entry entry : entries) {
            Character c = entry.person();
            String house = i.house(c.casa);
            Map<String, Object> row = new HashMap<>();
            row.put("name", missing(c.nombre, i));
            row.put("house", house);
            row.put("group", house + "    /    " + counts.get(house));
            row.put("role", i.role(c.rol));
            row.put("species", missing(c.especie, i));
            row.put("patronus", missing(patronus(c.patronus, i), i));
            row.put("photo", entry.image());
            row.put("alt", i.t(entry.image() == null ? "ficha.noPortrait" : "ficha.portrait") + " · " + c.nombre);
            if (single) {
                p.putAll(row);
                p.put("identity", house + "    ·    " + i.role(c.rol));
                details(c, i).forEach((key, value) -> rows.add(Map.of("label", t(i, key), "value", missing(value, i))));
            } else rows.add(row);
        }
        if (!single) rows.sort(Comparator.comparing(row -> row.get("house").toString()));
        var print = JasperFillManager.fillReport(template(single ? "personaje" : "grupo"), p,
                new JRMapCollectionDataSource(rows));
        print.setName(p.get("title") + " · " + p.get("selection"));
        print.setProperty("net.sf.jasperreports.export.pdf.tag.language", i.language());
        return print;
    }

    /** Una fila extensible por campo, incluidos los datos de procedencia disponibles. */
    private static Map<String, String> details(Character c, I18n i) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("ficha.originalName", c.nombreOriginal);
        fields.put("ficha.alias", bullets(c.alias));
        fields.put("ficha.species", c.especie);
        fields.put("ficha.gender", genero(c.genero, i));
        fields.put("anuario.col.vital", c.vivo == null ? null : i.t(c.vivo ? "ficha.alive" : "ficha.dead"));
        fields.put("ficha.birth", FichaFormat.birth(c));
        fields.put("ficha.death", FichaFormat.death(c, i));
        fields.put("ficha.patronus", patronus(c.patronus, i));
        fields.put("ficha.wand", bullets(FichaFormat.wands(c, i)));
        String location = FichaFormat.location(c);
        if (location.isBlank() && c.tieneUbicacion()) location = c.latitud + ", " + c.longitud;
        fields.put("ficha.location", location);
        fields.put("anuario.col.place", bool(c.muggle, i));
        fields.put("ficha.family", bullets(c.familia));
        fields.put("ficha.jobs", bullets(c.puestos));
        fields.put("ficha.titles", bullets(c.titulos));
        fields.put("ficha.description", c.descripcion);
        fields.put("ficha.review", c.resena);
        fields.put("pdf.id", c.slug);
        fields.put("ficha.updated", c.actualizadoEn);
        if (c.inmortal != null) fields.put("ficha.immortal", bool(c.inmortal, i));
        if (c.retratoRef != null) fields.put("ficha.portrait", c.retratoRef);
        if (c.videoRef != null) fields.put("ficha.video", c.videoRef);
        if (c.videoDuracionS != null) fields.put("pdf.duration", c.videoDuracionS + " s");
        if (c.potterdbId != null) fields.put("pdf.source", c.potterdbId);
        if (c.importId != null) fields.put("pdf.import", c.importId);
        if (c.rowHash != null) fields.put("pdf.hash", c.rowHash);
        if (c.borradoEn != null) fields.put("pdf.deleted", c.borradoEn);
        if (!c.camposEditados.isEmpty()) fields.put("pdf.edited", String.join(", ", c.camposEditados));
        return fields;
    }

    /** Traduce los indicadores opcionales. */
    private static String bool(Boolean value, I18n i) {
        return value == null ? null : t(i, value ? "pdf.yes" : "pdf.no");
    }

    /** Exporta con idioma, título y estructura de lectura. */
    static byte[] export(JasperPrint print) throws JRException {
        var out = new ByteArrayOutputStream();
        var exporter = new JRPdfExporter();
        var config = new SimplePdfExporterConfiguration();
        config.setTagged(true);
        config.setTagLanguage(print.getProperty("net.sf.jasperreports.export.pdf.tag.language"));
        config.setMetadataTitle(print.getName());
        exporter.setConfiguration(config);
        exporter.setExporterInput(new SimpleExporterInput(print));
        exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(out));
        exporter.exportReport();
        return out.toByteArray();
    }

    /** Recupera el retrato si existe. */
    static byte[] retrato(ApiClient api, Character character) {
        if (character == null || character.retratoRef == null || character.retratoRef.isBlank()) {
            return null;
        }
        try {
            return api.media(character.slug, "retrato");
        } catch (RuntimeException error) {
            // Un retrato que no llega no debe impedir el informe: la ficha sale sin foto.
            return null;
        }
    }

    /** Nombre de archivo propuesto para una ficha, sin caracteres que el sistema no admite. */
    static String fileName(String name, I18n i18n) {
        String text = name == null || name.isBlank() ? i18n.t("report.ficha") : name;
        String clean = text.replaceAll("[\\\\/:*?\"<>|]", " ").replaceAll("\\s+", " ").trim();
        return (clean.isEmpty() ? i18n.t("report.ficha") : clean) + ".pdf";
    }

    /** Traduce el género cuando se reconoce. */
    private static String genero(String raw, I18n i18n) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String text = raw.toLowerCase(Locale.ROOT);
        if (text.contains("female") || text.contains("woman") || text.contains("girl")) {
            return i18n.t("filter.gender.female");
        }
        if (text.contains("male") || text.contains("man") || text.contains("boy")) {
            return i18n.t("filter.gender.male");
        }
        return raw;
    }

    /** Patrónus conocido en el idioma activo; si no está en la lista, se deja el original. */
    static String patronus(String raw, I18n i18n) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String key = AnuarioController.patronusKey(raw);
        if (key == null) {
            return raw;
        }
        String label = i18n.t("patronus." + key);
        return label.equals("patronus." + key) ? raw : label;
    }

    /** Lista con una viñeta por valor y una línea por valor, como en la ficha. */
    private static String bullets(List<String> values) {
        if (values == null || values.isEmpty()) {
            return "";
        }
        List<String> items = new ArrayList<>();
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                items.add(value.trim());
            }
        }
        if (items.isEmpty()) {
            return "";
        }
        StringBuilder text = new StringBuilder("• ").append(items.get(0));
        for (int position = 1; position < items.size(); position++) {
            text.append("\n• ").append(items.get(position));
        }
        return text.toString();
    }

    /** Un dato que falta se dice con palabras, nunca con una raya suelta. */
    private static String missing(String value, I18n i18n) {
        return value == null || value.isBlank() ? i18n.t("ficha.unknown") : value.trim();
    }
}
