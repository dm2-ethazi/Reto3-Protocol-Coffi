package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.model.Character;
import javafx.fxml.FXML;
import javafx.scene.AccessibleRole;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

import java.util.ArrayDeque;
import java.util.Deque;

/** Ventana principal: navegación lateral, contenido y barra de estado. */
public final class ShellController extends BaseController implements Navigator {

    @FXML private BorderPane root;
    @FXML private StackPane content;
    @FXML private Label brandLabel;
    @FXML private Label brandSubLabel;
    @FXML private Label screenTitle;
    @FXML private Label apiLabel;
    @FXML private Label statusLabel;
    @FXML private Label versionLabel;
    @FXML private Button navAnuario;
    @FXML private Button navCapas;
    @FXML private Button navAjustes;
    @FXML private Button helpButton;
    @FXML private Button aboutButton;

    /** Pila de rutas visitadas para el botón Atrás. */
    private final Deque<Route> history = new ArrayDeque<>();

    /** Carga FXML e inyecta dependencias en los controladores de cada pantalla. */
    private ViewLoader loader;

    /** Ruta que se está mostrando; empieza en el Anuario. */
    private Route current = Route.anuario();

    /** Controlador de la pantalla actual; se usa para refrescar o lanzar consultas. */
    private Object currentController;

    /** Los atajos de teclado se instalan una sola vez por escena. */
    private boolean shortcutsInstalled;

    @FXML
    /** Prepara navegación, textos y la pantalla inicial (Anuario). */
    private void initialize() {
        loader = new ViewLoader(api, i18n, config, this);
        Ui.icon(navAnuario, "book");
        Ui.icon(navCapas, "layers");
        Ui.icon(navAjustes, "settings");
        Ui.icon(helpButton, "help");
        Ui.icon(aboutButton, "info");
        applyTexts();
        root.sceneProperty().addListener((observable, oldScene, scene) -> {
            if (scene != null) {
                installShortcuts(scene);
            }
        });
        render(Route.anuario());
    }

    /** Al abrir la ventana, el foco arranca en el menú lateral para poder navegar con teclado. */
    public void focusInitial() {
        navAnuario.requestFocus();
    }

    @FXML
    /** Anuario: al venir del menú se descarta el historial. */
    private void openAnuario() {
        history.clear();
        render(Route.anuario());
    }

    @FXML
    /** Capas: al venir del menú se descarta el historial. */
    private void openCapas() {
        history.clear();
        render(Route.capas());
    }

    @FXML
    /** Ajustes: al venir del menú se descarta el historial. */
    private void openAjustes() {
        history.clear();
        render(Route.ajustes());
    }

    @Override
    /** Navegación por destino; las pantallas con dato se abren con sus propios métodos. */
    public void show(Destination destination) {
        switch (destination) {
            case ANUARIO -> openAnuario();
            case CAPAS -> openCapas();
            case AJUSTES -> openAjustes();
            default -> render(current);
        }
    }

    @Override
    /** Ficha de lectura: guarda la ruta actual para que «Volver» funcione. */
    public void showFicha(String slug) {
        if (slug == null || slug.isBlank()) {
            return;
        }
        history.push(current);
        render(Route.ficha(slug));
    }

    @Override
    /** Editor de un personaje o alta ({@code null}); también apila la ruta actual. */
    public void showEditor(Character character) {
        history.push(current);
        render(Route.editor(character));
    }

    @Override
    /** Vuelve a la ruta anterior; desde el Anuario no hay atrás. */
    public void back() {
        if (current.destination() == Destination.ANUARIO) {
            return;
        }
        if (history.isEmpty()) {
            openAnuario();
        } else {
            render(history.pop());
        }
    }

    @Override
    /** Reaplica los textos tras cambiar de idioma, incluido el título de la ventana. */
    public void reloadI18n() {
        applyTexts();
        Stage stage = stage();
        if (stage != null) {
            stage.setTitle(i18n.t("app.title"));
        }
        render(current);
    }

    @Override
    /** Cambio de tema: solo se sustituyen las hojas de estilo de la escena. */
    public void themeChanged() {
        Theme.apply(root.getScene(), config.theme());
    }

    /**
     * Carga la vista de la ruta, avisa al controlador de con qué dato se abre y actualiza
     * cabecera y resaltado del menú.
     */
    private void render(Route route) {
        ViewLoader.Loaded loaded = loader.load(route.destination().fxml());
        currentController = loaded.controller();
        if (loaded.controller() instanceof RoutedScreen routed) {
            routed.onShown(route);
        }
        content.getChildren().setAll(loaded.root());
        content.setAccessibleText(i18n.t("a11y.content"));
        current = route;
        screenTitle.setText(i18n.t(route.destination().titleKey()));
        highlight(route.destination());
        statusLabel.setText(i18n.t("status.ready"));
    }

    /** Atajos de teclado del contrato §6.2; se instalan una sola vez por escena. */
    private void installShortcuts(Scene scene) {
        if (shortcutsInstalled) {
            return;
        }
        shortcutsInstalled = true;
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F5), () -> {
            if (currentController instanceof Refreshable refreshable) {
                refreshable.refresh();
            }
        });
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.N, KeyCombination.CONTROL_DOWN),
                () -> showEditor(null));
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.ESCAPE), this::back);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.DIGIT1, KeyCombination.CONTROL_DOWN),
                this::openAnuario);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.DIGIT2, KeyCombination.CONTROL_DOWN),
                this::openCapas);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.DIGIT3, KeyCombination.CONTROL_DOWN),
                this::openAjustes);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.COMMA, KeyCombination.CONTROL_DOWN),
                this::openAjustes);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.B, KeyCombination.CONTROL_DOWN),
                this::focusSearch);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.E, KeyCombination.CONTROL_DOWN),
                this::editCurrent);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.S, KeyCombination.CONTROL_DOWN),
                this::saveCurrent);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.ENTER, KeyCombination.CONTROL_DOWN),
                this::runCurrentQuery);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F1), this::showShortcuts);
    }

    /** Ctrl+B: lleva el foco al buscador del Anuario (si es la pantalla actual). */
    private void focusSearch() {
        if (currentController instanceof AnuarioController anuario) {
            anuario.focusSearch();
        }
    }

    /** Ctrl+E: edita lo seleccionado, ya sea desde la ficha o desde la tabla. */
    private void editCurrent() {
        if (currentController instanceof FichaController ficha) {
            ficha.editCharacter();
        } else if (currentController instanceof AnuarioController anuario) {
            anuario.editSelected();
        }
    }

    /** Ctrl+S: guarda el formulario si la pantalla actual es el editor. */
    private void saveCurrent() {
        if (currentController instanceof EditorController editor) {
            editor.save();
        }
    }

    /** Ctrl+Enter: lanza la consulta Q1–Q6 cuando se está en Capas. */
    private void runCurrentQuery() {
        if (currentController instanceof CapasController capas) {
            capas.runQuery();
        }
    }

    /** Ayuda de atajos de teclado en un diálogo de un solo botón. */
    @FXML
    private void showShortcuts() {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.initOwner(stage());
        alert.setTitle(i18n.t("shortcuts.title"));
        alert.setHeaderText(i18n.t("shortcuts.header"));
        alert.setResizable(true);

        Label body = new Label(i18n.t("shortcuts.list"));
        body.setWrapText(true);
        body.setMaxWidth(520);
        body.setAccessibleRole(AccessibleRole.TEXT);
        alert.getDialogPane().setContent(body);
        alert.getDialogPane().getButtonTypes().setAll(
                new ButtonType(i18n.t("action.close"), ButtonBar.ButtonData.OK_DONE));
        Ui.prepare(alert);
        alert.showAndWait();
    }

    /** Traduce todo lo estático del shell y deja los textos accesibles al día. */
    private void applyTexts() {
        brandLabel.setText(i18n.t("app.brand"));
        brandSubLabel.setText(i18n.t("app.brandSub"));
        versionLabel.setText(i18n.t("app.version"));
        navAnuario.setText(i18n.t("nav.anuario"));
        navCapas.setText(i18n.t("nav.capas"));
        navAjustes.setText(i18n.t("nav.ajustes"));
        apiLabel.setText(config.normalizedBaseUrl());
        apiLabel.setAccessibleText(i18n.t("status.api") + ": " + config.normalizedBaseUrl());
        screenTitle.setText(i18n.t(current.destination().titleKey()));
        statusLabel.setText(i18n.t("status.ready"));

        navAnuario.setAccessibleText(i18n.t("nav.anuario") + " (Ctrl+1)");
        navCapas.setAccessibleText(i18n.t("nav.capas") + " (Ctrl+2)");
        navAjustes.setAccessibleText(i18n.t("nav.ajustes") + " (Ctrl+3)");
        Ui.tooltip(navAnuario, i18n, "tip.navAnuario");
        Ui.tooltip(navCapas, i18n, "tip.navCapas");
        Ui.tooltip(navAjustes, i18n, "tip.navAjustes");
        Ui.accessible(helpButton, i18n.t("a11y.help"));
        Ui.tooltip(helpButton, i18n, "tip.help");
        Ui.accessible(aboutButton, i18n.t("about.header"));
        Ui.tooltip(aboutButton, i18n, "tip.about");
        statusLabel.setAccessibleRole(AccessibleRole.TEXT);
        root.setAccessibleText(i18n.t("app.title"));
        content.setAccessibleText(i18n.t("a11y.content"));
    }

    /** Acerca de: quién hace la aplicación, con qué tecnología y en qué versión. */
    @FXML
    private void showAbout() {
        Ui.info(i18n, stage(), i18n.t("about.header"), i18n.t("about.body", i18n.t("app.version")));
    }

    /** Marca en el menú la pantalla activa; el resto pierde la marca. */
    private void highlight(Destination destination) {
        style(navAnuario, destination == Destination.ANUARIO);
        style(navCapas, destination == Destination.CAPAS);
        style(navAjustes, destination == Destination.AJUSTES);
    }

    /** Añade o quita la clase CSS «selected» de un botón del menú. */
    private static void style(Button button, boolean selected) {
        button.getStyleClass().remove("selected");
        if (selected) {
            button.getStyleClass().add("selected");
            button.setAccessibleHelp(button.getAccessibleText());
        }
    }

    /** Ventana de la escena, o {@code null} si la vista aún no está montada. */
    private Stage stage() {
        return root.getScene() != null && root.getScene().getWindow() instanceof Stage stage ? stage : null;
    }
}
