package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.api.Json;
import com.fasterxml.jackson.databind.JsonNode;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/** Capas: qué devuelve cada almacén, descarga del CSV, traza y Q1–Q6 (§4.5, §4.8). */
public final class CapasController extends BaseController implements RoutedScreen {

    @FXML private ComboBox<String> layerBox;
    @FXML private ComboBox<String> queryBox;
    @FXML private TextField slugField;
    @FXML private TextArea resultArea;
    @FXML private TextArea traceArea;
    @FXML private TextArea varsArea;
    @FXML private Label layerHint;
    @FXML private Label resultTitle;
    @FXML private Label traceTitle;
    @FXML private Label queryTitle;
    @FXML private Button readButton;
    @FXML private Button downloadButton;
    @FXML private Button traceButton;
    @FXML private Button queryButton;

    @FXML
    private void initialize() {
        layerBox.setItems(FXCollections.observableArrayList(
                "json", "csv", "xml", "binary", "relational"));
        layerBox.setValue("relational");
        layerBox.valueProperty().addListener((observable, old, value) -> layerChanged(value));

        queryBox.setItems(FXCollections.observableArrayList("Q1", "Q2", "Q3", "Q4", "Q5", "Q6"));
        queryBox.getSelectionModel().selectFirst();

        resultArea.setEditable(false);
        resultArea.setWrapText(false);
        traceArea.setEditable(false);
        traceArea.setWrapText(false);
        varsArea.setPromptText(i18n.t("capas.varsHint"));

        Ui.icon(readButton, "search");
        Ui.icon(downloadButton, "download");
        Ui.icon(traceButton, "list");
        Ui.icon(queryButton, "play");
        Ui.tooltip(readButton, i18n, "tip.read");
        Ui.tooltip(downloadButton, i18n, "tip.download");
        Ui.tooltip(traceButton, i18n, "tip.trace");
        Ui.tooltip(queryButton, i18n, "tip.runQuery");
        Ui.tooltip(layerBox, i18n, "tip.layer");
        Ui.tooltip(queryBox, i18n, "tip.query");
        Ui.tooltip(slugField, i18n, "tip.slug");
        Ui.accessible(resultArea, i18n.t("a11y.results"));
        Ui.accessible(traceArea, i18n.t("a11y.trace"));
        Ui.accessible(varsArea, i18n.t("a11y.vars"));
        Ui.accessible(queryButton, i18n.t("tip.runQuery"));

        downloadButton.setDisable(true);
        layerChanged(layerBox.getValue());
        readButton.requestFocus();
    }

    @Override
    public void onShown(Route route) {
        // La pantalla no depende de la ruta: se abre vacía y se consulta a mano.
    }

    private void layerChanged(String layer) {
        downloadButton.setDisable(layer == null || "relational".equals(layer) || "binary".equals(layer));
        layerHint.setText(i18n.t("capas.hint." + (layer == null ? "relational" : layer)));
    }

    @FXML
    private void read() {
        String layer = layerBox.getValue();
        String slug = slugField.getText();
        readButton.setDisable(true);
        Async.run(() -> api.source(layer, slug), raw -> {
            readButton.setDisable(false);
            resultArea.setText(present(raw));
            resultArea.setAccessibleText(i18n.t("capas.resultA11y", layer));
        }, error -> {
            readButton.setDisable(false);
            Ui.error(i18n, window(), error);
        });
    }

    @FXML
    private void download() {
        String layer = layerBox.getValue();
        if (layer == null) {
            return;
        }
        if ("csv".equals(layer)) {
            Async.run(api::csv, bytes -> Ui.saveFile(i18n, window(),
                    "anuario-" + LocalDate.now() + ".csv", bytes), error -> Ui.error(i18n, window(), error));
            return;
        }
        if ("json".equals(layer) || "xml".equals(layer)) {
            String extension = "json".equals(layer) ? ".json" : ".xml";
            Async.run(() -> api.source(layer, slugField.getText()), raw -> Ui.saveFile(i18n, window(),
                    "anuario-" + LocalDate.now() + extension, raw.body()),
                    error -> Ui.error(i18n, window(), error));
            return;
        }
        Ui.info(i18n, window(), i18n.t("capas.binaryTitle"), i18n.t("capas.binaryBody"));
    }

    @FXML
    private void trace() {
        String slug = slugField.getText();
        if (slug == null || slug.isBlank()) {
            Ui.info(i18n, window(), i18n.t("capas.needSlugHeader"), i18n.t("capas.needSlugBody"));
            return;
        }
        traceButton.setDisable(true);
        Async.run(() -> api.trace(slug.trim()), node -> {
            traceButton.setDisable(false);
            traceArea.setText(traceText(node));
        }, error -> {
            traceButton.setDisable(false);
            Ui.error(i18n, window(), error);
        });
    }

    /** Ejecutar Q1–Q6; también se invoca con Ctrl+Enter desde el shell. */
    @FXML
    public void runQuery() {
        String query = queryBox.getValue();
        Map<String, String> variables = variables();
        queryButton.setDisable(true);
        Async.run(() -> api.xquery(query, variables), node -> {
            queryButton.setDisable(false);
            resultArea.setText(Json.pretty(node));
        }, error -> {
            queryButton.setDisable(false);
            Ui.error(i18n, window(), error);
        });
    }

    private Map<String, String> variables() {
        Map<String, String> values = new LinkedHashMap<>();
        for (String line : varsArea.getText().split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            int separator = trimmed.indexOf('=');
            if (separator <= 0) {
                continue;
            }
            values.put(trimmed.substring(0, separator).trim(), trimmed.substring(separator + 1).trim());
        }
        return values;
    }

    private String present(ApiClient.Raw raw) {
        String text = raw.text();
        String contentType = raw.contentType() == null ? "" : raw.contentType().toLowerCase();
        String trimmed = text.trim();
        boolean looksJson = contentType.contains("json") || trimmed.startsWith("{") || trimmed.startsWith("[");
        if (looksJson) {
            try {
                JsonNode node = Json.mapper().readTree(text);
                return Json.pretty(node);
            } catch (Exception ignored) {
                return text;
            }
        }
        return text;
    }

    /**
     * La traza devuelve cada capa con su presencia, su checksum y su tamaño (§4.6). Si la forma no
     * es la esperada se muestra el JSON crudo, en vez de inventar una tabla.
     */
    private String traceText(JsonNode node) {
        StringBuilder text = new StringBuilder();
        appendLayers(text, node.has("capas") ? node.get("capas") : node);
        return text.length() == 0 ? Json.pretty(node) : text.toString();
    }

    private void appendLayers(StringBuilder text, JsonNode layers) {
        if (layers == null || layers.isNull()) {
            return;
        }
        if (layers.isArray()) {
            for (JsonNode layer : layers) {
                appendLayer(text, name(layer), layer);
            }
            return;
        }
        if (!layers.isObject()) {
            return;
        }
        var entries = layers.fields();
        while (entries.hasNext()) {
            var entry = entries.next();
            if (entry.getValue() != null && entry.getValue().isObject()) {
                appendLayer(text, entry.getKey(), entry.getValue());
            }
        }
    }

    private String name(JsonNode layer) {
        for (String key : new String[] {"capa", "nombre", "layer", "name"}) {
            JsonNode value = layer.get(key);
            if (value != null && value.isTextual() && !value.asText().isBlank()) {
                return value.asText();
            }
        }
        return "—";
    }

    private void appendLayer(StringBuilder text, String layer, JsonNode node) {
        text.append(layer).append('\n');
        text.append("  ").append(i18n.t("capas.tracePresent")).append(": ")
                .append(presence(node)).append('\n');
        text.append("  ").append(i18n.t("capas.traceChecksum")).append(": ")
                .append(first(node, "checksum", "sha256", "row_hash", "hash")).append('\n');
        text.append("  ").append(i18n.t("capas.traceSize")).append(": ")
                .append(first(node, "tamano", "tamaño", "size", "bytes", "tamano_bytes")).append('\n');
    }

    private String presence(JsonNode layer) {
        for (String key : new String[] {"presente", "present", "presencia", "existe"}) {
            JsonNode value = layer.get(key);
            if (value == null || value.isNull()) {
                continue;
            }
            if (value.isBoolean()) {
                return i18n.t(value.asBoolean() ? "capas.traceYes" : "capas.traceNo");
            }
            if (value.isTextual() && !value.asText().isBlank()) {
                return value.asText();
            }
        }
        return "—";
    }

    private String first(JsonNode layer, String... keys) {
        for (String key : keys) {
            JsonNode value = layer.get(key);
            if (value != null && !value.isNull() && !value.asText().isBlank()) {
                return value.asText();
            }
        }
        return "—";
    }

    private javafx.stage.Window window() {
        return resultArea.getScene() == null ? null : resultArea.getScene().getWindow();
    }
}
