package com.dm2.anuario.desktop.ui;

import com.fasterxml.jackson.databind.JsonNode;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Ajustes: URL, token, tema e idioma; la configuración no se compila, se guarda (§6.2). */
public final class AjustesController extends BaseController implements RoutedScreen {

    @FXML private TextField urlField;
    @FXML private PasswordField tokenField;
    @FXML private ComboBox<String> languageBox;
    @FXML private ComboBox<String> themeBox;
    @FXML private Label statusLabel;
    @FXML private Label urlLabel;
    @FXML private Label tokenLabel;
    @FXML private Label languageLabel;
    @FXML private Label themeLabel;
    @FXML private Label hintLabel;
    @FXML private Button testButton;
    @FXML private Button saveButton;

    @FXML
    private void initialize() {
        urlField.setText(config.normalizedBaseUrl());
        tokenField.setText(config.token());
        languageBox.setItems(FXCollections.observableArrayList(i18n.t("lang.es"), i18n.t("lang.en")));
        languageBox.getSelectionModel().select("en".equals(i18n.language()) ? 1 : 0);
        themeBox.setItems(FXCollections.observableArrayList(i18n.t("theme.light"), i18n.t("theme.dark")));
        themeBox.getSelectionModel().select("dark".equals(config.theme()) ? 1 : 0);
        statusLabel.setText("");
        tokenField.setAccessibleText(i18n.t("ajustes.token"));
    }

    @Override
    public void onShown(Route route) {
        // Los valores ya se cargan en initialize.
    }

    @FXML
    private void testConnection() {
        applyFields();
        statusLabel.setText(i18n.t("ajustes.testing"));
        testButton.setDisable(true);
        Async.run(api::health, health -> {
            testButton.setDisable(false);
            statusLabel.setText(i18n.t("ajustes.testOk",
                    health.path("version").asText("—"), layers(health)));
            statusLabel.getStyleClass().remove("error-text");
        }, error -> {
            testButton.setDisable(false);
            statusLabel.setText(i18n.t("ajustes.testFail"));
            if (!statusLabel.getStyleClass().contains("error-text")) {
                statusLabel.getStyleClass().add("error-text");
            }
            Ui.error(i18n, window(), error);
        });
    }

    @FXML
    private void save() {
        applyFields();
        try {
            config.save();
        } catch (IOException exception) {
            Ui.error(i18n, window(), exception);
            return;
        }
        i18n.setLanguage(config.language());
        nav.reloadI18n();
        nav.themeChanged();
        Ui.info(i18n, window(), i18n.t("ajustes.savedHeader"), i18n.t("ajustes.savedBody"));
    }

    private void applyFields() {
        config.baseUrl(urlField.getText());
        config.token(tokenField.getText());
        config.language(languageBox.getSelectionModel().getSelectedIndex() == 1 ? "en" : "es");
        config.theme(themeBox.getSelectionModel().getSelectedIndex() == 1 ? "dark" : "light");
        urlField.setText(config.normalizedBaseUrl());
    }

    private String layers(JsonNode health) {
        JsonNode layers = health.get("capas");
        if (layers == null || layers.isNull()) {
            return "—";
        }
        if (layers.isArray()) {
            List<String> values = new ArrayList<>();
            for (JsonNode layer : layers) {
                values.add(layer.asText());
            }
            return String.join(", ", values);
        }
        return layers.asText();
    }

    private javafx.stage.Window window() {
        return urlField.getScene() == null ? null : urlField.getScene().getWindow();
    }
}
