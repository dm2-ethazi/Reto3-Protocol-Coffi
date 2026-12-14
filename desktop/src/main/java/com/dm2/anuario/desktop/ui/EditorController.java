package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiException;
import com.dm2.anuario.desktop.model.Character;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;

/** Editor: alta, modificación y borrado con validación previa y confirmación (§6.2). */
public final class EditorController extends BaseController implements RoutedScreen {

    /** Casas del contrato cuando {@code GET /houses} no responde. */
    private static final List<String> FALLBACK_HOUSES =
            List.of("Gryffindor", "Slytherin", "Ravenclaw", "Hufflepuff");

    /** Especies que ya existen en el anuario; el resto se crea con «Nueva especie». */
    public static final List<String> SPECIES = List.of(
            "Acromantula", "Augurey", "Basilisk", "Boggart", "Bowtruckle", "Cat", "Centaur",
            "Common Welsh Green", "Dementor", "Demiguise", "Dog", "Dragon", "Dwarf", "Elf",
            "Ghost", "Giant", "Goblin", "Hag", "Half-giant", "Hebridean Black", "Hippogriff",
            "House-elf", "Human", "Human (werewolf)", "Humans", "Kneazle", "Merpeople", "Niffler",
            "Norwegian Ridgeback", "Occamy", "Owl", "Phoenix", "Poltergeist", "Puffskein",
            "Selkie", "Thestral", "Troll", "Unicorn", "Vampire", "Werewolf");

    /** Marca interna del elemento «Nueva especie»: no es una especie, no se guarda. */
    private static final String NEW_SPECIES = "\u0000nueva-especie";

    /** Intentos al generar el slug: si el nombre ya existe, se prueba con un número detrás. */
    private static final int MAX_SLUG_ATTEMPTS = 20;

    /** Longitud máxima del slug que admite el servidor. */
    private static final int MAX_SLUG_LENGTH = 120;

    /** Números con coma o punto decimal y, si se admite, signo negativo. */
    private static final String NUMBER_PATTERN = "\\d*([.,]\\d*)?";

    @FXML private Label formTitle;
    @FXML private Label errorLabel;
    @FXML private TextField nameField;
    @FXML private ComboBox<String> houseBox;
    @FXML private ComboBox<String> roleBox;
    @FXML private ComboBox<String> speciesBox;
    @FXML private TextField genderField;
    @FXML private TextField patronusField;
    @FXML private TextField aliasField;
    @FXML private TextField wandWoodField;
    @FXML private TextField wandCoreField;
    @FXML private TextField wandCmField;
    @FXML private TextField latField;
    @FXML private TextField lonField;
    @FXML private TextField placeField;
    @FXML private CheckBox muggleBox;
    @FXML private Button saveButton;
    @FXML private Button cancelButton;

    /** Especies que ofrece el desplegable: las de partida más las creadas en esta sesión. */
    private final List<String> species = new ArrayList<>(SPECIES);

    /** Evita que rellenar el desplegable de especies dispare el filtro o el «Nueva especie». */
    private boolean fillingSpecies;

    /** Ficha que se edita; {@code null} cuando el formulario es un alta. */
    private Character original;

    /** {@code true} si estamos dando de alta una ficha nueva. */
    private boolean creating = true;

    @FXML
    /** Prepara iconos, textos accesibles y desplegables; los datos llegan en {@link #onShown}. */
    private void initialize() {
        Ui.icon(saveButton, "save");
        Ui.icon(cancelButton, "close");
        Ui.tooltip(saveButton, i18n, "tip.save");
        Ui.tooltip(cancelButton, i18n, "tip.cancel");
        Ui.accessible(saveButton, i18n.t("action.save") + " (Ctrl+S)");
        Ui.accessible(nameField, i18n.t("editor.name"));
        Ui.accessible(houseBox, i18n.t("editor.house"));
        Ui.accessible(roleBox, i18n.t("editor.role"));
        Ui.accessible(speciesBox, i18n.t("ficha.species"));
        Ui.accessible(genderField, i18n.t("ficha.gender"));
        Ui.accessible(patronusField, i18n.t("ficha.patronus"));
        Ui.accessible(aliasField, i18n.t("ficha.alias"));
        Ui.accessible(wandWoodField, i18n.t("editor.wandWood"));
        Ui.accessible(wandCoreField, i18n.t("editor.wandCore"));
        Ui.accessible(wandCmField, i18n.t("editor.wandCm"));
        Ui.accessible(latField, i18n.t("editor.lat"));
        Ui.accessible(lonField, i18n.t("editor.lon"));
        Ui.accessible(placeField, i18n.t("editor.place"));
        Ui.accessible(muggleBox, i18n.t("editor.muggle"));
        // Icono delante de cada campo y ancho acotado: el formulario no se estira.
        FieldIcons.decorate(nameField, "person", 300);
        FieldIcons.decorate(houseBox, "home", 300);
        FieldIcons.decorate(roleBox, "badge", 300);
        FieldIcons.decorate(speciesBox, "pets", 300);
        FieldIcons.decorate(genderField, "face", 300);
        FieldIcons.decorate(patronusField, "shield", 300);
        FieldIcons.decorate(aliasField, "tag", 640);
        FieldIcons.decorate(wandWoodField, "wand", 300);
        FieldIcons.decorate(wandCoreField, "wand", 300);
        FieldIcons.decorate(wandCmField, "straighten", 300);
        FieldIcons.decorate(latField, "place", 300);
        FieldIcons.decorate(lonField, "place", 300);
        FieldIcons.decorate(placeField, "place", 300);
        onlyNumbers(wandCmField, false);
        onlyNumbers(latField, true);
        onlyNumbers(lonField, true);
        errorLabel.setAccessibleRole(javafx.scene.AccessibleRole.TEXT);
        houseBox.setConverter(new StringConverter<>() {
            /** Muestra «sin casa» cuando el campo está vacío. */
            @Override
            public String toString(String value) {
                return value == null || value.isBlank() ? i18n.t("house.none") : value;
            }

            /** Normaliza lo que escribe el usuario; vacío significa «sin casa». */
            @Override
            public String fromString(String text) {
                return text == null ? "" : text.trim();
            }
        });
        roleBox.setConverter(roleConverter());
        ObservableList<String> roles = FXCollections.observableArrayList("");
        roles.addAll(Character.ROLES);
        roleBox.setItems(roles);
        prepareSpecies();
        showError(null);
        loadHouses(null);
    }

    /** Las tres cajas de números solo aceptan dígitos, separador decimal y, si toca, el signo. */
    private static void onlyNumbers(TextField field, boolean signed) {
        String pattern = signed ? "-?" + NUMBER_PATTERN : NUMBER_PATTERN;
        UnaryOperator<TextFormatter.Change> filter = change ->
                change.getControlNewText().matches(pattern) ? change : null;
        field.setTextFormatter(new TextFormatter<>(filter));
    }

    /** El desplegable de especies es editable: lo escrito filtra la lista y también vale como valor. */
    private void prepareSpecies() {
        speciesBox.setEditable(true);
        speciesBox.setConverter(new StringConverter<>() {
            /** El elemento «Nueva especie» se muestra con su etiqueta traducida. */
            @Override
            public String toString(String value) {
                if (value == null) {
                    return "";
                }
                return NEW_SPECIES.equals(value) ? i18n.t("editor.newSpecies") : value;
            }

            /** El texto escrito se usa tal cual: el desplegable no impone una especie. */
            @Override
            public String fromString(String text) {
                return text == null ? "" : text.trim();
            }
        });
        speciesBox.setOnAction(event -> {
            if (!fillingSpecies && NEW_SPECIES.equals(speciesBox.getValue())) {
                createSpecies();
            }
        });
        speciesBox.getEditor().textProperty().addListener((observable, old, text) -> {
            if (!fillingSpecies) {
                filterSpecies(text);
            }
        });
        fillSpecies(null);
    }

    /** Deja en el desplegable las especies que contienen el texto escrito y la opción de crear. */
    private void filterSpecies(String text) {
        String needle = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        List<String> values = new ArrayList<>();
        for (String value : species) {
            if (needle.isEmpty() || value.toLowerCase(Locale.ROOT).contains(needle)) {
                values.add(value);
            }
        }
        values.add(NEW_SPECIES);
        fillingSpecies = true;
        speciesBox.setItems(FXCollections.observableArrayList(values));
        fillingSpecies = false;
    }

    /** Rellena el desplegable entero y deja elegida la especie pedida, si existe. */
    private void fillSpecies(String selected) {
        List<String> values = new ArrayList<>(species);
        values.add(NEW_SPECIES);
        fillingSpecies = true;
        speciesBox.setItems(FXCollections.observableArrayList(values));
        speciesBox.setValue(selected);
        speciesBox.getEditor().setText(selected == null ? "" : selected);
        fillingSpecies = false;
    }

    /** Ventana pequeña para crear una especie; al aceptarla se añade a la lista y se elige. */
    private void createSpecies() {
        Dialog<String> dialog = new Dialog<>();
        dialog.initOwner(window());
        dialog.setTitle(i18n.t("editor.newSpeciesTitle"));
        dialog.setHeaderText(i18n.t("editor.newSpeciesTitle"));

        TextField field = new TextField();
        field.setPromptText(i18n.t("editor.newSpeciesPrompt"));
        field.setAccessibleText(i18n.t("editor.newSpeciesPrompt"));
        dialog.getDialogPane().setContent(new VBox(8, field));

        ButtonType accept = new ButtonType(i18n.t("action.save"), ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType(i18n.t("action.cancel"), ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().setAll(accept, cancel);
        Ui.prepare(dialog);
        dialog.setResultConverter(button -> button == accept ? field.getText() : null);

        dialog.showAndWait().ifPresent(text -> {
            String name = text == null ? "" : text.trim();
            if (name.isEmpty()) {
                showError(i18n.t("editor.error.newSpecies"));
                fillSpecies(null);
                return;
            }
            if (!species.contains(name)) {
                species.add(name);
                species.sort(String.CASE_INSENSITIVE_ORDER);
            }
            fillSpecies(name);
        });
        if (speciesBox.getValue() == null || NEW_SPECIES.equals(speciesBox.getValue())) {
            fillSpecies(null);
        }
    }

    /** El rol se elige de la lista canónica; el vacío significa «sin rol». */
    private StringConverter<String> roleConverter() {
        return new StringConverter<>() {
            /** «Sin rol» para el vacío y la etiqueta traducida del resto. */
            @Override
            public String toString(String value) {
                return value == null || value.isBlank() ? i18n.t("role.none") : i18n.role(value);
            }

            /** El desplegable no es editable: el valor ya es el canónico. */
            @Override
            public String fromString(String text) {
                return text == null ? "" : text.trim();
            }
        };
    }

    @Override
    /** Sin personaje en la ruta es un alta; con personaje, el formulario se rellena con su copia. */
    public void onShown(Route route) {
        original = route.character();
        creating = original == null;
        formTitle.setText(i18n.t(creating ? "editor.new" : "editor.edit"));
        clear();
        if (original != null) {
            populate(original);
            loadHouses(original.casa);
        }
    }

    /** Casas del servidor con la del personaje delante; si falla, quedan las de respaldo. */
    private void loadHouses(String selected) {
        List<String> fallback = new ArrayList<>();
        fallback.add("");
        fallback.addAll(FALLBACK_HOUSES);
        setHouses(selected, fallback);
        Async.run(api::houses, houses -> {
            List<String> values = new ArrayList<>();
            values.add("");
            for (var house : houses) {
                if (house.nombre() != null && !house.nombre().isBlank()) {
                    values.add(house.nombre());
                }
            }
            if (values.size() == 1) {
                values.addAll(FALLBACK_HOUSES);
            }
            setHouses(selected, values);
        }, error -> {
            // Se mantiene la lista de respaldo: el formulario sigue usable sin conexión.
        });
    }

    /** Rellena el desplegable y conserva la casa elegida aunque no venga en la lista. */
    private void setHouses(String selected, List<String> source) {
        javafx.collections.ObservableList<String> values = FXCollections.observableArrayList(source);
        houseBox.setItems(values);
        if (selected != null && !selected.isBlank()) {
            if (!values.contains(selected)) {
                values.add(selected);
            }
            houseBox.setValue(selected);
        } else {
            houseBox.getSelectionModel().selectFirst();
        }
    }

    /** Deja el formulario vacío. */
    private void clear() {
        nameField.clear();
        fillSpecies(null);
        genderField.clear();
        patronusField.clear();
        aliasField.clear();
        wandWoodField.clear();
        wandCoreField.clear();
        wandCmField.clear();
        latField.clear();
        lonField.clear();
        placeField.clear();
        muggleBox.setSelected(false);
        showError(null);
        houseBox.getSelectionModel().selectFirst();
        roleBox.setValue("");
        nameField.requestFocus();
    }

    /** Vuelca la ficha en los campos; los alias se editan separados por «|». */
    private void populate(Character value) {
        nameField.setText(value.nombre);
        houseBox.setValue(value.casa == null ? "" : value.casa);
        roleBox.setValue(value.rol == null ? "" : value.rol);
        if (value.especie != null && !value.especie.isBlank() && !species.contains(value.especie)) {
            species.add(value.especie);
        }
        fillSpecies(value.especie);
        genderField.setText(value.genero == null ? "" : value.genero);
        patronusField.setText(value.patronus == null ? "" : value.patronus);
        aliasField.setText(String.join(" | ", value.alias));
        wandWoodField.setText(value.varitaMadera == null ? "" : value.varitaMadera);
        wandCoreField.setText(value.varitaNucleo == null ? "" : value.varitaNucleo);
        wandCmField.setText(value.varitaCm == null ? "" : String.valueOf(value.varitaCm));
        latField.setText(value.latitud == null ? "" : String.valueOf(value.latitud));
        lonField.setText(value.longitud == null ? "" : String.valueOf(value.longitud));
        placeField.setText(value.nombreLugar == null ? "" : value.nombreLugar);
        muggleBox.setSelected(Boolean.TRUE.equals(value.muggle));
    }

    /** Guardar; también se invoca con Ctrl+S desde el shell. */
    @FXML
    public void save() {
        String problem = validate();
        if (problem != null) {
            showError(problem);
            return;
        }
        Character draft = original == null ? new Character() : original.copy();
        draft.nombre = nameField.getText().trim();
        if (creating) {
            // El slug se genera del nombre: no se enseña ni se pregunta.
            draft.slug = slugify(draft.nombre);
        }
        draft.casa = emptyToNull(houseBox.getValue());
        draft.rol = emptyToNull(roleBox.getValue());
        draft.especie = emptyToNull(speciesText());
        draft.genero = emptyToNull(genderField.getText());
        draft.patronus = emptyToNull(patronusField.getText());
        draft.alias = splitAliases(aliasField.getText());
        draft.varitaMadera = emptyToNull(wandWoodField.getText());
        draft.varitaNucleo = emptyToNull(wandCoreField.getText());
        draft.varitaCm = parseNumber(wandCmField.getText());
        draft.latitud = parseNumber(latField.getText());
        draft.longitud = parseNumber(lonField.getText());
        draft.nombreLugar = emptyToNull(placeField.getText());
        draft.muggle = muggleBox.isSelected();

        saveButton.setDisable(true);
        showError(null);
        if (creating) {
            create(draft, draft.slug, 1);
            return;
        }
        Async.run(() -> api.update(draft), saved -> {
            saveButton.setDisable(false);
            nav.showFicha(saved.slug == null || saved.slug.isBlank() ? draft.slug : saved.slug);
        }, error -> {
            saveButton.setDisable(false);
            Ui.error(i18n, window(), error);
        });
    }

    /** Alta con el slug generado; si ese nombre ya existe, se prueba con un número detrás. */
    private void create(Character draft, String base, int attempt) {
        Async.run(() -> api.create(draft), saved -> {
            saveButton.setDisable(false);
            nav.showFicha(saved.slug == null || saved.slug.isBlank() ? draft.slug : saved.slug);
        }, error -> {
            if (error instanceof ApiException apiError
                    && "SLUG_ALREADY_EXISTS".equals(apiError.code())
                    && attempt < MAX_SLUG_ATTEMPTS) {
                draft.slug = base + "-" + (attempt + 1);
                create(draft, base, attempt + 1);
                return;
            }
            saveButton.setDisable(false);
            Ui.error(i18n, window(), error);
        });
    }

    /**
     * Slug a partir del nombre: minúsculas, sin tildes ni eñes, espacios a guiones y fuera los
     * signos. Un nombre sin letras latinas deja un slug genérico.
     */
    static String slugify(String name) {
        if (name == null) {
            return "personaje";
        }
        String text = Normalizer.normalize(name.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (text.length() > MAX_SLUG_LENGTH) {
            text = text.substring(0, MAX_SLUG_LENGTH).replaceAll("-+$", "");
        }
        return text.isEmpty() ? "personaje" : text;
    }

    /** Especie escrita o elegida; el elemento «Nueva especie» no se guarda como valor. */
    private String speciesText() {
        String value = speciesBox.getEditor().getText();
        return NEW_SPECIES.equals(speciesBox.getValue()) ? "" : value;
    }

    /** El aviso solo ocupa sitio cuando hay algo que avisar. */
    private void showError(String message) {
        boolean visible = message != null && !message.isBlank();
        errorLabel.setText(visible ? message : "");
        errorLabel.setVisible(visible);
        errorLabel.setManaged(visible);
    }

    /**
     * Validación previa al envío, con el mismo criterio que el servidor: en un alta, nombre, rol,
     * casa, especie y patronus son obligatorios; latitud y longitud van en pareja y dentro de rango.
     *
     * @return clave de error ya traducida, o {@code null} si el formulario es válido
     */
    private String validate() {
        if (creating) {
            List<String> missing = new ArrayList<>();
            if (nameField.getText() == null || nameField.getText().isBlank()) {
                missing.add(i18n.t("editor.name"));
            }
            // El rol y la casa son opcionales: sin ellos la ficha se guarda con «Sin rol» o «Sin casa».
            if (speciesText().isBlank()) {
                missing.add(i18n.t("ficha.species"));
            }
            if (patronusField.getText() == null || patronusField.getText().isBlank()) {
                missing.add(i18n.t("ficha.patronus"));
            }
            if (!missing.isEmpty()) {
                return i18n.t("editor.error.required", String.join(", ", missing));
            }
        } else if (nameField.getText() == null || nameField.getText().isBlank()) {
            return i18n.t("editor.error.name");
        }
        if (!wandCmField.getText().isBlank() && parseNumber(wandCmField.getText()) == null) {
            return i18n.t("editor.error.number");
        }
        String latText = latField.getText() == null ? "" : latField.getText().trim();
        String lonText = lonField.getText() == null ? "" : lonField.getText().trim();
        if (latText.isEmpty() != lonText.isEmpty()) {
            return i18n.t("editor.error.locationPair");
        }
        if (!latText.isEmpty()) {
            Double lat = parseNumber(latText);
            Double lon = parseNumber(lonText);
            if (lat == null || lon == null) {
                return i18n.t("editor.error.number");
            }
            if (lat < -90 || lat > 90 || lon < -180 || lon > 180) {
                return i18n.t("editor.error.locationRange");
            }
            if (placeField.getText() == null || placeField.getText().isBlank()) {
                return i18n.t("editor.error.place");
            }
        }
        return null;
    }

    @FXML
    /** Cancelar vuelve a la ficha de origen o al Anuario si era un alta. */
    private void cancel() {
        if (creating) {
            nav.show(Destination.ANUARIO);
        } else {
            nav.showFicha(original.slug);
        }
    }

    /** Ventana del formulario, dueña de los diálogos de error. */
    private javafx.stage.Window window() {
        return formTitle.getScene() == null ? null : formTitle.getScene().getWindow();
    }

    /** Separa los alias por «|» o coma, que es como los escribe el usuario. */
    private static List<String> splitAliases(String text) {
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

    /** Campo vacío → {@code null}: el contrato distingue «sin dato» de cadena vacía. */
    private static String emptyToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** Número tolerante a la coma decimal; {@code null} si no se puede leer. */
    private static Double parseNumber(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Double.valueOf(value.trim().replace(',', '.'));
        } catch (NumberFormatException exception) {
            return null;
        }
    }
}
