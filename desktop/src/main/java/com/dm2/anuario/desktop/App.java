package com.dm2.anuario.desktop;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.config.AppConfig;
import com.dm2.anuario.desktop.i18n.I18n;
import com.dm2.anuario.desktop.ui.Destination;
import com.dm2.anuario.desktop.ui.InicioController;
import com.dm2.anuario.desktop.ui.ShellController;
import com.dm2.anuario.desktop.ui.Theme;
import com.dm2.anuario.desktop.ui.ViewLoader;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.scene.text.Font;
import javafx.stage.Stage;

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

    /** Monta configuración, idioma, cliente, portada y escena, y muestra la ventana principal. */
    @Override
    public void start(Stage stage) {
        config = new AppConfig();
        i18n = new I18n(config.language());
        api = new ApiClient(config);

        scene = new Scene(new StackPane(), 1280, 820);
        Theme.apply(scene, config.theme());

        stage.setScene(scene);
        stage.setMinWidth(MIN_WIDTH);
        stage.setMinHeight(MIN_HEIGHT);
        stage.setResizable(true);
        stage.setTitle(i18n.t("app.title"));
        showHome();
        stage.show();
    }

    /** Portada: la tarjeta abre el anuario y el botón de la esquina, los ajustes. */
    private void showHome() {
        ViewLoader.Loaded loaded = new ViewLoader(api, i18n, config, null).load("inicio.fxml");
        InicioController inicio = (InicioController) loaded.controller();
        inicio.setActions(
                () -> showShell(Destination.ANUARIO),
                () -> showShell(Destination.AJUSTES));
        applyFont(loaded.root());
        scene.setRoot(loaded.root());
        Platform.runLater(inicio::focusInitial);
    }

    /** Sustituye la portada por el shell y abre la pantalla pedida. */
    private void showShell(Destination destination) {
        ViewLoader.Loaded loaded = new ViewLoader(api, i18n, config, null).load("shell.fxml");
        ShellController shell = (ShellController) loaded.controller();
        shell.setHomeAction(this::showHome);
        applyFont(loaded.root());
        scene.setRoot(loaded.root());
        shell.show(destination);
        Platform.runLater(shell::focusInitial);
    }

    /** Usa Inter si está instalada, como el resto de la aplicación. */
    private static void applyFont(Parent root) {
        if (Font.getFamilies().stream().anyMatch("Inter"::equalsIgnoreCase)) {
            root.setStyle("-fx-font-family: 'Inter';");
        }
    }

    /** Punto de entrada del ciclo de vida de JavaFX. */
    public static void main(String[] args) {
        launch(args);
    }
}
