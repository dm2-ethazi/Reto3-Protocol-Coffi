package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiException;
import com.dm2.anuario.desktop.i18n.I18n;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

/**
 * Línea de estado de una sección: indicador de carga, resultado o error. Siempre lleva icono y
 * texto, así el significado no depende del color.
 */
public final class Aviso extends HBox {

    /** Texto del aviso. */
    private final Label text = new Label();

    /** Hueco del icono o del indicador de carga. */
    private final HBox mark = new HBox();

    /** Nace oculto: no ocupa sitio hasta que hay algo que decir. */
    public Aviso() {
        super(8);
        setAlignment(Pos.CENTER_LEFT);
        getStyleClass().add("aviso");
        text.setWrapText(true);
        text.setMinHeight(Region.USE_PREF_SIZE);
        text.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(text, Priority.ALWAYS);
        mark.setAlignment(Pos.CENTER);
        getChildren().addAll(mark, text);
        clear();
    }

    /** Oculta el aviso. */
    public void clear() {
        setVisible(false);
        setManaged(false);
    }

    /** Petición en curso. */
    public void busy(String message) {
        if (Theme.reduceMotion()) {
            paint(Icons.of("refresh", 15), message, false);
            return;
        }
        ProgressIndicator spinner = new ProgressIndicator();
        spinner.setPrefSize(18, 18);
        spinner.setMaxSize(18, 18);
        paint(spinner, message, false);
    }

    /** Resultado correcto. */
    public void ok(String message) {
        paint(Icons.of("check", 15), message, false);
    }

    /** Información neutra. */
    public void info(String message) {
        paint(Icons.of("info", 15), message, false);
    }

    /** Error ya traducido. */
    public void fail(String message) {
        paint(Icons.of("error", 15), message, true);
    }

    /** Error del servidor traducido por su {@code code}. */
    public void error(I18n i18n, Throwable throwable) {
        fail(describe(i18n, throwable));
    }

    /** ¿El servidor no publica esa ruta? (distinto de un personaje o documento que no existe). */
    static boolean missingRoute(ApiException failure) {
        return switch (failure.code()) {
            case "NOT_FOUND", "METHOD_NOT_ALLOWED", "HTTP_404", "HTTP_405" -> true;
            default -> false;
        };
    }

    /** Texto de un error: la traducción del código, el detalle del servidor y el propio código. */
    static String describe(I18n i18n, Throwable throwable) {
        if (!(throwable instanceof ApiException failure)) {
            return i18n.t("error.UNKNOWN");
        }
        if (missingRoute(failure)) {
            return i18n.t("capas.error.noRoute") + " (" + failure.code() + ")";
        }
        if ("NETWORK_ERROR".equals(failure.code())) {
            return i18n.error(failure.code()) + ". " + i18n.t("error.networkHint");
        }
        StringBuilder message = new StringBuilder(i18n.error(failure.code()));
        if (failure.getMessage() != null && !failure.getMessage().isBlank()) {
            message.append(". ").append(failure.getMessage());
        }
        message.append(" (").append(failure.code());
        if (failure.requestId() != null && !failure.requestId().isBlank()) {
            message.append(" · ").append(failure.requestId());
        }
        return message.append(')').toString();
    }

    /** Cambia icono y texto y muestra la línea. */
    private void paint(Node icon, String message, boolean error) {
        mark.getChildren().setAll(icon);
        text.setText(message);
        getStyleClass().remove("aviso-error");
        if (error) {
            getStyleClass().add("aviso-error");
        }
        setVisible(true);
        setManaged(true);
        A11y.announce(this, message);
    }
}
