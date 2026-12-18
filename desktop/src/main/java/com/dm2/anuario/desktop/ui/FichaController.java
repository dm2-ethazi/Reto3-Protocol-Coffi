package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiException;
import com.dm2.anuario.desktop.api.Json;
import com.dm2.anuario.desktop.log.RegistroCliente;
import com.dm2.anuario.desktop.model.Character;
import com.dm2.anuario.desktop.model.DocumentoXml;
import com.fasterxml.jackson.databind.JsonNode;
import javafx.animation.PauseTransition;
import javafx.beans.value.ChangeListener;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.Slider;
import javafx.scene.control.TextArea;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.util.Duration;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.media.Media;
import javafx.scene.media.MediaException;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javafx.stage.Modality;
import javafx.stage.Stage;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/** Ficha completa del personaje, servida por la API al abrirla (§6.2). */
public final class FichaController extends BaseController implements RoutedScreen, Refreshable {

    /** Ancho fijo de la columna de etiquetas: todas las filas quedan alineadas. */
    private static final double LABEL_WIDTH = 170;

    @FXML private MapaEsquematico mapa;
    @FXML private Label nameLabel;
    @FXML private Label houseLabel;
    @FXML private Label roleLabel;
    @FXML private Label videoEmptyLabel;
    @FXML private Label videoEmptyIcon;
    @FXML private ImageView portrait;
    @FXML private Label portraitEmpty;
    @FXML private StackPane portraitFrame;
    @FXML private FlowPane headerMarks;
    @FXML private Button restoreAllButton;
    @FXML private TextArea reviewArea;
    @FXML private Label reviewLabel;
    @FXML private Button editButton;
    @FXML private Button reportButton;
    @FXML private Button reviewButton;
    @FXML private Button backButton;
    @FXML private Button refreshButton;
    @FXML private Button deleteButton;
    @FXML private Button playButton;
    @FXML private Button fullButton;
    @FXML private Button retryVideoButton;
    @FXML private VBox dataTable;
    @FXML private StackPane videoSlot;
    @FXML private StackPane videoPlayer;
    @FXML private VBox videoEmpty;
    @FXML private MediaView videoView;

    /** Campos de fuente que se pueden restaurar, con la clave de su etiqueta (§4.2.2). */
    private static final Map<String, String> RESTORABLE = restorable();

    /** Ficha que se está mostrando; {@code null} mientras no llega del servidor. */
    private Character character;

    /** Última ficha pedida: una respuesta anterior se descarta. */
    private int request;

    /** Cambia al pintar otra ficha y al salir: retrato, documento y vídeo viejos se descartan. */
    private int generation;

    /** Identifica una versión del retrato dentro de la ficha. */
    private record PortraitKey(String slug, String ref) {}

    private final Map<PortraitKey, Image> portraits = new LinkedHashMap<>();
    private String requestedSlug;
    private long videoSize;

    /**
     * JavaFX rechaza a veces un MP4 válido (ERROR_MEDIA_INVALID) durante unas décimas de segundo.
     * Cada intento espera el doble que el anterior, empezando por {@link #VIDEO_RETRY_MS}.
     */
    private static final int VIDEO_ATTEMPTS = 5;
    private static final int VIDEO_RETRY_MS = 200;

    /** Mientras la vista está fuera de la escena se aplazan las cargas. */
    private boolean left;

    /** Reproductor del vídeo del alumno; {@code null} si no hay vídeo o no se puede leer. */
    private MediaPlayer player;

    /** Copia temporal del vídeo: el reproductor necesita un archivo, no bytes en memoria. */
    private Path videoFile;

    /** Ventana a pantalla completa del vídeo; {@code null} si está cerrada. */
    private Stage fullStage;

    /** Prepara iconos y textos accesibles; los datos se piden en {@link #onShown}. */
    @FXML
    private void initialize() {
        Ui.icon(editButton, "edit");
        Ui.icon(reportButton, "download");
        Ui.icon(reviewButton, "comment");
        Ui.icon(refreshButton, "refresh");
        Ui.icon(deleteButton, "delete");
        Ui.icon(backButton, "back");
        Ui.icon(restoreAllButton, "refresh");
        restoreAllButton.setText(i18n.t("restore.all"));
        Ui.tooltip(editButton, i18n, "tip.edit");
        Ui.tooltip(reportButton, i18n, "tip.report");
        Ui.accessible(reportButton, i18n.t("anuario.report"));
        Ui.tooltip(reviewButton, i18n, "tip.review");
        Ui.tooltip(refreshButton, i18n, "tip.refresh");
        Ui.tooltip(deleteButton, i18n, "tip.delete");
        Ui.tooltip(backButton, i18n, "tip.back");
        Ui.accessible(editButton, i18n.t("action.edit") + " (Ctrl+E)");
        reportButton.setDisable(true);
        Ui.accessible(deleteButton, i18n.t("action.delete"));
        Ui.accessible(reviewButton, i18n.t("ficha.editReview"));
        // El área va después de su título en el FXML: el enlace se hace aquí, ya con los dos creados.
        reviewLabel.setLabelFor(reviewArea);
        A11y.readOnly(reviewArea, i18n.t("ficha.review"));
        A11y.image(portrait, i18n.t("ficha.portraitA11y"));
        videoView.setAccessibleText(i18n.t("ficha.video"));
        nameLabel.setAccessibleRole(javafx.scene.AccessibleRole.TEXT);

        videoEmptyIcon.setGraphic(Icons.of("play", 30));
        playButton.setGraphic(Icons.of("play"));
        playButton.setAccessibleText(i18n.t("ficha.videoPlay"));
        portrait.fitWidthProperty().bind(portraitFrame.widthProperty().subtract(12));
        portrait.fitHeightProperty().bind(portraitFrame.heightProperty().subtract(12));
        fitVideo(videoSlot);
        videoSlot.setAccessibleText(i18n.t("ficha.video"));

        loadingMedia();
        Ui.icon(fullButton, "fullscreen");
        Ui.tooltip(fullButton, i18n, "ficha.videoFull");
        Ui.accessible(fullButton, i18n.t("ficha.videoFull"));
        fullButton.setDisable(true);

        // Al salir de la pantalla se corta el vídeo: no debe seguir sonando en otra vista.
        videoSlot.sceneProperty().addListener((observable, oldScene, scene) -> {
            if (scene == null) {
                left = true;
                request++;
                generation++;
                stopVideo();
            } else if (left) {
                left = false;
                if (character != null) {
                    bind(character);
                } else if (requestedSlug != null) {
                    load(requestedSlug);
                }
            }
        });
    }

    /** Abre la ficha del slug de la ruta; sin slug (o inválido) vuelve atrás. */
    @Override
    public void onShown(Route route) {
        if (route.slug() == null || route.slug().isBlank()) {
            nav.back();
            return;
        }
        reviewButton.setDisable(true);
        editButton.setDisable(true);
        deleteButton.setDisable(true);
        reportButton.setDisable(true);
        load(route.slug());
    }

    /** F5 vuelve a pedir la ficha del personaje que ya está en pantalla. */
    @Override
    public void refresh() {
        if (character != null) {
            load(character.slug);
        }
    }

    /**
     * Pide la ficha y desactiva las acciones hasta tener los datos. Si falla una recarga, los
     * datos que ya estaban en pantalla conservan sus acciones.
     */
    private void load(String slug) {
        requestedSlug = slug;
        if (character == null || !slug.equals(character.slug)) {
            generation++;
            character = null;
            portrait.setImage(null);
            stopVideo();
            loadingMedia();
        }
        if (left) {
            return;
        }
        setActionsDisabled(true);
        int current = ++request;
        Async.run(() -> api.character(slug), value -> {
            if (current == request) {
                bind(value);
            }
        }, error -> {
            if (current != request) {
                return;
            }
            if (character != null && slug.equals(character.slug)) {
                setActionsDisabled(false);
            } else {
                portraitStatus("ficha.portraitError");
                videoStatus("ficha.videoError");
            }
            Ui.error(i18n, window(), error);
        });
    }

    /** Activa o desactiva a la vez las acciones que necesitan la ficha cargada. */
    private void setActionsDisabled(boolean disabled) {
        reviewButton.setDisable(disabled);
        editButton.setDisable(disabled);
        deleteButton.setDisable(disabled);
        reportButton.setDisable(disabled);
    }

    /** Vuelca la ficha en la cabecera, la tabla y la reseña, y pide retrato y vídeo. */
    private void bind(Character value) {
        character = value;
        mapa.mostrar(value, i18n);
        nameLabel.setText(value.nombre == null || value.nombre.isBlank()
                ? i18n.t("ficha.unknown") : value.nombre);
        houseLabel.setText(i18n.house(value.casa));
        styleHouse(value.casa);
        roleLabel.setText(i18n.role(value.rol));

        paintData();
        paintReview();
        A11y.image(portrait, i18n.t("ficha.portraitA11y") + ": " + nameLabel.getText());
        A11y.announce(nameLabel, i18n.t("a11y.loaded") + " " + nameLabel.getText()
                + ", " + houseLabel.getText() + ", " + roleLabel.getText());

        setActionsDisabled(false);
        generation++;
        loadPortrait(value);
        loadDocumental(value.slug);
        loadVideo(value);
    }

    /** Los campos documentales llegan del documento XML y completan la tabla. */
    private void loadDocumental(String slug) {
        int current = generation;
        Async.run(() -> api.xmlDocument(slug), raw -> {
            if (current != generation) {
                return;
            }
            DocumentoXml.parse(raw.text(), raw.contentType()).aplicarA(character);
            paintData();
            paintReview();
        }, error -> {
            // Sin documento la ficha sigue siendo válida: esos campos quedan fuera de la tabla.
        });
    }

    /** Tabla de datos: una fila por campo con valor; los campos vacíos no ocupan sitio. */
    private void paintData() {
        dataTable.getChildren().clear();
        dataTable.getChildren().add(headerRow());
        int index = 0;
        index = row(index, "nombre_original", "ficha.originalName", originalName());
        index = row(index, "especie", "ficha.species", character.especie);
        index = row(index, "genero", "ficha.gender", genderText(character.genero));
        index = row(index, "patronus", "ficha.patronus", patronusText(character.patronus));
        index = listRow(index, "varita", "ficha.wand", FichaFormat.wands(character, i18n));
        index = listRow(index, "alias", "ficha.alias", character.alias);
        index = row(index, "nacimiento", "ficha.birth", FichaFormat.birth(character));
        index = row(index, "muerte", "ficha.death", FichaFormat.death(character, i18n));
        index = listRow(index, "familia", "ficha.family", character.familia);
        index = listRow(index, "puestos", "ficha.jobs", character.puestos);
        index = listRow(index, "titulos", "ficha.titles", character.titulos);
        index = row(index, null, "ficha.description", character.descripcion);
        row(index, null, "ficha.updated", FichaFormat.updated(character.actualizadoEn));
        paintMarks();
    }

    /**
     * Un personaje creado a mano no tiene origen que restaurar: no se marcan los campos como
     * editados. Solo se ofrecen los distintivos si la ficha viene de una importación.
     */
    private boolean hasSource() {
        return (character.importId != null && !character.importId.isBlank())
                || (character.potterdbId != null && !character.potterdbId.isBlank());
    }

    /** Distintivos de nombre y casa en la cabecera, y el botón «Restaurar todo». */
    private void paintMarks() {
        headerMarks.getChildren().clear();
        for (String field : List.of("nombre", "casa")) {
            if (hasSource() && character.editado(field)) {
                Label name = new Label(i18n.t(RESTORABLE.get(field)));
                name.getStyleClass().add("ficha-cell-label");
                HBox mark = editedBar(field);
                mark.getChildren().add(0, name);
                headerMarks.getChildren().add(mark);
            }
        }
        headerMarks.setVisible(!headerMarks.getChildren().isEmpty());
        headerMarks.setManaged(!headerMarks.getChildren().isEmpty());
        boolean several = editedFields().size() > 1;
        restoreAllButton.setVisible(several);
        restoreAllButton.setManaged(several);
    }

    /** Campos restaurables que la ficha tiene marcados como editados. */
    private List<String> editedFields() {
        if (!hasSource()) {
            return List.of();
        }
        return RESTORABLE.keySet().stream().filter(character::editado).toList();
    }

    /** Distintivo «editado» (icono y texto) con su botón «Restaurar». */
    private HBox editedBar(String field) {
        String name = i18n.t(RESTORABLE.get(field));
        Label mark = new Label(i18n.t("ficha.edited"), Icons.of("edit", 12));
        mark.getStyleClass().add("ficha-edited");
        mark.setAccessibleText(i18n.t("restore.markA11y", name));
        mark.setMinWidth(Region.USE_PREF_SIZE);
        Button restore = new Button(i18n.t("restore.one"));
        restore.getStyleClass().add("restore-button");
        restore.setMnemonicParsing(false);
        restore.setMinWidth(Region.USE_PREF_SIZE);
        restore.setAccessibleText(i18n.t("restore.oneA11y", name));
        restore.setOnAction(event -> restore(List.of(field)));
        HBox bar = new HBox(8, mark, restore);
        bar.setAlignment(Pos.CENTER_LEFT);
        return bar;
    }

    /** Restaura de una sola vez todos los campos editados. */
    @FXML
    private void restoreAll() {
        if (character != null) {
            restore(editedFields());
        }
    }

    /** Pide confirmación, restaura en el servidor y vuelve a cargar la ficha. */
    private void restore(List<String> fields) {
        if (character == null || fields.isEmpty()) {
            return;
        }
        String names = fields.stream().map(field -> i18n.t(RESTORABLE.get(field)))
                .collect(Collectors.joining(", "));
        if (!Ui.confirm(i18n, window(), i18n.t("restore.confirmHeader"),
                i18n.t("restore.confirmBody", names, character.nombre))) {
            return;
        }
        String slug = character.slug;
        dataTable.setDisable(true);
        headerMarks.setDisable(true);
        restoreAllButton.setDisable(true);
        Async.run(() -> api.restoreSource(slug, fields), result -> {
            unlockRestore();
            refresh();
            Ui.info(i18n, window(), i18n.t("restore.doneHeader"), restoreSummary(result));
        }, error -> {
            unlockRestore();
            if (error instanceof ApiException failure && Aviso.missingRoute(failure)) {
                Ui.info(i18n, window(), i18n.t("restore.confirmHeader"), i18n.t("restore.unavailable"));
            } else {
                Ui.error(i18n, window(), error);
            }
        });
    }

    /** Vuelve a activar los controles bloqueados mientras se restauraba. */
    private void unlockRestore() {
        dataTable.setDisable(false);
        headerMarks.setDisable(false);
        restoreAllButton.setDisable(false);
    }

    /** Resumen de la respuesta: qué se ha restaurado en cada almacén y qué se ha omitido. */
    private String restoreSummary(JsonNode result) {
        return i18n.t("restore.doneBody",
                fieldNames(result.path("restaurados").path("postgres")),
                fieldNames(result.path("restaurados").path("xml")),
                fieldNames(result.path("omitidos")));
    }

    /** Nombres visibles de una lista de campos del servidor; raya si viene vacía. */
    private String fieldNames(JsonNode fields) {
        List<String> names = new ArrayList<>();
        fields.forEach(node -> {
            String field = node.isTextual() ? node.asText() : node.path("campo").asText(node.toString());
            String key = RESTORABLE.get(field);
            names.add(key == null ? field : i18n.t(key));
        });
        return names.isEmpty() ? "—" : String.join(", ", names);
    }

    /** Campos restaurables en el orden de la ficha. */
    private static Map<String, String> restorable() {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("nombre", "restore.field.nombre");
        fields.put("casa", "restore.field.casa");
        fields.put("nombre_original", "ficha.originalName");
        fields.put("especie", "ficha.species");
        fields.put("genero", "ficha.gender");
        fields.put("patronus", "ficha.patronus");
        fields.put("varita", "ficha.wand");
        fields.put("alias", "ficha.alias");
        fields.put("nacimiento", "ficha.birth");
        fields.put("muerte", "ficha.death");
        fields.put("familia", "ficha.family");
        fields.put("puestos", "ficha.jobs");
        fields.put("titulos", "ficha.titles");
        return Collections.unmodifiableMap(fields);
    }

    /** Cabecera de la tabla: dos columnas, «campo» y «valor». */
    private HBox headerRow() {
        Label field = new Label(i18n.t("ficha.col.field"));
        field.getStyleClass().add("ficha-head-label");
        field.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        field.setMaxWidth(LABEL_WIDTH);
        field.setWrapText(true);
        field.setPrefWidth(LABEL_WIDTH);
        Label value = new Label(i18n.t("ficha.col.value"));
        value.getStyleClass().add("ficha-head-value");
        HBox.setHgrow(value, Priority.ALWAYS);
        HBox row = new HBox(field, value);
        row.getStyleClass().add("ficha-table-head");
        return row;
    }

    /**
     * Añade una fila y devuelve el índice siguiente; un valor vacío no crea fila, salvo que se
     * haya editado: entonces hace falta para poder restaurarlo.
     */
    private int row(int index, String field, String labelKey, String value) {
        boolean edited = field != null && hasSource() && character.editado(field);
        if (value == null || value.isBlank()) {
            if (!edited) {
                return index;
            }
            value = i18n.t("ficha.unknown");
        }
        return addRow(index, labelKey, value, edited ? field : null);
    }

    /** Fila con una lista: cada valor en su línea con viñeta y la marca de editado debajo. */
    private int listRow(int index, String field, String labelKey, List<String> values) {
        String text = values == null ? "" : values.stream()
                .filter(value -> value != null && !value.isBlank())
                .map(value -> "• " + value.trim())
                .collect(Collectors.joining("\n"));
        return row(index, field, labelKey, text);
    }

    /** Monta la fila; con {@code editedField} añade el distintivo y «Restaurar». */
    private int addRow(int index, String labelKey, String value, String editedField) {
        Label field = new Label(i18n.t(labelKey));
        field.getStyleClass().add("ficha-cell-label");
        field.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        field.setMaxWidth(LABEL_WIDTH);
        field.setWrapText(true);
        field.setPrefWidth(LABEL_WIDTH);
        Label text = new Label(value);
        text.getStyleClass().add("ficha-cell-value");
        text.setWrapText(true);
        text.setMaxWidth(Double.MAX_VALUE);
        field.setLabelFor(text);

        VBox valueBox = new VBox(4, text);
        valueBox.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(valueBox, Priority.ALWAYS);
        if (editedField != null) {
            valueBox.getChildren().add(editedBar(editedField));
        }

        HBox row = new HBox(field, valueBox);
        row.getStyleClass().add("ficha-row");
        row.setAccessibleRole(javafx.scene.AccessibleRole.TEXT);
        row.setAccessibleText(field.getText() + ": " + value);
        if (index % 2 == 1) {
            row.getStyleClass().add("ficha-row-alt");
        }
        dataTable.getChildren().add(row);
        return index + 1;
    }

    /** Texto de la reseña; sin reseña se explica que no hay, sin dejar el hueco vacío. */
    private void paintReview() {
        reviewArea.setText(character.resena == null || character.resena.isBlank()
                ? i18n.t("ficha.noReview") : character.resena);
    }

    /** Indica que todavía no se conocen las referencias de la ficha. */
    private void loadingMedia() {
        portraitStatus("ficha.portraitLoading");
        videoStatus("ficha.videoLoading");
    }

    /** Reintenta una sola vez cuando falla el transporte o el servidor. */
    private byte[] media(String slug, String type) {
        try {
            return api.media(slug, type);
        } catch (ApiException error) {
            if (error.status() != 0 && error.status() < 500 && error.status() != 408) {
                throw error;
            }
            return api.media(slug, type);
        }
    }

    /** Mantiene el último retrato del personaje hasta decodificar el nuevo. */
    private void loadPortrait(Character value) {
        if (value.retratoRef == null || value.retratoRef.isBlank()) {
            portrait.setImage(null);
            portraitStatus("ficha.noPortrait");
            return;
        }
        PortraitKey key = new PortraitKey(value.slug, value.retratoRef);
        if (portrait.getImage() == null) {
            portrait.setImage(portraits.get(key));
        }
        portraitStatus("ficha.portraitLoading");
        int current = generation;
        Async.run(() -> new Image(new ByteArrayInputStream(media(key.slug(), "retrato")),
                760, 760, true, true), image -> {
            if (current != generation) {
                return;
            }
            if (image.isError()) {
                portraitStatus("ficha.portraitError");
                return;
            }
            portraits.put(key, image);
            if (portraits.size() > 8) {
                portraits.remove(portraits.keySet().iterator().next());
            }
            portrait.setImage(image);
            portraitStatus(null);
        }, error -> {
            if (current == generation) {
                portraitStatus("ficha.portraitError");
            }
        });
    }

    /** El aviso solo ocupa el marco si no hay una imagen que mostrar. */
    private void portraitStatus(String key) {
        boolean empty = portrait.getImage() == null;
        portrait.setVisible(!empty);
        portraitEmpty.setVisible(empty);
        portraitEmpty.setManaged(empty);
        message(portraitEmpty, empty ? key : null);
    }

    /** Comparte el texto de estado entre la etiqueta y el lector de pantalla. */
    private void message(Label label, String key) {
        String text = key == null ? "" : i18n.t(key);
        label.setText(text);
        label.setAccessibleText(text);
        label.setGraphic(null);
        if ("ficha.portraitLoading".equals(key) || "ficha.videoLoading".equals(key)) {
            ProgressIndicator spinner = new ProgressIndicator();
            spinner.setMaxSize(28, 28);
            spinner.setAccessibleText(text);
            label.setGraphic(spinner);
        }
    }

    /** Publica el temporal solo después de escribir todos los bytes. */
    private void loadVideo(Character value) {
        stopVideo();
        if (value.videoRef == null || value.videoRef.isBlank()) {
            videoStatus("ficha.noVideo");
            return;
        }
        videoStatus("ficha.videoLoading");
        int current = generation;
        Async.run(() -> {
            byte[] bytes = media(value.slug, "video");
            Path file = Files.createTempFile("anuario-video-", ".mp4");
            try {
                Files.write(file, bytes);
            } catch (IOException failed) {
                delete(file);
                throw failed;
            }
            return file;
        }, file -> {
            if (current != generation) {
                delete(file);
                return;
            }
            videoFile = file;
            videoSize = file.toFile().length();
            startPlayer(file, 1);
        }, error -> {
            if (current == generation) {
                videoFailed(error);
            }
        });
    }

    /** Reutiliza la descarga completa salvo si desapareció o quedó truncada. */
    @FXML
    private void retryVideo() {
        if (videoFile != null && videoSize > 0 && videoFile.toFile().length() == videoSize) {
            videoStatus("ficha.videoLoading");
            startPlayer(videoFile, 1);
        } else if (character != null) {
            loadVideo(character);
        } else {
            load(requestedSlug);
        }
    }

    /**
     * Crea el reproductor; el hueco solo cambia cuando el vídeo ya está listo. Si falla antes de
     * estarlo, se repite con el mismo archivo y la rueda sigue girando hasta agotar los intentos.
     */
    private void startPlayer(Path file, int attempt) {
        try {
            MediaPlayer created = new MediaPlayer(new Media(file.toUri().toString()));
            player = created;
            // Cada aviso comprueba que su reproductor sigue siendo el vigente.
            created.setOnError(() -> {
                if (created != player) {
                    return;
                }
                MediaException error = created.getError() != null
                        ? created.getError() : created.getMedia().getError();
                if (attempt < VIDEO_ATTEMPTS && !videoPlayer.isManaged() && !damaged(error)) {
                    releasePlayer();
                    PauseTransition wait = new PauseTransition(
                            Duration.millis(VIDEO_RETRY_MS << (attempt - 1)));
                    wait.setOnFinished(event -> {
                        // Otra ficha, otra descarga o la salida ya han cambiado el archivo.
                        if (file.equals(videoFile) && player == null) {
                            startPlayer(file, attempt + 1);
                        }
                    });
                    wait.play();
                } else {
                    videoFailed(error);
                }
            });
            created.getMedia().setOnError(created.getOnError());
            created.setOnHalted(created.getOnError());
            // Al acabar vuelve al principio. En este orden: pausar antes o usar stop() lo deja clavado.
            created.setOnEndOfMedia(() -> {
                created.seek(Duration.ZERO);
                created.pause();
            });
            created.setOnReady(() -> {
                if (created == player) {
                    videoStatus(null);
                    paintPlayButton(created.getStatus());
                }
            });
            created.statusProperty().addListener((observable, oldStatus, status) -> {
                if (created == player) {
                    paintPlayButton(status);
                }
            });
            videoView.setMediaPlayer(created);
        } catch (RuntimeException error) {
            videoFailed(error);
        }
    }

    /** El archivo está dañado o no es un vídeo: repetir con la misma copia no sirve. */
    private static boolean damaged(Throwable error) {
        return error instanceof MediaException failure
                && (failure.getType() == MediaException.Type.MEDIA_CORRUPTED
                || failure.getType() == MediaException.Type.MEDIA_UNSUPPORTED);
    }

    /** Libera el reproductor fallido y conserva el archivo para reintentar. */
    private void videoFailed(Throwable error) {
        if (damaged(error)) {
            videoSize = 0;
        }
        if (error instanceof MediaException) {
            RegistroCliente.errorAsync(error);
        }
        releasePlayer();
        videoStatus("ficha.videoError");
    }

    /** Alterna entre reproducción, carga, ausencia y fallo recuperable. */
    private void videoStatus(String key) {
        boolean visible = key == null;
        videoPlayer.setVisible(visible);
        videoPlayer.setManaged(visible);
        videoEmpty.setVisible(!visible);
        videoEmpty.setManaged(!visible);
        fullButton.setDisable(!visible);
        message(videoEmptyLabel, key);
        boolean retry = "ficha.videoError".equals(key);
        retryVideoButton.setVisible(retry);
        retryVideoButton.setManaged(retry);
        boolean absent = "ficha.noVideo".equals(key);
        videoEmptyIcon.setVisible(absent);
        videoEmptyIcon.setManaged(absent);
    }

    /** Abre el vídeo a pantalla completa; el reproductor es el mismo, no se reinicia. */
    @FXML
    private void openFullscreen() {
        if (player == null || fullStage != null) {
            return;
        }
        MediaPlayer active = player;
        Slider progress = new Slider(0, active.getTotalDuration().toSeconds(), 0);
        progress.setId("videoProgress");
        progress.setAccessibleText(i18n.t("ficha.videoPosition"));
        progress.setBlockIncrement(5);
        HBox.setHgrow(progress, Priority.ALWAYS);
        Label time = new Label();
        time.setMinWidth(Region.USE_PREF_SIZE);
        String total = clock(active.getTotalDuration());
        ChangeListener<Duration> tick = (observable, old, position) -> {
            if (!progress.isValueChanging() && !progress.isPressed()) {
                progress.setValue(position.toSeconds());
                time.setText(clock(position) + " / " + total);
            }
        };
        tick.changed(null, null, active.getCurrentTime());
        active.currentTimeProperty().addListener(tick);
        progress.addEventFilter(MouseEvent.MOUSE_RELEASED,
                event -> active.seek(Duration.seconds(progress.getValue())));
        progress.setOnKeyReleased(event -> {
            if (event.getCode().isArrowKey() || event.getCode() == KeyCode.HOME
                    || event.getCode() == KeyCode.END) {
                active.seek(Duration.seconds(progress.getValue()));
            }
        });
        showFullscreen(progress, time, () -> active.currentTimeProperty().removeListener(tick));
    }

    /** Tiempo transcurrido en minutos y segundos. */
    private static String clock(Duration position) {
        int seconds = (int) position.toSeconds();
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    /** Traslada la única vista y su botón sin cambiar el reproductor ni su estado. */
    void showFullscreen(Slider progress, Label time, Runnable cleanup) {
        Button close = new Button();
        close.setId("fullscreenClose");
        close.setGraphic(Icons.of("fullscreenExit", 22));
        close.getStyleClass().add("video-full-close");
        close.setAccessibleText(i18n.t("action.close"));
        close.setOnAction(event -> closeFullscreen());

        HBox controls = new HBox(14, progress, time, close);
        controls.setAlignment(Pos.CENTER);
        controls.getStyleClass().add("video-controls");
        StackPane screen = new StackPane();
        screen.setMinSize(0, 0);
        screen.setPrefSize(0, 0);
        VBox.setVgrow(screen, Priority.ALWAYS);
        VBox root = new VBox(screen, controls);
        root.setStyle("-fx-background-color: #000000;");
        Scene scene = new Scene(root, 960, 540);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                event.consume();
                closeFullscreen();
            } else if (event.getCode() == KeyCode.SPACE) {
                event.consume();
                togglePlay();
            }
        });
        Theme.apply(scene, config.theme());

        Stage stage = new Stage();
        stage.initOwner(window());
        stage.initModality(Modality.WINDOW_MODAL);
        stage.setTitle(i18n.t("ficha.videoFull"));
        stage.setScene(scene);
        Ui.applyIcon(stage);
        stage.setFullScreenExitHint("");
        stage.setFullScreenExitKeyCombination(KeyCombination.NO_MATCH);
        stage.setFullScreen(true);
        stage.setOnHidden(event -> {
            cleanup.run();
            screen.getChildren().remove(videoView);
            controls.getChildren().remove(playButton);
            videoPlayer.getChildren().addAll(0, List.of(videoView, playButton));
            fitVideo(videoSlot);
            fullStage = null;
        });
        fullStage = stage;
        videoPlayer.getChildren().removeAll(videoView, playButton);
        screen.getChildren().add(videoView);
        controls.getChildren().add(0, playButton);
        fitVideo(screen);
        stage.show();
    }

    /** Ajusta el vídeo al contenedor activo sin afectar a la relación de aspecto. */
    private void fitVideo(StackPane container) {
        videoView.fitHeightProperty().bind(container.heightProperty().subtract(4));
        videoView.fitWidthProperty().bind(container.widthProperty().subtract(4));
    }

    /** Cierra la ventana a pantalla completa sin tocar la reproducción. */
    private void closeFullscreen() {
        if (fullStage != null) {
            fullStage.close();
        }
    }

    /** Para el vídeo, libera el reproductor y borra la copia temporal. */
    private void stopVideo() {
        releasePlayer();
        delete(videoFile);
        videoFile = null;
    }

    /** Invalida los avisos pendientes antes de liberar los recursos nativos. */
    private void releasePlayer() {
        closeFullscreen();
        MediaPlayer previous = player;
        player = null;
        videoView.setMediaPlayer(null);
        if (previous != null) {
            previous.dispose();
        }
    }

    /** Elimina la copia local del vídeo. */
    private void delete(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // Windows puede retenerlo un instante: se reintenta al cerrar la aplicación.
            file.toFile().deleteOnExit();
        }
    }

    /** Botón de reproducción: alterna entre play y pausa. */
    @FXML
    private void togglePlay() {
        if (player == null) {
            return;
        }
        if (player.getStatus() == MediaPlayer.Status.PLAYING) {
            player.pause();
        } else {
            player.play();
        }
    }

    /** El icono y el texto accesible del botón siguen al estado del reproductor. */
    private void paintPlayButton(MediaPlayer.Status status) {
        boolean playing = status == MediaPlayer.Status.PLAYING;
        playButton.setGraphic(Icons.of(playing ? "pause" : "play"));
        playButton.setAccessibleText(i18n.t(playing ? "ficha.videoPause" : "ficha.videoPlay"));
    }

    /** Nombre original de PotterDB cuando el canónico ya es otro; si son iguales, no hay fila. */
    private String originalName() {
        String original = character.nombreOriginal;
        if (original == null || original.isBlank() || original.equals(character.nombre)) {
            return "";
        }
        return original;
    }

    /** Género en el idioma activo; un valor que no nombra hombre ni mujer se deja tal cual. */
    private String genderText(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String text = raw.toLowerCase(Locale.ROOT);
        if (text.contains("female") || text.contains("woman") || text.contains("girl")) {
            return i18n.t("filter.gender.female");
        }
        if (text.contains("male") || text.contains("man") || text.contains("boy")) {
            return i18n.t("filter.gender.male");
        }
        return raw;
    }

    /** Patrónus conocido en el idioma activo; si no está en la lista, se deja el original. */
    private String patronusText(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String key = AnuarioController.patronusKey(raw);
        if (key == null) {
            return raw;
        }
        String label = i18n.t("patronus." + key);
        return label.equals("patronus." + key) ? raw : label;
    }

    /** Colorea la etiqueta de casa con la clase CSS de esa casa. */
    private void styleHouse(String house) {
        houseLabel.getStyleClass().removeIf(style -> style.startsWith("house-"));
        houseLabel.getStyleClass().add("house-tag");
        if (house != null && !house.isBlank()) {
            houseLabel.getStyleClass().add("house-" + house.toLowerCase());
        }
    }

    /** Abrir el editor; también se invoca con Ctrl+E desde el shell. */
    @FXML
    public void editCharacter() {
        if (character != null) {
            nav.showEditor(character.copy());
        }
    }

    /** Reseña enviada que todavía no ha confirmado el servidor. */
    private String pendingReview;

    /** Entrega la reseña si la sesión caduca mientras el servidor la está guardando. */
    String unsavedDraft() {
        return pendingReview;
    }

    /** La reseña es el único campo escribible de la capa documental: se guarda por la ruta XML. */
    @FXML
    private void editReview() {
        if (character == null) {
            return;
        }
        Ui.multilineInput(i18n, window(), i18n.t("resena.header", character.nombre), character.resena)
                .ifPresent(text -> {
                    pendingReview = Json.mapper().createObjectNode().put("slug", character.slug)
                            .put("resena", text).toPrettyString();
                    Async.run(() -> api.updateResena(character.slug, text), updated -> {
                        pendingReview = null;
                        character.resena = text;
                        paintReview();
                        Ui.info(i18n, window(), i18n.t("resena.savedHeader"), i18n.t("resena.savedBody"));
                    }, error -> Ui.error(i18n, window(), error));
                });
    }

    /** Abre directamente la vista previa de la ficha cargada. */
    @FXML
    private void downloadReport() {
        if (character != null) InformeDialog.preview(i18n, window(), api, List.of(character), true);
    }

    /** Borrar la ficha tras confirmar; el servidor deja la lápida y se vuelve al anuario. */
    @FXML
    private void deleteCharacter() {
        if (character == null) {
            return;
        }
        boolean confirmed = Ui.confirm(i18n, window(),
                i18n.t("delete.header", character.nombre),
                i18n.t("delete.body", character.nombre, character.slug));
        if (!confirmed) {
            return;
        }
        deleteButton.setDisable(true);
        Async.run(() -> {
            api.delete(character.slug);
            return character.slug;
        }, deleted -> nav.show(Destination.ANUARIO), error -> {
            deleteButton.setDisable(false);
            Ui.error(i18n, window(), error);
        });
    }

    /** Volver a la pantalla anterior del historial. */
    @FXML
    private void goBack() {
        nav.back();
    }

    /** Ventana de la ficha, dueña de los diálogos. */
    private javafx.stage.Window window() {
        return nameLabel.getScene() == null ? null : nameLabel.getScene().getWindow();
    }

}
