package com.dm2.anuario.desktop.ui;

import javafx.scene.text.Font;

import java.io.InputStream;
import java.util.List;

/** Registra la tipografía incrustada de la interfaz. */
public final class Fonts {

    /** Familia que usa el CSS; es el nombre interno de los ficheros cargados. */
    public static final String FAMILY = "Inter";

    /** Familia para toda la interfaz en japonés y chino. */
    private static final String CJK_FAMILY = "Noto Sans SC";

    /** Familia disponible en el idioma, con respaldo del sistema. */
    static String cjkFamily(String language) {
        List<String> candidates = switch (language) {
            case "ja" -> List.of(CJK_FAMILY, "Yu Gothic UI", "Noto Sans CJK JP");
            case "zh" -> List.of(CJK_FAMILY, "Microsoft YaHei UI", "Noto Sans CJK SC");
            default -> List.of();
        };
        return candidates.stream().filter(Font.getFamilies()::contains).findFirst().orElse(null);
    }

    /** Tamaño de referencia al registrar cada cara; el CSS fija el tamaño real. */
    private static final double REGISTER_SIZE = 14;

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
        register("/fonts/NotoSansSC/", List.of("Regular", "Bold"));
        register("/fonts/inter/Inter-", List.of("Regular", "Medium", "SemiBold", "Bold"));
        register("/fonts/opensans/OpenSans-", List.of("Regular", "Italic", "SemiBold", "Bold"));
    }

    /** Registra cada variante y conserva la recuperación de JavaFX para glifos ausentes. */
    private static void register(String prefix, List<String> faces) {
        for (String face : faces) {
            String path = prefix + face + ".ttf";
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
