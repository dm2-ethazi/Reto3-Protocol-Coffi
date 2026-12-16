package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.model.Character;
import javafx.fxml.FXML;
import javafx.scene.AccessibleRole;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.StackPane;
import javafx.stage.Modality;
import javafx.stage.Screen;
import javafx.stage.Stage;

import java.util.ArrayDeque;
import java.util.Deque;

/** Ventana principal: cabecera, contenido y barra de estado. */
public final class ShellController extends BaseController implements Navigator {

    @FXML private BorderPane root;
    @FXML private StackPane content;
    @FXML private Label brandLabel;
    @FXML private Label brandSubLabel;
    @FXML private Label statusLabel;
    @FXML private Label statusDot;
    @FXML private Button settingsButton;
    @FXML private Button helpButton;
    @FXML private Button aboutButton;
    @FXML private Button usersButton;
    @FXML private Button layersButton;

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

    /** Cierre de sesión; la conecta la aplicación al montar el shell. */
    private Runnable logoutAction;

    /** Estado de la conexión: {@code null} mientras no se ha comprobado. */
    private Boolean online;

    @FXML
    /** Prepara navegación y textos; la aplicación abre después la pantalla inicial. */
    private void initialize() {
        loader = new ViewLoader(api, i18n, config, this);
        Ui.icon(settingsButton, "settings");
        Ui.icon(helpButton, "help");
        Ui.icon(aboutButton, "info");
        Ui.icon(usersButton, "person");
        Ui.icon(layersButton, "layers");
        applyTexts();
        checkConnection();
        root.sceneProperty().addListener((observable, oldScene, scene) -> {
            if (scene != null) {
                installShortcuts(scene);
            }
        });
    }

    /** La aplicación conecta aquí el cierre de sesión. */
    public void setLogoutAction(Runnable logoutAction) {
        this.logoutAction = logoutAction;
    }

    @Override
    /** Cierra la sesión: es la única salida del shell y vuelve a la portada. */
    public void logout() {
        if (logoutAction != null) {
            logoutAction.run();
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

    @FXML
    /** Usuarios: solo para rol admin; al venir del menú se descarta el historial. */
    private void openUsuarios() {
        if (!"admin".equalsIgnoreCase(config.rol())) {
            return;
        }
        history.clear();
        render(Route.usuarios());
    }

    @FXML
    /** Capas: al venir del menú se descarta el historial. */
    private void openCapas() {
        history.clear();
        render(Route.capas());
    }

    @Override
    /** Navegación por destino; las pantallas con dato se abren con sus propios métodos. */
    public void show(Destination destination) {
        switch (destination) {
            case ANUARIO -> openAnuario();
            case AJUSTES -> openAjustes();
            case USUARIOS -> openUsuarios();
            case CAPAS -> openCapas();
            default -> render(current);
        }
    }

    @Override
    /**
     * Ficha de lectura. El editor nunca entra en el historial: al volver de él se sustituye la
     * ruta, así el botón de volver de la ficha lleva al Anuario y no al formulario.
     */
    public void showFicha(String slug) {
        if (slug == null || slug.isBlank()) {
            return;
        }
        if (current.destination() == Destination.EDITOR) {
            if (!history.isEmpty() && history.peek().destination() == Destination.FICHA
                    && slug.equals(history.peek().slug())) {
                history.pop();
            }
        } else {
            history.push(current);
        }
        render(Route.ficha(slug));
    }

    @Override
    /** Editor de un personaje o alta ({@code null}); también apila la ruta actual. */
    public void showEditor(Character character) {
        history.push(current);
        render(Route.editor(character));
    }

    @Override
    /** Vuelve a la ruta anterior; desde el Anuario no hay atrás y desde la ficha, siempre al Anuario. */
    public void back() {
        if (current.destination() == Destination.ANUARIO) {
            return;
        }
        if (current.destination() == Destination.FICHA) {
            openAnuario();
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
        boolean esAdmin = "admin".equalsIgnoreCase(config.rol());
        boolean enUsuarios = route.destination() == Destination.USUARIOS;
        usersButton.setVisible(esAdmin && !enUsuarios);
        usersButton.setManaged(esAdmin && !enUsuarios);
        boolean enCapas = route.destination() == Destination.CAPAS;
        layersButton.setVisible(!enCapas);
        layersButton.setManaged(!enCapas);
        paintStatus();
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
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.DIGIT3, KeyCombination.CONTROL_DOWN),
                this::openCapas);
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
        } else if (currentController instanceof CapasController capas) {
            capas.save();
        }
    }

    /** Ayuda de atajos: ventana propia con la misma cabecera que Acerca de; se cierra con la X o Escape. */
    @FXML
    private void showShortcuts() {
        ViewLoader.Loaded loaded = new ViewLoader(api, i18n, config, null).load("ayuda.fxml");
        AyudaController help = (AyudaController) loaded.controller();
        Scene helpScene = new Scene(loaded.root(), 640, 520);
        Theme.apply(helpScene, config.theme());

        Stage stage = new Stage();
        stage.initOwner(stage());
        stage.initModality(Modality.WINDOW_MODAL);
        stage.setTitle(i18n.t("shortcuts.title"));
        stage.setScene(helpScene);
        stage.setResizable(true);
        prepareModal(stage, loaded.root(), helpScene, 640);
        stage.show();
    }

    /** Traduce todo lo estático del shell y deja los textos accesibles al día. */
    private void applyTexts() {
        brandLabel.setText(i18n.t("app.brand"));
        brandSubLabel.setText(i18n.t("app.brandSub"));
        settingsButton.setText(i18n.t("home.settings"));
        usersButton.setText(i18n.t("home.users"));
        aboutButton.setText(i18n.t("action.about"));
        layersButton.setText(i18n.t("home.layers"));
        Ui.accessible(layersButton, i18n.t("home.layers"));
        Ui.tooltip(layersButton, i18n, "tip.navCapas");
        paintStatus();

        Ui.tooltip(settingsButton, i18n, "tip.navAjustes");
        Ui.accessible(settingsButton, i18n.t("home.settings"));
        Ui.accessible(usersButton, i18n.t("home.users"));
        Ui.accessible(helpButton, i18n.t("a11y.help"));
        Ui.tooltip(helpButton, i18n, "tip.help");
        Ui.accessible(aboutButton, i18n.t("about.header"));
        Ui.tooltip(aboutButton, i18n, "tip.about");
        statusLabel.setAccessibleRole(AccessibleRole.TEXT);
        root.setAccessibleText(i18n.t("app.title"));
        content.setAccessibleText(i18n.t("a11y.content"));
    }

    /** Acerca de: ventana propia con cabecera verde, autores, tecnología y versión; se cierra con la X o Escape. */
    @FXML
    private void showAbout() {
        ViewLoader.Loaded loaded = new ViewLoader(api, i18n, config, null).load("acerca.fxml");
        AcercaController about = (AcercaController) loaded.controller();
        Scene aboutScene = new Scene(loaded.root(), 640, 520);
        Theme.apply(aboutScene, config.theme());

        Stage stage = new Stage();
        stage.initOwner(stage());
        stage.initModality(Modality.WINDOW_MODAL);
        stage.setTitle(i18n.t("about.header"));
        stage.setScene(aboutScene);
        stage.setResizable(true);
        prepareModal(stage, loaded.root(), aboutScene, 640);
        stage.show();
    }

    /** Pregunta a /health y deja el punto de la barra de estado en verde o en rojo. */
    private void checkConnection() {
        Async.run(api::health, health -> {
            online = true;
            paintStatus();
        }, error -> {
            online = false;
            paintStatus();
        });
    }

    /** Punto y texto de la barra de estado: verde con conexión, rojo sin ella. */
    private void paintStatus() {
        statusDot.getStyleClass().removeAll("status-dot-ok", "status-dot-bad");
        if (online == null) {
            statusLabel.setText(i18n.t("status.ready"));
            return;
        }
        statusDot.getStyleClass().add(online ? "status-dot-ok" : "status-dot-bad");
        statusLabel.setText(i18n.t(online ? "status.connected" : "status.offline"));
    }

    /**
     * Ventana modal sin botón de cerrar: Escape la cierra y el mínimo se calcula con el contenido
     * ya maquetado, para que no aparezca la barra de desplazamiento.
     */
    private void prepareModal(Stage stage, Parent root, Scene scene, double width) {
        scene.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                stage.close();
            }
        });
        stage.setOnShown(event -> {
            double available = Screen.getPrimary().getVisualBounds().getHeight() * 0.92;
            double needed = Math.min(available, root.prefHeight(width) + 2);
            stage.setMinWidth(width);
            stage.setMinHeight(needed);
            if (stage.getHeight() < needed) {
                stage.setHeight(needed);
            }
        });
    }

    /** Ventana de la escena, o {@code null} si la vista aún no está montada. */
    private Stage stage() {
        return root.getScene() != null && root.getScene().getWindow() instanceof Stage stage ? stage : null;
    }
}
