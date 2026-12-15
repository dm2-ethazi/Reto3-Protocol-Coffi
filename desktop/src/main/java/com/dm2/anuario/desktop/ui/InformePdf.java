package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.i18n.I18n;
import com.dm2.anuario.desktop.model.Character;
import javafx.application.Platform;
import javafx.scene.image.Image;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritablePixelFormat;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.data.JRBeanCollectionDataSource;
import net.sf.jasperreports.engine.export.JRPdfExporter;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Informes del anuario en PDF con JasperReports.
 *
 * <p>Solo hay dos informes y los dos llevan lo que el usuario ha elegido: la ficha de un personaje
 * y los personajes de una casa o de un patrónus. Nunca se genera el anuario completo.</p>
 *
 * <p>El diseño vive en las plantillas de {@code /reports}: escudo, retrato, la paleta de la
 * aplicación y la letra Alegreya Sans. Todos los textos de la plantilla llegan traducidos desde
 * fuera, así que la plantilla no sabe de idiomas.</p>
 */
final class InformePdf {

    /** Plantilla de una ficha suelta. */
    private static final String PERSONAJE = "/reports/informe-personaje.jrxml";

    /** Plantilla de una casa o un patrónus: portada y una página por personaje. */
    private static final String GRUPO = "/reports/informe-grupo.jrxml";

    /** Clave del texto que se pone cuando un dato falta. */
    private static final String VACIO = "—";

    /** Plantillas compiladas: compilar cuesta y no cambian entre descargas. */
    private static final Map<String, JasperReport> TEMPLATES = new HashMap<>();

    /** Escudo ya dibujado en PNG: es igual en todos los informes. */
    private static byte[] escudo;

    /** Fondos y adornos ya dibujados en PNG; no cambian entre descargas. */
    private static byte[] fondo;
    private static byte[] cabeceraFicha;
    private static byte[] cabeceraGrupo;
    private static byte[] portada;

    /** Pastillas de casa ya dibujadas, por casa y tamaño. */
    private static final Map<String, byte[]> PASTILLAS = new HashMap<>();

    /**
     * Una ficha del informe, con los textos ya traducidos y el retrato listo para pintar. Es una
     * clase con métodos {@code get…} porque la plantilla lee las propiedades por reflexión.
     */
    public static final class Ficha {

        private final String nombre;
        private final String nombreOriginal;
        private final String casa;
        private final String especie;
        private final String genero;
        private final String rol;
        private final String patronus;
        private final String estado;
        private final String alias;
        private final String varita;
        private final String ubicacion;
        private final String nacimiento;
        private final String muerte;
        private final String familia;
        private final String puestos;
        private final String titulos;
        private final String resena;
        private final byte[] pastilla;
        private final byte[] pastillaGrupo;
        private final boolean casaOscura;
        private final boolean hayRetrato;
        private final byte[] retrato;

        private Ficha(String nombre, String nombreOriginal, String casa, String especie, String genero,
                      String rol, String patronus, String estado, String alias, String varita,
                      String ubicacion, String nacimiento, String muerte, String familia,
                      String puestos, String titulos, String resena, byte[] pastilla,
                      byte[] pastillaGrupo, boolean casaOscura, byte[] retrato) {
            this.nombre = nombre;
            this.nombreOriginal = nombreOriginal;
            this.casa = casa;
            this.especie = especie;
            this.genero = genero;
            this.rol = rol;
            this.patronus = patronus;
            this.estado = estado;
            this.alias = alias;
            this.varita = varita;
            this.ubicacion = ubicacion;
            this.nacimiento = nacimiento;
            this.muerte = muerte;
            this.familia = familia;
            this.puestos = puestos;
            this.titulos = titulos;
            this.resena = resena;
            this.pastilla = pastilla;
            this.pastillaGrupo = pastillaGrupo;
            this.casaOscura = casaOscura;
            this.hayRetrato = retrato != null;
            this.retrato = retrato;
        }

        /** Nombre que encabeza la ficha. */
        public String getNombre() {
            return nombre;
        }

        /** Nombre original; vacío si es el mismo o no hay, y entonces la línea no se pinta. */
        public String getNombreOriginal() {
            return nombreOriginal;
        }

        /** Casa traducida, o «sin casa». */
        public String getCasa() {
            return casa;
        }

        /** Especie, o una raya si falta. */
        public String getEspecie() {
            return especie;
        }

        /** Género en el idioma activo. */
        public String getGenero() {
            return genero;
        }

        /** Rol traducido, o «sin rol». */
        public String getRol() {
            return rol;
        }

        /** Patrónus en el idioma activo. */
        public String getPatronus() {
            return patronus;
        }

        /** «Vivo», «Fallecido» o «Desconocido». */
        public String getEstado() {
            return estado;
        }

        /** Alias separados por comas. */
        public String getAlias() {
            return alias;
        }

        /** Madera, núcleo y longitud de la varita. */
        public String getVarita() {
            return varita;
        }

        /** Nombre del lugar asociado. */
        public String getUbicacion() {
            return ubicacion;
        }

        /** Fecha de nacimiento. */
        public String getNacimiento() {
            return nacimiento;
        }

        /** Fecha de muerte. */
        public String getMuerte() {
            return muerte;
        }

        /** Familiares separados por comas. */
        public String getFamilia() {
            return familia;
        }

        /** Puestos ocupados. */
        public String getPuestos() {
            return puestos;
        }

        /** Títulos. */
        public String getTitulos() {
            return titulos;
        }

        /** Reseña, o el aviso de que no hay. */
        public String getResena() {
            return resena;
        }

        /** Fondo redondeado de la etiqueta de casa, del tamaño de la ficha suelta. */
        public byte[] getPastilla() {
            return pastilla;
        }

        /** Fondo redondeado de la etiqueta de casa, del tamaño de la página de grupo. */
        public byte[] getPastillaGrupo() {
            return pastillaGrupo;
        }

        /** ¿La casa lleva texto oscuro encima? Solo Hufflepuff, por su fondo claro. */
        public boolean getCasaOscura() {
            return casaOscura;
        }

        /** ¿Hay retrato que pintar? */
        public boolean getHayRetrato() {
            return hayRetrato;
        }

                /**
         * Retrato para la plantilla; {@code null} si no hay. Son bytes y no un flujo porque la
         * plantilla usa la misma imagen en varias páginas y un flujo solo se puede leer una vez.
         */
        public byte[] getRetrato() {
            return retrato;
        }
    }

    /** Utilidad estática: no se instancia. */
    private InformePdf() {
    }

    /**
     * Convierte una ficha de la aplicación en una ficha del informe: traduce los textos, cambia los
     * vacíos por una raya y comprueba que el retrato se puede leer.
     *
     * @param character ficha con los datos del servidor
     * @param i18n idioma activo
     * @param retrato bytes del retrato, o {@code null} si no tiene
     */
    static Ficha of(Character character, I18n i18n, byte[] retrato) {
        String original = character.nombreOriginal == null ? "" : character.nombreOriginal.trim();
        if (original.equalsIgnoreCase(character.nombre == null ? "" : character.nombre.trim())) {
            original = "";
        }
        return new Ficha(
                dash(character.nombre),
                original,
                i18n.house(character.casa),
                dash(character.especie),
                dash(genero(character.genero, i18n)),
                i18n.role(character.rol),
                dash(patronus(character.patronus, i18n)),
                estado(character.vivo, i18n),
                dash(join(character.alias)),
                dash(character.varitaTexto()),
                dash(character.nombreLugar),
                dash(character.nacimiento),
                dash(character.muerte),
                dash(join(character.familia)),
                dash(join(character.puestos)),
                dash(join(character.titulos)),
                dash(character.resena),
                pastilla(character.casa, 112, 21),
                pastilla(character.casa, 100, 19),
                "hufflepuff".equalsIgnoreCase(character.casa == null ? "" : character.casa),
                imagen(retrato));
    }

    /** Textos fijos de la plantilla, todos en el idioma activo. */
    static Map<String, Object> labels(I18n i18n) {
        Map<String, Object> labels = new LinkedHashMap<>();
        labels.put("datos", i18n.t("ficha.data"));
        labels.put("nombreOriginal", i18n.t("ficha.originalName"));
        labels.put("casa", i18n.t("anuario.col.house"));
        labels.put("especie", i18n.t("ficha.species"));
        labels.put("genero", i18n.t("ficha.gender"));
        labels.put("rol", i18n.t("anuario.col.role"));
        labels.put("patronus", i18n.t("ficha.patronus"));
        labels.put("estado", i18n.t("anuario.col.vital"));
        labels.put("alias", i18n.t("ficha.alias"));
        labels.put("varita", i18n.t("ficha.wand"));
        labels.put("ubicacion", i18n.t("ficha.location"));
        labels.put("nacimiento", i18n.t("ficha.birth"));
        labels.put("muerte", i18n.t("ficha.death"));
        labels.put("familia", i18n.t("ficha.family"));
        labels.put("puestos", i18n.t("ficha.jobs"));
        labels.put("titulos", i18n.t("ficha.titles"));
        labels.put("resena", i18n.t("ficha.review"));
        labels.put("sinRetrato", i18n.t("ficha.noPortrait"));
        labels.put("sinResena", i18n.t("ficha.noReview"));
        labels.put("campo", i18n.t("ficha.col.field"));
        labels.put("valor", i18n.t("ficha.col.value"));
        labels.put("app", i18n.t("app.title"));
        labels.put("ficha", i18n.t("report.ficha"));
        return labels;
    }

    /** Informe de una sola ficha, en una página. */
    static byte[] personaje(Ficha ficha, I18n i18n) {
        Map<String, Object> parameters = parameters(i18n);
        return export(PERSONAJE, parameters, List.of(ficha));
    }

    /**
     * Informe de los personajes de una casa o de un patrónus: portada con lo elegido y después una
     * página por personaje.
     *
     * @param fichas personajes ya filtrados, en el orden en que se quieren las páginas
     * @param titulo nombre del tipo de informe («Casa», «Patrónus»)
     * @param valor lo elegido («Gryffindor», «Ciervo»)
     */
    static byte[] grupo(List<Ficha> fichas, I18n i18n, String titulo, String valor, String generado,
                        String cabecera) {
        Map<String, Object> parameters = parameters(i18n);
        parameters.put("PORTADA_TITULO", titulo);
        parameters.put("PORTADA_VALOR", valor);
        parameters.put("PORTADA_CONTEO", fichas.size() == 1
                ? i18n.t("report.totalOne") : i18n.t("report.total", fichas.size()));
        parameters.put("PORTADA_FECHA", i18n.t("report.subtitle", generado));
        parameters.put("CABECERA_TEXTO", cabecera);
        return export(GRUPO, parameters, fichas);
    }

    /** Bytes del retrato de un personaje, o {@code null} si no tiene o no se puede leer. */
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

    /** Parámetros comunes a las dos plantillas. */
    private static Map<String, Object> parameters(I18n i18n) {
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("ETIQUETAS", labels(i18n));
        parameters.put("ESCUDO", escudoPng());
        parameters.put("PIE", i18n.t("report.footer"));
        parameters.put("FONDO", fondoPng());
        parameters.put("CABECERA", cabeceraPng(true));
        parameters.put("CABECERA_GRUPO", cabeceraPng(false));
        parameters.put("PORTADA", portadaPng());
        return parameters;
    }

    /** Rellena la plantilla con las fichas y devuelve los bytes del PDF. */
    private static byte[] export(String template, Map<String, Object> parameters, List<Ficha> fichas) {
        try {
            JasperPrint print = JasperFillManager.fillReport(template(template), parameters,
                    new JRBeanCollectionDataSource(new ArrayList<>(fichas)));
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            JRPdfExporter exporter = new JRPdfExporter();
            exporter.setExporterInput(new SimpleExporterInput(print));
            exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(output));
            exporter.exportReport();
            return output.toByteArray();
        } catch (JRException exception) {
            throw new IllegalStateException("No se puede generar el informe", exception);
        }
    }

    /** Plantilla compilada, compilándola la primera vez. */
    private static synchronized JasperReport template(String path) throws JRException {
        JasperReport report = TEMPLATES.get(path);
        if (report == null) {
            InputStream source = InformePdf.class.getResourceAsStream(path);
            if (source == null) {
                throw new JRException("No se encuentra la plantilla del informe");
            }
            report = JasperCompileManager.compileReport(source);
            TEMPLATES.put(path, report);
        }
        return report;
    }

    /** Escudo en PNG, dibujado una sola vez desde el SVG de la aplicación. */
    private static synchronized byte[] escudoPng() {
        if (escudo != null) {
            return escudo;
        }
        Runnable draw = () -> escudo = toPng(Svg.raster(Svg.load("/img/escudo.svg"), 300));
        if (Platform.isFxApplicationThread()) {
            draw.run();
        } else {
            CountDownLatch done = new CountDownLatch(1);
            Platform.runLater(() -> {
                try {
                    draw.run();
                } finally {
                    done.countDown();
                }
            });
            try {
                done.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
        if (escudo == null) {
            throw new IllegalStateException("No se puede dibujar el escudo del informe");
        }
        return escudo;
    }

    /** Convierte una imagen de JavaFX en un PNG, que es lo que entiende el informe. */
    private static byte[] toPng(Image image) {
        int width = (int) image.getWidth();
        int height = (int) image.getHeight();
        BufferedImage buffered = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        PixelReader reader = image.getPixelReader();
        WritablePixelFormat<IntBuffer> format = PixelFormat.getIntArgbInstance();
        int[] pixels = new int[width * height];
        reader.getPixels(0, 0, width, height, format, pixels, 0, width);
        // El escudo se dibuja sobre blanco: ese blanco pasa a transparente para que se vea
        // directamente sobre la cabecera verde y sobre el panel de la portada.
        for (int index = 0; index < pixels.length; index++) {
            int color = pixels[index];
            int red = (color >> 16) & 0xFF;
            int green = (color >> 8) & 0xFF;
            int blue = color & 0xFF;
            if (red >= 244 && green >= 244 && blue >= 244) {
                pixels[index] = color & 0x00FFFFFF;
            }
        }
        buffered.setRGB(0, 0, width, height, pixels, 0, width);
        return encode(buffered);
    }

    /** Escribe una imagen como PNG en memoria. */
    private static byte[] encode(BufferedImage image) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", output);
        } catch (IOException error) {
            throw new IllegalStateException("No se puede preparar una imagen del informe", error);
        }
        return output.toByteArray();
    }

    /** Fondo de página: pergamino claro arriba y más tostado abajo. */
    private static synchronized byte[] fondoPng() {
        if (fondo != null) {
            return fondo;
        }
        BufferedImage image = new BufferedImage(595, 842, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setPaint(new GradientPaint(0, 0, new Color(0xF7F1E3), 0, 842, new Color(0xE4D6B8)));
        g.fillRect(0, 0, 595, 842);
        g.dispose();
        fondo = encode(image);
        return fondo;
    }

    /** Banda verde de la cabecera, con un filete dorado abajo. */
    private static synchronized byte[] cabeceraPng(boolean ficha) {
        byte[] cached = ficha ? cabeceraFicha : cabeceraGrupo;
        if (cached != null) {
            return cached;
        }
        int width = 595;
        int height = ficha ? 124 : 92;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setPaint(new GradientPaint(0, 0, new Color(0x264C3B), width, height, new Color(0x193227)));
        g.fillRect(0, 0, width, height);
        g.setColor(new Color(0xB08D57));
        g.fillRect(0, height - 2, width, 2);
        g.dispose();
        cached = encode(image);
        if (ficha) {
            cabeceraFicha = cached;
        } else {
            cabeceraGrupo = cached;
        }
        return cached;
    }

    /** Panel verde redondeado de la portada, con filete dorado interior. */
    private static synchronized byte[] portadaPng() {
        if (portada != null) {
            return portada;
        }
        int width = 499;
        int height = 530;
        int radius = 26;
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(0x264C3B), width, height, new Color(0x193227)));
        g.fill(new RoundRectangle2D.Float(0, 0, width, height, radius, radius));
        g.setColor(new Color(0xB08D57));
        g.setStroke(new java.awt.BasicStroke(1.2f));
        g.draw(new RoundRectangle2D.Float(10, 10, width - 20, height - 20, radius - 8, radius - 8));
        g.dispose();
        portada = encode(image);
        return portada;
    }

    /** Pastilla redondeada con el color de la casa; gris cálido si no hay casa. */
    private static byte[] pastilla(String casa, int width, int height) {
        String raw = casa == null ? "" : casa.toLowerCase(Locale.ROOT);
        String key = raw + ":" + width + "x" + height;
        synchronized (PASTILLAS) {
            byte[] cached = PASTILLAS.get(key);
            if (cached != null) {
                return cached;
            }
        }
        Color color = switch (raw) {
            case "gryffindor" -> new Color(0x7F0909);
            case "slytherin" -> new Color(0x1A472A);
            case "ravenclaw" -> new Color(0x0E1A40);
            case "hufflepuff" -> new Color(0xECB939);
            default -> new Color(0x6B6252);
        };
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(color);
        g.fill(new RoundRectangle2D.Float(0, 0, width, height, height, height));
        g.dispose();
        byte[] bytes = encode(image);
        synchronized (PASTILLAS) {
            PASTILLAS.put(key, bytes);
        }
        return bytes;
    }

    /** Un retrato que no se puede leer se queda fuera; la plantilla pone el aviso. */
    private static byte[] imagen(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        try {
            if (ImageIO.read(new ByteArrayInputStream(bytes)) == null) {
                return null;
            }
        } catch (IOException error) {
            return null;
        }
        return bytes;
    }

    /** Género en el idioma activo; un texto que no nombra hombre ni mujer se queda como está. */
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
    private static String patronus(String raw, I18n i18n) {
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

    /** Estado vital en el idioma activo. */
    private static String estado(Boolean vivo, I18n i18n) {
        return vivo == null ? i18n.t("ficha.unknown") : i18n.t(vivo ? "ficha.alive" : "ficha.dead");
    }

    /** Lista para la ficha, separada por comas; vacía si no hay valores. */
    private static String join(List<String> values) {
        return values == null || values.isEmpty() ? "" : String.join(", ", values);
    }

    /** Un dato que falta se ve como una raya, nunca como un hueco. */
    private static String dash(String value) {
        return value == null || value.isBlank() ? VACIO : value.trim();
    }
}
