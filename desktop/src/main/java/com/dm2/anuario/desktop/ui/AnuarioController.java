package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.model.Character;
import com.dm2.anuario.desktop.model.CharacterPage;
import com.dm2.anuario.desktop.model.House;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Anuario: tabla paginada con búsqueda, filtro por casa y rol y orden por columna (§6.2). */
public final class AnuarioController extends BaseController implements RoutedScreen, Refreshable {

    /** Casas del contrato cuando {@code GET /houses} no responde: el filtro nunca queda vacío. */
    private static final List<String> FALLBACK_HOUSES =
            List.of("Gryffindor", "Slytherin", "Ravenclaw", "Hufflepuff");

    /** Valor interno del filtro «Sin casa»: la API solo filtra por casa concreta. */
    private static final String NO_HOUSE = "__sin-casa__";

    @FXML private TextField searchField;
    @FXML private VBox houseIndex;
    @FXML private ComboBox<String> roleFilter;
    @FXML private ComboBox<Integer> sizeBox;
    @FXML private TableView<Character> table;
    @FXML private TableColumn<Character, String> colNombre;
    @FXML private TableColumn<Character, String> colCasa;
    @FXML private TableColumn<Character, String> colRol;
    @FXML private TableColumn<Character, String> colVivo;
    @FXML private TableColumn<Character, String> colEspecie;
    @FXML private TableColumn<Character, String> colLugar;
    @FXML private TableColumn<Character, String> colActualizado;
    @FXML private Button searchButton;
    @FXML private Button clearSearchButton;
    @FXML private Button newButton;
    @FXML private Button refreshButton;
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

    /** Otra búsqueda llegó con una petición en curso: se repite al terminar, no se pierde. */
    private boolean reloadPending;

    /** La primera carga ya terminó; hasta entonces no se muestran totales. */
    private boolean ready;

    /** Evita que rellenar los filtros dispare otra búsqueda en cascada. */
    private boolean suppressFilters;

    /** Casa elegida en el índice; vacío es «Todas» y {@link #NO_HOUSE} es «Sin casa». */
    private String selectedHouse = "";

    /** Grupo de botones del índice de casas. */
    private ToggleGroup houseGroup = new ToggleGroup();

    @FXML
    /** Monta columnas, filtros y tabla; al final carga las casas y la primera página. */
    private void initialize() {
        columns.addAll(List.of(colNombre, colCasa, colRol, colVivo, colEspecie, colLugar, colActualizado));
        prepareAccessibility();

        bindColumn(colNombre, c -> c.nombre);
        bindColumn(colCasa, c -> i18n.house(c.casa));
        // Sin rol asignado se dice «sin rol», igual que en la ficha: la raya ocultaba el dato.
        bindColumn(colRol, c -> i18n.role(c.rol));
        bindColumn(colVivo, c -> vital(c.vivo));
        bindColumn(colEspecie, c -> Ui.orDash(c.especie));
        bindColumn(colLugar, c -> Ui.orDash(c.nombreLugar));
        bindColumn(colActualizado, c -> updated(c.actualizadoEn));

        table.setItems(items);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label(i18n.t("anuario.empty")));
        table.setRowFactory(view -> {
            TableRow<Character> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (event.getClickCount() == 2 && !row.isEmpty()) {
                    nav.showFicha(row.getItem().slug);
                }
            });
            return row;
        });
        // Con «Ver ficha» fuera de la barra, Enter sigue abriendo la ficha seleccionada.
        table.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                Character selected = table.getSelectionModel().getSelectedItem();
                if (selected != null) {
                    nav.showFicha(selected.slug);
                }
            }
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

        roleFilter.setConverter(roleConverter());
        roleFilter.setOnAction(event -> filterChanged());
        houseIndex.setAccessibleText(i18n.t("anuario.houses"));
        ObservableList<String> roles = FXCollections.observableArrayList("");
        roles.addAll(Character.ROLES);
        roleFilter.setItems(roles);
        roleFilter.getSelectionModel().selectFirst();

        searchField.setOnAction(event -> search());
        // La «x» solo se ve cuando hay texto que borrar.
        clearSearchButton.visibleProperty().bind(searchField.textProperty().isEmpty().not());
        clearSearchButton.managedProperty().bind(clearSearchButton.visibleProperty());

        pageLabel.setText(i18n.t("anuario.page", 1, 1));
        totalLabel.setText(i18n.t("anuario.total", 0L));
        spinner.setVisible(false);
        spinner.setManaged(false);
        loadHouses();
        ready = true;
        load();
    }

    /** Iconos, tooltips y textos accesibles de los controles de la pantalla. */
    private void prepareAccessibility() {
        Ui.icon(searchButton, "search");
        Ui.icon(clearSearchButton, "close");
        Ui.icon(newButton, "add");
        Ui.icon(refreshButton, "refresh");
        Ui.icon(prevButton, "chevronLeft");
        Ui.icon(nextButton, "chevronRight");

        Ui.tooltip(searchButton, i18n, "tip.search");
        Ui.tooltip(clearSearchButton, i18n, "tip.clearSearch");
        Ui.accessible(clearSearchButton, i18n.t("tip.clearSearch"));
        Ui.tooltip(newButton, i18n, "tip.new");
        Ui.tooltip(refreshButton, i18n, "tip.refresh");
        Ui.tooltip(prevButton, i18n, "tip.prev");
        Ui.tooltip(nextButton, i18n, "tip.next");
        Ui.tooltip(roleFilter, i18n, "tip.role");
        Ui.tooltip(sizeBox, i18n, "tip.pageSize");
        Ui.tooltip(searchField, i18n, "tip.searchField");

        searchField.setAccessibleText(i18n.t("tip.searchField"));
        Ui.accessible(searchButton, i18n.t("tip.search"));
        Ui.accessible(refreshButton, i18n.t("tip.refresh"));
        Ui.accessible(newButton, i18n.t("tip.new"));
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
    /** Borra el texto del buscador, recarga la lista y deja el foco en el buscador. */
    private void clearSearch() {
        searchField.clear();
        searchField.requestFocus();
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
        setHouses(List.of());
        Async.run(api::houses, this::setHouses, error -> setHouses(List.of()));
    }

    /** Rellena el índice con «Todas», «Sin casa» y cada casa con su número de personajes. */
    private void setHouses(List<House> houses) {
        suppressFilters = true;
        houseGroup = new ToggleGroup();
        houseIndex.getChildren().clear();
        addHouseItem("", i18n.t("filter.all"), -1);
        for (House house : houses) {
            if (house.nombre() != null && !house.nombre().isBlank()) {
                addHouseItem(house.nombre(), house.nombre(), house.personajes());
            }
        }
        if (houseIndex.getChildren().size() <= 1) {
            for (String name : FALLBACK_HOUSES) {
                addHouseItem(name, name, -1);
            }
        }
        // «Sin casa» cierra la lista: primero las casas y al final los que no tienen ninguna.
        addHouseItem(NO_HOUSE, i18n.t("house.none"), -1);
        selectHouseItem(selectedHouse);
        suppressFilters = false;
    }

    /** Un botón del índice: la casa y, si se conoce, cuántos personajes tiene. */
    private void addHouseItem(String value, String label, long count) {
        ToggleButton item = new ToggleButton(label);
        item.setToggleGroup(houseGroup);
        item.setUserData(value);
        item.getStyleClass().add("index-item");
        item.setMaxWidth(Double.MAX_VALUE);
        item.setAlignment(Pos.CENTER_LEFT);
        Ui.tooltip(item, i18n, "tip.house");
        if (count >= 0) {
            Label badge = new Label(Long.toString(count));
            badge.getStyleClass().add("index-count");
            item.setGraphic(badge);
            item.setContentDisplay(ContentDisplay.RIGHT);
            item.setGraphicTextGap(8);
        }
        item.setOnAction(event -> {
            if (!item.isSelected()) {
                item.setSelected(true);
            }
            if (suppressFilters) {
                return;
            }
            selectedHouse = value;
            page = 1;
            load();
        });
        houseIndex.getChildren().add(item);
    }

    /** Marca el botón de la casa pedida; si ya no existe, vuelve a «Todas». */
    private void selectHouseItem(String value) {
        for (Node node : houseIndex.getChildren()) {
            if (node instanceof ToggleButton item && value.equals(item.getUserData())) {
                item.setSelected(true);
                return;
            }
        }
        if (!houseIndex.getChildren().isEmpty()
                && houseIndex.getChildren().get(0) instanceof ToggleButton first) {
            first.setSelected(true);
            selectedHouse = String.valueOf(first.getUserData());
        }
    }

    /** Vivo, fallecido o desconocido, con los mismos textos que la ficha. */
    private String vital(Boolean vivo) {
        return vivo == null ? i18n.t("ficha.unknown")
                : i18n.t(vivo ? "ficha.alive" : "ficha.dead");
    }

    /** Fecha de la tabla en formato corto del idioma activo; sin fecha legible, una raya. */
    private String updated(String value) {
        if (value == null || value.isBlank()) {
            return "—";
        }
        try {
            java.time.OffsetDateTime moment = java.time.OffsetDateTime.parse(value);
            return java.time.format.DateTimeFormatter
                    .ofLocalizedDate(java.time.format.FormatStyle.SHORT)
                    .withLocale(java.util.Locale.of(i18n.language()))
                    .format(moment);
        } catch (java.time.format.DateTimeParseException ignored) {
            return "—";
        }
    }

    /**
     * Pide la página actual con los filtros y el orden vigentes. Una petición simultánea se
     * ignora para no pisar resultados.
     */
    private void load() {
        if (busy) {
            // Cambiar de filtro mientras llega una página no se pierde: se pide otra vez al acabar.
            reloadPending = true;
            return;
        }
        busy = true;
        setBusy(true);
        String query = searchField.getText();
        String rawHouse = selectedHouse;
        boolean onlyNoHouse = NO_HOUSE.equals(rawHouse);
        // La API no tiene filtro «sin casa»: se pide sin casa y se descartan los que sí la tienen.
        String house = onlyNoHouse ? null : rawHouse;
        String role = roleFilter.getValue();
        // El servidor compara «rol = 'otros'» y los personajes sin rol llegan con NULL, así que
        // «Otros» se pide sin filtro y se resuelve aquí: así también los muestra.
        boolean onlyOther = "otros".equals(role);
        String requestRole = onlyOther ? null : role;
        String sort = sortParameter();
        int requestPage = onlyNoHouse ? 1 : page;
        int requestSize = onlyNoHouse ? 100 : size;
        Async.run(() -> api.characters(query, house, requestRole, requestPage, requestSize, sort), result -> {
            busy = false;
            setBusy(false);
            apply(result, onlyNoHouse, onlyOther);
            loadPending();
        }, error -> {
            busy = false;
            setBusy(false);
            totalLabel.setText("—");
            Ui.error(i18n, window(), error);
            loadPending();
        });
    }

    /** Si llegó otra búsqueda mientras se cargaba, se lanza ahora con los filtros actuales. */
    private void loadPending() {
        if (reloadPending) {
            reloadPending = false;
            load();
        }
    }

    /** Vuelca la página en la tabla y actualiza contadores y botones de paginación. */
    private void apply(CharacterPage result, boolean onlyNoHouse, boolean onlyOther) {
        List<Character> rows = result.items();
        if (onlyNoHouse) {
            rows = rows.stream()
                    .filter(character -> character.casa == null || character.casa.isBlank())
                    .toList();
        }
        if (onlyOther) {
            rows = rows.stream()
                    .filter(character -> character.rol == null || character.rol.isBlank()
                            || "otros".equalsIgnoreCase(character.rol))
                    .toList();
        }
        items.setAll(rows);
        page = onlyNoHouse ? 1 : result.page();
        size = !onlyNoHouse && result.size() > 0 ? result.size() : size;
        pages = onlyNoHouse ? 1 : result.pages();
        total = onlyNoHouse ? rows.size() : result.total();

        pageLabel.setText(onlyNoHouse
                ? i18n.t("anuario.noHouseOnly", total)
                : i18n.t("anuario.page", page, pages));
        totalLabel.setText(i18n.t("anuario.total", total));
        prevButton.setDisable(onlyNoHouse || !result.hasPrevious());
        nextButton.setDisable(onlyNoHouse || !result.hasNext());
        table.getSelectionModel().clearSelection();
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
        clearSearchButton.setDisable(value);
        sizeBox.setDisable(value);
        houseIndex.setDisable(value);
        roleFilter.setDisable(value);
    }

    /** Ventana de la tabla, dueña de los diálogos de error. */
    private javafx.stage.Window window() {
        return table.getScene() == null ? null : table.getScene().getWindow();
    }

    /** El rol viaja al servidor con su valor canónico y se muestra traducido. */
    private StringConverter<String> roleConverter() {
        return new StringConverter<>() {
            /** «Todas» para el vacío y la etiqueta traducida del rol. */
            @Override
            public String toString(String value) {
                return value == null || value.isBlank() ? i18n.t("filter.all") : i18n.role(value);
            }

            /** El desplegable no es editable: el valor ya es el canónico. */
            @Override
            public String fromString(String text) {
                return text == null ? "" : text.trim();
            }
        };
    }

}
