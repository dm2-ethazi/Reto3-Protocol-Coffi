package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.api.ApiException;
import com.dm2.anuario.desktop.api.Json;
import com.dm2.anuario.desktop.model.Character;
import com.dm2.anuario.desktop.model.DocumentoXml;
import com.fasterxml.jackson.databind.JsonNode;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.concurrent.Task;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.stage.FileChooser;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.stage.Window;
import javafx.util.StringConverter;
import org.w3c.dom.Document;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Pantalla «Capas» (§6.2): el documento de cada capa, la edición de la ficha documental en XML,
 * las consultas Q1–Q6 y el informe de importación.
 */
public final class CapasController extends BaseController implements RoutedScreen, Refreshable {

    /** Capas del contrato; solo xml y binary admiten escritura. */
    private static final List<String> LAYERS = List.of("json", "csv", "xml", "binary", "relational");

    /** Catálogo Q1–Q6 con los parámetros que pide cada consulta. */
    private static final Map<String, List<String>> QUERIES = queries();

    @FXML private Button backButton;
    @FXML private ComboBox<String> layerBox;
    @FXML private TextField searchField;
    @FXML private Button searchButton;
    @FXML private ComboBox<Character> characterBox;
    @FXML private Button viewButton;
    @FXML private Label noticeLabel;
    @FXML private VBox documentStatus;
    @FXML private TextArea documentArea;
    @FXML private Button copyButton;
    @FXML private Button downloadButton;
    @FXML private VBox formPane;
    @FXML private TextArea reviewField;
    @FXML private TextField birthField;
    @FXML private TextField deathField;
    @FXML private TextArea familyField;
    @FXML private TextArea jobsField;
    @FXML private TextArea titlesField;
    @FXML private Button saveButton;
    @FXML private VBox saveStatus;
    @FXML private ComboBox<String> queryBox;
    @FXML private Label queryDescription;
    @FXML private VBox paramsBox;
    @FXML private Button runButton;
    @FXML private VBox queryStatus;
    @FXML private Label compareLabel;
    @FXML private TableView<JsonNode> resultTable;
    @FXML private TextArea resultArea;
    @FXML private Tab documentsTab;
    @FXML private Tab importTab;
    @FXML private VBox importBox;

    private final Aviso documentNotice = new Aviso();
    private final Aviso saveNotice = new Aviso();
    private final Aviso queryNotice = new Aviso();

    /** Solo aparece si se guardó pero falló la lectura de vuelta. */
    private final Button rereadButton = new Button();

    /** Lectores de los parámetros de la consulta elegida. */
    private final Map<String, Supplier<String>> params = new LinkedHashMap<>();

    private ImportacionView importView;

    /** Documento que se está viendo, tal como llegó del servidor. */
    private ApiClient.Raw document;
    private String documentLayer;
    private String documentSlug = "";

    /** Valores leídos del XML: solo se guarda lo que difiere de ellos. */
    private DocumentoXml.Documento original;

    /** Números de petición: una respuesta atrasada no pisa a la última. */
    private int documentRequest;
    private int queryRequest;

    /** Evita recargar mientras la propia pantalla rellena los desplegables. */
    private boolean filling;

    /** Prepara los controles de las capas de persistencia. */
    @FXML
    private void initialize() {
        initMedia();
        documentStatus.getChildren().add(documentNotice);
        saveStatus.getChildren().add(saveNotice);
        rereadButton.setText(i18n.t("capas.reread"));
        rereadButton.setId("rereadButton");
        rereadButton.setMnemonicParsing(false);
        rereadButton.setOnAction(event -> requestReread());
        Ui.icon(rereadButton, "refresh");
        showReread(false);
        saveStatus.getChildren().add(rereadButton);
        queryStatus.getChildren().add(queryNotice);

        Ui.icon(backButton, "back");
        Ui.icon(searchButton, "search");
        Ui.icon(viewButton, "visibility");
        Ui.icon(copyButton, "list");
        Ui.icon(downloadButton, "download");
        Ui.icon(saveButton, "save");
        Ui.icon(runButton, "play");
        Ui.tooltip(saveButton, i18n, "capas.tip.save");

        layerBox.setConverter(converter(layer -> i18n.t("capas.layer." + layer)));
        characterBox.setConverter(converter(this::characterLabel));
        queryBox.setConverter(converter(id -> id + " · " + i18n.t("capas.query." + id)));

        filling = true;
        layerBox.setItems(FXCollections.observableArrayList(LAYERS));
        layerBox.setValue("xml");
        Character all = new Character();
        characterBox.setItems(FXCollections.observableArrayList(all));
        characterBox.setValue(all);
        queryBox.setItems(FXCollections.observableArrayList(QUERIES.keySet()));
        queryBox.setValue("Q1");
        filling = false;

        A11y.combo(layerBox, i18n.t("capas.layer"));
        A11y.combo(characterBox, i18n.t("capas.character"));
        A11y.combo(queryBox, i18n.t("capas.query"));
        A11y.readOnly(documentArea, i18n.t("capas.document"));
        A11y.readOnly(resultArea, i18n.t("capas.result"));

        layerBox.setOnAction(event -> userReload());
        characterBox.setOnAction(event -> userReload());
        searchField.setOnAction(event -> search());
        queryBox.setOnAction(event -> paintParams());
        resultTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        resultTable.setPlaceholder(new Label(i18n.t("capas.noRows")));

        importView = new ImportacionView(api, i18n);
        importBox.getChildren().add(importView);
        importTab.selectedProperty().addListener((observable, old, selected) -> {
            if (selected) {
                importView.opened();
            }
        });
        paintParams();
    }

    /** Inicializa la vista al entrar en la pantalla. */
    @Override
    public void onShown(Route route) {
        reload();
    }

    /** F5 recarga la pestaña visible; si se perderían cambios, pregunta antes. */
    @Override
    public void refresh() {
        if (importTab.isSelected()) {
            importView.refresh();
        } else {
            userReload();
        }
    }

    /** ¿Se puede perder lo que hay en el formulario? Sin cambios, sí; con ellos se pregunta. */
    boolean confirmDiscard() {
        if (original == null || !formPane.isVisible() || changes().isEmpty()) {
            return true;
        }
        return Ui.confirm(i18n, window(), i18n.t("capas.discard.header"),
                i18n.t("capas.discard.body", documentSlug));
    }

    /**
     * Cambios del documento aún sin guardar, como JSON legible, para no perderlos si la sesión
     * caduca. Devuelve {@code null} si no hay cambios.
     */
    String unsavedDraft() {
        if (original == null || !formPane.isVisible()) {
            return null;
        }
        Map<String, Object> pending = changes();
        if (pending.isEmpty()) {
            return null;
        }
        try {
            return Json.mapper().writerWithDefaultPrettyPrinter().writeValueAsString(pending);
        } catch (com.fasterxml.jackson.core.JsonProcessingException exception) {
            return pending.toString();
        }
    }

    /** Recarga pedida por el usuario; si no quiere perder los cambios, se deshace la elección. */
    @FXML
    private void userReload() {
        if (filling) {
            return;
        }
        if (confirmDiscard()) {
            reload();
            return;
        }
        Platform.runLater(() -> {
            filling = true;
            layerBox.setValue(documentLayer);
            characterBox.getItems().stream().filter(item -> item.slug.equals(documentSlug))
                    .findFirst().ifPresent(characterBox::setValue);
            filling = false;
        });
    }

    /** Ctrl+B: el buscador de documentos. */
    void focusSearch() {
        documentsTab.getTabPane().getSelectionModel().select(documentsTab);
        Platform.runLater(() -> {
            searchField.requestFocus();
            searchField.selectAll();
        });
    }

    /** Ctrl+Enter: ejecuta la consulta elegida si esa es la pestaña visible. */
    void runSelectedQuery() {
        if (!documentsTab.isSelected() && !importTab.isSelected() && !runButton.isDisabled()) {
            runQuery();
        }
    }

    /** Vuelve al anuario. */
    @FXML
    private void goBack() {
        nav.show(Destination.ANUARIO);
    }

    // --- Documentos ---------------------------------------------------------------------

    /** Busca por nombre o alias y, si el texto es un slug, también por slug. */
    @FXML
    private void search() {
        String text = searchField.getText() == null ? "" : searchField.getText().trim();
        if (!confirmDiscard()) {
            return;
        }
        // Ya confirmado: lo que haya en el formulario no se vuelve a preguntar.
        original = null;
        showForm(false);
        if (text.isEmpty()) {
            characterBox.setValue(characterBox.getItems().get(0));
            return;
        }
        searchButton.setDisable(true);
        documentNotice.busy(i18n.t("capas.searching"));
        Async.run(() -> {
            Map<String, Character> found = new LinkedHashMap<>();
            if (text.matches("[a-z0-9]+(-[a-z0-9]+)*")) {
                try {
                    Character exact = api.character(text);
                    found.put(exact.slug, exact);
                } catch (ApiException missing) {
                    if (!"CHARACTER_NOT_FOUND".equals(missing.code())) {
                        throw missing;
                    }
                }
            }
            for (Character item : api.characters(text, null, null, 1, 20, "nombre").items()) {
                found.putIfAbsent(item.slug, item);
            }
            return new ArrayList<>(found.values());
        }, found -> {
            searchButton.setDisable(false);
            filling = true;
            Character all = characterBox.getItems().get(0);
            characterBox.getItems().setAll(all);
            characterBox.getItems().addAll(found);
            characterBox.setValue(found.isEmpty() ? all : found.get(0));
            filling = false;
            if (found.isEmpty()) {
                showMedia(false);
                documentNotice.info(i18n.t("capas.noMatches", text));
            } else {
                reload();
            }
        }, error -> {
            searchButton.setDisable(false);
            documentNotice.error(i18n, error);
        });
    }

    /** Pide el documento de la capa y el personaje elegidos. */
    private void reload() {
        if (filling || layerBox.getValue() == null) {
            return;
        }
        String layer = layerBox.getValue();
        Character selected = characterBox.getValue();
        String slug = selected == null ? "" : selected.slug;
        int current = ++documentRequest;

        showMedia(false);
        paintNotice(layer);
        clearDocument();
        documentNotice.busy(i18n.t("capas.loading"));
        Async.run(() -> api.source(layer, slug), raw -> {
            if (current != documentRequest) {
                return;
            }
            showDocument(layer, slug, raw);
            documentNotice.clear();
        }, error -> {
            if (current == documentRequest) {
                documentNotice.error(i18n, error);
            }
        });
    }

    /** Aviso de solo lectura de las capas que no se editan aquí. */
    private void paintNotice(String layer) {
        boolean readOnly = !"xml".equals(layer) && !"binary".equals(layer);
        if (readOnly) {
            noticeLabel.setText(i18n.t("capas.readOnly." + layer));
            noticeLabel.setGraphic(Icons.of("info", 14));
        }
        noticeLabel.setVisible(readOnly);
        noticeLabel.setManaged(readOnly);
    }

    /** Limpia la vista y el estado del documento actual. */
    private void clearDocument() {
        document = null;
        original = null;
        documentArea.clear();
        copyButton.setDisable(true);
        downloadButton.setDisable(true);
        saveNotice.clear();
        showReread(false);
        freezeForm(false);
        showForm(false);
    }

    /** Muestra la respuesta de la capa seleccionada. */
    private void showDocument(String layer, String slug, ApiClient.Raw raw) {
        document = raw;
        documentLayer = layer;
        documentSlug = slug;
        documentArea.setText(readable(raw));
        if ("binary".equals(layer) && !slug.isEmpty()) {
            loadMedia(slug, raw);
        }
        copyButton.setDisable(false);
        downloadButton.setDisable(false);
        if ("xml".equals(layer) && !slug.isEmpty()) {
            fillForm(DocumentoXml.parse(raw.text(), raw.contentType()));
            showForm(true);
        }
    }

    /** JSON y XML en una sola línea se sangran para leerlos; la descarga lleva los bytes. */
    private static String readable(ApiClient.Raw raw) {
        String text = raw.text().strip();
        try {
            if (text.startsWith("{") || text.startsWith("[")) {
                return Json.mapper().writerWithDefaultPrettyPrinter()
                        .writeValueAsString(Json.mapper().readTree(text));
            }
            if (text.startsWith("<") && text.indexOf('\n') < 0) {
                DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
                factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
                Document tree = factory.newDocumentBuilder()
                        .parse(new ByteArrayInputStream(raw.body()));
                TransformerFactory transformers = TransformerFactory.newInstance();
                transformers.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
                Transformer transformer = transformers.newTransformer();
                transformer.setOutputProperty(OutputKeys.INDENT, "yes");
                transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
                transformer.setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "2");
                StringWriter out = new StringWriter();
                transformer.transform(new DOMSource(tree), new StreamResult(out));
                return out.toString();
            }
        } catch (Exception unreadable) {
            // Si no se puede sangrar, se muestra tal cual llegó.
        }
        return text;
    }

    /** Copia el documento abierto al portapapeles. */
    @FXML
    private void copyDocument() {
        ClipboardContent content = new ClipboardContent();
        content.putString(documentArea.getText());
        Clipboard.getSystemClipboard().setContent(content);
        documentNotice.ok(i18n.t("capas.copied"));
    }

    /** Guarda el documento abierto en el fichero elegido. */
    @FXML
    private void downloadDocument() {
        if (document == null) {
            return;
        }
        String extension = switch (documentLayer) {
            case "csv" -> "csv";
            case "xml" -> document.text().strip().startsWith("<") ? "xml" : "json";
            default -> "json";
        };
        String name = documentLayer + "-" + (documentSlug.isEmpty() ? "anuario" : documentSlug);
        Ui.saveFile(i18n, window(), name + "." + extension, document.body());
    }

    // --- Medios de la capa binaria -----------------------------------------------------

    @FXML private ScrollPane mediaPane;
    @FXML private VBox mediaStatus;
    @FXML private VBox mediaActions;
    @FXML private Region mediaBusy;
    @FXML private ImageView portraitImage;
    @FXML private Label portraitInfo;
    @FXML private Label videoInfo;
    @FXML private ProgressBar mediaProgress;
    @FXML private Button cancelMedia;
    @FXML private Button uploadPortrait;
    @FXML private Button uploadVideo;
    @FXML private Button deletePortrait;
    @FXML private Button deleteVideo;

    private final Aviso mediaNotice = new Aviso();
    private Task<Void> transfer;

    /** Configura los controles de medios y sus nombres accesibles. */
    private void initMedia() {
        mediaStatus.getChildren().add(mediaNotice);
        for (Button button : List.of(uploadPortrait, uploadVideo, deletePortrait, deleteVideo)) {
            button.setAccessibleText(button.getText());
            button.setWrapText(true);
            button.setMinHeight(32);
            button.setMaxWidth(Double.MAX_VALUE);
        }
        portraitInfo.accessibleTextProperty().bind(portraitInfo.textProperty());
        videoInfo.accessibleTextProperty().bind(videoInfo.textProperty());
        uploadPortrait.setOnAction(event -> chooseMedia(false));
        uploadVideo.setOnAction(event -> chooseMedia(true));
        deletePortrait.setOnAction(event -> removeMedia("retrato", deletePortrait));
        deleteVideo.setOnAction(event -> removeMedia("video", deleteVideo));
        cancelMedia.setOnAction(event -> {
            if (transfer != null) {
                transfer.cancel();
            }
        });
    }

    /** Oculta el panel cuando deja de corresponder al documento actual. */
    private void showMedia(boolean visible) {
        mediaPane.setManaged(visible);
        mediaPane.setVisible(visible);
        mediaNotice.clear();
    }

    /** Lee los metadatos de binary y carga únicamente la miniatura del retrato. */
    private void loadMedia(String slug, ApiClient.Raw raw) {
        showMedia(true);
        int current = documentRequest;
        portraitImage.setImage(null);
        portraitImage.setManaged(false);
        portraitInfo.setText(i18n.t("ficha.noPortrait"));
        videoInfo.setText(i18n.t("ficha.noVideo"));
        deletePortrait.setDisable(true);
        deleteVideo.setDisable(true);
        try {
            for (JsonNode item : Json.mapper().readTree(raw.body())) {
                if ("video".equals(item.path("tipo").asText())) {
                    deleteVideo.setDisable(false);
                    videoInfo.setText(i18n.t("media.video", item.path("duracion_s").asText("—"),
                            size(item.path("bytes"))));
                } else if ("retrato".equals(item.path("tipo").asText())) {
                    deletePortrait.setDisable(false);
                    portraitInfo.setText(i18n.t("ficha.portrait"));
                    Async.run(() -> new Image(new ByteArrayInputStream(api.media(slug, "retrato")),
                            300, 236, true, true), image -> {
                        if (current == documentRequest) {
                            portraitImage.setManaged(true);
                            portraitImage.setImage(image);
                        }
                    }, error -> {
                        if (current == documentRequest) {
                            mediaNotice.error(i18n, error);
                        }
                    });
                }
            }
        } catch (java.io.IOException error) {
            mediaNotice.error(i18n, error);
        }
    }

    /** El selector limita las extensiones y el servidor comprueba el contenido. */
    private void chooseMedia(boolean video) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle((video ? uploadVideo : uploadPortrait).getText());
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                i18n.t(video ? "ficha.video" : "ficha.portrait"),
                video ? List.of("*.mp4", "*.mov", "*.webm") : List.of("*.jpg", "*.jpeg", "*.png", "*.webp")));
        String slug = documentSlug;
        var file = chooser.showOpenDialog(window());
        if (file != null) {
            changeMedia(() -> {
                if (video) {
                    api.uploadVideo(slug, file.toPath(), value -> Platform.runLater(() ->
                            mediaProgress.setProgress(value == 1 ? -1 : value)));
                } else {
                    api.uploadPortrait(slug, file.toPath());
                }
                return null;
            }, true);
        }
    }

    /** Confirma el medio y el personaje antes del borrado. */
    private void removeMedia(String type, Button button) {
        String slug = documentSlug;
        if (Ui.confirm(i18n, window(), button.getText(), i18n.t("media.confirm", slug))) {
            changeMedia(() -> {
                api.deleteMedia(slug, type);
                return null;
            }, false);
        }
    }

    /** Una operación por pantalla; al cancelar se interrumpe también la petición HTTP. */
    private void changeMedia(Callable<Void> work, boolean upload) {
        mediaNotice.clear();
        mediaProgress.setProgress(-1);
        cancelMedia.setVisible(upload);
        cancelMedia.setManaged(upload);
        mediaBusy.setVisible(true);
        mediaBusy.setManaged(true);
        mediaActions.setDisable(true);
        transfer = Async.run(work, ignored -> finishMedia(null), this::finishMedia);
        transfer.setOnCancelled(event -> finishMedia(null));
    }

    /** Recupera los controles y vuelve a leer los medios de la selección vigente. */
    private void finishMedia(Throwable error) {
        transfer = null;
        mediaBusy.setVisible(false);
        mediaBusy.setManaged(false);
        mediaActions.setDisable(false);
        if (error == null) {
            if (mediaPane.isVisible()) {
                reload();
            }
        } else {
            mediaNotice.error(i18n, error);
        }
    }

    // --- Edición documental -------------------------------------------------------------

    /** Controla la visibilidad y el espacio del formulario documental. */
    private void showForm(boolean visible) {
        formPane.setVisible(visible);
        formPane.setManaged(visible);
    }

    /** Rellena el formulario con los valores documentales. */
    private void fillForm(DocumentoXml.Documento values) {
        original = values;
        reviewField.setText(Objects.toString(values.resena(), ""));
        birthField.setText(Objects.toString(values.nacimiento(), ""));
        deathField.setText(Objects.toString(values.muerte(), ""));
        familyField.setText(String.join("\n", values.familia()));
        jobsField.setText(String.join("\n", values.puestos()));
        titlesField.setText(String.join("\n", values.titulos()));
        freezeForm(false);
        saveButton.setDisable(false);
    }

    /** Mientras hay un PUT o un GET en marcha no se escribe: se perdería al releer. */
    private void freezeForm(boolean frozen) {
        for (var field : List.of(reviewField, birthField, deathField, familyField, jobsField, titlesField)) {
            field.setEditable(!frozen);
        }
    }

    /** Controla la visibilidad de la comparación tras volver a leer. */
    private void showReread(boolean visible) {
        rereadButton.setVisible(visible);
        rereadButton.setManaged(visible);
    }

    /** Campos que difieren del documento: enviar el resto los marcaría como editados. */
    private Map<String, Object> changes() {
        Map<String, Object> changes = new LinkedHashMap<>();
        putText(changes, "resena", reviewField.getText(), original.resena());
        putText(changes, "nacimiento", birthField.getText(), original.nacimiento());
        putText(changes, "muerte", deathField.getText(), original.muerte());
        putList(changes, "familia", familyField.getText(), original.familia());
        putList(changes, "puestos", jobsField.getText(), original.puestos());
        putList(changes, "titulos", titlesField.getText(), original.titulos());
        return changes;
    }

    /** Añade un campo de texto si difiere del original. */
    private static void putText(Map<String, Object> changes, String field, String value, String old) {
        String text = value == null ? "" : value.strip();
        if (!text.equals(Objects.toString(old, "").strip())) {
            changes.put(field, text);
        }
    }

    /** Añade un campo de lista si difiere del original. */
    private static void putList(Map<String, Object> changes, String field, String value, List<String> old) {
        List<String> items = lines(value);
        if (!items.equals(old)) {
            changes.put(field, items);
        }
    }

    /** Guarda por la ruta XML y vuelve a leer el documento (T-13); también con Ctrl+S. */
    @FXML
    public void save() {
        if (original == null || !documentsTab.isSelected() || !formPane.isVisible()
                || saveButton.isDisabled()) {
            return;
        }
        Map<String, Object> changes = changes();
        if (changes.isEmpty()) {
            saveNotice.info(i18n.t("capas.noChanges"));
            return;
        }
        String slug = documentSlug;
        int current = documentRequest;
        DocumentoXml.Documento sent = formValues();
        if (saveButton.isFocused()) {
            reviewField.requestFocus();
        }
        saveButton.setDisable(true);
        showReread(false);
        freezeForm(true);
        saveNotice.busy(i18n.t("capas.saving"));
        Async.run(() -> api.updateDocumental(slug, changes), saved -> {
            if (current == documentRequest) {
                // El servidor ya tiene lo enviado: es la nueva base para detectar cambios.
                original = sent;
                reread(slug, current);
            }
        }, error -> {
            if (current == documentRequest) {
                freezeForm(false);
                saveButton.setDisable(false);
                saveNotice.error(i18n, error);
            }
        });
    }

    /** Lo que hay escrito ahora en el formulario. */
    private DocumentoXml.Documento formValues() {
        return new DocumentoXml.Documento(birthField.getText(), deathField.getText(),
                lines(familyField.getText()), lines(jobsField.getText()), lines(titlesField.getText()),
                reviewField.getText(), original.editados());
    }

    /** Convierte las líneas del formulario en valores individuales. */
    private static List<String> lines(String value) {
        return Objects.toString(value, "").lines()
                .map(String::strip).filter(line -> !line.isEmpty()).toList();
    }

    /** Releer a petición: sustituye el borrador, así que pregunta si hay cambios nuevos. */
    private void requestReread() {
        if (!confirmDiscard()) {
            return;
        }
        if (rereadButton.isFocused()) {
            reviewField.requestFocus();
        }
        showReread(false);
        saveButton.setDisable(true);
        freezeForm(true);
        reread(documentSlug, documentRequest);
    }

    /** Lectura de vuelta: lo que se enseña es lo que ha quedado en BaseX. */
    private void reread(String slug, int current) {
        saveNotice.busy(i18n.t("capas.rereading"));
        Async.run(() -> api.source("xml", slug), raw -> {
            if (current != documentRequest) {
                return;
            }
            showDocument("xml", slug, raw);
            saveNotice.ok(i18n.t("capas.saved",
                    LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss"))));
        }, error -> {
            if (current == documentRequest) {
                // El borrador se conserva y se puede volver a guardar o a leer.
                freezeForm(false);
                saveButton.setDisable(false);
                showReread(true);
                saveNotice.fail(i18n.t("capas.savedNoRead") + " " + Aviso.describe(i18n, error));
            }
        });
    }

    // --- Consultas XQuery ---------------------------------------------------------------

    /** Construye el catálogo de consultas. */
    private static Map<String, List<String>> queries() {
        Map<String, List<String>> queries = new LinkedHashMap<>();
        queries.put("Q1", List.of("casa"));
        queries.put("Q2", List.of("texto"));
        queries.put("Q3", List.of());
        queries.put("Q4", List.of("slug", "campo", "valor"));
        queries.put("Q5", List.of("slug"));
        queries.put("Q6", List.of("slug"));
        return queries;
    }

    /** Dibuja los campos de la consulta elegida. */
    private void paintParams() {
        String id = queryBox.getValue();
        queryDescription.setText(i18n.t("capas.query." + id + ".detail"));
        paramsBox.getChildren().clear();
        params.clear();
        queryNotice.clear();
        showResult(null);
        for (String name : QUERIES.get(id)) {
            Node control;
            switch (name) {
                case "casa" -> control = choice(name,
                        List.of("Gryffindor", "Slytherin", "Ravenclaw", "Hufflepuff", "sin-casa"));
                case "campo" -> control = choice(name, DocumentoXml.CAMPOS);
                case "valor" -> {
                    TextArea area = new TextArea();
                    area.setPrefRowCount(3);
                    area.setWrapText(true);
                    area.setPromptText(i18n.t("capas.param.valorHint"));
                    area.setAccessibleHelp(area.getPromptText());
                    params.put(name, area::getText);
                    control = area;
                }
                default -> {
                    TextField field = new TextField("slug".equals(name) ? documentSlug : "");
                    field.setId("queryParam-" + name);
                    field.setOnAction(event -> runQuery());
                    params.put(name, () -> field.getText().strip());
                    control = field;
                }
            }
            Label label = new Label(i18n.t("capas.param." + name));
            label.getStyleClass().add("field-label");
            label.setMinWidth(Region.USE_PREF_SIZE);
            label.setLabelFor(control);
            if (control instanceof ComboBox<?> combo) {
                A11y.combo(combo, label.getText());
            }
            paramsBox.getChildren().add(new VBox(4, label, control));
        }
    }

    /** Crea un parámetro de consulta restringido a las opciones indicadas. */
    private ComboBox<String> choice(String name, List<String> values) {
        ComboBox<String> box = new ComboBox<>(FXCollections.observableArrayList(values));
        box.getSelectionModel().selectFirst();
        box.setMaxWidth(Double.MAX_VALUE);
        box.setMinWidth(Region.USE_PREF_SIZE);
        params.put(name, box::getValue);
        return box;
    }

    /** Ejecuta la consulta con los parámetros de la pantalla. */
    @FXML
    private void runQuery() {
        String id = queryBox.getValue();
        Map<String, String> variables = new LinkedHashMap<>();
        params.forEach((name, value) -> variables.put(name, value.get()));
        // Q6 borra el documento y Q4 con el valor vacío retira el campo: se pregunta antes.
        boolean destructive = "Q6".equals(id) || "Q4".equals(id) && variables.get("valor").isBlank();
        if (destructive && !Ui.confirm(i18n, window(), i18n.t("capas.confirmHeader"),
                i18n.t("capas.confirm." + id, variables.get("slug"), variables.getOrDefault("campo", "")))) {
            return;
        }
        int current = ++queryRequest;
        runButton.setDisable(true);
        showResult(null);
        queryNotice.busy(i18n.t("capas.running", id));
        Async.run(() -> api.xquery(id, variables), body -> {
            runButton.setDisable(false);
            if (current != queryRequest) {
                return;
            }
            showResult(body);
            queryNotice.ok(i18n.t("capas.rows", id, body.path("total").asInt(body.path("filas").size())));
            compare(id, variables, current);
            if ("Q4".equals(id) || "Q6".equals(id)) {
                userReload();
            }
        }, error -> {
            runButton.setDisable(false);
            if (current == queryRequest) {
                queryNotice.error(i18n, error);
            }
        });
    }

    /** Q1 y Q3 se acompañan del recuento de PostgreSQL para compararlos (T-23). */
    private void compare(String id, Map<String, String> variables, int current) {
        Callable<String> work;
        if ("Q1".equals(id) && !"sin-casa".equals(variables.get("casa"))) {
            work = () -> i18n.t("capas.pg.house", variables.get("casa"),
                    String.valueOf(api.characters(null, variables.get("casa"), null, 1, 1, null).total()));
        } else if ("Q3".equals(id)) {
            work = () -> i18n.t("capas.pg.houses", api.houses().stream()
                    .map(house -> house.nombre() + " " + house.personajes())
                    .collect(Collectors.joining(" · ")));
        } else {
            return;
        }
        Async.run(work, text -> {
            if (current == queryRequest) {
                showCompare(text);
            }
        }, error -> {
            if (current == queryRequest) {
                showCompare(i18n.t("capas.pg.fail") + " " + Aviso.describe(i18n, error));
            }
        });
    }

    /** Muestra los datos de comparación. */
    private void showCompare(String text) {
        compareLabel.setText(text == null ? "" : text);
        compareLabel.setVisible(text != null);
        compareLabel.setManaged(text != null);
    }

    /** Las filas planas van a la tabla; cualquier otra forma, como texto. */
    private void showResult(JsonNode body) {
        showCompare(null);
        resultTable.getColumns().clear();
        resultTable.getItems().clear();
        resultArea.clear();
        boolean table = body != null && tabular(body.path("filas"));
        boolean text = body != null && !table;
        resultTable.setVisible(table);
        resultTable.setManaged(table);
        resultArea.setVisible(text);
        resultArea.setManaged(text);
        if (text) {
            resultArea.setText(body.has("filas") && body.path("filas").isEmpty()
                    ? i18n.t("capas.noRows") : body.toPrettyString());
        }
        if (!table) {
            return;
        }
        Set<String> keys = new LinkedHashSet<>();
        body.path("filas").forEach(row -> row.fieldNames().forEachRemaining(keys::add));
        for (String key : keys) {
            TableColumn<JsonNode, String> column = new TableColumn<>(key);
            column.setCellValueFactory(cell ->
                    new ReadOnlyStringWrapper(cellText(cell.getValue().path(key))));
            column.setCellFactory(CapasController::wrappingCell);
            // La columna del texto largo es ancha; si no caben todas, la tabla se desplaza.
            column.setPrefWidth("valor".equals(key) || "errores".equals(key) ? 420 : 170);
            resultTable.getColumns().add(column);
        }
        body.path("filas").forEach(resultTable.getItems()::add);
        resultTable.applyCss();
        resultTable.layout();
        Ui.fitTableHeaders(resultTable);
    }

    /** ¿Son todas las filas objetos con valores simples o listas de valores simples? */
    private static boolean tabular(JsonNode rows) {
        if (!rows.isArray() || rows.isEmpty()) {
            return false;
        }
        for (JsonNode row : rows) {
            if (!row.isObject()) {
                return false;
            }
            for (JsonNode value : row) {
                if (value.isObject()) {
                    return false;
                }
                for (JsonNode item : value) {
                    if (item.isContainerNode()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** Convierte un resultado de consulta en texto para la celda. */
    private String cellText(JsonNode value) {
        if (value.isMissingNode() || value.isNull() || value.isArray() && value.isEmpty()) {
            return "—";
        }
        if (value.isBoolean()) {
            return i18n.t(value.asBoolean() ? "capas.yes" : "capas.no");
        }
        if (value.isArray()) {
            List<String> items = new ArrayList<>();
            value.forEach(item -> items.add(item.asText()));
            return String.join("\n", items);
        }
        return value.asText();
    }

    /** Celda que envuelve el texto: una reseña larga no se corta. */
    private static TableCell<JsonNode, String> wrappingCell(TableColumn<JsonNode, String> column) {
        return new TableCell<>() {
            private final Text text = new Text();

            {
                setAccessibleText("");
                text.getStyleClass().add("capas-cell");
                text.wrappingWidthProperty().bind(column.widthProperty().subtract(18));
                setPrefHeight(USE_COMPUTED_SIZE);
            }

            /** Actualiza el contenido visible de la celda reutilizable. */
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                text.setText(empty ? "" : item);
                setAccessibleText(empty ? "" : column.getText() + ": " + item);
                setGraphic(empty ? null : text);
            }
        };
    }

    // --- Utilidades ---------------------------------------------------------------------

    /** Da el nombre visible del personaje. */
    private String characterLabel(Character character) {
        return character.slug.isEmpty() ? i18n.t("capas.allCharacters")
                : character.nombre + " (" + character.slug + ")";
    }

    /** Crea un conversor de valores para mostrar sus nombres. */
    private static <T> StringConverter<T> converter(Function<T, String> label) {
        return new StringConverter<>() {
            /** Devuelve la etiqueta del valor indicado. */
            @Override
            public String toString(T value) {
                return value == null ? "" : label.apply(value);
            }

            /** Impide la conversión inversa de una etiqueta informativa. */
            @Override
            public T fromString(String text) {
                return null;
            }
        };
    }

    /** Devuelve la ventana que contiene la pantalla. */
    private Window window() {
        return layerBox.getScene() == null ? null : layerBox.getScene().getWindow();
    }

    /** Tamaño legible del vídeo («12,0 MB») en el idioma activo; una raya si no llega. */
    private String size(JsonNode bytes) {
        if (!bytes.canConvertToLong()) {
            return "—";
        }
        double megas = bytes.asLong() / (1024.0 * 1024.0);
        return String.format(java.util.Locale.forLanguageTag(i18n.language()), "%.1f MB", megas);
    }
}
