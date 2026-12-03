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
    /** Rellena los campos con la configuración actual y prepara iconos y textos accesibles. */
    private void initialize() {
        Ui.icon(testButton, "check");
        Ui.icon(saveButton, "save");
        Ui.tooltip(testButton, i18n, "tip.test");
        Ui.tooltip(saveButton, i18n, "tip.settingsSave");
        Ui.tooltip(languageBox, i18n, "tip.language");
        Ui.tooltip(themeBox, i18n, "tip.theme");
        Ui.tooltip(urlField, i18n, "tip.url");
        Ui.tooltip(tokenField, i18n, "tip.token");
        Ui.accessible(languageBox, i18n.t("ajustes.language"));
        Ui.accessible(themeBox, i18n.t("ajustes.theme"));
        Ui.accessible(urlField, i18n.t("ajustes.url"));
        urlField.setText(config.normalizedBaseUrl());
        tokenField.setText(config.token());
        languageBox.setItems(FXCollections.observableArrayList(i18n.t("lang.es"), i18n.t("lang.en")));
        languageBox.getSelectionModel().select("en".equals(i18n.language()) ? 1 : 0);
        themeBox.setItems(FXCollections.observableArrayList(i18n.t("theme.light"), i18n.t("theme.dark")));
        themeBox.getSelectionModel().select("dark".equals(config.theme()) ? 1 : 0);
        statusLabel.setText("");
        tokenField.setAccessibleText(i18n.t("ajustes.token"));
        statusLabel.setAccessibleRole(javafx.scene.AccessibleRole.TEXT);

    }

    /** Sin datos por ruta: los campos ya se rellenaron en {@code initialize}. */
    @Override
    public void onShown(Route route) {
        // Los valores ya se cargan en initialize.
    }

    @FXML
    /** Prueba /health con lo escrito en los campos, sin guardar nada todavía. */
    private void testConnection() {
        applyConnection();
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
    /**
     * Guarda solo si algo cambió; después aplica en caliente idioma y tema y avisa exactamente de
     * qué se ha guardado.
     */
    private void save() {
        String url = config.normalizedBaseUrl();
        String token = config.token();
        String language = config.language();
        String theme = config.theme();

        applyAll();

        boolean connectionChanged = !url.equals(config.normalizedBaseUrl())
                || !token.equals(config.token());
        boolean languageChanged = !language.equals(config.language());
        boolean themeChanged = !theme.equals(config.theme());

        if (!connectionChanged && !languageChanged && !themeChanged) {
            Ui.info(i18n, window(), i18n.t("ajustes.nothingHeader"), i18n.t("ajustes.savedNothing"));
            return;
        }

        try {
            config.save();
        } catch (IOException exception) {
            Ui.error(i18n, window(), exception);
            return;
        }

        javafx.stage.Window owner = window();
        if (languageChanged) {
            i18n.setLanguage(config.language());
        }
        if (themeChanged) {
            nav.themeChanged();
        }
        if (languageChanged) {
            nav.reloadI18n();
        }
        Ui.info(i18n, owner, i18n.t("ajustes.savedHeader"),
                savedBody(connectionChanged, languageChanged, themeChanged));
    }

    /** Aviso ajustado a lo que de verdad cambió. */
    String savedBody(boolean connection, boolean language, boolean theme) {
        List<String> parts = new ArrayList<>();
        if (connection) {
            parts.add(i18n.t("ajustes.part.connection"));
        }
        if (language) {
            parts.add(i18n.t("ajustes.part.language",
                    "en".equals(config.language()) ? i18n.t("lang.en") : i18n.t("lang.es")));
        }
        if (theme) {
            parts.add(i18n.t("ajustes.part.theme",
                    "dark".equals(config.theme()) ? i18n.t("theme.dark") : i18n.t("theme.light")));
        }
        return i18n.t("ajustes.savedBody", joined(parts));
    }

    /** Une las partes con comas y «y» delante de la última. */
    private String joined(List<String> parts) {
        if (parts.size() <= 1) {
            return parts.isEmpty() ? "" : parts.get(0);
        }
        return String.join(", ", parts.subList(0, parts.size() - 1))
                + " " + i18n.t("ajustes.and") + " " + parts.get(parts.size() - 1);
    }

    /** Probar la conexión usa la URL y el token escritos, sin tocar idioma ni tema. */
    private void applyConnection() {
        config.baseUrl(urlField.getText());
        config.token(tokenField.getText());
        urlField.setText(config.normalizedBaseUrl());
    }

    /** Guardar es lo que hace efecto: conexión, idioma y tema. */
    private void applyAll() {
        applyConnection();
        config.language(languageBox.getSelectionModel().getSelectedIndex() == 1 ? "en" : "es");
        config.theme(themeBox.getSelectionModel().getSelectedIndex() == 1 ? "dark" : "light");
    }

    /** Capas que el servidor declara en /health; puede venir como array o como texto. */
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

    /** Ventana del control, que es la dueña de los diálogos. */
    private javafx.stage.Window window() {
        return urlField.getScene() == null ? null : urlField.getScene().getWindow();
    }
}
