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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Prepara el modelo imprimible y exporta exactamente las páginas revisadas. */
final class InformePdf {
    private static final Map<String, JasperReport> templates = new HashMap<>();
    private static BufferedImage watermark;
    private static final BufferedImage SILUETA = silueta();

    /** Dibuja el perfil genérico que sustituye a los retratos ausentes. */
    private static BufferedImage silueta() {
        var imagen = new BufferedImage(96, 96, BufferedImage.TYPE_INT_ARGB);
        var dibujo = imagen.createGraphics();
        try {
            dibujo.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,
                    java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            dibujo.setColor(new java.awt.Color(76, 62, 45));
            dibujo.fillOval(32, 12, 32, 32);
            dibujo.fillRoundRect(14, 50, 68, 34, 30, 30);
            return imagen;
        } finally {
            dibujo.dispose();
        }
    }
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

    /** Informe sin criterio de selección: la ficha abierta o una fila de la tabla. */
    static JasperPrint fill(List<Entry> entries, I18n i) throws Exception {
        return fill(entries, i, null);
    }

    /**
     * Ordena por casa y calcula los recuentos antes de paginar.
     *
     * @param criterion criterio de selección ya traducido, o {@code null} si no se eligió con uno
     */
    static JasperPrint fill(List<Entry> entries, I18n i, String criterion) throws Exception {
        if (entries.isEmpty()) throw new IllegalArgumentException(i.t("report.empty"));
        boolean single = entries.size() == 1;
        Character first = entries.getFirst().person();
        var counts = entries.stream().collect(Collectors.groupingBy(
                e -> i.house(e.person().casa), TreeMap::new, Collectors.counting()));
        Map<String, Object> p = new HashMap<>();
        p.put(JRParameter.REPORT_LOCALE, Locale.forLanguageTag(i.language()));
        p.put("title", i.t(single ? "report.ficha" : "report.title"));
        p.put("selection", criterion != null ? criterion
                : single ? first.nombre : t(i, "pdf.selected", entries.size()));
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
            row.put("photo", entry.image() == null ? SILUETA : entry.image());
            row.put("alt", i.t(entry.image() == null ? "ficha.noPortrait" : "ficha.portrait") + " · " + c.nombre);
            if (single) {
                p.putAll(row);
                p.put("identity", house + "    ·    " + i.role(c.rol));
                if (c.tieneUbicacion()) {
                    p.put("mapa", rasterizarMapa(c));
                    p.put("mapaAlt", MapaEsquematico.alternativa(c, i));
                }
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

    /** Rasteriza polígonos y círculos sin necesitar una escena ni el hilo de JavaFX. */
    private static BufferedImage rasterizarMapa(Character c) {
        var imagen = new BufferedImage(752, 392, BufferedImage.TYPE_INT_ARGB);
        var g = imagen.createGraphics();
        try {
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g.scale(2, 2);
            g.translate(8, 8);
            for (var nodo : MapaEsquematico.dibujo(c).group().getChildren()) {
                // Solo se pintan figuras rellenas de color liso; lo demás (grupos, trazos sin
                // relleno, degradados) se salta en vez de romper el informe.
                if (!(nodo instanceof javafx.scene.shape.Shape figura)
                        || !(figura.getFill() instanceof javafx.scene.paint.Color color)) {
                    continue;
                }
                g.setColor(new java.awt.Color((float) color.getRed(), (float) color.getGreen(), (float) color.getBlue()));
                if (figura instanceof javafx.scene.shape.Polygon poligono) {
                    var puntos = poligono.getPoints();
                    var ruta = new java.awt.geom.Path2D.Double();
                    ruta.moveTo(puntos.get(0), puntos.get(1));
                    for (int n = 2; n < puntos.size(); n += 2) ruta.lineTo(puntos.get(n), puntos.get(n + 1));
                    g.fill(ruta);
                } else if (figura instanceof javafx.scene.shape.Circle circulo) {
                    double r = circulo.getRadius();
                    g.fill(new java.awt.geom.Ellipse2D.Double(circulo.getCenterX() - r,
                            circulo.getCenterY() - r, 2 * r, 2 * r));
                }
            }
        } finally {
            g.dispose();
        }
        return imagen;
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
        fields.put("ficha.location", MapaEsquematico.ubicacion(c, i));
        fields.put("anuario.col.place", bool(c.muggle, i));
        fields.put("ficha.family", bullets(c.familia));
        fields.put("ficha.jobs", bullets(c.puestos));
        fields.put("ficha.titles", bullets(c.titulos));
        fields.put("ficha.description", c.descripcion);
        fields.put("ficha.review", c.resena);
        fields.put("pdf.id", c.slug);
        fields.put("ficha.updated", FichaFormat.updated(c.actualizadoEn));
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
            if (error instanceof com.dm2.anuario.desktop.api.ApiException apiError && apiError.sesionCaducada()) {
                throw apiError;
            }
            // Un retrato que no llega no debe impedir el informe: la ficha sale sin foto.
            return null;
        }
    }

    /**
     * Criterio de la selección: las casas o patrónus aplicados si explican exactamente lo marcado;
     * en otro caso, selección manual.
     *
     * @param marked personajes elegidos
     * @param rows índice completo sobre el que actúan los atajos
     * @param applied atajos usados: descripción traducida y a quién marca cada uno
     */
    static String criterion(Collection<Character> marked, List<Character> rows,
                            Map<String, Predicate<Character>> applied, I18n i) {
        Set<Character> chosen = new HashSet<>(marked);
        Set<Character> covered = new HashSet<>();
        List<String> labels = new ArrayList<>();
        applied.forEach((label, matches) -> {
            List<Character> group = rows.stream().filter(matches).toList();
            if (!group.isEmpty() && chosen.containsAll(group)) {
                covered.addAll(group);
                labels.add(label);
            }
        });
        return !labels.isEmpty() && covered.equals(chosen)
                ? String.join("  ·  ", labels) : i.t("report.criteria.manual", chosen.size());
    }

    /** Nombres que Windows reserva para dispositivos, con o sin extensión. */
    private static final Pattern RESERVED = Pattern.compile("(?i)(CON|PRN|AUX|NUL|(COM|LPT)[0-9¹²³])( *\\..*)?");

    /** Deja margen para la carpeta y la extensión incluso con alfabetos de tres bytes. */
    private static final int MAX_NAME_BYTES = 180;

    /** Nombre de archivo propuesto para una ficha, sin caracteres que el sistema no admite. */
    static String fileName(String name, I18n i18n) {
        String text = name == null || name.isBlank() ? i18n.t("report.ficha") : name;
        String clean = text.replaceAll("[\\\\/:*?\"<>|\\p{Cc}\\p{Cf}]", " ").replaceAll("\\s+", " ").trim();
        clean = limit(clean).replaceAll("^[. ]+|[. ]+$", "");
        if (clean.isEmpty()) {
            clean = i18n.t("report.ficha");
        }
        if (RESERVED.matcher(clean).matches()) {
            clean = "_" + clean;
        }
        return clean + ".pdf";
    }

    /** Recorta por bytes UTF-8 sin partir un carácter. */
    private static String limit(String name) {
        int bytes = 0;
        int end = 0;
        while (end < name.length()) {
            int point = name.codePointAt(end);
            bytes += new String(java.lang.Character.toChars(point)).getBytes(StandardCharsets.UTF_8).length;
            if (bytes > MAX_NAME_BYTES) {
                break;
            }
            end += java.lang.Character.charCount(point);
        }
        return name.substring(0, end);
    }

    /**
     * Añade «.pdf» si se escribió un nombre sin extensión. El diálogo no pudo avisar de ese
     * nombre, así que si ya existe se numera en vez de sobrescribirlo.
     */
    static Path pdfPath(Path chosen) {
        String name = chosen.getFileName().toString();
        if (name.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            return chosen;
        }
        Path target = chosen.resolveSibling(name + ".pdf");
        for (int copy = 2; Files.exists(target); copy++) {
            target = chosen.resolveSibling(name + " (" + copy + ").pdf");
        }
        return target;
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
