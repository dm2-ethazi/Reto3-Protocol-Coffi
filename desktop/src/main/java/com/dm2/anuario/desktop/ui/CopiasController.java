package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiException;
import com.dm2.anuario.desktop.model.Copia;
import com.fasterxml.jackson.databind.JsonNode;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javafx.util.Duration;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Copias de seguridad del anuario (solo rol admin): lista de ficheros {@code .anr}, creación de
 * una copia completa con o sin medios, verificación y descarga con selector de fichero. Cada
 * operación lanza una petición 202 y consulta su estado hasta que acaba, sin bloquear la ventana.
 */
public final class CopiasController extends BaseController implements RoutedScreen, Refreshable {

    /** Tope de consultas de estado por operación: unas horas a la cadencia por defecto. */
    private static final int MAX_POLLS = 6000;

    /** Cada cuánto se consulta el estado de una operación en marcha. */
    private static final int DEFAULT_POLL_MILLIS = 1500;

    @FXML private Button backButton;
    @FXML private Label titleLabel;
    @FXML private Label hintLabel;
    @FXML private CheckBox mediaBox;
    @FXML private Button createButton;
    @FXML private Button verifyButton;
    @FXML private Button downloadButton;
    @FXML private Button refreshButton;
    @FXML private VBox progressBox;
    @FXML private Label progressLabel;
    @FXML private ProgressBar progressBar;
    @FXML private TableView<Copia> table;
    @FXML private TableColumn<Copia, String> dateColumn;
    @FXML private TableColumn<Copia, String> sizeColumn;
    @FXML private TableColumn<Copia, String> entriesColumn;
    @FXML private TableColumn<Copia, String> mediaColumn;
    @FXML private TableColumn<Copia, String> stateColumn;
    @FXML private Label statusLabel;

    /** Hay una operación (crear, verificar o descargar) en marcha: no se lanza otra a la vez. */
    private boolean busy;

    /** Clave del texto con porcentaje de la operación en marcha; {@code null} si no lo lleva. */
    private String progressKey;

    /** Pinta textos, columnas, iconos y la accesibilidad de la tabla y del progreso. */
    @FXML
    private void initialize() {
        Ui.icon(backButton, "back");
        Ui.tooltip(backButton, i18n, "tip.backAnuario");
        Ui.icon(createButton, "backup");
        Ui.icon(verifyButton, "verified");
        Ui.icon(downloadButton, "download");
        Ui.icon(refreshButton, "refresh");
        titleLabel.setText(i18n.t("copias.title"));
        hintLabel.setText(i18n.t("copias.hint"));
        mediaBox.setText(i18n.t("copias.includeMedia"));
        createButton.setText(i18n.t("copias.create"));
        verifyButton.setText(i18n.t("copias.verify"));
        downloadButton.setText(i18n.t("copias.download"));
        Ui.tooltip(createButton, i18n, "tip.copiasCreate");
        Ui.tooltip(verifyButton, i18n, "tip.copiasVerify");
        Ui.tooltip(downloadButton, i18n, "tip.copiasDownload");
        titleLabel.setLabelFor(table);

        dateColumn.setText(i18n.t("copias.col.date"));
        sizeColumn.setText(i18n.t("copias.col.size"));
        entriesColumn.setText(i18n.t("copias.col.entries"));
        mediaColumn.setText(i18n.t("copias.col.media"));
        stateColumn.setText(i18n.t("copias.col.state"));
        dateColumn.setCellValueFactory(cell -> new ReadOnlyStringWrapper(date(cell.getValue())));
        sizeColumn.setCellValueFactory(cell -> new ReadOnlyStringWrapper(size(cell.getValue().bytes())));
        entriesColumn.setCellValueFactory(cell -> new ReadOnlyStringWrapper(
                String.format(locale(), "%,d", cell.getValue().entradas())));
        mediaColumn.setCellValueFactory(cell -> new ReadOnlyStringWrapper(
                i18n.t(cell.getValue().incluyeMedios() ? "copias.media.yes" : "copias.media.no")));
        stateColumn.setCellValueFactory(cell -> new ReadOnlyStringWrapper(state(cell.getValue())));
        stateColumn.setCellFactory(column -> new StateCell());
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        table.setPlaceholder(new Label(i18n.t("copias.empty")));
        table.setAccessibleText(i18n.t("copias.table"));
        table.setAccessibleHelp(i18n.t("copias.tableHelp"));
        table.setRowFactory(view -> new javafx.scene.control.TableRow<>() {
            /** Describe los datos de una fila para el lector de pantalla. */
            @Override
            protected void updateItem(Copia item, boolean empty) {
                super.updateItem(item, empty);
                setAccessibleText(empty || item == null ? "" : rowText(item));
            }
        });
        table.getSelectionModel().selectedItemProperty()
                .addListener((observable, anterior, actual) -> updateButtons());

        progressBar.setAccessibleText(i18n.t("copias.progress"));
        progressLabel.setAccessibleRole(javafx.scene.AccessibleRole.TEXT);
        updateButtons();
    }

    /** Solo el rol admin ve esta pantalla; al mostrarse recarga la lista. */
    @Override
    public void onShown(Route route) {
        if (!"admin".equalsIgnoreCase(config.rol())) {
            if (nav != null) {
                nav.show(Destination.ANUARIO);
            }
            return;
        }
        refresh();
    }

    /** Vuelve al anuario. */
    @FXML
    private void goBack() {
        if (nav != null) {
            nav.show(Destination.ANUARIO);
        }
    }

    /** Recarga la lista desde {@code GET /snapshots}; también con F5. */
    @FXML
    @Override
    public void refresh() {
        status(i18n.t("copias.loading"), false);
        Async.run(api::snapshots, this::paint, this::fail);
    }

    /** Pasa la respuesta a la tabla conservando la fila elegida si sigue existiendo. */
    private void paint(JsonNode response) {
        Copia chosen = table.getSelectionModel().getSelectedItem();
        List<Copia> copias = Copia.listFrom(response);
        table.setItems(FXCollections.observableArrayList(copias));
        if (chosen != null) {
            copias.stream().filter(copia -> copia.id().equals(chosen.id())).findFirst()
                    .ifPresent(table.getSelectionModel()::select);
        }
        status(i18n.t("copias.total", copias.size()), false);
        updateButtons();
    }

    /** Crea una copia completa, con o sin medios según la casilla. */
    @FXML
    void crear() {
        run("export", mediaBox.isSelected(), null);
    }

    /** Verifica la integridad de la copia elegida. */
    @FXML
    void verificar() {
        Copia copia = chosenReady();
        if (copia != null) {
            run("verify", copia.incluyeMedios(), copia.id());
        }
    }

    /** Descarga la copia elegida en streaming al fichero que indique la persona usuaria. */
    @FXML
    void descargar() {
        Copia copia = chosenReady();
        if (copia == null || busy) {
            return;
        }
        File file = chooseDestination(copia);
        if (file == null) {
            return;
        }
        Path destination = withExtension(file.toPath());
        AtomicInteger lastPercent = new AtomicInteger(-2);
        progressKey = "copias.downloading";
        begin(i18n.t("copias.downloading", 0), 0);
        Async.run(() -> api.descargarSnapshot(copia.id(), destination, fraction -> {
            int percent = fraction < 0 ? -1 : (int) Math.round(fraction * 100);
            // Solo se repinta al cambiar el porcentaje: la descarga manda miles de trozos.
            if (lastPercent.getAndSet(percent) != percent) {
                Platform.runLater(() -> progress(percent));
            }
        }), bytes -> {
            end();
            status(i18n.t("copias.downloaded", size(bytes)), true);
        }, this::fail);
    }

    /** Selector de fichero para guardar la copia; propone un nombre con la fecha. */
    private File chooseDestination(Copia copia) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(i18n.t("copias.save.title"));
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter(i18n.t("copias.save.filter"), "*.anr"));
        String stamp = copia.creadoEn().length() >= 10 ? copia.creadoEn().substring(0, 10) : copia.id();
        chooser.setInitialFileName("anuario-" + stamp + ".anr");
        return chooser.showSaveDialog(window());
    }

    /** Añade {@code .anr} si el nombre elegido no lo trae. */
    static Path withExtension(Path chosen) {
        String name = chosen.getFileName().toString();
        return name.toLowerCase(Locale.ROOT).endsWith(".anr") ? chosen : chosen.resolveSibling(name + ".anr");
    }

    /**
     * Lanza una operación y consulta su estado hasta que acaba.
     *
     * @param mode {@code export} o {@code verify}
     * @param media si la copia nueva incluye los medios
     * @param snapshotId copia sobre la que actúa una verificación; {@code null} al crear
     */
    private void run(String mode, boolean media, String snapshotId) {
        if (busy) {
            return;
        }
        String token = config.token();
        begin(i18n.t("copias.running." + mode), -1);
        Async.run(() -> api.lanzarSnapshot(mode, media, snapshotId), response -> {
            String id = response.path("snapshot_id").asText(snapshotId == null ? "" : snapshotId);
            if (id.isBlank()) {
                fail(new ApiException("VALIDATION_ERROR", "", 0, null));
                return;
            }
            schedulePoll(id, mode, token, 0);
        }, this::fail);
    }

    /** Consulta en segundo plano mientras siga activa la sesión que inició la operación. */
    private void schedulePoll(String id, String mode, String token, int attempt) {
        PauseTransition wait = new PauseTransition(Duration.millis(attempt == 0 ? 0 : DEFAULT_POLL_MILLIS));
        wait.setOnFinished(event -> {
            if (!token.equals(config.token())) {
                end();
                return;
            }
            Async.run(() -> api.estadoSnapshot(id, mode), state -> onState(id, mode, token, state, attempt), this::fail);
        });
        wait.play();
    }

    /** Resultado de una consulta: sigue, terminó bien o terminó con error. */
    private void onState(String id, String mode, String token, JsonNode state, int attempt) {
        String value = state.path("estado").asText(Copia.EN_CURSO);
        if (Copia.OK.equals(value) || Copia.ERROR.equals(value)) {
            end();
            if (window() == null || !token.equals(config.token())) {
                return;
            }
            refresh();
            if (Copia.ERROR.equals(value)) {
                Ui.info(i18n, window(), i18n.t("copias.failed"), i18n.t("copias.failedBody"));
                status(i18n.t("copias.failed"), true);
                return;
            }
            if ("verify".equals(mode)) {
                Ui.info(i18n, window(), i18n.t("copias.verify"), i18n.t("copias.done.verify",
                        state.path("resumen").path("entradas").asInt(selectedEntries())));
            } else {
                status(i18n.t("copias.done.export"), true);
            }
        } else if (attempt >= MAX_POLLS) {
            fail(new ApiException("NETWORK_ERROR", "", 0, null));
        } else {
            double done = state.path("progreso").asDouble(-1);
            progress(done >= 0 ? (int) Math.round(done * 100) : -1);
            schedulePoll(id, mode, token, attempt + 1);
        }
    }

    /** Entradas de la fila elegida, por si el estado de la verificación no las repite. */
    private int selectedEntries() {
        Copia copia = table.getSelectionModel().getSelectedItem();
        return copia == null ? 0 : copia.entradas();
    }

    /** Fila elegida y terminada; si no hay o aún no está lista, lo explica y devuelve {@code null}. */
    private Copia chosenReady() {
        Copia copia = table.getSelectionModel().getSelectedItem();
        if (copia == null) {
            Ui.info(i18n, window(), i18n.t("copias.title"), i18n.t("copias.selectFirst"));
            return null;
        }
        if (!copia.lista()) {
            Ui.info(i18n, window(), i18n.t("copias.title"), i18n.t("copias.notReady"));
            return null;
        }
        return copia;
    }

    /** Marca una operación en marcha: bloquea los botones y enseña el progreso. */
    private void begin(String text, int percent) {
        busy = true;
        progressBox.setVisible(true);
        progressBox.setManaged(true);
        progressLabel.setText(text);
        progressBar.setProgress(percent < 0 ? ProgressBar.INDETERMINATE_PROGRESS : percent / 100.0);
        A11y.announce(progressLabel, text);
        updateButtons();
    }

    /** Actualiza la barra; con {@code -1} no se conoce la fracción y queda indeterminada. */
    private void progress(int percent) {
        if (!busy) {
            return;
        }
        progressBar.setProgress(percent < 0 ? ProgressBar.INDETERMINATE_PROGRESS : percent / 100.0);
        if (percent >= 0 && progressKey != null) {
            progressLabel.setText(i18n.t(progressKey, percent));
        }
    }

    /** Fin de la operación: oculta el progreso y devuelve los botones. */
    private void end() {
        busy = false;
        progressKey = null;
        progressBox.setVisible(false);
        progressBox.setManaged(false);
        updateButtons();
    }

    /** Error de cualquier paso: se cierra el progreso y se explica con el código del contrato. */
    private void fail(Throwable throwable) {
        end();
        status(i18n.t("copias.failed"), true);
        if (window() != null) {
            Ui.error(i18n, window(), throwable);
        }
    }

    /** Activa o desactiva los botones según la fila elegida y si hay una operación en marcha. */
    private void updateButtons() {
        Copia copia = table.getSelectionModel().getSelectedItem();
        boolean ready = copia != null && copia.lista();
        createButton.setDisable(busy);
        mediaBox.setDisable(busy);
        verifyButton.setDisable(busy || !ready);
        downloadButton.setDisable(busy || !ready);
        refreshButton.setDisable(busy);
    }

    /** Texto de estado, anunciado al lector de pantalla; con icono si es un fallo o un éxito. */
    private void status(String text, boolean announce) {
        statusLabel.setText(text);
        if (announce) {
            A11y.announce(statusLabel, text);
        }
    }

    /** Ventana de la pantalla para diálogos y selector de fichero. */
    private Window window() {
        return table.getScene() == null ? null : table.getScene().getWindow();
    }

    /** Idioma de formato de cifras: el activo de la aplicación. */
    private Locale locale() {
        return Locale.forLanguageTag(i18n.language());
    }

    /** Fecha y hora local de creación, o una raya si no viene. */
    private String date(Copia copia) {
        String text = FichaFormat.updated(copia.creadoEn());
        return text.isBlank() ? "—" : text;
    }

    /** Tamaño legible: bytes, KB, MB o GB con un decimal. */
    String size(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        String[] units = {"KB", "MB", "GB", "TB"};
        double value = bytes;
        int unit = -1;
        while (value >= 1024 && unit < units.length - 1) {
            value /= 1024;
            unit++;
        }
        return String.format(locale(), "%.1f %s", value, units[unit]);
    }

    /** Estado traducido de la fila. */
    private String state(Copia copia) {
        String key = "copias.state." + copia.estado();
        return i18n.bundle().containsKey(key) ? i18n.t(key) : copia.estado();
    }

    /** Lectura completa de una fila para el lector de pantalla. */
    private String rowText(Copia copia) {
        return String.join(", ", date(copia), size(copia.bytes()),
                i18n.t("copias.col.entries") + " " + copia.entradas(),
                i18n.t(copia.incluyeMedios() ? "copias.media.yes" : "copias.media.no"), state(copia));
    }

    /** Celda de estado: icono y texto, para que no dependa solo del color. */
    private final class StateCell extends TableCell<Copia, String> {
        /** Actualiza el estado visible y el icono de la celda reutilizable. */
        @Override
        protected void updateItem(String item, boolean empty) {
            super.updateItem(item, empty);
            Copia copia = empty || getTableRow() == null ? null : getTableRow().getItem();
            if (copia == null) {
                setText(null);
                setGraphic(null);
                return;
            }
            setText(item);
            String icon = copia.lista() ? "check" : Copia.ERROR.equals(copia.estado()) ? "error" : "refresh";
            setGraphic(Icons.of(icon, 14));
            getStyleClass().removeAll("state-ok", "state-error", "state-running");
            getStyleClass().add(copia.lista() ? "state-ok" : Copia.ERROR.equals(copia.estado())
                    ? "state-error" : "state-running");
        }
    }
}
