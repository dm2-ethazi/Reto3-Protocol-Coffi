package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.model.Character;
import com.dm2.anuario.desktop.model.CharacterPage;
import com.dm2.anuario.desktop.model.House;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.util.StringConverter;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Anuario: tabla paginada con búsqueda, filtro por casa y rol y orden por columna (§6.2). */
public final class AnuarioController extends BaseController implements RoutedScreen, Refreshable {

    /** Casas del contrato cuando {@code GET /houses} no responde: el filtro nunca queda vacío. */
    private static final List<String> FALLBACK_HOUSES =
            List.of("Gryffindor", "Slytherin", "Ravenclaw", "Hufflepuff");

    @FXML private TextField searchField;
    @FXML private ComboBox<String> houseFilter;
    @FXML private ComboBox<String> roleFilter;
    @FXML private ComboBox<Integer> sizeBox;
    @FXML private TableView<Character> table;
    @FXML private TableColumn<Character, String> colNombre;
    @FXML private TableColumn<Character, String> colCasa;
    @FXML private TableColumn<Character, String> colRol;
    @FXML private TableColumn<Character, String> colEspecie;
    @FXML private TableColumn<Character, String> colLugar;
    @FXML private TableColumn<Character, String> colActualizado;
    @FXML private Button searchButton;
    @FXML private Button clearButton;
    @FXML private Button newButton;
    @FXML private Button refreshButton;
    @FXML private Button viewButton;
    @FXML private Button editButton;
    @FXML private Button deleteButton;
    @FXML private Button prevButton;
    @FXML private Button nextButton;
    @FXML private Label pageLabel;
    @FXML private Label totalLabel;
    @FXML private ProgressIndicator spinner;

    /** Filas de la página actual, enlazadas a la tabla. */
    private final ObservableList<Character> items = FXCollections.observableArrayList();

    /** Columnas ordenables y redimensionables, para aplicarles la misma política de anchura. */
    private final List<TableColumn<Character, ?>> columns = new ArrayList<>();

    /** Página pedida al servidor; empieza en 1. */
    private int page = 1;

    /** Tamaño de página elegido en el desplegable. */
    private int size = 25;

    /** Total de páginas que informó el servidor. */
    private int pages = 1;

    /** Total de fichas que informó el servidor. */
    private long total;

    /** Hay una petición en curso: los botones y el filtro se bloquean. */
    private boolean busy;

    /** La primera carga ya terminó; hasta entonces no se muestran totales. */
    private boolean ready;

    /** Evita que rellenar los filtros dispare otra búsqueda en cascada. */
    private boolean suppressFilters;

    @FXML
    /** Monta columnas, filtros y tabla; al final carga las casas y la primera página. */
    private void initialize() {
        columns.addAll(List.of(colNombre, colCasa, colRol, colEspecie, colLugar, colActualizado));
        prepareAccessibility();

        bindColumn(colNombre, c -> c.nombre);
        bindColumn(colCasa, c -> i18n.house(c.casa));
        bindColumn(colRol, c -> Ui.orDash(c.rol));
        bindColumn(colEspecie, c -> Ui.orDash(c.especie));
        bindColumn(colLugar, c -> Ui.orDash(c.nombreLugar));
        bindColumn(colActualizado, c -> Ui.orDash(c.actualizadoEn));

        table.setItems(items);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label(i18n.t("anuario.empty")));
        table.getSelectionModel().selectedItemProperty().addListener((observable, old, selected) -> updateActions());
        table.setRowFactory(view -> {
            TableRow<Character> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (event.getClickCount() == 2 && !row.isEmpty()) {
                    nav.showFicha(row.getItem().slug);
                }
            });
            return row;
        });
        table.getSortOrder().addListener((ListChangeListener<TableColumn<Character, ?>>) change -> serverSort());

        sizeBox.setItems(FXCollections.observableArrayList(25, 50, 100));
        sizeBox.setValue(size);
        sizeBox.valueProperty().addListener((observable, old, value) -> {
            if (value != null && ready) {
                size = value;
                page = 1;
                load();
            }
        });

        houseFilter.setConverter(converter(i18n.t("filter.all")));
        roleFilter.setConverter(converter(i18n.t("filter.all")));
        houseFilter.setOnAction(event -> filterChanged());
        roleFilter.setOnAction(event -> filterChanged());
        roleFilter.setEditable(true);
        roleFilter.setItems(FXCollections.observableArrayList(""));
        roleFilter.getSelectionModel().selectFirst();

        searchField.setOnAction(event -> search());

        pageLabel.setText(i18n.t("anuario.page", 1, 1));
        totalLabel.setText(i18n.t("anuario.total", 0L));
        spinner.setVisible(false);
        spinner.setManaged(false);
        updateActions();
        loadHouses();
        ready = true;
        load();
    }

    /** Iconos, tooltips y textos accesibles de los controles de la pantalla. */
    private void prepareAccessibility() {
        Ui.icon(searchButton, "search");
        Ui.icon(clearButton, "close");
        Ui.icon(newButton, "add");
        Ui.icon(viewButton, "book");
        Ui.icon(editButton, "edit");
        Ui.icon(deleteButton, "delete");
        Ui.icon(refreshButton, "refresh");
        Ui.icon(prevButton, "chevronLeft");
        Ui.icon(nextButton, "chevronRight");

        Ui.tooltip(searchButton, i18n, "tip.search");
        Ui.tooltip(clearButton, i18n, "tip.clear");
        Ui.tooltip(newButton, i18n, "tip.new");
        Ui.tooltip(viewButton, i18n, "tip.view");
        Ui.tooltip(editButton, i18n, "tip.edit");
        Ui.tooltip(deleteButton, i18n, "tip.delete");
        Ui.tooltip(refreshButton, i18n, "tip.refresh");
        Ui.tooltip(prevButton, i18n, "tip.prev");
        Ui.tooltip(nextButton, i18n, "tip.next");
        Ui.tooltip(houseFilter, i18n, "tip.house");
        Ui.tooltip(roleFilter, i18n, "tip.role");
        Ui.tooltip(sizeBox, i18n, "tip.pageSize");
        Ui.tooltip(searchField, i18n, "tip.searchField");

        searchField.setAccessibleText(i18n.t("tip.searchField"));
        Ui.accessible(houseFilter, i18n.t("tip.house"));
        Ui.accessible(roleFilter, i18n.t("tip.role"));
        Ui.accessible(sizeBox, i18n.t("tip.pageSize"));
        Ui.accessible(prevButton, i18n.t("tip.prev"));
        Ui.accessible(nextButton, i18n.t("tip.next"));
        table.setAccessibleText(i18n.t("a11y.table"));
        table.setAccessibleHelp(i18n.t("a11y.tableHelp"));
        spinner.setAccessibleText(i18n.t("a11y.spinner"));
    }

    /**
     * Una columna = un campo. Se anula el comparador local para que ordenar no reordene solo la
     * página visible: el orden lo resuelve el servidor con {@link #serverSort()}.
     */
    private void bindColumn(TableColumn<Character, String> column, Function<Character, String> value) {
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        column.setComparator(null);
        column.sortTypeProperty().addListener((observable, old, current) -> {
            if (ready && table.getSortOrder().contains(column)) {
                serverSort();
            }
        });
    }

    /** Al cambiar el orden se vuelve a la primera página y se pide al servidor. */
    private void serverSort() {
        if (!ready) {
            return;
        }
        page = 1;
        load();
    }

    /** Columna ordenada como {@code columna} o {@code -columna}, que es la convención del §3. */
    private String sortParameter() {
        if (table.getSortOrder().isEmpty()) {
            return null;
        }
        TableColumn<Character, ?> column = table.getSortOrder().get(0);
        String id = column.getId();
        if (id == null || id.isBlank()) {
            return null;
        }
        return column.getSortType() == TableColumn.SortType.DESCENDING ? "-" + id : id;
    }

    @FXML
    /** Buscar siempre empieza por la página 1: los resultados cambian por completo. */
    private void search() {
        page = 1;
        load();
    }

    @FXML
    /** Deja la tabla como recién abierta: sin texto, sin casa y sin rol. */
    private void clearFilters() {
        searchField.clear();
        houseFilter.getSelectionModel().selectFirst();
        roleFilter.getSelectionModel().selectFirst();
        page = 1;
        load();
    }

    @FXML
    /** Alta: el editor se abre sin personaje y con el slug editable. */
    private void newCharacter() {
        nav.showEditor(null);
    }

    /** Recarga la página actual; lo llama el shell al volver a esta pantalla. */
    @Override
    @FXML
    public void refresh() {
        load();
    }

    @FXML
    /** Abre la ficha del seleccionado; con doble clic se llama desde la fila. */
    private void openSelected() {
        Character selected = table.getSelectionModel().getSelectedItem();
        if (selected != null) {
            nav.showFicha(selected.slug);
        }
    }

    /** Editar el seleccionado; también se invoca con Ctrl+E desde el shell. */
    @FXML
    public void editSelected() {
        Character selected = table.getSelectionModel().getSelectedItem();
        if (selected != null) {
            nav.showEditor(selected.copy());
        }
    }

    /** Ctrl+B o el atajo de la barra de estado llevan el foco al buscador. */
    public void focusSearch() {
        searchField.requestFocus();
        searchField.selectAll();
    }

    @FXML
    /** Borra tras confirmar: el servidor deja la lápida y la tabla se recarga. */
    private void deleteSelected() {
        Character selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            return;
        }
        boolean confirmed = Ui.confirm(i18n, window(),
                i18n.t("delete.header", selected.nombre),
                i18n.t("delete.body", selected.nombre, selected.slug));
        if (!confirmed) {
            return;
        }
        Async.run(() -> {
            api.delete(selected.slug);
            return selected.slug;
        }, deleted -> {
            load();
            Ui.info(i18n, window(), i18n.t("delete.doneHeader"), i18n.t("delete.doneBody", selected.nombre));
        }, error -> Ui.error(i18n, window(), error));
    }

    @FXML
    /** Página anterior, si no estamos en la primera. */
    private void previousPage() {
        if (page > 1) {
            page--;
            load();
        }
    }

    @FXML
    /** Página siguiente, si quedan. */
    private void nextPage() {
        if (page < pages) {
            page++;
            load();
        }
    }

    /** La tabla se recarga al mostrarse: el editor o la ficha pueden haber cambiado datos. */
    @Override
    public void onShown(Route route) {
        // La pantalla se construye de nuevo al volver del editor o de la ficha.
    }

    /** Casas del servidor; si no responde se usan las cuatro del contrato para no bloquear. */
    private void loadHouses() {
        replaceHouses(FXCollections.observableArrayList(""));
        Async.run(api::houses, houses -> {
            ObservableList<String> values = FXCollections.observableArrayList("");
            for (House house : houses) {
                if (house.nombre() != null && !house.nombre().isBlank()) {
                    values.add(house.nombre());
                }
            }
            if (values.size() == 1) {
                values.addAll(FALLBACK_HOUSES);
            }
            replaceHouses(values);
        }, error -> {
            ObservableList<String> values = FXCollections.observableArrayList("");
            values.addAll(FALLBACK_HOUSES);
            replaceHouses(values);
        });
    }

    /**
     * Cambia la lista de casas conservando la elegida. {@code suppressFilters} evita que rellenar
     * el desplegable dispare una búsqueda.
     */
    private void replaceHouses(ObservableList<String> values) {
        suppressFilters = true;
        String selected = houseFilter.getValue();
        houseFilter.setItems(values);
        if (selected != null && values.contains(selected)) {
            houseFilter.setValue(selected);
        } else {
            houseFilter.getSelectionModel().selectFirst();
        }
        suppressFilters = false;
    }

    /**
     * Pide la página actual con los filtros y el orden vigentes. Una petición simultánea se
     * ignora para no pisar resultados.
     */
    private void load() {
        if (busy) {
            return;
        }
        busy = true;
        setBusy(true);
        String query = searchField.getText();
        String house = houseFilter.getValue();
        String role = roleFilter.getValue();
        String sort = sortParameter();
        Async.run(() -> api.characters(query, house, role, page, size, sort), result -> {
            busy = false;
            setBusy(false);
            apply(result);
        }, error -> {
            busy = false;
            setBusy(false);
            totalLabel.setText("—");
            Ui.error(i18n, window(), error);
        });
    }

    /** Vuelca la página en la tabla y actualiza contadores y botones de paginación. */
    private void apply(CharacterPage result) {
        items.setAll(result.items());
        page = result.page();
        size = result.size() > 0 ? result.size() : size;
        pages = result.pages();
        total = result.total();

        pageLabel.setText(i18n.t("anuario.page", page, pages));
        totalLabel.setText(i18n.t("anuario.total", total));
        prevButton.setDisable(!result.hasPrevious());
        nextButton.setDisable(!result.hasNext());
        table.getSelectionModel().clearSelection();
        refreshRoleSuggestions();
        updateActions();
    }

    /** Añade a los roles los que aparecen en la página, sin perder el filtro elegido. */
    private void refreshRoleSuggestions() {
        suppressFilters = true;
        ObservableList<String> values = FXCollections.observableArrayList(roleFilter.getItems());
        if (values.isEmpty()) {
            values.add("");
        }
        String selected = roleFilter.getValue();
        for (Character character : items) {
            if (character.rol != null && !character.rol.isBlank() && !values.contains(character.rol)) {
                values.add(character.rol);
            }
        }
        roleFilter.setItems(values);
        if (selected != null) {
            roleFilter.setValue(selected);
        } else {
            roleFilter.getSelectionModel().selectFirst();
        }
        suppressFilters = false;
    }

    /** Cambiar un filtro reinicia la paginación (salvo mientras se rellenan las listas). */
    private void filterChanged() {
        if (ready && !suppressFilters) {
            page = 1;
            load();
        }
    }

    /** Bloquea la pantalla y muestra el indicador mientras hay una petición en vuelo. */
    private void setBusy(boolean value) {
        spinner.setVisible(value);
        spinner.setManaged(value);
        searchButton.setDisable(value);
        refreshButton.setDisable(value);
        newButton.setDisable(value);
        clearButton.setDisable(value);
        sizeBox.setDisable(value);
        houseFilter.setDisable(value);
        roleFilter.setDisable(value);
        if (value) {
            viewButton.setDisable(true);
            editButton.setDisable(true);
            deleteButton.setDisable(true);
        } else {
            updateActions();
        }
    }

    /** Ver, editar y borrar solo tienen sentido con una fila seleccionada. */
    private void updateActions() {
        boolean empty = table.getSelectionModel().getSelectedItem() == null;
        viewButton.setDisable(empty);
        editButton.setDisable(empty);
        deleteButton.setDisable(empty);
    }

    /** Ventana de la tabla, dueña de los diálogos de error. */
    private javafx.stage.Window window() {
        return table.getScene() == null ? null : table.getScene().getWindow();
    }

    /** Convierte el valor vacío en «Todas» al pintar el desplegable. */
    private static StringConverter<String> converter(String allLabel) {
        return new StringConverter<>() {
            /** Muestra «Todas» cuando el filtro está vacío. */
            @Override
            public String toString(String value) {
                return value == null || value.isBlank() ? allLabel : value;
            }

            /** Normaliza lo que escribe el usuario; vacío significa «sin filtro». */
            @Override
            public String fromString(String text) {
                return text == null ? "" : text.trim();
            }
        };
    }
}
