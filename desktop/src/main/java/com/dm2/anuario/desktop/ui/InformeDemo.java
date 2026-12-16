package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.i18n.I18n;
import com.dm2.anuario.desktop.model.Character;
import javafx.application.Platform;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.stage.Stage;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperPrintManager;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Prueba T-20 sin servidor. Con --lang=ja genera los casos 1 y 5 en japonés y --preview captura la escena. */
public final class InformeDemo {
    private static final Path DIR = Path.of("target", "informes-demo");

    /** Comprueba el vacío y exporta los tres tamaños reproducibles. */
    public static void main(String[] args) throws Exception {
        String lang = List.of(args).stream().filter(a -> a.startsWith("--lang="))
                .map(a -> a.substring(7)).findFirst().orElse("");
        I18n i = new I18n(lang.isBlank() ? "es" : lang);
        Path output = lang.isBlank() ? DIR : DIR.resolve(i.language());
        Files.createDirectories(output);
        try {
            InformePdf.fill(List.of(), i);
            throw new AssertionError(i.t("report.empty"));
        } catch (IllegalArgumentException expected) {
            System.out.println(expected.getMessage());
        }
        for (int size : lang.isBlank() ? List.of(1, 5, 200) : List.of(1, 5)) {
            var rows = new ArrayList<InformePdf.Entry>();
            for (int n = 0; n < size; n++) rows.add(sample(n, size));
            var print = InformePdf.fill(rows, i);
            String base = "informe-" + size;
            Files.write(output.resolve(base + ".pdf"), InformePdf.export(print));
            ImageIO.write((BufferedImage) JasperPrintManager.printPageToImage(print, 0, 1.5f),
                    "png", output.resolve(base + ".png").toFile());
            System.out.println(base + " / " + print.getPages().size());
            if (size == (lang.isBlank() ? 200 : 5) && List.of(args).contains("--preview")) Platform.startup(() -> capture(i, print, output));
        }
    }

    /** Genera personas ficticias con varias varitas, texto largo y alguna foto ausente. */
    private static InformePdf.Entry sample(int n, int size) {
        Character c = new Character();
        c.nombre = List.of("Alba Robles", "Bruno Vidal", "Clara Soler", "Diego Ríos", "Elena Alba").get(n % 5)
                + (size > 5 ? " " + (n + 1) : "");
        c.slug = "demo-" + n;
        c.nombreOriginal = c.nombre;
        c.alias.add("Luz de invierno");
        c.casa = List.of("Gryffindor", "Ravenclaw", "Slytherin", "Hufflepuff").get(n % (size == 5 ? 3 : 4));
        c.rol = Character.ROLES.get(n % 3);
        c.especie = "Humana";
        c.genero = "Femenino";
        c.patronus = List.of("Ciervo", "Liebre", "Gato").get(n % 3);
        c.varitas.addAll(List.of("Sauce · Fénix · 26 cm", "Roble · Dragón · 28 cm"));
        c.nombreLugar = "Edimburgo";
        c.latitud = 55.953;
        c.longitud = -3.189;
        c.muggle = true;
        c.familia.addAll(List.of("Julia Robles", "Lucas Soler"));
        c.titulos.add("Maestra de encantamientos");
        c.puestos.add("Responsable de la biblioteca");
        c.nacimiento = "1930-04-03";
        c.muerte = "2018-05-01";
        c.vivo = false;
        c.descripcion = "Especialista en manuscritos y mapas antiguos.";
        c.resena = "Durante sus viajes reunió una colección de atlas que hoy se conserva en la biblioteca. ".repeat(23)
                + "El último mapa se donó en abril.";
        c.actualizadoEn = "2026-03-20";
        int side = size == 1 ? 240 : 64;
        var portrait = new BufferedImage(side, side, BufferedImage.TYPE_INT_RGB);
        var g = portrait.createGraphics();
        g.scale(side / 100., side / 100.);
        g.setColor(new Color(0xE5D9C1));
        g.fillRect(0, 0, 100, 100);
        g.setColor(new Color(0x1E3B2F));
        g.fillOval(30, 13, 40, 45);
        g.fillOval(10, 62, 80, 90);
        g.dispose();
        return new InformePdf.Entry(c, n % 5 == 2 ? null : portrait);
    }

    /** Captura la ventana real cuando termina el primer renderizado. */
    private static void capture(I18n i, JasperPrint print, Path output) {
        Stage stage = VistaPreviaInforme.show(i, new Stage(), print, "demo.pdf");
        var scene = stage.getScene();
        var page = (ImageView) scene.lookup(".image-view");
        page.imageProperty().addListener((o, old, image) -> Platform.runLater(() -> {
            try {
                var shot = scene.snapshot(null);
                int w = (int) shot.getWidth(), h = (int) shot.getHeight();
                var result = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
                int[] pixels = new int[w * h];
                shot.getPixelReader().getPixels(0, 0, w, h, PixelFormat.getIntArgbInstance(), pixels, 0, w);
                result.setRGB(0, 0, w, h, pixels, 0, w);
                ImageIO.write(result, "png", output.resolve("vista-previa.png").toFile());
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            } finally {
                Platform.exit();
            }
        }));
    }
}
