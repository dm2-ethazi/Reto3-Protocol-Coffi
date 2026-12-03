package com.dm2.anuario.desktop;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.config.AppConfig;
import com.dm2.anuario.desktop.i18n.I18n;
import com.dm2.anuario.desktop.ui.ShellController;
import com.dm2.anuario.desktop.ui.Theme;
import com.dm2.anuario.desktop.ui.ViewLoader;
import javafx.application.Application;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.text.Font;
import javafx.stage.Stage;

/** Arranque del cliente de escritorio: configuración local, idioma, API y shell. */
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

    /** Monta configuración, idioma, cliente, shell y escena, y muestra la ventana principal. */
    @Override
    public void start(Stage stage) {
        config = new AppConfig();
        i18n = new I18n(config.language());
        api = new ApiClient(config);

        ViewLoader.Loaded loaded = new ViewLoader(api, i18n, config, null).load("shell.fxml");
        ShellController shell = (ShellController) loaded.controller();
        Parent root = loaded.root();
        if (Font.getFamilies().stream().anyMatch("Inter"::equalsIgnoreCase)) {
            root.setStyle("-fx-font-family: 'Inter';");
        }

        Scene scene = new Scene(root, 1280, 820);
        Theme.apply(scene, config.theme());

        stage.setScene(scene);
        stage.setMinWidth(MIN_WIDTH);
        stage.setMinHeight(MIN_HEIGHT);
        stage.setResizable(true);
        stage.setTitle(i18n.t("app.title"));
        stage.show();
        shell.focusInitial();
    }

    /** Punto de entrada del ciclo de vida de JavaFX. */
    public static void main(String[] args) {
        launch(args);
    }
}
