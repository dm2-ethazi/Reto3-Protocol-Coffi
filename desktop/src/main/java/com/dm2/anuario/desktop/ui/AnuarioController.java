package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.i18n.I18n;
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
import javafx.scene.control.DatePicker;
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

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

/** Anuario: tabla paginada con búsqueda, filtro por tipo de lista y orden por columna (§6.2). */
public final class AnuarioController extends BaseController implements RoutedScreen, Refreshable {

    /** Casas del contrato cuando {@code GET /houses} no responde: el filtro nunca queda vacío. */
    private static final List<String> FALLBACK_HOUSES =
            List.of("Gryffindor", "Slytherin", "Ravenclaw", "Hufflepuff");

    /** Valor interno del filtro «Sin casa»: la API solo filtra por casa concreta. */
    private static final String NO_HOUSE = "__sin-casa__";

    /** Valor interno del filtro «Sin género»: la API no distingue el vacío. */
    private static final String NO_GENDER = "\u0000sin-genero";

    /** Tope de páginas al traer la lista completa para los filtros que la API no admite. */
    private static final int MAX_FULL_PAGES = 100;

    /** Tipos de filtro de la barra; el segundo control cambia según el elegido. */
    private enum FilterType {
        ROLE("anuario.role"),
        SPECIES("ficha.species"),
        GENDER("ficha.gender"),
        PATRONUS("ficha.patronus"),
        UPDATED("filter.type.updated");

        /** Clave del nombre del tipo en el bundle de traducciones. */
        private final String labelKey;

        /** @param labelKey clave del nombre del tipo en el bundle */
        FilterType(String labelKey) {
            this.labelKey = labelKey;
        }

        /** Nombre del tipo en el idioma activo. */
        private String label(I18n i18n) {
            return i18n.t(labelKey);
        }
    }

    @FXML private TextField searchField;
    @FXML private VBox houseIndex;
    @FXML private ComboBox<FilterType> filterType;
    @FXML private ComboBox<String> filterValue;
    @FXML private DatePicker filterDate;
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

    /** Todas las filas de la búsqueda actual, para los filtros que la API no admite. */
    private List<Character> fullRows;

    /** Clave (búsqueda, casa, rol y orden) de {@link #fullRows}. */
    private String fullKey;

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

        filterType.setConverter(filterTypeConverter());
        filterType.getItems().setAll(FilterType.values());
        filterType.setValue(FilterType.ROLE);
        filterType.setOnAction(event -> typeChanged());
        filterValue.setConverter(valueConverter());
        filterDate.setPromptText(i18n.t("filter.datePrompt"));
        filterValue.setOnAction(event -> filterChanged());
        filterDate.setOnAction(event -> filterChanged());
        fillValues(null);
        houseIndex.setAccessibleText(i18n.t("anuario.houses"));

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
        Ui.tooltip(filterType, i18n, "anuario.filterType");
        Ui.tooltip(filterValue, i18n, "anuario.filterType");
        Ui.tooltip(filterDate, i18n, "filter.datePrompt");
        Ui.tooltip(sizeBox, i18n, "tip.pageSize");
        Ui.tooltip(searchField, i18n, "tip.searchField");

        searchField.setAccessibleText(i18n.t("tip.searchField"));
        Ui.accessible(searchButton, i18n.t("tip.search"));
        Ui.accessible(refreshButton, i18n.t("tip.refresh"));
        Ui.accessible(newButton, i18n.t("tip.new"));
        Ui.accessible(filterType, i18n.t("anuario.filterType"));
        Ui.accessible(filterDate, i18n.t("filter.datePrompt"));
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
        // La recarga manual descarta la lista guardada: puede haber cambiado en el servidor.
        fullKey = null;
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
        if (localMode()) {
            loadLocal();
        } else {
            loadServer();
        }
    }

    /**
     * El servidor solo filtra por texto, casa y rol. Los demás tipos, «Otros» y «Sin casa» se
     * resuelven en el escritorio con la lista completa.
     */
    private boolean localMode() {
        if (NO_HOUSE.equals(selectedHouse)) {
            return true;
        }
        String value = filterValue.getValue();
        if (filterType.getValue() != FilterType.ROLE) {
            return true;
        }
        return "otros".equalsIgnoreCase(value == null ? "" : value);
    }

    /** Rol que se pide al servidor; vacío y «Otros» se filtran en el escritorio. */
    private String serverRole() {
        String value = filterValue.getValue();
        if (filterType.getValue() != FilterType.ROLE || value == null || value.isBlank()
                || "otros".equalsIgnoreCase(value)) {
            return null;
        }
        return value;
    }

    /** Texto del buscador. */
    private String searchText() {
        return searchField.getText();
    }

    /** Casa que se pide al servidor; «Sin casa» se pide sin casa y se filtra aquí. */
    private String houseParameter() {
        return NO_HOUSE.equals(selectedHouse) ? null : selectedHouse;
    }

    /** Página pedida al servidor con los filtros que la API entiende. */
    private void loadServer() {
        String sort = sortParameter();
        Async.run(() -> api.characters(searchText(), houseParameter(), serverRole(), page, size, sort),
                result -> {
                    busy = false;
                    setBusy(false);
                    applyPage(result);
                    loadPending();
                }, this::failed);
    }

    /** Lista completa en memoria y filtrado local; se guarda para no repetir las peticiones. */
    private void loadLocal() {
        String sort = sortParameter();
        String key = searchText() + "\u0000" + selectedHouse + "\u0000" + serverRole() + "\u0000" + sort;
        if (fullRows != null && key.equals(fullKey)) {
            busy = false;
            setBusy(false);
            applyLocal();
            loadPending();
            return;
        }
        Async.run(() -> fetchAll(searchText(), houseParameter(), serverRole(), sort), rows -> {
            busy = false;
            setBusy(false);
            fullRows = rows;
            fullKey = key;
            applyLocal();
            loadPending();
        }, this::failed);
    }

    /** Recorre las páginas de 100 en 100 hasta traer la búsqueda completa. */
    private List<Character> fetchAll(String q, String house, String role, String sort) {
        List<Character> rows = new ArrayList<>();
        int current = 1;
        CharacterPage result = api.characters(q, house, role, current, 100, sort);
        rows.addAll(result.items());
        while (current < result.pages() && current < MAX_FULL_PAGES) {
            current++;
            result = api.characters(q, house, role, current, 100, sort);
            rows.addAll(result.items());
        }
        return rows;
    }

    /** Error de carga: se libera la pantalla y se avisa con el diálogo de la API. */
    private void failed(Throwable error) {
        busy = false;
        setBusy(false);
        totalLabel.setText("—");
        Ui.error(i18n, window(), error);
        loadPending();
    }

    /** Si llegó otra búsqueda mientras se cargaba, se lanza ahora con los filtros actuales. */
    private void loadPending() {
        if (reloadPending) {
            reloadPending = false;
            load();
        }
    }

    /** Vuelca la página del servidor en la tabla y actualiza contadores y botones. */
    private void applyPage(CharacterPage result) {
        items.setAll(result.items());
        page = result.page();
        if (result.size() > 0) {
            size = result.size();
        }
        pages = result.pages();
        total = result.total();
        paintPage();
        table.getSelectionModel().clearSelection();
    }

    /** Aplica los filtros locales sobre la lista completa y pagina el resultado. */
    private void applyLocal() {
        fillValues(filterValue.getValue());
        List<Character> rows = fullRows.stream().filter(this::matches).toList();
        total = rows.size();
        pages = Math.max(1, (int) Math.ceil((double) total / size));
        page = Math.min(Math.max(1, page), pages);
        int from = Math.min((page - 1) * size, rows.size());
        int to = Math.min(from + size, rows.size());
        items.setAll(rows.subList(from, to));
        paintPage();
        if (NO_HOUSE.equals(selectedHouse)) {
            pageLabel.setText(i18n.t("anuario.noHouseOnly", total));
        }
        table.getSelectionModel().clearSelection();
    }

    /** Contadores y botones de paginación con la página que se está viendo. */
    private void paintPage() {
        if (!NO_HOUSE.equals(selectedHouse)) {
            pageLabel.setText(i18n.t("anuario.page", page, pages));
        }
        totalLabel.setText(i18n.t("anuario.total", total));
        prevButton.setDisable(page <= 1);
        nextButton.setDisable(page >= pages);
    }

    /** ¿Cumple la ficha los filtros que se resuelven en el escritorio? */
    private boolean matches(Character character) {
        if (NO_HOUSE.equals(selectedHouse) && character.casa != null && !character.casa.isBlank()) {
            return false;
        }
        FilterType type = filterType.getValue() == null ? FilterType.ROLE : filterType.getValue();
        String value = filterValue.getValue() == null ? "" : filterValue.getValue();
        return switch (type) {
            case ROLE -> value.isBlank() || ("otros".equalsIgnoreCase(value)
                    ? other(character)
                    : value.equalsIgnoreCase(character.rol));
            case SPECIES -> value.isBlank() || value.equalsIgnoreCase(character.especie);
            case GENDER -> value.isBlank()
                    || (NO_GENDER.equals(value)
                            ? character.genero == null || character.genero.isBlank()
                            : value.equalsIgnoreCase(character.genero));
            case PATRONUS -> value.isBlank() || value.equalsIgnoreCase(character.patronus);
            case UPDATED -> filterDate.getValue() == null
                    || filterDate.getValue().equals(updatedDate(character));
        };
    }

    /** «Otros» es quien no es profesorado ni alumnado, incluidos los que no tienen rol. */
    private boolean other(Character character) {
        return character.rol == null || character.rol.isBlank()
                || "otros".equalsIgnoreCase(character.rol);
    }

    /** Día local de la última actualización; {@code null} si la fecha no se puede leer. */
    private java.time.LocalDate updatedDate(Character character) {
        if (character.actualizadoEn == null || character.actualizadoEn.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(character.actualizadoEn)
                    .atZoneSameInstant(ZoneId.systemDefault()).toLocalDate();
        } catch (DateTimeParseException ignored) {
            return null;
        }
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
        filterType.setDisable(value);
        filterValue.setDisable(value);
        filterDate.setDisable(value);
    }

    /** Ventana de la tabla, dueña de los diálogos de error. */
    private javafx.stage.Window window() {
        return table.getScene() == null ? null : table.getScene().getWindow();
    }

    /** El tipo de filtro se muestra con su nombre traducido. */
    private StringConverter<FilterType> filterTypeConverter() {
        return new StringConverter<>() {
            /** Nombre del tipo en el idioma activo. */
            @Override
            public String toString(FilterType value) {
                return value == null ? "" : value.label(i18n);
            }

            /** El desplegable no es editable: el tipo ya está elegido. */
            @Override
            public FilterType fromString(String text) {
                return filterType.getValue();
            }
        };
    }

    /** El valor del filtro se muestra traducido cuando es un rol o «sin género». */
    private StringConverter<String> valueConverter() {
        return new StringConverter<>() {
            /** «Todos» para el vacío, el rol traducido y «sin género». */
            @Override
            public String toString(String value) {
                return label(value);
            }

            /** El desplegable no es editable: el valor ya es el canónico. */
            @Override
            public String fromString(String text) {
                return text == null ? "" : text.trim();
            }
        };
    }

    /** Texto visible de un valor del filtro. */
    private String label(String value) {
        if (value == null || value.isEmpty()) {
            return i18n.t("filter.any");
        }
        if (NO_GENDER.equals(value)) {
            return i18n.t("filter.gender.none");
        }
        return filterType.getValue() == FilterType.ROLE ? i18n.role(value) : value;
    }

    /** Cambiar el tipo reinicia el valor, rellena el segundo control y vuelve a buscar. */
    private void typeChanged() {
        fillValues(null);
        filterChanged();
    }

    /**
     * Rellena el segundo control con los valores del tipo elegido: roles, especies, géneros y
     * patrónus que existen, o el calendario para la fecha. Conserva el valor si sigue en la lista.
     */
    private void fillValues(String selected) {
        FilterType type = filterType.getValue();
        List<String> values = new ArrayList<>();
        values.add("");
        switch (type) {
            case ROLE -> values.addAll(Character.ROLES);
            case SPECIES -> {
                Set<String> species = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
                species.addAll(EditorController.SPECIES);
                for (Character character : dataRows()) {
                    if (character.especie != null && !character.especie.isBlank()) {
                        species.add(character.especie.trim());
                    }
                }
                values.addAll(species);
            }
            case GENDER -> {
                values.add(NO_GENDER);
                values.addAll(distinct(character -> character.genero));
            }
            case PATRONUS -> values.addAll(distinct(character -> character.patronus));
            case UPDATED -> {
                // La fecha se elige en el calendario: no hay lista de valores.
            }
        }
        boolean dateOnly = type == FilterType.UPDATED;
        suppressFilters = true;
        filterValue.getItems().setAll(values);
        filterValue.setValue(!dateOnly && values.contains(selected) ? selected : "");
        filterValue.setVisible(!dateOnly);
        filterValue.setManaged(!dateOnly);
        filterDate.setVisible(dateOnly);
        filterDate.setManaged(dateOnly);
        suppressFilters = false;
        Ui.accessible(filterValue, type.label(i18n));
    }

    /** Datos ya cargados con los que se completan los desplegables; vacío mientras no llegan. */
    private List<Character> dataRows() {
        return fullRows == null ? List.of() : fullRows;
    }

    /** Valores distintos y ordenados de un campo de texto, sin los vacíos. */
    private List<String> distinct(Function<Character, String> field) {
        Set<String> values = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Character character : dataRows()) {
            String value = field.apply(character);
            if (value != null && !value.isBlank()) {
                values.add(value.trim());
            }
        }
        return new ArrayList<>(values);
    }

}
