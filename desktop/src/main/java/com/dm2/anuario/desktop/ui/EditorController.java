package com.dm2.anuario.desktop.ui;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.dm2.anuario.desktop.api.ApiException;
import com.dm2.anuario.desktop.model.Character;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.util.StringConverter;

import java.text.Collator;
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

    /** Especies que ya existen en el anuario; solo se puede elegir una de ellas. */
    public static final List<String> SPECIES = List.of(
            "Acromantula", "Augurey", "Basilisk", "Boggart", "Bowtruckle", "Cat", "Centaur",
            "Common Welsh Green", "Dementor", "Demiguise", "Dog", "Dragon", "Dwarf", "Elf",
            "Ghost", "Giant", "Goblin", "Hag", "Half-giant", "Hebridean Black", "Hippogriff",
            "House-elf", "Human", "Human (werewolf)", "Humans", "Kneazle", "Merpeople", "Niffler",
            "Norwegian Ridgeback", "Occamy", "Owl", "Phoenix", "Poltergeist", "Puffskein",
            "Selkie", "Thestral", "Troll", "Unicorn", "Vampire", "Werewolf");

    /** Roles admitidos en el editor: solo alumnado y profesorado, sin «otros» ni «sin rol». */
    private static final List<String> EDITOR_ROLES = List.of("alumnado", "profesorado");

    /** Géneros admitidos al crear o editar un personaje: solo mujer y hombre. */
    private static final List<String> GENDERS = List.of("female", "male");

    /** Patrónus conocidos de la saga; solo se puede elegir uno de ellos. */
    static final List<String> PATRONUS = List.of(
            "Stag", "Doe", "Otter", "Jack Russell Terrier", "Phoenix", "Cat", "Wolf", "Dog",
            "Hare", "Swan", "Lynx", "Boar", "Fox", "Horse", "Weasel", "Goat");

    /** Longitud máxima del slug que admite el servidor. */
    private static final int MAX_SLUG_LENGTH = 120;

    /** Números con coma o punto decimal y, si se admite, signo negativo. */
    private static final String NUMBER_PATTERN = "\\d*([.,]\\d*)?";

    @FXML private Label formTitle;
    @FXML private Label errorLabel;
    @FXML private TextField nameField;
    @FXML private Label nameError;
    @FXML private Label roleError;
    @FXML private Label speciesError;
    @FXML private Label patronusError;
    @FXML private ComboBox<String> houseBox;
    @FXML private ComboBox<String> roleBox;
    @FXML private ComboBox<String> speciesBox;
    @FXML private ComboBox<String> genderBox;
    @FXML private ComboBox<String> patronusBox;
    @FXML private TextField aliasField;
    @FXML private TextField wandWoodField;
    @FXML private TextField wandCoreField;
    @FXML private TextField wandCmField;
    @FXML private TextField latField;
    @FXML private TextField lonField;
    @FXML private TextField placeField;
    @FXML private Button saveButton;
    @FXML private Button cancelButton;

    /** Especies que ofrece el desplegable: las del anuario y la del personaje que se edita. */
    private final List<String> species = new ArrayList<>(SPECIES);

    /** Ficha que se edita; {@code null} cuando el formulario es un alta. */
    private Character original;

    /** Hay un POST o un PATCH sin respuesta. */
    private boolean saving;

    /** La vista ya se ha retirado: una respuesta tardía no debe navegar. */
    private boolean left;

    /** Contenido del formulario al abrir una edición. */
    private Character baseline;

    /** {@code true} si estamos dando de alta una ficha nueva. */
    private boolean creating = true;

    /** Prepara iconos, textos accesibles y desplegables; los datos llegan en {@link #onShown}. */
    @FXML
    private void initialize() {
        Ui.icon(saveButton, "save");
        Ui.icon(cancelButton, "close");
        Ui.tooltip(saveButton, i18n, "tip.save");
        Ui.tooltip(cancelButton, i18n, "tip.cancel");
        Ui.accessible(saveButton, i18n.t("action.save") + " (Ctrl+S)");
        // Icono delante de cada campo y ancho acotado: el formulario no se estira.
        FieldIcons.decorate(nameField, "person", 300);
        FieldIcons.decorate(houseBox, "home", 300);
        FieldIcons.decorate(roleBox, "badge", 300);
        FieldIcons.decorate(speciesBox, "pets", 300);
        FieldIcons.decorate(genderBox, "face", 300);
        FieldIcons.decorate(patronusBox, "shield", 300);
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
        A11y.errorMark(errorLabel);
        for (Label fieldError : List.of(nameError, roleError, speciesError, patronusError)) {
            fieldError.setAccessibleRole(javafx.scene.AccessibleRole.TEXT);
            A11y.errorMark(fieldError);
        }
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
        roleBox.setItems(FXCollections.observableArrayList(EDITOR_ROLES));
        prepareSpecies();
        prepareGender();
        preparePatronus();
        showError(null);
        formTitle.sceneProperty().addListener((observable, old, scene) -> left = scene == null);
        loadHouses(null);
        // Los cuadros de texto toman su nombre de la etiqueta; los desplegables añaden el valor.
        A11y.combo(houseBox, i18n.t("editor.house"));
        A11y.combo(roleBox, i18n.t("editor.role"));
        A11y.combo(speciesBox, i18n.t("ficha.species"));
        A11y.combo(genderBox, i18n.t("ficha.gender"));
        A11y.combo(patronusBox, i18n.t("ficha.patronus"));
    }

    /** El foco empieza en el nombre, el primer campo del formulario. */
    void focusInitial() {
        nameField.requestFocus();
    }

    /** Lleva el foco al primer campo con aviso, que es lo que el lector de pantalla lee. */
    private void focusFirstError() {
        Node target = nameError.isVisible() ? nameField : roleError.isVisible() ? roleBox
                : speciesError.isVisible() ? speciesBox : patronusError.isVisible() ? patronusBox : null;
        nameField.setAccessibleHelp(nameError.isVisible() ? nameError.getText() : null);
        roleBox.setAccessibleHelp(roleError.isVisible() ? roleError.getText() : null);
        speciesBox.setAccessibleHelp(speciesError.isVisible() ? speciesError.getText() : null);
        patronusBox.setAccessibleHelp(patronusError.isVisible() ? patronusError.getText() : null);
        if (target != null) {
            target.requestFocus();
        }
    }

    /** Las tres cajas de números solo aceptan dígitos, separador decimal y, si toca, el signo. */
    private static void onlyNumbers(TextField field, boolean signed) {
        String pattern = signed ? "-?" + NUMBER_PATTERN : NUMBER_PATTERN;
        UnaryOperator<TextFormatter.Change> filter = change ->
                change.getControlNewText().matches(pattern) ? change : null;
        field.setTextFormatter(new TextFormatter<>(filter));
    }

    /** El desplegable de especies solo ofrece las que ya existen: no se pueden crear nuevas. */
    private void prepareSpecies() {
        speciesBox.setEditable(false);
        speciesBox.setConverter(new StringConverter<>() {
            /** Muestra la especie elegida. */
            @Override
            public String toString(String value) {
                return value == null ? "" : value;
            }

            /** El desplegable no es editable: el valor ya es la especie. */
            @Override
            public String fromString(String text) {
                return text == null ? "" : text.trim();
            }
        });
        fillSpecies(null);
    }

    /** Rellena el desplegable entero y deja elegida la especie pedida, si existe. */
    private void fillSpecies(String selected) {
        List<String> values = new ArrayList<>(species);
        speciesBox.setItems(FXCollections.observableArrayList(values));
        speciesBox.setValue(selected);
    }

    /** El desplegable de género solo ofrece mujer y hombre, traducidos y sin valores nuevos. */
    private void prepareGender() {
        genderBox.setEditable(false);
        genderBox.setConverter(new StringConverter<>() {
            /** Muestra el género traducido al idioma activo. */
            @Override
            public String toString(String value) {
                return genderLabel(value);
            }

            /** El desplegable no es editable: el valor ya es el género. */
            @Override
            public String fromString(String text) {
                return text == null ? "" : text.trim();
            }
        });
        fillGender(null);
    }

    /** Rellena la lista de géneros y marca el del personaje si es hombre o mujer. */
    private void fillGender(String selected) {
        genderBox.setItems(FXCollections.observableArrayList(GENDERS));
        String key = selected == null ? null : AnuarioController.genderKey(selected);
        genderBox.setValue("female".equals(key) || "male".equals(key) ? key : null);
    }

    /** Nombre visible de un género. */
    private String genderLabel(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return "female".equals(value)
                ? i18n.t("filter.gender.female")
                : i18n.t("filter.gender.male");
    }

    /** El desplegable de patrónus ofrece los conocidos, traducidos, y no admite valores nuevos. */
    private void preparePatronus() {
        patronusBox.setEditable(false);
        patronusBox.setConverter(new StringConverter<>() {
            /** Muestra el patrónus traducido al idioma activo. */
            @Override
            public String toString(String value) {
                return patronusLabel(value);
            }

            /** El desplegable no es editable: el valor ya es el patrónus. */
            @Override
            public String fromString(String text) {
                return text == null ? "" : text.trim();
            }
        });
        fillPatronus(null);
    }

    /** Rellena la lista de patrónus en orden alfabético del idioma activo. */
    private void fillPatronus(String selected) {
        List<String> values = new ArrayList<>(PATRONUS);
        Collator collator = Collator.getInstance(Locale.of(i18n.language()));
        collator.setStrength(Collator.PRIMARY);
        values.sort((first, second) -> collator.compare(patronusLabel(first), patronusLabel(second)));
        if (selected != null && !selected.isBlank() && !values.contains(selected)) {
            values.add(selected);
        }
        patronusBox.setItems(FXCollections.observableArrayList(values));
        patronusBox.setValue(selected);
    }

    /** Nombre visible de un patrónus; si no está en la lista, se muestra tal cual. */
    private String patronusLabel(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String key = AnuarioController.patronusKey(value);
        if (key == null) {
            return value;
        }
        String label = i18n.t("patronus." + key);
        return label.equals("patronus." + key) ? value : label;
    }

    /** El rol se elige de la lista canónica; el vacío significa «sin rol». */
    private StringConverter<String> roleConverter() {
        return new StringConverter<>() {
            /** «Sin rol» para el vacío y la etiqueta traducida del resto. */
            @Override
            public String toString(String value) {
                return value == null || value.isBlank() ? "" : i18n.role(value);
            }

            /** El desplegable no es editable: el valor ya es el canónico. */
            @Override
            public String fromString(String text) {
                return text == null ? "" : text.trim();
            }
        };
    }

    /** Sin personaje en la ruta es un alta; con personaje, el formulario se rellena con su copia. */
    @Override
    public void onShown(Route route) {
        original = route.character();
        creating = original == null;
        formTitle.setText(i18n.t(creating ? "editor.new" : "editor.edit"));
        clear();
        if (original != null) {
            populate(original);
            loadHouses(original.casa);
            // Lo que enseña el formulario al abrirse: la referencia para saber qué se ha cambiado.
            baseline = readForm();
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
        fillGender(null);
        fillPatronus(null);
        aliasField.clear();
        wandWoodField.clear();
        wandCoreField.clear();
        wandCmField.clear();
        latField.clear();
        lonField.clear();
        placeField.clear();
        clearFieldErrors();
        showError(null);
        houseBox.getSelectionModel().selectFirst();
        roleBox.setValue(null);
        nameField.requestFocus();
    }

    /** Vuelca la ficha en los campos; los alias se editan separados por «|». */
    private void populate(Character value) {
        nameField.setText(value.nombre);
        houseBox.setValue(value.casa == null ? "" : value.casa);
        roleBox.setValue(value.rol != null && EDITOR_ROLES.contains(value.rol) ? value.rol : null);
        if (value.especie != null && !value.especie.isBlank() && !species.contains(value.especie)) {
            species.add(value.especie);
        }
        fillSpecies(value.especie);
        fillGender(value.genero);
        fillPatronus(value.patronus);
        aliasField.setText(String.join(" | ", value.alias));
        wandWoodField.setText(value.varitaMadera == null ? "" : value.varitaMadera);
        wandCoreField.setText(value.varitaNucleo == null ? "" : value.varitaNucleo);
        wandCmField.setText(value.varitaCm == null ? "" : String.valueOf(value.varitaCm));
        latField.setText(value.latitud == null ? "" : String.valueOf(value.latitud));
        lonField.setText(value.longitud == null ? "" : String.valueOf(value.longitud));
        placeField.setText(value.nombreLugar == null ? "" : value.nombreLugar);
    }

    /** Guardar; también se invoca con Ctrl+S desde el shell. */
    @FXML
    public void save() {
        if (saving) {
            return;
        }
        clearFieldErrors();
        String problem = validate();
        if (problem != null || hasFieldErrors()) {
            showError(problem);
            focusFirstError();
            return;
        }
        Character draft = readForm();
        if (creating) {
            // El slug se genera del nombre: no se enseña ni se pregunta.
            draft.slug = slugify(draft.nombre);
        }

        ObjectNode changes = creating ? null : draft.changesFrom(baseline);
        if (changes != null && changes.isEmpty()) {
            nav.showFicha(original.slug);
            return;
        }

        if (saveButton.isFocused()) {
            cancelButton.requestFocus();
        }
        saveButton.setDisable(true);
        saving = true;
        showError(null);
        if (creating) {
            create(draft);
            return;
        }
        Async.run(() -> api.update(draft.slug, changes), saved -> saved(saved, draft), this::saveFailed);
    }

    /** La ficha de partida con lo que hay ahora en los campos del formulario. */
    private Character readForm() {
        Character draft = original == null ? new Character() : original.copy();
        draft.nombre = nameField.getText() == null ? "" : nameField.getText().trim();
        draft.casa = emptyToNull(houseBox.getValue());
        if (emptyToNull(roleBox.getValue()) != null) {
            draft.rol = roleBox.getValue();
        } else if (creating) {
            draft.rol = null;
        }
        draft.especie = emptyToNull(speciesText());
        if (emptyToNull(genderBox.getValue()) != null) {
            draft.genero = genderBox.getValue();
        } else if (creating) {
            draft.genero = null;
        }
        draft.patronus = emptyToNull(patronusBox.getValue());
        draft.alias = splitAliases(aliasField.getText());
        draft.varitaMadera = emptyToNull(wandWoodField.getText());
        draft.varitaNucleo = emptyToNull(wandCoreField.getText());
        draft.varitaCm = parseNumber(wandCmField.getText());
        draft.latitud = parseNumber(latField.getText());
        draft.longitud = parseNumber(lonField.getText());
        draft.nombreLugar = emptyToNull(placeField.getText());
        return draft;
    }

    /** Fin correcto: solo se abre la ficha si el usuario sigue en este formulario. */
    private void saved(Character saved, Character draft) {
        saveFinished();
        if (!left) {
            nav.showFicha(saved.slug == null || saved.slug.isBlank() ? draft.slug : saved.slug);
        }
    }

    /** El error se avisa aunque ya se haya salido: la operación no se ha hecho. */
    private void saveFailed(Throwable error) {
        saveFinished();
        Ui.error(i18n, window(), error);
    }

    /** Desbloquea el formulario tras el guardado. */
    private void saveFinished() {
        saving = false;
        saveButton.setDisable(false);
    }

    /**
     * ¿Se puede abandonar el formulario? Con un guardado pendiente se pregunta, porque el servidor
     * puede confirmarlo igualmente.
     */
    boolean confirmLeave() {
        return !saving || Ui.confirm(i18n, window(),
                i18n.t("editor.leave.header"), i18n.t("editor.leave.body"));
    }

    /**
     * Lo escrito en el formulario y aún sin guardar, como JSON legible, para no perderlo si la
     * sesión caduca. Devuelve {@code null} si no hay cambios.
     */
    String unsavedDraft() {
        if (baseline == null) {
            return null;
        }
        ObjectNode pending = readForm().changesFrom(baseline);
        return pending == null || pending.isEmpty() ? null : pending.toPrettyString();
    }

    /** Alta con el slug del nombre; si ya existe, el 409 se avisa junto al campo. */
    private void create(Character draft) {
        Async.run(() -> api.create(draft), saved -> saved(saved, draft), error -> {
            if (!left && error instanceof ApiException apiError
                    && "SLUG_ALREADY_EXISTS".equals(apiError.code())) {
                saveFinished();
                showFieldError(nameError, i18n.error(apiError.code()));
                focusFirstError();
                A11y.announce(nameError, nameError.getText());
                return;
            }
            saveFailed(error);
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

    /** Especie elegida en la lista; vacía si no hay ninguna. */
    private String speciesText() {
        return speciesBox.getValue() == null ? "" : speciesBox.getValue();
    }

    /** El aviso general solo ocupa sitio cuando hay algo que avisar. */
    private void showError(String message) {
        boolean visible = message != null && !message.isBlank();
        errorLabel.setText(visible ? message : "");
        errorLabel.setVisible(visible);
        errorLabel.setManaged(visible);
    }

    /** Muestra un aviso debajo de su campo, o lo oculta si no hay mensaje. */
    private void showFieldError(Label label, String message) {
        boolean visible = message != null && !message.isBlank();
        label.setText(visible ? message : "");
        label.setVisible(visible);
        label.setManaged(visible);
    }

    /** Oculta los avisos de los campos obligatorios. */
    private void clearFieldErrors() {
        showFieldError(nameError, null);
        showFieldError(roleError, null);
        showFieldError(speciesError, null);
        showFieldError(patronusError, null);
    }

    /** ¿Queda algún aviso debajo de un campo? */
    private boolean hasFieldErrors() {
        return nameError.isVisible() || roleError.isVisible()
                || speciesError.isVisible() || patronusError.isVisible();
    }

    /**
     * Validación previa al envío, con el mismo criterio que el servidor: en un alta, nombre, rol,
     * especie y patronus son obligatorios; latitud y longitud van en pareja y dentro de rango.
     * Los obligatorios se avisan debajo de su campo; el resto, arriba del formulario.
     *
     * @return error general ya traducido, o {@code null} si no hay ninguno
     */
    private String validate() {
        if (creating) {
            if (nameField.getText() == null || nameField.getText().isBlank()) {
                showFieldError(nameError, i18n.t("editor.error.name"));
            }
            if (emptyToNull(roleBox.getValue()) == null) {
                showFieldError(roleError, i18n.t("editor.error.role"));
            }
            if (speciesText().isBlank()) {
                showFieldError(speciesError, i18n.t("editor.error.species"));
            }
            if (patronusBox.getValue() == null || patronusBox.getValue().isBlank()) {
                showFieldError(patronusError, i18n.t("editor.error.patronus"));
            }
            if (hasFieldErrors()) {
                return null;
            }
        } else if (nameField.getText() == null || nameField.getText().isBlank()) {
            showFieldError(nameError, i18n.t("editor.error.name"));
            return null;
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

    /** Cancelar vuelve a la ficha de origen o al Anuario si era un alta. */
    @FXML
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
