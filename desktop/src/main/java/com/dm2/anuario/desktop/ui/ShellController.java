package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.model.Character;
import javafx.fxml.FXML;
import javafx.scene.Scene;
import javafx.scene.control.Button;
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
    @FXML private Label shortcutHint;
    @FXML private Label versionLabel;
    @FXML private Button navAnuario;
    @FXML private Button navCapas;
    @FXML private Button navAjustes;

    private final Deque<Route> history = new ArrayDeque<>();
    private ViewLoader loader;
    private Route current = Route.anuario();
    private Object currentController;

    @FXML
    private void initialize() {
        loader = new ViewLoader(api, i18n, config, this);
        applyTexts();
        root.sceneProperty().addListener((observable, oldScene, scene) -> {
            if (scene != null) {
                installShortcuts(scene);
            }
        });
        render(Route.anuario());
    }

    public void focusInitial() {
        navAnuario.requestFocus();
    }

    @FXML
    private void openAnuario() {
        history.clear();
        render(Route.anuario());
    }

    @FXML
    private void openCapas() {
        history.clear();
        render(Route.capas());
    }

    @FXML
    private void openAjustes() {
        history.clear();
        render(Route.ajustes());
    }

    @Override
    public void show(Destination destination) {
        switch (destination) {
            case ANUARIO -> openAnuario();
            case CAPAS -> openCapas();
            case AJUSTES -> openAjustes();
            default -> render(current);
        }
    }

    @Override
    public void showFicha(String slug) {
        if (slug == null || slug.isBlank()) {
            return;
        }
        history.push(current);
        render(Route.ficha(slug));
    }

    @Override
    public void showEditor(Character character) {
        history.push(current);
        render(Route.editor(character));
    }

    @Override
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
    public void reloadI18n() {
        applyTexts();
        Stage stage = stage();
        if (stage != null) {
            stage.setTitle(i18n.t("app.title"));
        }
        render(current);
    }

    @Override
    public void themeChanged() {
        Theme.apply(root.getScene(), config.theme());
    }

    private void render(Route route) {
        ViewLoader.Loaded loaded = loader.load(route.destination().fxml());
        currentController = loaded.controller();
        if (loaded.controller() instanceof RoutedScreen routed) {
            routed.onShown(route);
        }
        content.getChildren().setAll(loaded.root());
        current = route;
        screenTitle.setText(i18n.t(route.destination().titleKey()));
        highlight(route.destination());
        statusLabel.setText(i18n.t("status.ready"));
    }

    private void installShortcuts(Scene scene) {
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
    }

    private void applyTexts() {
        brandLabel.setText(i18n.t("app.brand"));
        brandSubLabel.setText(i18n.t("app.brandSub"));
        versionLabel.setText(i18n.t("app.version"));
        navAnuario.setText(i18n.t("nav.anuario"));
        navCapas.setText(i18n.t("nav.capas"));
        navAjustes.setText(i18n.t("nav.ajustes"));
        shortcutHint.setText(i18n.t("status.shortcuts"));
        apiLabel.setText(config.normalizedBaseUrl());
        apiLabel.setAccessibleText(i18n.t("status.api") + ": " + config.normalizedBaseUrl());
        screenTitle.setText(i18n.t(current.destination().titleKey()));
        statusLabel.setText(i18n.t("status.ready"));
    }

    private void highlight(Destination destination) {
        style(navAnuario, destination == Destination.ANUARIO);
        style(navCapas, destination == Destination.CAPAS);
        style(navAjustes, destination == Destination.AJUSTES);
    }

    private static void style(Button button, boolean selected) {
        button.getStyleClass().remove("selected");
        if (selected) {
            button.getStyleClass().add("selected");
        }
    }

    private Stage stage() {
        return root.getScene() != null && root.getScene().getWindow() instanceof Stage stage ? stage : null;
    }
}
