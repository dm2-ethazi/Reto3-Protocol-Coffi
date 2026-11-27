package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.config.AppConfig;
import com.dm2.anuario.desktop.i18n.I18n;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;

import java.io.IOException;
import java.net.URL;

/** Carga FXML con el bundle del idioma activo e inyecta las dependencias del controlador. */
public final class ViewLoader {

    private final ApiClient api;
    private final I18n i18n;
    private final AppConfig config;
    private final Navigator nav;

    public ViewLoader(ApiClient api, I18n i18n, AppConfig config, Navigator nav) {
        this.api = api;
        this.i18n = i18n;
        this.config = config;
        this.nav = nav;
    }

    public record Loaded(Parent root, Object controller) {
    }

    public Loaded load(String fxmlName) {
        URL resource = ViewLoader.class.getResource("/fxml/" + fxmlName);
        if (resource == null) {
            throw new IllegalStateException("No se encuentra el FXML /fxml/" + fxmlName);
        }
        FXMLLoader loader = new FXMLLoader(resource, i18n.bundle());
        loader.setControllerFactory(type -> {
            try {
                Object controller = type.getDeclaredConstructor().newInstance();
                if (controller instanceof BaseController base) {
                    base.init(api, i18n, config, nav);
                }
                return controller;
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException("No se puede crear el controlador " + type.getName(), exception);
            }
        });
        try {
            Parent root = loader.load();
            Ui.protectButtons(root);
            return new Loaded(root, loader.getController());
        } catch (IOException exception) {
            throw new IllegalStateException("No se puede cargar /fxml/" + fxmlName, exception);
        }
    }
}
