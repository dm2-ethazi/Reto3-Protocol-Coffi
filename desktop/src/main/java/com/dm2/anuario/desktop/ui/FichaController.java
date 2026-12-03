package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.model.Character;
import com.dm2.anuario.desktop.model.DocumentoXml;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Control;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Ficha completa del personaje, servida por la API al abrirla (§6.2). */
public final class FichaController extends BaseController implements RoutedScreen, Refreshable {

    /** El contrato acepta retratos de hasta 8 MB; el servidor vuelve a comprobarlo. */
    private static final long MAX_PORTRAIT_BYTES = 8L * 1024 * 1024;

    @FXML private Label nameLabel;
    @FXML private Label houseLabel;
    @FXML private Label roleLabel;
    @FXML private Label vitalLabel;
    @FXML private Label speciesValue;
    @FXML private Label genderValue;
    @FXML private Label patronusValue;
    @FXML private Label wandValue;
    @FXML private Label aliasValue;
    @FXML private Label locationValue;
    @FXML private Label mediaValue;
    @FXML private Label updatedValue;
    @FXML private Label sourceValue;
    @FXML private Label birthValue;
    @FXML private Label deathValue;
    @FXML private Label familyValue;
    @FXML private Label jobsValue;
    @FXML private Label titlesValue;
    @FXML private Label reviewTitle;
    @FXML private Label editHint;
    @FXML private ImageView portrait;
    @FXML private StackPane portraitFrame;
    @FXML private TextArea reviewArea;
    @FXML private Button editButton;
    @FXML private Button reviewButton;
    @FXML private Button documentalButton;
    @FXML private Button portraitButton;
    @FXML private Button backButton;
    @FXML private Button refreshButton;

    private Character character;

    @FXML
    private void initialize() {
        Ui.icon(editButton, "edit");
        Ui.icon(reviewButton, "comment");
        Ui.icon(documentalButton, "edit");
        Ui.icon(portraitButton, "save");
        Ui.icon(refreshButton, "refresh");
        Ui.icon(backButton, "back");
        Ui.tooltip(editButton, i18n, "tip.edit");
        Ui.tooltip(reviewButton, i18n, "tip.review");
        Ui.tooltip(documentalButton, i18n, "tip.editDocumental");
        Ui.tooltip(portraitButton, i18n, "tip.uploadPortrait");
        Ui.tooltip(refreshButton, i18n, "tip.refresh");
        Ui.tooltip(backButton, i18n, "tip.back");
        Ui.accessible(editButton, i18n.t("action.edit") + " (Ctrl+E)");
        Ui.accessible(reviewButton, i18n.t("ficha.editReview"));
        Ui.accessible(documentalButton, i18n.t("ficha.editDocumental"));
        Ui.accessible(portraitButton, i18n.t("ficha.uploadPortrait"));
        reviewArea.setAccessibleText(i18n.t("ficha.review"));
        portrait.setAccessibleText(i18n.t("ficha.portraitA11y"));
    }

    @Override
    public void onShown(Route route) {
        if (route.slug() == null || route.slug().isBlank()) {
            nav.back();
            return;
        }
        reviewButton.setDisable(true);
        editButton.setDisable(true);
        documentalButton.setDisable(true);
        portraitButton.setDisable(true);
        load(route.slug());
    }

    @Override
    public void refresh() {
        if (character != null) {
            load(character.slug);
        }
    }

    private void load(String slug) {
        reviewButton.setDisable(true);
        editButton.setDisable(true);
        documentalButton.setDisable(true);
        portraitButton.setDisable(true);
        Async.run(() -> api.character(slug), this::bind, error -> Ui.error(i18n, window(), error));
    }

    private void bind(Character value) {
        character = value;
        nameLabel.setText(Ui.orDash(value.nombre));
        houseLabel.setText(i18n.house(value.casa));
        styleHouse(value.casa);
        roleLabel.setText(Ui.orDash(value.rol));
        vitalLabel.setText(value.vivo == null ? i18n.t("ficha.unknown")
                : i18n.t(value.vivo ? "ficha.alive" : "ficha.dead"));

        speciesValue.setText(marked(value.especie, value.editado("especie")));
        genderValue.setText(marked(value.genero, value.editado("genero")));
        patronusValue.setText(marked(value.patronus, value.editado("patronus")));
        wandValue.setText(marked(value.varitaTexto(), value.editado("varita")));
        aliasValue.setText(marked(Ui.list(value.alias), value.editado("alias")));
        locationValue.setText(location(value));
        mediaValue.setText(media(value));
        updatedValue.setText(Ui.orDash(value.actualizadoEn));
        sourceValue.setText(Ui.orDash(value.potterdbId));
        paintDocumental();

        reviewButton.setDisable(false);
        editButton.setDisable(false);
        documentalButton.setDisable(false);
        portraitButton.setDisable(false);
        loadPortrait(value);
        loadDocumental(value.slug);
    }

    /** Los seis campos documentales viven en BaseX: la ficha los completa con su documento. */
    private void loadDocumental(String slug) {
        Async.run(() -> api.xmlDocument(slug), raw -> {
            if (character == null || !slug.equals(character.slug)) {
                return;
            }
            DocumentoXml.parse(raw.text(), raw.contentType()).aplicarA(character);
            paintDocumental();
        }, error -> {
            // Sin documento la ficha sigue siendo válida: los campos documentales quedan sin dato.
        });
    }

    private void paintDocumental() {
        birthValue.setText(marked(character.nacimiento, character.editado("nacimiento")));
        deathValue.setText(marked(character.muerte, character.editado("muerte")));
        familyValue.setText(marked(Ui.list(character.familia), character.editado("familia")));
        jobsValue.setText(marked(Ui.list(character.puestos), character.editado("puestos")));
        titlesValue.setText(marked(Ui.list(character.titulos), character.editado("titulos")));
        reviewArea.setText(character.resena == null || character.resena.isBlank()
                ? i18n.t("ficha.noReview") : character.resena);
    }

    private void loadPortrait(Character value) {
        portrait.setImage(null);
        boolean hasPortrait = value.retratoRef != null && !value.retratoRef.isBlank();
        showPortrait(hasPortrait);
        if (!hasPortrait) {
            return;
        }
        Async.run(() -> api.media(value.slug, "retrato"),
                bytes -> {
                    Image image = new Image(new ByteArrayInputStream(bytes));
                    if (image.isError()) {
                        showPortrait(false);
                    } else {
                        portrait.setImage(image);
                    }
                },
                error -> showPortrait(false));
    }

    /** El marco y la imagen se ocultan juntos para no dejar un recuadro vacío en la ficha. */
    private void showPortrait(boolean visible) {
        portrait.setVisible(visible);
        portraitFrame.setVisible(visible);
        portraitFrame.setManaged(visible);
    }

    private String location(Character value) {
        if (!value.tieneUbicacion()) {
            return "—";
        }
        String place = value.nombreLugar == null || value.nombreLugar.isBlank()
                ? i18n.t("ficha.noPlace") : value.nombreLugar;
        return place + " · " + value.latitud + ", " + value.longitud;
    }

    private String media(Character value) {
        StringBuilder builder = new StringBuilder();
        builder.append(i18n.t("ficha.portrait")).append(": ")
                .append(value.retratoRef == null ? "—" : value.retratoRef);
        builder.append(" · ").append(i18n.t("ficha.video")).append(": ")
                .append(value.videoRef == null ? "—" : value.videoRef);
        if (value.videoDuracionS != null) {
            builder.append(" (").append(value.videoDuracionS).append(" s)");
        }
        return builder.toString();
    }

    private String marked(String value, boolean edited) {
        String text = Ui.orDash(value);
        return edited ? text + "  ✎ " + i18n.t("ficha.edited") : text;
    }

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

    @FXML
    private void editReview() {
        if (character == null) {
            return;
        }
        Ui.multilineInput(i18n, window(), i18n.t("resena.header", character.nombre), character.resena)
                .ifPresent(text -> Async.run(() -> api.updateResena(character.slug, text), updated -> {
                    character.resena = text;
                    reviewArea.setText(text);
                    Ui.info(i18n, window(), i18n.t("resena.savedHeader"), i18n.t("resena.savedBody"));
                }, error -> Ui.error(i18n, window(), error)));
    }

    /** Los seis campos documentales, en un solo PUT a la ruta XML (§4.4, §6.2). */
    @FXML
    private void editDocumental() {
        if (character == null) {
            return;
        }
        Optional<Map<String, Object>> changes = documentalDialog();
        if (changes.isEmpty()) {
            return;
        }
        Map<String, Object> campos = changes.get();
        if (campos.isEmpty()) {
            Ui.info(i18n, window(), i18n.t("documental.title"), i18n.t("documental.empty"));
            return;
        }
        documentalButton.setDisable(true);
        Async.run(() -> api.updateDocumental(character.slug, campos), updated -> {
            documentalButton.setDisable(false);
            load(character.slug);
            Ui.info(i18n, window(), i18n.t("documental.savedHeader"), i18n.t("documental.savedBody"));
        }, error -> {
            documentalButton.setDisable(false);
            Ui.error(i18n, window(), error);
        });
    }

    private Optional<Map<String, Object>> documentalDialog() {
        Dialog<Map<String, Object>> dialog = new Dialog<>();
        dialog.initOwner(window());
        dialog.setTitle(i18n.t("documental.title"));
        dialog.setHeaderText(i18n.t("documental.header", character.nombre));

        TextField nacimiento = new TextField(nullToEmpty(character.nacimiento));
        TextField muerte = new TextField(nullToEmpty(character.muerte));
        TextField familia = new TextField(String.join(" | ", character.familia));
        TextField puestos = new TextField(String.join(" | ", character.puestos));
        TextField titulos = new TextField(String.join(" | ", character.titulos));
        TextArea resena = new TextArea(nullToEmpty(character.resena));
        resena.setPrefRowCount(6);
        resena.setWrapText(true);

        GridPane grid = new GridPane();
        grid.setHgap(12);
        grid.setVgap(8);
        ColumnConstraints labels = new ColumnConstraints();
        labels.setMinWidth(120);
        labels.setPrefWidth(130);
        ColumnConstraints values = new ColumnConstraints();
        values.setMinWidth(260);
        values.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().addAll(labels, values);
        row(grid, 0, "ficha.birth", nacimiento);
        row(grid, 1, "ficha.death", muerte);
        row(grid, 2, "ficha.family", familia);
        row(grid, 3, "ficha.jobs", puestos);
        row(grid, 4, "ficha.titles", titulos);
        row(grid, 5, "ficha.review", resena);

        VBox content = new VBox(10, hint(i18n.t("documental.hint")), grid, hint(i18n.t("documental.listHint")));
        dialog.getDialogPane().setContent(content);

        ButtonType save = new ButtonType(i18n.t("action.save"), ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType(i18n.t("action.cancel"), ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().setAll(save, cancel);
        Ui.prepare(dialog);
        dialog.setResultConverter(button -> button == save
                ? changes(nacimiento, muerte, familia, puestos, titulos, resena) : null);
        return dialog.showAndWait();
    }

    private void row(GridPane grid, int index, String labelKey, Control control) {
        Label label = new Label(i18n.t(labelKey));
        label.getStyleClass().add("field-label");
        label.setLabelFor(control);
        control.setAccessibleText(i18n.t(labelKey));
        grid.add(label, 0, index);
        grid.add(control, 1, index);
    }

    private Label hint(String text) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.getStyleClass().add("muted");
        return label;
    }

    /** Solo viaja lo que cambia: el backend valida el XSD y rechaza el resto. */
    private Map<String, Object> changes(TextField nacimiento, TextField muerte, TextField familia,
                                        TextField puestos, TextField titulos, TextArea resena) {
        Map<String, Object> campos = new LinkedHashMap<>();
        putText(campos, "nacimiento", character.nacimiento, nacimiento.getText());
        putText(campos, "muerte", character.muerte, muerte.getText());
        putList(campos, "familia", character.familia, familia.getText());
        putList(campos, "puestos", character.puestos, puestos.getText());
        putList(campos, "titulos", character.titulos, titulos.getText());
        putText(campos, "resena", character.resena, resena.getText());
        return campos;
    }

    private void putText(Map<String, Object> campos, String campo, String previous, String current) {
        String before = previous == null ? "" : previous;
        String after = current == null ? "" : current.trim();
        if (!before.equals(after)) {
            campos.put(campo, after);
        }
    }

    private void putList(Map<String, Object> campos, String campo, List<String> previous, String current) {
        List<String> after = split(current);
        if (!new ArrayList<>(previous).equals(after)) {
            campos.put(campo, after);
        }
    }

    private static List<String> split(String text) {
        List<String> values = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return values;
        }
        for (String part : text.split("\\s*\\|\\s*|\\s*,\\s*")) {
            if (!part.isBlank()) {
                values.add(part.trim());
            }
        }
        return values;
    }

    /** El retrato se sube en un PUT con los bytes; el servidor valida MIME y tamaño. */
    @FXML
    private void uploadPortrait() {
        if (character == null) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle(i18n.t("ficha.uploadTitle"));
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                i18n.t("ficha.uploadFilter"), "*.jpg", "*.jpeg", "*.png"));
        File file = chooser.showOpenDialog(window());
        if (file == null) {
            return;
        }
        byte[] content;
        try {
            content = Files.readAllBytes(file.toPath());
        } catch (IOException exception) {
            Ui.error(i18n, window(), exception);
            return;
        }
        if (content.length > MAX_PORTRAIT_BYTES) {
            Ui.info(i18n, window(), i18n.t("ficha.uploadTitle"), i18n.t("ficha.uploadTooLarge"));
            return;
        }
        String type = file.getName().toLowerCase().endsWith(".png") ? "image/png" : "image/jpeg";
        portraitButton.setDisable(true);
        Async.run(() -> api.uploadPortrait(character.slug, content, type), saved -> {
            portraitButton.setDisable(false);
            load(character.slug);
            Ui.info(i18n, window(), i18n.t("ficha.uploadedHeader"), i18n.t("ficha.uploadedBody"));
        }, error -> {
            portraitButton.setDisable(false);
            Ui.error(i18n, window(), error);
        });
    }

    @FXML
    private void goBack() {
        nav.back();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private javafx.stage.Window window() {
        return nameLabel.getScene() == null ? null : nameLabel.getScene().getWindow();
    }

}
