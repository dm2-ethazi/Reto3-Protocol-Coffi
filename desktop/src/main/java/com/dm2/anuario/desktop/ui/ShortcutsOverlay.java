package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.i18n.I18n;
import javafx.animation.PauseTransition;
import javafx.beans.value.ChangeListener;
import javafx.collections.ListChangeListener;
import javafx.geometry.Bounds;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.Pane;
import javafx.stage.Popup;
import javafx.stage.Window;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Ribbon Tips: al pulsar Alt se muestra la combinación de teclas justo encima del botón o campo
 * que la usa, como las KeyTips de Office. No abre una ventana de ayuda: son etiquetas pequeñas
 * colocadas sobre los controles de la ventana activa.
 *
 * <p>Se abre al mantener Alt y se cierra al soltarla, con Esc o al perder el foco la ventana.
 * Para no dispararse con Alt+F4, Alt+Tab ni Alt+letra, espera unos milisegundos: si entre la
 * pulsación y la espera llega otra tecla, no se abre.</p>
 *
 * <p>Se instala una vez y escucha todas las ventanas, incluidas las que se crean después (Ajustes,
 * diálogos y la ventana del informe).</p>
 */
public final class ShortcutsOverlay {

    /** Espera antes de abrir: da tiempo a teclear un mnemónico (Alt+letra) sin que aparezca. */
    private static final Duration HOLD = Duration.millis(600);

    /** Ventanas ya escuchadas: cada escena recibe sus filtros una sola vez. */
    private static final Set<Scene> ATTACHED =
            Collections.newSetFromMap(new IdentityHashMap<>());

    /** Combinación que se dibuja sobre un control; el selector es el id o la clase del nodo. */
    private record Tip(String selector, String[] keys) {
    }

    /**
     * Controles con atajo y la combinación que se les muestra encima. El mismo selector puede
     * aparecer en varias pantallas (por ejemplo, un campo de búsqueda con Ctrl+B).
     */
    private static final List<Tip> TIPS = List.of(
            // Shell y portada
            new Tip("#settingsButton", new String[]{"Ctrl", "2"}),
            new Tip("#layersButton", new String[]{"Ctrl", "3"}),
            new Tip("#backupsButton", new String[]{"Ctrl", "4"}),
            new Tip("#helpButton", new String[]{"F1"}),
            new Tip("#loginButton", new String[]{"Enter"}),
            new Tip("#userField", new String[]{"Enter"}),
            new Tip("#passwordField", new String[]{"Enter"}),
            new Tip("#passwordVisible", new String[]{"Enter"}),
            // Anuario
            new Tip("#searchField", new String[]{"Ctrl", "B"}),
            new Tip("#searchField", new String[]{"Enter"}),
            new Tip("#table", new String[]{"Enter"}),
            new Tip("#table", new String[]{"Ctrl", "E"}),
            new Tip("#table", new String[]{"Shift", "F10"}),
            new Tip("#newButton", new String[]{"Ctrl", "N"}),
            new Tip("#refreshButton", new String[]{"F5"}),
            // Ficha, editor, capas y usuarios
            new Tip("#backButton", new String[]{"Esc"}),
            new Tip("#editButton", new String[]{"Ctrl", "E"}),
            new Tip("#saveButton", new String[]{"Ctrl", "S"}),
            new Tip("#cancelButton", new String[]{"Esc"}),
            new Tip("#runButton", new String[]{"Ctrl", "Enter"}),
            new Tip("#viewButton", new String[]{"F5"}),
            new Tip("#importRefreshButton", new String[]{"F5"}),
            new Tip("#importIdField", new String[]{"Enter"}),
            new Tip("#queryParam-texto", new String[]{"Enter"}),
            new Tip("#queryParam-slug", new String[]{"Enter"}),
            // Informe y vista previa
            new Tip("#reportList", new String[]{"Space"}),
            new Tip("#fullscreenClose", new String[]{"Esc"}),
            new Tip("#preview-prev", new String[]{"PgUp"}),
            new Tip("#preview-next", new String[]{"PgDn"}),
            new Tip("#preview-out", new String[]{"Ctrl", "-"}),
            new Tip("#preview-in", new String[]{"Ctrl", "+"}),
            new Tip("#preview-fit", new String[]{"Ctrl", "0"}),
            new Tip("#preview-print", new String[]{"Ctrl", "P"}),
            new Tip("#preview-save", new String[]{"Ctrl", "S"}));

    /** Textos del idioma activo; es el mismo objeto que cambia Ajustes en caliente. */
    private static I18n i18n;

    /** Espera en curso de la pulsación de Alt. */
    private static PauseTransition hold;

    /** Capa abierta; {@code null} si no hay ninguna. */
    private static Popup layer;

    /** Alt está pulsada. */
    private static boolean altDown;

    /** Con Alt pulsada llegó otra tecla: esta pulsación no cuenta. */
    private static boolean otherKey;

    /** Aviso de pérdida de foco de la ventana que tiene la capa. */
    private static ChangeListener<Boolean> focusListener;

    /** La instalación se hace una sola vez. */
    private static boolean installed;

    /** Utilidad estática: no se instancia. */
    private ShortcutsOverlay() {
    }

    /**
     * Empieza a escuchar Alt en todas las ventanas, las que ya existen y las que se abran después.
     *
     * @param bundle textos del idioma activo, que se leen al abrir la capa
     */
    public static void install(I18n bundle) {
        i18n = bundle;
        if (installed) {
            return;
        }
        installed = true;
        Window.getWindows().forEach(ShortcutsOverlay::watch);
        Window.getWindows().addListener((ListChangeListener<Window>) change -> {
            while (change.next()) {
                for (Window window : change.getAddedSubList()) {
                    watch(window);
                }
            }
        });
    }

    /** Escucha la escena de una ventana, ahora o cuando la tenga. */
    private static void watch(Window window) {
        // Al volver a la ventana se olvida cualquier Alt a medias de la visita anterior.
        window.focusedProperty().addListener((observable, old, focused) -> {
            if (focused) {
                altDown = false;
                otherKey = false;
            }
        });
        if (window.getScene() != null) {
            attach(window.getScene());
        }
        window.sceneProperty().addListener((observable, old, scene) -> {
            if (scene != null) {
                attach(scene);
            }
        });
    }

    /** Filtros de teclado de una escena; no se repiten si ya estaban puestos. */
    private static void attach(Scene scene) {
        if (!ATTACHED.add(scene)) {
            return;
        }
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> pressed(scene, event));
        scene.addEventFilter(KeyEvent.KEY_RELEASED, event -> released(event));
    }

    /** Alt sola prepara las etiquetas; otra tecla con Alt las descarta; Esc las cierra. */
    private static void pressed(Scene scene, KeyEvent event) {
        if (event.getCode() == KeyCode.ALT) {
            if (!altDown) {
                altDown = true;
                otherKey = false;
                schedule(scene);
            }
            return;
        }
        if (altDown) {
            otherKey = true;
            cancel();
        }
        if (event.getCode() == KeyCode.ESCAPE && isShowing()) {
            hide();
            event.consume();
        }
    }

    /** Al soltar Alt se cierran las etiquetas; una pulsación rápida no llega a abrirlas. */
    private static void released(KeyEvent event) {
        if (event.getCode() != KeyCode.ALT) {
            return;
        }
        boolean showing = isShowing();
        altDown = false;
        cancel();
        if (showing) {
            hide();
        }
    }

    /** Espera lo justo para distinguir «Alt sola» de «Alt + otra tecla». */
    private static void schedule(Scene scene) {
        cancel();
        hold = new PauseTransition(HOLD);
        hold.setOnFinished(event -> {
            hold = null;
            if (altDown && !otherKey) {
                show(scene);
            }
        });
        hold.play();
    }

    /** Detiene la espera pendiente, si la hay. */
    private static void cancel() {
        if (hold != null) {
            hold.stop();
            hold = null;
        }
    }

    /** Abre las etiquetas sobre la ventana de la escena que recibió la tecla. */
    private static void show(Scene scene) {
        Window owner = scene.getWindow();
        if (owner == null || isShowing()) {
            return;
        }
        Pane tips = buildTips(scene, i18n);
        if (tips.getChildren().isEmpty()) {
            return;
        }
        // Origen de la escena en pantalla: el nodo raíz está en (0, 0) de la escena.
        Point2D origin = scene.getRoot() != null
                ? scene.getRoot().localToScreen(0, 0) : new Point2D(owner.getX(), owner.getY());
        if (origin == null) {
            return;
        }
        Popup popup = new Popup();
        popup.setAutoFix(false);
        popup.setAutoHide(true);
        popup.setHideOnEscape(false);
        popup.getContent().add(tips);
        popup.show(owner, origin.getX(), origin.getY());
        layer = popup;

        // Si la ventana deja el foco (otra aplicación, otro diálogo), las etiquetas se van.
        focusListener = (observable, old, focused) -> {
            if (!focused) {
                hide();
            }
        };
        owner.focusedProperty().addListener(focusListener);
    }

    /** Cierra las etiquetas y deja de escuchar el foco de su ventana. */
    private static void hide() {
        altDown = false;
        otherKey = false;
        if (layer != null) {
            Popup current = layer;
            layer = null;
            if (current.isShowing()) {
                Window owner = current.getOwnerWindow();
                if (owner != null && focusListener != null) {
                    owner.focusedProperty().removeListener(focusListener);
                }
                current.hide();
            }
        }
        focusListener = null;
    }

    /** ¿Hay etiquetas a la vista? */
    private static boolean isShowing() {
        return layer != null && layer.isShowing();
    }

    /**
     * Capa transparente con una etiqueta por control con atajo, colocada justo encima de él (o
     * debajo si no cabe arriba). Se separa del popup para poder dibujarla en las comprobaciones.
     *
     * @param scene  ventana activa cuyos controles se marcan
     * @param bundle textos del idioma activo
     */
    static Pane buildTips(Scene scene, I18n bundle) {
        double width = Math.max(1, scene.getWidth());
        double height = Math.max(1, scene.getHeight());
        Pane canvas = new Pane();
        canvas.getStyleClass().add("keytip-layer");
        canvas.setPrefSize(width, height);
        canvas.setMinSize(width, height);
        canvas.setMaxSize(width, height);
        canvas.setMouseTransparent(true);

        // Cada control puede tener varias combinaciones: se muestran juntas en una etiqueta.
        Map<Node, List<String>> combos = new LinkedHashMap<>();
        for (Tip tip : TIPS) {
            // El botón de Ajustes de la portada no tiene Ctrl+2: ese atajo solo existe en el shell.
            if (tip.selector().equals("#settingsButton") && scene.lookup("#layersButton") == null) {
                continue;
            }
            Node node = scene.lookup(tip.selector());
            if (boundsOf(node, scene, width, height) == null) {
                continue;
            }
            addCombo(combos, node, combo(bundle, tip.keys()));
        }
        // Botones por defecto y de cancelar de diálogos y formularios: Enter y Esc.
        if (scene.getRoot() != null) {
            for (Node node : scene.getRoot().lookupAll(".button")) {
                if (node instanceof Button button && boundsOf(button, scene, width, height) != null) {
                    if (button.isDefaultButton()) {
                        addCombo(combos, button, "Enter");
                    }
                    if (button.isCancelButton()) {
                        addCombo(combos, button, bundle.t("shortcuts.key.esc"));
                    }
                }
            }
        }
        for (Map.Entry<Node, List<String>> entry : combos.entrySet()) {
            Node node = entry.getKey();
            Bounds bounds = boundsOf(node, scene, width, height);
            if (bounds == null) {
                continue;
            }
            Label badge = new Label(String.join(" · ", entry.getValue()));
            badge.getStyleClass().add("keytip");
            badge.setMouseTransparent(true);
            badge.setStyle("-fx-background-color: #B08D57; -fx-text-fill: #14211B;"
                    + " -fx-font-weight: bold; -fx-font-size: 12px; -fx-padding: 3 8 3 8;"
                    + " -fx-background-radius: 6; -fx-border-radius: 6;"
                    + " -fx-border-color: #1E3B2F; -fx-border-width: 1;"
                    + " -fx-effect: dropshadow(gaussian, rgba(0, 0, 0, 0.35), 6, 0.2, 0, 2);");
            badge.applyCss();
            double badgeWidth = badge.prefWidth(-1);
            double badgeHeight = badge.prefHeight(badgeWidth);
            double x = bounds.getMinX() + (bounds.getWidth() - badgeWidth) / 2;
            double y = bounds.getMinY() - badgeHeight - 4;
            if (y < 4) {
                y = bounds.getMaxY() + 4;
            }
            if (y + badgeHeight > height - 4) {
                y = Math.max(4, Math.min(height - badgeHeight - 4, bounds.getMinY() + 4));
            }
            x = Math.max(4, Math.min(width - badgeWidth - 4, x));
            badge.setLayoutX(x);
            badge.setLayoutY(y);
            canvas.getChildren().add(badge);
        }
        return canvas;
    }

    /** Coordenadas del control dentro de la escena, o {@code null} si no se puede marcar. */
    private static Bounds boundsOf(Node node, Scene scene, double width, double height) {
        if (node == null || node.getScene() != scene || !node.isVisible()) {
            return null;
        }
        Bounds bounds = node.localToScene(node.getBoundsInLocal());
        if (bounds.getWidth() < 1 || bounds.getHeight() < 1) {
            return null;
        }
        // Control fuera de la parte visible (por ejemplo, una pestaña oculta o con scroll).
        if (bounds.getMaxX() < 0 || bounds.getMinX() > width
                || bounds.getMaxY() < 0 || bounds.getMinY() > height) {
            return null;
        }
        return bounds;
    }

    /** Suma una combinación a un control sin repetirla. */
    private static void addCombo(Map<Node, List<String>> combos, Node node, String text) {
        List<String> list = combos.computeIfAbsent(node, key -> new ArrayList<>());
        if (!list.contains(text)) {
            list.add(text);
        }
    }

    /** Texto de la etiqueta: las teclas del atajo unidas con «+». */
    private static String combo(I18n bundle, String[] keys) {
        StringBuilder text = new StringBuilder();
        for (int index = 0; index < keys.length; index++) {
            if (index > 0) {
                text.append('+');
            }
            String key = keys[index];
            String bundleKey = "shortcuts.key." + key.toLowerCase(Locale.ROOT);
            text.append(bundle.bundle().containsKey(bundleKey) ? bundle.t(bundleKey) : key);
        }
        return text.toString();
    }

}
