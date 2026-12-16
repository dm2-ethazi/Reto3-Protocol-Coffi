package com.dm2.anuario.desktop;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.config.AppConfig;
import com.dm2.anuario.desktop.i18n.I18n;
import com.dm2.anuario.desktop.log.RegistroCliente;
import com.dm2.anuario.desktop.ui.AjustesController;
import com.dm2.anuario.desktop.ui.Destination;
import com.dm2.anuario.desktop.ui.Fonts;
import com.dm2.anuario.desktop.ui.InicioController;
import com.dm2.anuario.desktop.ui.ShellController;
import com.dm2.anuario.desktop.ui.ShortcutsOverlay;
import com.dm2.anuario.desktop.ui.Theme;
import com.dm2.anuario.desktop.ui.Ui;
import com.dm2.anuario.desktop.ui.ViewLoader;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.StackPane;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.WindowEvent;

/** Arranque del cliente de escritorio: configuración local, idioma, API, portada y shell. */
public final class App extends Application {

    /** Ancho mínimo del pliego/contrato: 1024 × 700 (§6.2). La ventana no se aplasta por debajo. */
    private static final double MIN_WIDTH = 1024;

    /** Alto mínimo del pliego/contrato (§6.2). */
    private static final double MIN_HEIGHT = 700;

    /** Configuración local: URL de la API, token, idioma y tema. */
    private AppConfig config;

    /** Bundle de textos del idioma activo. */
    private I18n i18n;

    /** Cliente HTTP que consume el contrato de la API. */
    private ApiClient api;

    /** Escena única: la portada y el shell se turnan como raíz. */
    private Scene scene;

    /** Ventana principal; es la dueña de los ajustes y del «Acerca de». */
    private Stage primaryStage;

    /** Ajustes abiertos desde la portada; solo hay uno a la vez. */
    private Stage settingsStage;

    /** Hay una sesión abierta: el login ya no se puede recuperar sin «Cerrar sesión». */
    private boolean loggedIn;

    /** Monta configuración, idioma, cliente, portada y escena, y muestra la ventana principal. */
    @Override
    public void start(Stage stage) {
        primaryStage = stage;
        // La fuente va incrustada: se registra antes de montar ninguna pantalla.
        Fonts.load();
        config = new AppConfig();
        RegistroCliente registro = RegistroCliente.instalar(config);
        // El log en fichero se suma a la salida de error de siempre: si el log no se pudo abrir,
        // la traza sigue llegando a la consola y no se pierde ningún fallo.
        Thread.UncaughtExceptionHandler previo = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            RegistroCliente.errorNoCapturado(thread, error);
            if (previo != null) {
                previo.uncaughtException(thread, error);
            } else {
                error.printStackTrace();
            }
        });
        if (registro != null) {
            registro.registrarArranque();
        }
        i18n = new I18n(config.language());
        Theme.configureLanguage(i18n.language());
        api = new ApiClient(config);
        // Alt sola muestra los atajos en cualquier ventana, también en las que se abran después.
        ShortcutsOverlay.install(i18n);
        Theme.configure(config.textScale(), config.reduceMotion());

        scene = new Scene(new StackPane(), 1280, 820);
        Theme.apply(scene, config.theme());

        stage.setScene(scene);
        stage.setMinWidth(MIN_WIDTH);
        stage.setMinHeight(MIN_HEIGHT);
        stage.setResizable(true);
        stage.setTitle(i18n.t("app.title"));
        applyIcon(stage);
        stage.addEventHandler(WindowEvent.WINDOW_SHOWN, event -> updateMinimum());
        showLogin();
        stage.show();
    }

    /** Portada: login con usuario y contraseña y acceso a los ajustes antes de entrar. */
    private void showLogin() {
        loggedIn = false;
        ViewLoader.Loaded loaded = new ViewLoader(api, i18n, config, null).load("inicio.fxml");
        InicioController inicio = (InicioController) loaded.controller();
        inicio.setOnLogin(() -> showShell(Destination.ANUARIO));
        inicio.setOnSettings(this::showLoginSettings);
        scene.setRoot(loaded.root());
        updateMinimum();
        Platform.runLater(inicio::focusInitial);
    }

    /** Cierra la sesión local, la guarda y vuelve al login. */
    private void logout() {
        config.cerrarSesion();
        try {
            config.save();
        } catch (java.io.IOException ignored) {
            // La sesión en memoria ya está cerrada; el login se muestra igualmente.
        }
        showLogin();
    }

    /** Sustituye el login por el shell y abre la pantalla pedida. */
    private void showShell(Destination destination) {
        loggedIn = true;
        ViewLoader.Loaded loaded = new ViewLoader(api, i18n, config, null).load("shell.fxml");
        ShellController shell = (ShellController) loaded.controller();
        shell.setLogoutAction(this::logout);
        shell.setOnLayoutChanged(this::updateMinimum);
        scene.setRoot(loaded.root());
        shell.show(destination);
        Platform.runLater(shell::focusInitial);
    }

    /**
     * Ajustes desde la portada: ventana pequeña y modal, solo con idioma y tema. Al cerrarla, el
     * login se vuelve a montar con el idioma y el tema elegidos.
     */
    private void showLoginSettings() {
        if (settingsStage != null && settingsStage.isShowing()) {
            settingsStage.toFront();
            return;
        }
        ViewLoader.Loaded loaded = new ViewLoader(api, i18n, config, null).load("ajustes.fxml");
        AjustesController ajustes = (AjustesController) loaded.controller();
        ajustes.setStandalone(true);

        Scene settingsScene = new Scene(loaded.root(), 840, 560);
        Theme.apply(settingsScene, config.theme());
        ajustes.paintWindow();

        Stage stage = new Stage();
        stage.initOwner(primaryStage);
        stage.initModality(Modality.WINDOW_MODAL);
        stage.setTitle(i18n.t("ajustes.title"));
        stage.setScene(settingsScene);
        Ui.prepareStage(stage, 700, 500);
        stage.setResizable(true);

        stage.setOnCloseRequest(event -> ajustes.saveServerOnClose());
        settingsScene.addEventHandler(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                ajustes.saveServerOnClose();
                stage.close();
            }
        });
        ajustes.setOnThemeChanged(() -> Theme.apply(scene, config.theme()));
        stage.setOnHidden(event -> {
            settingsStage = null;
            if (!loggedIn) {
                showLogin();
            }
        });
        settingsStage = stage;
        stage.show();
    }

    /** Recalcula el mínimo de la ventana principal cuando cambia su contenido. */
    private void updateMinimum() {
        if (primaryStage.isShowing()) {
            Ui.fitStage(primaryStage, MIN_WIDTH, MIN_HEIGHT);
        }
    }

    /** Aplica las imágenes de marca de todos los tamaños a la ventana principal. */
    private static void applyIcon(Stage stage) {
        Ui.applyIcon(stage);
    }

    /** Cierra el registro local de logs al terminar el ciclo de vida de JavaFX. */
    @Override
    public void stop() {
        RegistroCliente.cerrar();
    }

    /** Punto de entrada del ciclo de vida de JavaFX. */
    public static void main(String[] args) {
        launch(args);
    }
}
