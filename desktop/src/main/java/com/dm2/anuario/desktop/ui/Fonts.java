package com.dm2.anuario.desktop.ui;

import javafx.scene.text.Font;

import java.io.InputStream;
import java.util.List;

/**
 * Tipografía de la aplicación: Alegreya Sans, incrustada en los recursos.
 *
 * <p>Las variantes se cargan desde {@code /fonts} al arrancar, así que la aplicación no depende de
 * las fuentes instaladas en el ordenador. La familia se define una sola vez en el CSS; si un
 * carácter no existe en la fuente (chino, japonés), JavaFX lo saca de las fuentes del sistema.</p>
 */
public final class Fonts {

    /** Familia que usa el CSS; es el nombre interno de los ficheros cargados. */
    public static final String FAMILY = "Alegreya Sans";

    /** Tamaño de referencia al registrar cada cara; el CSS fija el tamaño real. */
    private static final double REGISTER_SIZE = 14;

    /** Variantes incrustadas: redonda, media, negrita y sus cursivas. */
    private static final List<String> FACES =
            List.of("Regular", "Medium", "Bold", "Italic", "BoldItalic");

    /** Hay fuentes cargadas: no se repite el trabajo. */
    private static boolean loaded;

    /** Utilidad estática: no se instancia. */
    private Fonts() {
    }

    /** Carga todas las variantes una sola vez; llamarlo dos veces no hace nada. */
    public static void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        for (String face : FACES) {
            String path = "/fonts/AlegreyaSans-" + face + ".ttf";
            try (InputStream stream = Fonts.class.getResourceAsStream(path)) {
                if (stream != null) {
                    Font.loadFont(stream, REGISTER_SIZE);
                }
            } catch (Exception ignored) {
                // Sin la fuente incrustada, el CSS recurre a las del sistema.
            }
        }
    }
}
