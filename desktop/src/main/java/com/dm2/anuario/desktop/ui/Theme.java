package com.dm2.anuario.desktop.ui;

import javafx.scene.Scene;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;

/**
 * Tema claro (pergamino) u oscuro (tinta) sobre el mismo CSS (contrato §7.1), con el foco visible
 * y el ajuste de movimiento reducido (§7.2).
 */
public final class Theme {

    /** Tema activo, para que los diálogos usen la misma hoja que la ventana. */
    private static String current = "light";

    /** Familia de la interfaz para un idioma CJK, si está disponible. */
    private static String cjkFamily;

    /** Sin transiciones ni indicadores animados. */
    private static boolean reduceMotion;

    /** Utilidad estática: no se instancia. */
    private Theme() {
    }

    /** Guarda el ajuste de accesibilidad que se aplica a todas las ventanas. */
    public static void configure(boolean reduce) {
        reduceMotion = reduce;
    }

    /** Selecciona la familia de la interfaz antes de crear las escenas. */
    public static void configureLanguage(String language) {
        cjkFamily = Fonts.cjkFamily(language);
    }

    /** ¿Pidió el usuario reducir el movimiento? */
    public static boolean reduceMotion() {
        return reduceMotion;
    }

    /** Hojas de estilo del tema: la base, la oscura si toca, el foco y los ajustes. */
    public static List<String> sheets(String theme) {
        List<String> sheets = new ArrayList<>();
        sheets.add(url("/css/anuario.css"));
        boolean dark = "dark".equalsIgnoreCase(theme);
        if (dark) {
            sheets.add(url("/css/dark.css"));
        }
        sheets.add(url("/css/a11y.css"));
        String extra = overrides();
        if (!extra.isEmpty()) {
            sheets.add("data:text/css;charset=utf-8;base64,"
                    + Base64.getEncoder().encodeToString(extra.getBytes(StandardCharsets.UTF_8)));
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
        A11y.install(scene);
    }

    /** Dirección de una hoja incluida en el JAR. */
    private static String url(String path) {
        return Objects.requireNonNull(Theme.class.getResource(path)).toExternalForm();
    }

    /** Hoja generada: familia CJK si toca y sin animaciones si se ha pedido. */
    private static String overrides() {
        StringBuilder css = new StringBuilder();
        if (cjkFamily != null) {
            css.append(".root, .dialog-pane, .confirm-root, .review-area, .ficha-cell-value, "
                    + "#reviewField, #queryDescription, .capas-notice, .capas-cell, "
                    + ".about-body .label, .help-action, .token-box .password-field .prompt-text, "
                    + ".password-row .password-field .prompt-text { -fx-font-family: \"")
                    .append(cjkFamily).append("\"; }\n");
        }
        if (reduceMotion) {
            css.append(".tab-pane { -fx-open-tab-animation: NONE; -fx-close-tab-animation: NONE; }\n");
        }
        return css.toString();
    }
}
