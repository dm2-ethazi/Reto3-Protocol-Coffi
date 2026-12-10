package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.model.Character;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.util.StringConverter;

import java.util.ArrayList;
import java.util.List;

/** Editor: alta, modificación y borrado con validación previa y confirmación (§6.2). */
public final class EditorController extends BaseController implements RoutedScreen {

    /** Casas del contrato cuando {@code GET /houses} no responde. */
    private static final List<String> FALLBACK_HOUSES =
            List.of("Gryffindor", "Slytherin", "Ravenclaw", "Hufflepuff");

    /** Formato admitido de slug: minúsculas y guiones, sin guion inicial ni final. */
    private static final String SLUG_PATTERN = "[a-z0-9]+(-[a-z0-9]+)*";

    @FXML private Label formTitle;
    @FXML private Label errorLabel;
    @FXML private TextField slugField;
    @FXML private TextField nameField;
    @FXML private ComboBox<String> houseBox;
    @FXML private ComboBox<String> roleBox;
    @FXML private TextField speciesField;
    @FXML private TextField genderField;
    @FXML private TextField patronusField;
    @FXML private TextArea descriptionArea;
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
        Ui.accessible(slugField, i18n.t("editor.slug"));
        Ui.accessible(nameField, i18n.t("editor.name"));
        Ui.accessible(houseBox, i18n.t("editor.house"));
        Ui.accessible(roleBox, i18n.t("editor.role"));
        Ui.accessible(speciesField, i18n.t("ficha.species"));
        Ui.accessible(genderField, i18n.t("ficha.gender"));
        Ui.accessible(patronusField, i18n.t("ficha.patronus"));
        Ui.accessible(descriptionArea, i18n.t("editor.description"));
        Ui.accessible(aliasField, i18n.t("ficha.alias"));
        Ui.accessible(wandWoodField, i18n.t("editor.wandWood"));
        Ui.accessible(wandCoreField, i18n.t("editor.wandCore"));
        Ui.accessible(wandCmField, i18n.t("editor.wandCm"));
        Ui.accessible(latField, i18n.t("editor.lat"));
        Ui.accessible(lonField, i18n.t("editor.lon"));
        Ui.accessible(placeField, i18n.t("editor.place"));
        Ui.accessible(muggleBox, i18n.t("editor.muggle"));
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
        showError(null);
        loadHouses(null);
    }

    /** El rol se elige de la lista canónica; el vacío significa «sin rol». */
    private StringConverter<String> roleConverter() {
        return new StringConverter<>() {
            /** «Sin rol» para el vacío y la etiqueta traducida del resto. */
            @Override
            public String toString(String value) {
                return i18n.role(value);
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

    /** Deja el formulario vacío; el slug solo se puede escribir al crear. */
    private void clear() {
        slugField.clear();
        slugField.setDisable(!creating);
        nameField.clear();
        speciesField.clear();
        genderField.clear();
        patronusField.clear();
        descriptionArea.clear();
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
        slugField.setText(value.slug);
        nameField.setText(value.nombre);
        houseBox.setValue(value.casa == null ? "" : value.casa);
        roleBox.setValue(value.rol == null ? "" : value.rol);
        speciesField.setText(value.especie == null ? "" : value.especie);
        genderField.setText(value.genero == null ? "" : value.genero);
        patronusField.setText(value.patronus == null ? "" : value.patronus);
        descriptionArea.setText(value.descripcion == null ? "" : value.descripcion);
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
        draft.slug = slugField.getText().trim();
        draft.nombre = nameField.getText().trim();
        draft.casa = emptyToNull(houseBox.getValue());
        draft.rol = emptyToNull(roleBox.getValue());
        draft.especie = emptyToNull(speciesField.getText());
        draft.genero = emptyToNull(genderField.getText());
        draft.patronus = emptyToNull(patronusField.getText());
        draft.descripcion = emptyToNull(descriptionArea.getText());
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
        Async.run(() -> creating ? api.create(draft) : api.update(draft), saved -> {
            saveButton.setDisable(false);
            nav.showFicha(saved.slug == null || saved.slug.isBlank() ? draft.slug : saved.slug);
        }, error -> {
            saveButton.setDisable(false);
            Ui.error(i18n, window(), error);
        });
    }

    /** El aviso solo ocupa sitio cuando hay algo que avisar. */
    private void showError(String message) {
        boolean visible = message != null && !message.isBlank();
        errorLabel.setText(visible ? message : "");
        errorLabel.setVisible(visible);
        errorLabel.setManaged(visible);
    }

    /**
     * Validación previa al envío, con el mismo criterio que el servidor: nombre obligatorio, slug
     * con formato, números legibles y latitud/longitud siempre en pareja y dentro de rango.
     *
     * @return clave de error ya traducida, o {@code null} si el formulario es válido
     */
    private String validate() {
        if (nameField.getText() == null || nameField.getText().isBlank()) {
            return i18n.t("editor.error.name");
        }
        if (creating) {
            String slug = slugField.getText() == null ? "" : slugField.getText().trim();
            if (!slug.matches(SLUG_PATTERN)) {
                return i18n.t("editor.error.slug");
            }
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
