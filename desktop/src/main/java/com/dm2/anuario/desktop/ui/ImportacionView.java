package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.api.ApiException;
import com.dm2.anuario.desktop.i18n.I18n;
import com.dm2.anuario.desktop.model.ImportReport;
import com.fasterxml.jackson.databind.JsonNode;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * Informe de una importación (§4.2). Solo lee: la importación la lanza el operador. Se consulta
 * por id; sin id, «Actualizar» prueba además el listado, que el contrato no obliga a publicar.
 */
final class ImportacionView extends VBox {

    /** Cliente HTTP del contrato. */
    private final ApiClient api;

    /** Traducciones del idioma activo. */
    private final I18n i18n;

    private final TextField idField = new TextField();
    private final Button refreshButton;
    private final Aviso status = new Aviso();
    private final GridPane grid = new GridPane();

    /** Número de la última petición: las respuestas anteriores se descartan. */
    private int request;

    /** Monta el formulario; los datos se piden con {@link #refresh()}. */
    ImportacionView(ApiClient api, I18n i18n) {
        super(12);
        this.api = api;
        this.i18n = i18n;
        setPadding(new Insets(14, 2, 2, 2));

        Label idLabel = new Label(i18n.t("import.id"));
        idLabel.getStyleClass().add("field-label");
        idLabel.setLabelFor(idField);
        idLabel.setMinWidth(USE_PREF_SIZE);
        idField.setId("importIdField");
        idField.setPromptText(i18n.t("import.idPrompt"));
        idField.setPrefColumnCount(30);
        idField.setOnAction(event -> refresh());
        refreshButton = new Button(i18n.t("action.refresh"));
        refreshButton.setId("importRefreshButton");
        refreshButton.setMnemonicParsing(false);
        refreshButton.setMinWidth(USE_PREF_SIZE);
        Ui.icon(refreshButton, "refresh");
        refreshButton.setOnAction(event -> refresh());
        HBox bar = new HBox(8, idLabel, idField, refreshButton);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setMaxWidth(640);
        HBox.setHgrow(idField, Priority.SOMETIMES);

        Label note = new Label(i18n.t("import.manual"));
        note.getStyleClass().add("muted");
        note.setWrapText(true);
        note.setMinHeight(USE_PREF_SIZE);
        note.setMaxWidth(800);

        grid.getStyleClass().addAll("ficha-table", "import-grid");
        grid.setHgap(24);
        grid.setVgap(8);
        grid.setMaxWidth(800);
        ColumnConstraints labels = new ColumnConstraints();
        labels.setMinWidth(USE_PREF_SIZE);
        ColumnConstraints values = new ColumnConstraints();
        values.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().setAll(labels, values);
        grid.setVisible(false);
        grid.setManaged(false);
        getChildren().addAll(bar, note, status, grid);
    }

    /** Al abrir la pestaña solo se consulta si ya hay un id escrito. */
    void opened() {
        if (idField.getText() != null && !idField.getText().isBlank()) {
            refresh();
        }
    }

    /** Pide el informe de la importación escrita o, sin id, el de la última. */
    void refresh() {
        String id = idField.getText() == null ? "" : idField.getText().trim();
        int current = ++request;
        refreshButton.setDisable(true);
        status.busy(i18n.t("capas.loading"));
        Async.run(() -> id.isEmpty() ? api.imports() : api.importReport(id), body -> {
            if (current != request) {
                return;
            }
            refreshButton.setDisable(false);
            JsonNode latest = latest(body);
            if (latest == null) {
                hideGrid();
                status.info(i18n.t("import.none"));
                return;
            }
            paint(ImportReport.from(latest));
        }, error -> {
            if (current != request) {
                return;
            }
            refreshButton.setDisable(false);
            hideGrid();
            if (error instanceof ApiException failure && id.isEmpty() && Aviso.missingRoute(failure)) {
                status.info(i18n.t("import.noList"));
            } else {
                status.error(i18n, error);
            }
        });
    }

    /** La importación más reciente de la respuesta: un informe, una lista o {items}. */
    private static JsonNode latest(JsonNode body) {
        JsonNode list = body.isArray() ? body : body.path("items");
        if (!list.isArray()) {
            return body.hasNonNull("import_id") ? body : null;
        }
        JsonNode latest = null;
        for (JsonNode item : list) {
            if (latest == null || item.path("iniciada_en").asText("")
                    .compareTo(latest.path("iniciada_en").asText("")) > 0) {
                latest = item;
            }
        }
        return latest;
    }

    /** Vuelca el informe en la tabla. */
    private void paint(ImportReport report) {
        grid.getChildren().clear();
        int row = 0;
        row = line(row, "import.id", report.importId());
        row = line(row, "import.state", state(report.estado()));
        row = line(row, "import.date", FichaFormat.updated(report.iniciadaEn()));
        row = line(row, "import.finished",
                report.terminadaEn() == null ? null : FichaFormat.updated(report.terminadaEn()));
        row = line(row, "import.pages", count(report.paginas()));
        row = line(row, "import.created", count(report.altas()));
        row = line(row, "import.updated", count(report.actualizaciones()));
        row = line(row, "import.kept", count(report.conservados()));
        boolean split = report.conservadosPostgres() != null || report.conservadosXml() != null;
        row = line(row, "import.keptPostgres",
                split ? count(report.conservadosPostgres()) : i18n.t("import.noSplit"));
        row = line(row, "import.keptXml",
                split ? count(report.conservadosXml()) : i18n.t("import.noSplit"));
        row = line(row, "import.discarded", count(report.descartes()));
        row = line(row, "import.tombstones", count(report.lapidas()));
        row = line(row, "import.duration", report.duracionMs() == null ? null
                : i18n.t("import.seconds", String.format("%.1f", report.duracionMs() / 1000.0)));
        if (report.error() != null) {
            line(row, "import.error", i18n.error(report.error()) + " (" + report.error() + ")");
        }
        grid.setVisible(true);
        grid.setManaged(true);
        status.ok(i18n.t("import.loaded"));
    }

    /** Estado de la importación en el idioma activo; uno desconocido se deja tal cual. */
    private String state(String value) {
        if (value == null) {
            return null;
        }
        String key = "import.state." + value;
        return i18n.bundle().containsKey(key) ? i18n.t(key) : value;
    }

    /** Contador como texto; {@code null} si el servidor no lo envía. */
    private static String count(Long value) {
        return value == null ? null : String.valueOf(value);
    }

    /** Fila etiqueta–valor; sin dato se muestra una raya. */
    private int line(int row, String key, String value) {
        Label name = new Label(i18n.t(key));
        name.getStyleClass().add("ficha-cell-label");
        name.setMinWidth(USE_PREF_SIZE);
        Label data = new Label(Ui.orDash(value));
        data.getStyleClass().add("ficha-cell-value");
        data.setWrapText(true);
        data.setMinHeight(USE_PREF_SIZE);
        name.setLabelFor(data);
        data.setAccessibleRole(javafx.scene.AccessibleRole.TEXT);
        data.setAccessibleText(name.getText() + ": " + data.getText());
        grid.addRow(row, name, data);
        return row + 1;
    }

    /** Sin informe que enseñar, la tabla desaparece. */
    private void hideGrid() {
        grid.setVisible(false);
        grid.setManaged(false);
    }
}
