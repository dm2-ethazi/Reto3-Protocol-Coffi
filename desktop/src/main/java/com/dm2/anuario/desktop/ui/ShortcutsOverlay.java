package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.i18n.I18n;
import javafx.animation.PauseTransition;
import javafx.beans.value.ChangeListener;
import javafx.collections.ListChangeListener;
import javafx.event.Event;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Popup;
import javafx.stage.Window;
import javafx.util.Duration;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Capa de atajos: al pulsar Alt sola se muestra, encima de la ventana activa, la lista completa de
 * combinaciones con el mismo contenido y estilo que la pantalla de Ayuda.
 *
 * <p>Se abre al mantener Alt y se cierra al soltarla, con Esc o pulsando fuera de la lista. Para
 * no dispararse con Alt+F4, Alt+Tab ni Alt+letra, la capa espera unos milisegundos: si entre la
 * pulsación y la espera llega otra tecla, no se abre.</p>
 *
 * <p>Se instala una vez y escucha todas las ventanas, incluidas las que se crean después (Ajustes,
 * diálogos y la ventana del vídeo a pantalla completa).</p>
 */
public final class ShortcutsOverlay {

    /** Espera antes de abrir: da tiempo a teclear un mnemónico (Alt+letra) sin que aparezca. */
    private static final Duration HOLD = Duration.millis(600);

    /** Ventanas ya escuchadas: cada escena recibe sus filtros una sola vez. */
    private static final Set<Scene> ATTACHED =
            Collections.newSetFromMap(new IdentityHashMap<>());

    /** Ancho máximo de la lista y margen que deja alrededor. */
    private static final double PANEL_WIDTH = 600;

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

    /** Alt sola prepara la capa; otra tecla con Alt la descarta; Esc la cierra. */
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

    /** Al soltar Alt se cierra la capa; una pulsación rápida no llega a abrirla. */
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

    /** Abre la capa sobre la ventana de la escena que recibió la tecla. */
    private static void show(Scene scene) {
        Window owner = scene.getWindow();
        if (owner == null || isShowing()) {
            return;
        }
        Popup popup = new Popup();
        popup.setAutoFix(false);
        popup.setAutoHide(true);
        popup.setHideOnEscape(true);
        popup.getContent().add(buildLayer(i18n, owner.getWidth(), owner.getHeight()));
        popup.show(owner, owner.getX(), owner.getY());
        layer = popup;

        // Si la ventana deja el foco (otra aplicación, otro diálogo), la capa se va.
        focusListener = (observable, old, focused) -> {
            if (!focused) {
                hide();
            }
        };
        owner.focusedProperty().addListener(focusListener);
    }

    /** Cierra la capa y deja de escuchar el foco de su ventana. */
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

    /** ¿Hay capa a la vista? */
    private static boolean isShowing() {
        return layer != null && layer.isShowing();
    }

    /**
     * Capa con el fondo suave y la lista centrada; se separa del popup para poder dibujarla en las
     * comprobaciones sin abrir ventanas.
     *
     * @param width  ancho de la ventana que queda detrás
     * @param height alto de la ventana que queda detrás
     */
    static StackPane buildLayer(I18n bundle, double width, double height) {
        VBox list = new VBox(18, Shortcuts.sections(bundle).toArray(javafx.scene.Node[]::new));
        ScrollPane scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setMaxHeight(Math.max(220, height * 0.72));
        scroll.getStyleClass().add("shortcuts-scroll");

        Label title = new Label(bundle.t("shortcuts.header"));
        title.getStyleClass().add("page-title");
        Label hint = new Label(bundle.t("shortcuts.overlayHint"));
        hint.getStyleClass().add("muted");
        VBox heading = new VBox(2, title, hint);

        VBox panel = new VBox(12, heading, scroll);
        panel.getStyleClass().add("shortcuts-panel");
        panel.setMaxWidth(PANEL_WIDTH);
        panel.setPrefWidth(Math.min(PANEL_WIDTH, Math.max(380, width - 140)));
        panel.setAlignment(Pos.TOP_LEFT);
        panel.setPadding(new Insets(22, 24, 20, 24));
        panel.setOnMousePressed(Event::consume);

        StackPane dim = new StackPane(panel);
        dim.getStyleClass().add("shortcuts-layer");
        dim.setPrefSize(width, height);
        dim.setMinSize(width, height);
        dim.setPadding(new Insets(24));
        dim.setOnMousePressed(event -> hide());
        return dim;
    }

}
