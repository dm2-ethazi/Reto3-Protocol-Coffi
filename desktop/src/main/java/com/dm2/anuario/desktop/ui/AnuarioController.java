package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiException;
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

import java.text.Collator;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** Anuario: tabla paginada con búsqueda, filtro en ventana y orden por columna (§6.2). */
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

    /** Columnas que la API no ordena: se ordenan en el escritorio con la lista completa. */
    private static final Set<String> LOCAL_SORTS = Set.of("casa", "rol", "especie");

    /**
     * Patrónus reales de la saga, por nombre normalizado. Un valor de la base de datos solo cuenta
     * si coincide entero con uno de estos; si mezcla dos animales o no es un animal, se descarta.
     * Mayúsculas, espacios, paréntesis y años no importan.
     */
    private static final Map<String, String> PATRONUS_FORMS = patronusForms();

    /** Grupos de filtro de la ventana; el calendario es el único que no tiene lista. */
    enum FilterType {
        ROLE("anuario.role"),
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
        String label(I18n i18n) {
            return i18n.t(labelKey);
        }
    }

    @FXML private TextField searchField;
    @FXML private VBox houseIndex;
    @FXML private Button filterButton;
    @FXML private ComboBox<Integer> sizeBox;
    @FXML private TableView<Character> table;
    @FXML private TableColumn<Character, String> colNombre;
    @FXML private TableColumn<Character, String> colCasa;
    @FXML private TableColumn<Character, String> colRol;
    @FXML private TableColumn<Character, String> colEspecie;
    @FXML private TableColumn<Character, String> colActualizado;
    @FXML private Button searchButton;
    @FXML private Button clearSearchButton;
    @FXML private Button newButton;
    @FXML private Button reportButton;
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

    /** Tamaño de página elegido en el desplegable; empieza en 25. */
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

    /** Evita que rellenar el índice de casas dispare otra búsqueda en cascada. */
    private boolean suppressFilters;

    /** Casa elegida en el índice; vacío es «Todas» y {@link #NO_HOUSE} es «Sin casa». */
    private String selectedHouse = "";

    /** Filtros activos por grupo: un valor por grupo; sin clave, ese grupo no filtra. */
    private final Map<FilterType, String> activeValues = new EnumMap<>(FilterType.class);

    /** Día activo del filtro de actualización; {@code null} si no se filtra por fecha. */
    private LocalDate activeDate;

    /** Todas las filas de la búsqueda actual, para los filtros que la API no admite. */
    private List<Character> fullRows;

    /** Clave (búsqueda, casa, rol y orden) de {@link #fullRows}. */
    private String fullKey;

    /** Control con el foco cuando empezó la carga; se le devuelve al terminar. */
    private Node focusBeforeLoad;

    /** Grupo de botones del índice de casas. */
    private ToggleGroup houseGroup = new ToggleGroup();

    @FXML
    /** Monta columnas, filtros y tabla; al final carga las casas y la primera página. */
    private void initialize() {
        columns.addAll(List.of(colNombre, colCasa, colRol, colEspecie, colActualizado));
        prepareAccessibility();

        bindColumn(colNombre, c -> c.nombre);
        bindColumn(colCasa, c -> i18n.house(c.casa));
        // Sin rol asignado se dice «sin rol», igual que en la ficha: la raya ocultaba el dato.
        bindColumn(colRol, c -> i18n.role(c.rol));
        bindColumn(colEspecie, c -> c.especie == null || c.especie.isBlank()
                ? i18n.t("ficha.unknown") : c.especie);
        bindColumn(colActualizado, c -> updated(c.actualizadoEn));

        // Todas las columnas ofrecen orden: casa, rol y especie lo resuelve el escritorio.
        colCasa.setSortable(true);
        colRol.setSortable(true);
        colEspecie.setSortable(true);
        colNombre.setCellFactory(column -> new javafx.scene.control.TableCell<>() {
            /** Muestra el nombre completo al pasar el ratón por encima. */
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty ? null : item);
                setTooltip(empty || item == null || item.isBlank() ? null : new javafx.scene.control.Tooltip(item));
            }
        });

        table.setItems(items);
        // Fecha y hora en una línea, también con la letra al 130 %.
        colActualizado.setMinWidth(1.15 * Theme.textScale());
        table.getSelectionModel().setSelectionMode(javafx.scene.control.SelectionMode.MULTIPLE);
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
        table.setPlaceholder(new Label(i18n.t("anuario.empty")));
        table.setRowFactory(view -> {
            TableRow<Character> row = new TableRow<>() {
                /** La fila se lee entera, con el nombre de cada columna. */
                @Override
                protected void updateItem(Character item, boolean empty) {
                    super.updateItem(item, empty);
                    setAccessibleText(empty || item == null ? "" : rowText(item));
                }
            };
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
        table.setContextMenu(sortMenu());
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

        paintFilter();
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

    /** Texto de una fila para el lector de pantalla. */
    private String rowText(Character item) {
        List<String> parts = new ArrayList<>();
        for (TableColumn<Character, ?> column : columns) {
            Object value = column.getCellData(item);
            parts.add(column.getText() + ": " + (value == null ? "" : value));
        }
        return String.join(", ", parts);
    }

    /** Ordenar sin ratón: las cabeceras no reciben foco, así que el menú de la tabla lo ofrece. */
    private javafx.scene.control.ContextMenu sortMenu() {
        javafx.scene.control.ContextMenu menu = new javafx.scene.control.ContextMenu();
        for (TableColumn<Character, ?> column : columns) {
            javafx.scene.control.MenuItem item = new javafx.scene.control.MenuItem(
                    i18n.t("a11y.sortBy", column.getText()));
            item.setMnemonicParsing(false);
            item.setOnAction(event -> {
                boolean ascending = table.getSortOrder().contains(column)
                        && column.getSortType() == TableColumn.SortType.ASCENDING;
                column.setSortType(ascending
                        ? TableColumn.SortType.DESCENDING : TableColumn.SortType.ASCENDING);
                if (!table.getSortOrder().equals(List.of(column))) {
                    table.getSortOrder().setAll(List.of(column));
                }
            });
            menu.getItems().add(item);
        }
        return menu;
    }

    /** Iconos, tooltips y textos accesibles de los controles de la pantalla. */
    private void prepareAccessibility() {
        Ui.icon(searchButton, "search");
        Ui.icon(clearSearchButton, "close");
        Ui.icon(newButton, "add");
        Ui.icon(reportButton, "download");
        Ui.icon(refreshButton, "refresh");
        Ui.icon(prevButton, "chevronLeft");
        Ui.icon(nextButton, "chevronRight");
        Ui.icon(filterButton, "filter");

        Ui.tooltip(searchButton, i18n, "tip.search");
        Ui.tooltip(clearSearchButton, i18n, "tip.clearSearch");
        Ui.accessible(clearSearchButton, i18n.t("tip.clearSearch"));
        Ui.tooltip(newButton, i18n, "tip.new");
        Ui.tooltip(reportButton, i18n, "tip.report");
        Ui.accessible(reportButton, i18n.t("anuario.report"));
        Ui.tooltip(refreshButton, i18n, "tip.refresh");
        Ui.tooltip(prevButton, i18n, "tip.prev");
        Ui.tooltip(nextButton, i18n, "tip.next");
        Ui.tooltip(filterButton, i18n, "filters.title");
        Ui.tooltip(sizeBox, i18n, "tip.pageSize");
        Ui.tooltip(searchField, i18n, "tip.searchField");

        Ui.accessible(searchButton, i18n.t("tip.search"));
        Ui.accessible(refreshButton, i18n.t("tip.refresh"));
        Ui.accessible(newButton, i18n.t("tip.new"));
        A11y.combo(sizeBox, i18n.t("tip.pageSize"));
        Ui.accessible(prevButton, i18n.t("tip.prev"));
        Ui.accessible(nextButton, i18n.t("tip.next"));
        table.setAccessibleText(i18n.t("a11y.table"));
        table.setAccessibleHelp(i18n.t("a11y.tableHelp"));
        spinner.setAccessibleText(i18n.t("a11y.spinner"));
    }

    /**
     * Una columna = un campo. El comparador local es neutro (todo empata y la ordenación estable
     * conserva el orden recibido) para que ordenar no reordene solo la página visible: el orden lo
     * resuelve el servidor con {@link #serverSort()}. Un comparador nulo rompe la política de
     * ordenación de JavaFX con más de una fila.
     */
    private void bindColumn(TableColumn<Character, String> column, Function<Character, String> value) {
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        column.setComparator((left, right) -> 0);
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
    /** Alta: el editor se abre vacío, sin personaje. */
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

    /** Abre el selector con las filas marcadas del anuario. */
    @FXML
    private void openReport() {
        if (!busy) InformeDialog.show(i18n, window(), api, List.copyOf(table.getSelectionModel().getSelectedItems()));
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
        paintFilter();
    }

    /** Abre la ventana al instante: las opciones ya están calculadas y no se pide nada. */
    @FXML
    private void openFilters() {
        FiltrosDialog.show(i18n, window(), filtersOptions(), activeValues, activeDate)
                .ifPresent(this::applyFilter);
    }

    /** Opciones de la ventana en el orden fijo de los grupos; no hace falta red para calcularlas. */
    private Map<FilterType, List<FiltrosDialog.Option>> filtersOptions() {
        Map<FilterType, List<FiltrosDialog.Option>> options = new EnumMap<>(FilterType.class);
        options.put(FilterType.ROLE, roleOptions());
        options.put(FilterType.GENDER, genderOptions());
        options.put(FilterType.PATRONUS, patronusOptions());
        options.put(FilterType.UPDATED, List.of());
        return options;
    }

    /** Roles del anuario con su nombre traducido: solo profesorado y alumnado. */
    private List<FiltrosDialog.Option> roleOptions() {
        List<FiltrosDialog.Option> roles = new ArrayList<>();
        for (String role : List.of("profesorado", "alumnado")) {
            roles.add(new FiltrosDialog.Option(role, i18n.role(role)));
        }
        return roles;
    }

    /** Solo tres opciones de género: hombre, mujer y sin género. */
    private List<FiltrosDialog.Option> genderOptions() {
        return List.of(
                new FiltrosDialog.Option("male", i18n.t("filter.gender.male")),
                new FiltrosDialog.Option("female", i18n.t("filter.gender.female")),
                new FiltrosDialog.Option(NO_GENDER, i18n.t("filter.gender.none")));
    }

    /** Patrónus conocidos, sin duplicados, traducidos y en orden alfabético. */
    private List<FiltrosDialog.Option> patronusOptions() {
        Map<String, FiltrosDialog.Option> byKey = new LinkedHashMap<>();
        for (String form : EditorController.PATRONUS) {
            String key = patronusKey(form);
            if (key != null) {
                byKey.putIfAbsent(key, new FiltrosDialog.Option(key, patronusLabel(key)));
            }
        }
        List<FiltrosDialog.Option> options = new ArrayList<>(byKey.values());
        Collator collator = Collator.getInstance(Locale.of(i18n.language()));
        collator.setStrength(Collator.PRIMARY);
        options.sort((first, second) -> collator.compare(first.label(), second.label()));
        return options;
    }

    /** Aplica todos los filtros elegidos a la vez y recarga desde la primera página. */
    private void applyFilter(FiltrosDialog.Choice choice) {
        activeValues.clear();
        if (choice.values() != null) {
            activeValues.putAll(choice.values());
        }
        activeDate = choice.date();
        paintFilter();
        page = 1;
        load();
    }

    /** El botón de filtro muestra el filtro activo, o solo «Filtrar» si no hay ninguno. */
    private void paintFilter() {
        String text = filterSummary();
        filterButton.setText(text);
        filterButton.setAccessibleText(i18n.t("filters.title") + ": " + text);
    }

    /** Resumen de los filtros activos, o «Filtrar» si no hay ninguno. */
    private String filterSummary() {
        List<String> parts = new ArrayList<>();
        String role = activeValue(FilterType.ROLE);
        if (!role.isEmpty()) {
            parts.add(i18n.role(role));
        }
        String gender = activeValue(FilterType.GENDER);
        if (!gender.isEmpty()) {
            parts.add(genderLabel(gender));
        }
        String patronus = activeValue(FilterType.PATRONUS);
        if (!patronus.isEmpty()) {
            parts.add(patronusLabel(patronus));
        }
        if (activeDate != null) {
            parts.add(dateLabel(activeDate));
        }
        return parts.isEmpty() ? i18n.t("anuario.filter") : String.join(" · ", parts);
    }

    /** Valor activo de un grupo; vacío si ese grupo no filtra. */
    private String activeValue(FilterType type) {
        String value = activeValues.get(type);
        return value == null ? "" : value;
    }

    /** Día del filtro en formato corto del idioma activo. */
    private String dateLabel(LocalDate value) {
        return DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)
                .withLocale(Locale.of(i18n.language()))
                .format(value);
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
        item.setWrapText(true);
        item.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        item.setAlignment(Pos.CENTER_LEFT);
        item.setMnemonicParsing(false);
        Ui.tooltip(item, i18n, "tip.house");
        item.setAccessibleText(count < 0 ? label : label + ", " + i18n.t("anuario.total", count));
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

    /** Fecha y hora de la tabla en formato dd/MM/yyyy HH:mm; sin fecha legible, «desconocido». */
    private String updated(String value) {
        String text = FichaFormat.updated(value);
        return text.isEmpty() ? i18n.t("ficha.unknown") : text;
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

    /** Orden pedido sobre una columna que la API no sabe ordenar. */
    private boolean localSort() {
        String sort = sortParameter();
        if (sort == null) {
            return false;
        }
        String id = sort.startsWith("-") ? sort.substring(1) : sort;
        return LOCAL_SORTS.contains(id);
    }

    /**
     * El servidor solo filtra por texto, casa y rol. Los demás grupos, «Otros» y «Sin casa» se
     * resuelven en el escritorio con la lista completa.
     */
    private boolean localMode() {
        if (NO_HOUSE.equals(selectedHouse) || activeDate != null || localSort()) {
            return true;
        }
        if (!activeValue(FilterType.GENDER).isEmpty()
                || !activeValue(FilterType.PATRONUS).isEmpty()) {
            return true;
        }
        return "otros".equalsIgnoreCase(activeValue(FilterType.ROLE));
    }

    /** Rol que se pide al servidor; «Otros» y los demás grupos se filtran en el escritorio. */
    private String serverRole() {
        String role = activeValue(FilterType.ROLE);
        if (role.isEmpty() || "otros".equalsIgnoreCase(role)) {
            return null;
        }
        return role;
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
        // Todo se lee aquí, en el hilo FX: si la petición espera en cola, no cambia.
        String q = searchText();
        String house = houseParameter();
        String role = serverRole();
        int requestedPage = page;
        int requestedSize = size;
        String sort = sortParameter();
        Async.run(() -> api.characters(q, house, role, requestedPage, requestedSize, sort),
                result -> {
                    busy = false;
                    setBusy(false);
                    applyPage(result);
                    loadPending();
                }, this::failed);
    }

    /** Lista completa en memoria y filtrado local; se guarda para no repetir las peticiones. */
    private void loadLocal() {
        String q = searchText();
        String house = houseParameter();
        String role = serverRole();
        String sort = sortParameter();
        String key = cacheKey(q, selectedHouse, role, sort);
        if (fullRows != null && key.equals(fullKey)) {
            busy = false;
            setBusy(false);
            applyLocal();
            loadPending();
            return;
        }
        String serverSort = localSort() ? null : sort;
        Async.run(() -> fetchAll(q, house, role, serverSort), rows -> {
            busy = false;
            setBusy(false);
            fullRows = rows;
            fullKey = key;
            applyLocal();
            loadPending();
        }, this::failed);
    }

    /** Clave de la lista completa: si la consulta coincide, la lista guardada sirve tal cual. */
    private String cacheKey(String q, String house, String role, String sort) {
        return q + "\u0000" + house + "\u0000" + role + "\u0000" + sort;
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
        // Un error no es «ningún resultado»: la tabla dice qué ha pasado.
        items.clear();
        page = 1;
        pages = 1;
        total = 0;
        pageLabel.setText(i18n.t("anuario.page", 1, 1));
        totalLabel.setText("—");
        if (error instanceof ApiException failure && failure.status() == 0) {
            placeholder(i18n.t("status.offline"));
            A11y.announce(totalLabel, i18n.t("status.offline"));
        } else {
            // Hubo respuesta: se enseña el error del servidor, con icono y texto.
            Aviso aviso = new Aviso();
            aviso.setAlignment(javafx.geometry.Pos.CENTER);
            aviso.setMaxWidth(640);
            aviso.error(i18n, error);
            table.setPlaceholder(aviso);
        }
        Ui.error(i18n, window(), error);
        loadPending();
    }

    /** Texto que se ve cuando la tabla no tiene filas. */
    private void placeholder(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("muted");
        table.setPlaceholder(label);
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
        placeholder(i18n.t("anuario.empty"));
        items.setAll(result.items());
        // Si mientras cargaba se pidió otra página, otro tamaño o una búsqueda, manda lo pedido:
        // la respuesta que llega es de la consulta anterior y no debe pisar la nueva.
        if (!reloadPending) {
            page = result.page();
            if (result.size() > 0) {
                size = result.size();
            }
        }
        pages = result.pages();
        total = result.total();
        paintPage();
        table.getSelectionModel().clearSelection();
    }

    /** Aplica los filtros locales sobre la lista completa y pagina el resultado. */
    private void applyLocal() {
        placeholder(i18n.t("anuario.empty"));
        List<Character> rows = new ArrayList<>(fullRows.stream().filter(this::matches).toList());
        String sort = sortParameter();
        if (sort != null) {
            String id = sort.startsWith("-") ? sort.substring(1) : sort;
            if (LOCAL_SORTS.contains(id)) {
                boolean descending = sort.startsWith("-");
                Collator collator = Collator.getInstance(Locale.of(i18n.language()));
                collator.setStrength(Collator.PRIMARY);
                rows.sort((first, second) -> {
                    int result = collator.compare(sortValue(id, first), sortValue(id, second));
                    if (result == 0) {
                        result = collator.compare(nameValue(first), nameValue(second));
                    }
                    return descending ? -result : result;
                });
            }
        }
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

    /** Valor visible de una columna para ordenar en el escritorio. */
    private String sortValue(String column, Character character) {
        return switch (column) {
            case "casa" -> i18n.house(character.casa);
            case "rol" -> i18n.role(character.rol);
            case "especie" -> character.especie == null ? "" : character.especie.trim();
            default -> nameValue(character);
        };
    }

    /** Nombre para desempatar; vacío si no hay nombre. */
    private String nameValue(Character character) {
        return character.nombre == null ? "" : character.nombre;
    }

    /** Contadores y botones de paginación con la página que se está viendo. */
    private void paintPage() {
        if (!NO_HOUSE.equals(selectedHouse)) {
            pageLabel.setText(i18n.t("anuario.page", page, pages));
        }
        totalLabel.setText(i18n.t("anuario.total", total));
        A11y.announce(totalLabel, i18n.t("a11y.loaded") + " " + totalLabel.getText());
        prevButton.setDisable(page <= 1);
        nextButton.setDisable(page >= pages);
    }

    /** ¿Cumple la ficha todos los filtros activos? Cada grupo se combina con los demás. */
    private boolean matches(Character character) {
        if (NO_HOUSE.equals(selectedHouse) && character.casa != null && !character.casa.isBlank()) {
            return false;
        }
        String role = activeValue(FilterType.ROLE);
        if (!role.isEmpty() && !("otros".equalsIgnoreCase(role)
                ? other(character) : role.equalsIgnoreCase(character.rol))) {
            return false;
        }
        String gender = activeValue(FilterType.GENDER);
        if (!gender.isEmpty() && !gender.equals(genderKey(character.genero))) {
            return false;
        }
        String patronus = activeValue(FilterType.PATRONUS);
        if (!patronus.isEmpty() && !patronus.equals(patronusKey(character.patronus))) {
            return false;
        }
        return activeDate == null || activeDate.equals(updatedDate(character));
    }

    /**
     * «Otros» es quien no es profesorado ni alumnado, incluidos los que no tienen rol. El servidor
     * guarda ese grupo como {@code resto}; los dos nombres cuentan igual.
     */
    private boolean other(Character character) {
        return character.rol == null || character.rol.isBlank()
                || "otros".equalsIgnoreCase(character.rol)
                || "resto".equalsIgnoreCase(character.rol);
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

    /** Bloquea la pantalla y muestra el indicador mientras hay una petición en vuelo. */
    private void setBusy(boolean value) {
        boolean animated = value && !Theme.reduceMotion();
        spinner.setVisible(animated);
        spinner.setManaged(animated);
        if (value) {
            focusBeforeLoad = table.getScene() == null ? null : table.getScene().getFocusOwner();
            if (Theme.reduceMotion()) {
                totalLabel.setText(i18n.t("capas.loading"));
            }
        }
        searchButton.setDisable(value);
        refreshButton.setDisable(value);
        newButton.setDisable(value);
        reportButton.setDisable(value);
        clearSearchButton.setDisable(value);
        sizeBox.setDisable(value);
        houseIndex.setDisable(value);
        filterButton.setDisable(value);
        // Los botones de página también: pulsar dos veces seguidas perdía el segundo clic.
        prevButton.setDisable(value || page <= 1);
        nextButton.setDisable(value || page >= pages);
        if (!value) {
            restoreFocus();
        }
    }

    /** Desactivar el control enfocado mueve el foco; al terminar la carga se le devuelve. */
    private void restoreFocus() {
        Node previous = focusBeforeLoad;
        focusBeforeLoad = null;
        if (previous == null || previous.getScene() == null) {
            return;
        }
        if (previous instanceof ToggleButton) {
            // El índice de casas se puede haber reconstruido; el botón marcado es el mismo sitio.
            previous = (Node) houseGroup.getSelectedToggle();
        }
        if (previous != null && !previous.isDisabled()) {
            previous.requestFocus();
        }
    }

    /** Ventana de la tabla, dueña de los diálogos de error. */
    private javafx.stage.Window window() {
        return table.getScene() == null ? null : table.getScene().getWindow();
    }

    /** Nombre visible de un patrónus; si falta la traducción, el nombre interno. */
    private String patronusLabel(String key) {
        String label = i18n.t("patronus." + key);
        return label.equals("patronus." + key) ? key : label;
    }

    /** Nombre visible de un género. */
    private String genderLabel(String value) {
        if ("male".equals(value)) {
            return i18n.t("filter.gender.male");
        }
        if ("female".equals(value)) {
            return i18n.t("filter.gender.female");
        }
        return i18n.t("filter.gender.none");
    }

    /**
     * Género normalizado a los tres valores de la ventana. Los datos de origen traen frases
     * («Female (likely)», «At least one male»); lo que no nombra hombre ni mujer es «sin género».
     */
    static String genderKey(String raw) {
        if (raw == null) {
            return NO_GENDER;
        }
        String text = raw.toLowerCase(Locale.ROOT);
        if (text.contains("female") || text.contains("woman") || text.contains("girl")) {
            return "female";
        }
        if (text.contains("male") || text.contains("man") || text.contains("boy")) {
            return "male";
        }
        return NO_GENDER;
    }

    /**
     * Patrónus normalizado a su animal, o {@code null} si no es un patrónus conocido. Se quitan
     * años, paréntesis y signos, y cada trozo tiene que ser exactamente un animal de la lista:
     * un valor con dos animales distintos no se puede asignar a uno solo y se descarta.
     */
    static String patronusKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String text = Normalizer.normalize(raw.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replaceAll("\\d+", " ")
                .replaceAll("[^a-z ]+", "|");
        Set<String> keys = new LinkedHashSet<>();
        for (String piece : text.split("\\|")) {
            String clean = piece
                    .replaceAll("\\b(patronus|form|corporeal|unknown|giant|sized|likely|possibly"
                            + "|maybe|non|the|an|a|of|is|with|and)\\b", " ")
                    .replaceAll("\\s+", " ")
                    .trim();
            String key = PATRONUS_FORMS.get(clean);
            if (key != null) {
                keys.add(key);
            }
        }
        return keys.size() == 1 ? keys.iterator().next() : null;
    }

    /** Animales de patrónus que existen en la saga, con los alias que usan los datos. */
    private static Map<String, String> patronusForms() {
        Map<String, String> forms = new LinkedHashMap<>();
        forms.put("stag", "stag");
        forms.put("doe", "doe");
        forms.put("hind", "doe");
        forms.put("otter", "otter");
        forms.put("jack russell terrier", "terrier");
        forms.put("jack russell", "terrier");
        forms.put("terrier", "terrier");
        forms.put("phoenix", "phoenix");
        forms.put("cat", "cat");
        forms.put("wolf", "wolf");
        forms.put("dog", "dog");
        forms.put("hound", "dog");
        forms.put("hare", "hare");
        forms.put("jack rabbit", "hare");
        forms.put("swan", "swan");
        forms.put("lynx", "lynx");
        forms.put("boar", "boar");
        forms.put("fox", "fox");
        forms.put("horse", "horse");
        forms.put("mare", "horse");
        forms.put("weasel", "weasel");
        forms.put("goat", "goat");
        return Map.copyOf(forms);
    }
}
