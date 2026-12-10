package com.dm2.anuario.desktop.ui;

import javafx.scene.Scene;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Tema claro (pergamino) u oscuro (tinta) sobre el mismo CSS (contrato §7.1). */
public final class Theme {

    /** Tema activo, para que los diálogos usen la misma hoja que la ventana. */
    private static String current = "light";

    /** Utilidad estática: no se instancia. */
    private Theme() {
    }

    /** Hojas de estilo del tema indicado: la base y, si toca, la oscura encima. */
    public static List<String> sheets(String theme) {
        List<String> sheets = new ArrayList<>();
        sheets.add(Objects.requireNonNull(Theme.class.getResource("/css/anuario.css")).toExternalForm());
        if ("dark".equalsIgnoreCase(theme)) {
            sheets.add(Objects.requireNonNull(Theme.class.getResource("/css/dark.css")).toExternalForm());
        }
        return sheets;
    }

    /** Hojas del tema activo; las usan los diálogos para no parecer los de JavaFX. */
    public static List<String> sheets() {
        return sheets(current);
    }

    /** Indica si el tema activo es el oscuro. */
    public static boolean isDark() {
        return "dark".equalsIgnoreCase(current);
    }

    /**
     * Aplica el tema: la hoja base siempre y, encima, la oscura. Cambiar de tema es solo
     * cambiar la lista de hojas, sin reconstruir la escena.
     */
    public static void apply(Scene scene, String theme) {
        if (scene == null) {
            return;
        }
        current = "dark".equalsIgnoreCase(theme) ? "dark" : "light";
        scene.getStylesheets().setAll(sheets(current));
    }
}
