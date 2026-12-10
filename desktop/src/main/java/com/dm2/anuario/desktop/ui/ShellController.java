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

/** Ventana principal: cabecera, contenido y barra de estado. */
public final class ShellController extends BaseController implements Navigator {

    @FXML private BorderPane root;
    @FXML private StackPane content;
    @FXML private Label brandLabel;
    @FXML private Label brandSubLabel;
    @FXML private Label apiLabel;
    @FXML private Label statusLabel;
    @FXML private Button homeButton;
    @FXML private Button settingsButton;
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

    /** Vuelta a la portada; la conecta la aplicación al montar el shell. */
    private Runnable homeAction;

    @FXML
    /** Prepara navegación y textos; la aplicación abre después la pantalla inicial. */
    private void initialize() {
        loader = new ViewLoader(api, i18n, config, this);
        Ui.icon(settingsButton, "settings");
        Ui.icon(homeButton, "home");
        Ui.icon(helpButton, "help");
        Ui.icon(aboutButton, "info");
        applyTexts();
        root.sceneProperty().addListener((observable, oldScene, scene) -> {
            if (scene != null) {
                installShortcuts(scene);
            }
        });
    }

    /** La aplicación conecta aquí la vuelta a la portada. */
    public void setHomeAction(Runnable homeAction) {
        this.homeAction = homeAction;
    }

    @FXML
    /** Vuelve a la portada desde cualquier pantalla del shell. */
    private void openHome() {
        if (homeAction != null) {
            homeAction.run();
        }
    }

    /** Al abrir la ventana, el foco arranca en la pantalla que se está mostrando. */
    public void focusInitial() {
        if (currentController instanceof AnuarioController anuario) {
            anuario.focusSearch();
        } else {
            settingsButton.requestFocus();
        }
    }

    @FXML
    /** Anuario: al venir del menú se descarta el historial. */
    private void openAnuario() {
        history.clear();
        render(Route.anuario());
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
        boolean enAjustes = route.destination() == Destination.AJUSTES;
        settingsButton.setVisible(!enAjustes);
        settingsButton.setManaged(!enAjustes);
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
                this::openAjustes);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.COMMA, KeyCombination.CONTROL_DOWN),
                this::openAjustes);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.B, KeyCombination.CONTROL_DOWN),
                this::focusSearch);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.E, KeyCombination.CONTROL_DOWN),
                this::editCurrent);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.S, KeyCombination.CONTROL_DOWN),
                this::saveCurrent);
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
        settingsButton.setText(i18n.t("home.settings"));
        aboutButton.setText(i18n.t("action.about"));
        apiLabel.setText(config.normalizedBaseUrl());
        apiLabel.setAccessibleText(i18n.t("status.api") + ": " + config.normalizedBaseUrl());
        statusLabel.setText(i18n.t("status.ready"));

        Ui.tooltip(settingsButton, i18n, "tip.navAjustes");
        Ui.accessible(settingsButton, i18n.t("home.settings"));
        Ui.tooltip(homeButton, i18n, "tip.home");
        Ui.accessible(homeButton, i18n.t("tip.home"));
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
        Ui.info(i18n, stage(), i18n.t("about.header"), i18n.t("about.body"));
    }

    /** Ventana de la escena, o {@code null} si la vista aún no está montada. */
    private Stage stage() {
        return root.getScene() != null && root.getScene().getWindow() instanceof Stage stage ? stage : null;
    }
}
