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

    /** Tamaño mínimo del pliego/contrato: 1024 × 700 (§6.2). La ventana no se aplasta por debajo. */
    private static final double MIN_WIDTH = 1024;
    private static final double MIN_HEIGHT = 700;

    private AppConfig config;
    private I18n i18n;
    private ApiClient api;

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

    public static void main(String[] args) {
        launch(args);
    }
}
