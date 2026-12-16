package com.dm2.anuario.desktop.ui;

import javafx.scene.Scene;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tema claro (pergamino) u oscuro (tinta) sobre el mismo CSS (contrato §7.1), con el foco visible
 * y los ajustes de tamaño de letra y movimiento reducido (§7.2).
 */
public final class Theme {

    /** Regla CSS: selector y cuerpo. */
    private static final Pattern RULE = Pattern.compile("([^{}]+)\\{([^}]*)\\}");

    /** Tamaño de letra declarado en píxeles. */
    private static final Pattern FONT = Pattern.compile("-fx-font-size:\\s*([0-9.]+)px");

    /** Tema activo, para que los diálogos usen la misma hoja que la ventana. */
    private static String current = "light";

    /** Familia de la interfaz para un idioma CJK, si está disponible. */
    private static String cjkFamily;

    /** Tamaño de letra en tanto por ciento. */
    private static int textScale = 100;

    /** Sin transiciones ni indicadores animados. */
    private static boolean reduceMotion;

    /** Utilidad estática: no se instancia. */
    private Theme() {
    }

    /** Guarda los ajustes de accesibilidad que se aplican a todas las ventanas. */
    public static void configure(int scale, boolean reduce) {
        textScale = scale;
        reduceMotion = reduce;
    }

    /** Selecciona la familia de la interfaz antes de crear las escenas. */
    public static void configureLanguage(String language) {
        cjkFamily = Fonts.cjkFamily(language);
    }

    /** Tamaño de letra en tanto por ciento. */
    static int textScale() {
        return textScale;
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

    /**
     * Hoja generada: repite cada regla con tamaño de letra multiplicado por la escala, porque los
     * tamaños en píxeles no siguen al de la raíz, y quita las animaciones si se ha pedido.
     */
    private static String overrides() {
        StringBuilder css = new StringBuilder();
        if (cjkFamily != null) {
            css.append(".root, .dialog-pane, .confirm-root, .review-area, .ficha-cell-value, "
                    + "#reviewField, #queryDescription, .capas-notice, .capas-cell, "
                    + ".about-body .label, .help-action, .token-box .password-field .prompt-text, "
                    + ".password-row .password-field .prompt-text { -fx-font-family: \"")
                    .append(cjkFamily).append("\"; }\n");
        }
        if (textScale != 100) {
            Matcher rule = RULE.matcher(baseCss());
            while (rule.find()) {
                Matcher font = FONT.matcher(rule.group(2));
                if (font.find()) {
                    double size = Double.parseDouble(font.group(1)) * textScale / 100;
                    css.append(rule.group(1).strip()).append(" { -fx-font-size: ")
                            .append(String.format(Locale.ROOT, "%.2f", size)).append("px; }\n");
                }
            }
        }
        if (reduceMotion) {
            css.append(".tab-pane { -fx-open-tab-animation: NONE; -fx-close-tab-animation: NONE; }\n");
        }
        return css.toString();
    }

    /** Hoja base sin comentarios. */
    private static String baseCss() {
        try (InputStream in = Theme.class.getResourceAsStream("/css/anuario.css")) {
            return new String(Objects.requireNonNull(in).readAllBytes(), StandardCharsets.UTF_8)
                    .replaceAll("(?s)/\\*.*?\\*/", "");
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
