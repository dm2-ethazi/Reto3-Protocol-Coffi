package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.i18n.I18n;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Ventana de filtros del anuario: un grupo por filtro (rol, género, patrónus y fecha), con una
 * opción activa como mucho en cada grupo. Los grupos se combinan entre sí.
 *
 * <p>Es una ventana propia con decoración nativa y contenido cuadrado a sangre, como Ayuda y
 * Acerca de. Las opciones llegan ya calculadas, así que la ventana se monta entera de una vez.</p>
 */
final class FiltrosDialog {

    /** Ancho del contenido interior, sin el relleno lateral. */
    private static final double CONTENT_WIDTH = 640;

    /** Relleno lateral del cuerpo; el ancho total de la ventana lo suma. */
    private static final double SIDE_PADDING = 22;

    /** Alto máximo de la lista de grupos; por encima, se desplaza en vez de salir de pantalla. */
    private static final double MAX_LIST_HEIGHT = 430;

    /** Opciones por fila: una rejilla regular en todos los grupos. */
    private static final int COLUMNS = 3;

    /** Una opción del grupo: valor interno que entiende el Anuario y texto que se ve. */
    record Option(String value, String label) {
    }

    /** Lo elegido: un valor por grupo y, si toca, un día. */
    record Choice(Map<AnuarioController.FilterType, String> values, LocalDate date) {
    }

    /** Marca de un botón: a qué grupo pertenece y qué valor elige. */
    private record Picked(AnuarioController.FilterType type, String value) {
    }

    private final I18n i18n;

    /** Opciones por grupo, ya calculadas al abrir la ventana. */
    private final Map<AnuarioController.FilterType, List<Option>> options;

    /** Selección viva de la ventana. */
    private final Map<AnuarioController.FilterType, String> selection =
            new EnumMap<>(AnuarioController.FilterType.class);

    /** Un grupo de botones por filtro: cambiar uno no toca los demás. */
    private final Map<AnuarioController.FilterType, ToggleGroup> groups =
            new EnumMap<>(AnuarioController.FilterType.class);

    /** Lista de grupos. */
    private final VBox sections = new VBox(22);

    private final DatePicker date = new DatePicker();

    /** Ventana de la pantalla a la que pertenece el diálogo. */
    private final Window owner;

    /** Ventana abierta; se cierra al aplicar o cancelar. */
    private Stage stage;

    /** Lo elegido, o {@code null} si se cancela. */
    private Choice result;

    /** Construye el diálogo con las opciones y filtros actuales. */
    FiltrosDialog(I18n i18n, Window owner,
                  Map<AnuarioController.FilterType, List<Option>> options,
                  Map<AnuarioController.FilterType, String> current,
                  LocalDate currentDate) {
        this.i18n = i18n;
        this.owner = owner;
        this.options = options == null ? Map.of() : options;
        if (current != null) {
            for (Map.Entry<AnuarioController.FilterType, String> entry : current.entrySet()) {
                if (entry.getValue() != null && !entry.getValue().isEmpty()) {
                    selection.put(entry.getKey(), entry.getValue());
                }
            }
        }
        date.setValue(currentDate);
    }

    /**
     * Abre la ventana y devuelve lo elegido, o vacío si se cancela.
     *
     * @param options opciones por grupo, ya calculadas
     * @param current selección activa al abrir, para dejarla marcada
     * @param currentDate día activo del filtro de actualización, si lo hay
     */
    static Optional<Choice> show(I18n i18n, Window owner,
                                 Map<AnuarioController.FilterType, List<Option>> options,
                                 Map<AnuarioController.FilterType, String> current,
                                 LocalDate currentDate) {
        return new FiltrosDialog(i18n, owner, options, current, currentDate).open();
    }

    /** Monta la ventana, la muestra y devuelve el resultado. */
    private Optional<Choice> open() {
        build();
        stage.showAndWait();
        return Optional.ofNullable(result);
    }

    /** Construye la ventana sin abrirla; la comprobación visual la usa tal cual. */
    void build() {
        stage = new Stage();
        if (owner != null) {
            stage.initOwner(owner);
            stage.initModality(Modality.WINDOW_MODAL);
        }
        stage.setTitle(i18n.t("filters.title"));

        Label title = new Label(i18n.t("filters.title"));
        title.getStyleClass().add("confirm-title");
        title.setWrapText(true);
        title.setMaxWidth(CONTENT_WIDTH);
        HBox.setHgrow(title, Priority.ALWAYS);

        javafx.scene.layout.Pane crest = Svg.fit("/img/escudo.svg", 34, 40);
        A11y.image(crest, i18n.t("a11y.crest"));
        HBox header = new HBox(16, title, crest);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("confirm-header");

        date.setPrefWidth(250);
        date.setMaxWidth(Region.USE_PREF_SIZE);
        A11y.date(date, i18n.t("filter.type.updated"));
        date.setAccessibleHelp(i18n.t("filter.datePrompt"));

        sections.setPadding(new javafx.geometry.Insets(2, 4, 4, 0));
        render();

        ScrollPane list = new ScrollPane(sections);
        list.setFitToWidth(true);
        list.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        list.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        list.setPrefViewportWidth(CONTENT_WIDTH - 10);
        list.setMaxHeight(MAX_LIST_HEIGHT);
        list.getStyleClass().add("filters-scroll");

        Button clear = new Button(i18n.t("filter.clear"));
        clear.setGraphic(Icons.of("close"));
        clear.setOnAction(event -> clearAll());

        Button cancel = new Button(i18n.t("action.cancel"));
        cancel.setOnAction(event -> close(null));
        cancel.setCancelButton(true);

        Button apply = new Button(i18n.t("filters.apply"));
        apply.setDefaultButton(true);
        apply.getStyleClass().add("primary");
        apply.setOnAction(event -> close(choice()));

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox footer = new HBox(10, clear, spacer, cancel, apply);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.getStyleClass().add("filters-footer");

        VBox content = new VBox(14, list, footer);
        content.getStyleClass().add("confirm-body");
        content.setPrefWidth(CONTENT_WIDTH + SIDE_PADDING * 2);

        BorderPane root = new BorderPane();
        root.getStyleClass().add("confirm-root");
        root.setTop(header);
        root.setCenter(content);
        root.setPrefWidth(CONTENT_WIDTH + SIDE_PADDING * 2);

        Scene scene = new Scene(root);
        Theme.apply(scene, Theme.isDark() ? "dark" : "light");
        scene.setFill(Color.web(Theme.isDark() ? "#1B2130" : "#FBF7EC"));
        scene.setOnKeyPressed(event -> {
            if (event.getCode() == javafx.scene.input.KeyCode.ESCAPE) {
                close(null);
            }
        });

        stage.setScene(scene);
        stage.setResizable(true);
        Ui.protectText(root);
        A11y.apply(root);
        Ui.prepareStage(stage, CONTENT_WIDTH + SIDE_PADDING * 2, 400);
        stage.sizeToScene();
        // El foco empieza en la primera opción: Enter aplica y Esc cancela.
        stage.setOnShown(event -> {
            if (sections.lookup(".chip") instanceof ToggleButton first) {
                first.requestFocus();
            }
        });
    }

    /** Cierra la ventana con un resultado, o con vacío si se cancela. */
    private void close(Choice choice) {
        result = choice;
        stage.close();
    }

    /** Lo elegido: el valor marcado de cada grupo y, si hay, el día. */
    private Choice choice() {
        Map<AnuarioController.FilterType, String> values =
                new EnumMap<>(AnuarioController.FilterType.class);
        for (Map.Entry<AnuarioController.FilterType, ToggleGroup> entry : groups.entrySet()) {
            if (entry.getValue().getSelectedToggle() != null
                    && entry.getValue().getSelectedToggle().getUserData() instanceof Picked picked) {
                values.put(entry.getKey(), picked.value());
            }
        }
        return new Choice(values, date.getValue());
    }

    /** Vuelve a dejar la ventana como al principio: sin ningún grupo ni día marcados. */
    private void clearAll() {
        selection.clear();
        for (ToggleGroup group : groups.values()) {
            group.selectToggle(null);
        }
        date.setValue(null);
    }

    /** Pinta los grupos en el orden fijo del enumerado; cada uno con su rejilla de opciones. */
    private void render() {
        sections.getChildren().clear();
        groups.clear();
        for (AnuarioController.FilterType type : AnuarioController.FilterType.values()) {
            List<Option> list = options.getOrDefault(type, List.of());
            if (type == AnuarioController.FilterType.UPDATED) {
                sections.getChildren().add(dateSection(type));
            } else if (!list.isEmpty()) {
                sections.getChildren().add(optionSection(type, list));
            }
        }
        for (Map.Entry<AnuarioController.FilterType, ToggleGroup> entry : groups.entrySet()) {
            markActive(entry.getKey(), entry.getValue());
        }
    }

    /** Sección con el nombre del grupo y sus opciones en una rejilla de anchos iguales. */
    private VBox optionSection(AnuarioController.FilterType type, List<Option> list) {
        VBox section = new VBox(10);
        Label title = new Label(type.label(i18n));
        title.getStyleClass().add("section-title");
        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        for (int column = 0; column < COLUMNS; column++) {
            ColumnConstraints constraints = new ColumnConstraints();
            constraints.setPercentWidth(100.0 / COLUMNS);
            constraints.setHgrow(Priority.ALWAYS);
            constraints.setFillWidth(true);
            grid.getColumnConstraints().add(constraints);
        }
        for (int index = 0; index < list.size(); index++) {
            grid.add(chip(type, list.get(index)), index % COLUMNS, index / COLUMNS);
        }
        section.getChildren().addAll(title, grid);
        return section;
    }

    /** Sección de la fecha: calendario y el aviso debajo, donde sí se lee en los dos temas. */
    private VBox dateSection(AnuarioController.FilterType type) {
        VBox section = new VBox(10);
        Label title = new Label(type.label(i18n));
        title.getStyleClass().add("section-title");
        Label hint = new Label(i18n.t("filter.datePrompt"));
        hint.getStyleClass().add("muted");
        hint.setWrapText(true);
        section.getChildren().addAll(title, date, hint);
        return section;
    }

    /** Botón de una opción: al pulsarlo se marca y al volver a pulsarlo se desmarca. */
    private ToggleButton chip(AnuarioController.FilterType type, Option option) {
        ToggleGroup group = groups.computeIfAbsent(type, key -> {
            ToggleGroup created = new ToggleGroup();
            created.selectedToggleProperty().addListener((observable, old, selected) -> {
                if (selected != null && selected.getUserData() instanceof Picked picked) {
                    selection.put(picked.type(), picked.value());
                } else if (selected == null) {
                    selection.remove(type);
                }
            });
            return created;
        });
        ToggleButton chip = new ToggleButton(option.label());
        chip.setToggleGroup(group);
        chip.setUserData(new Picked(type, option.value()));
        chip.setMnemonicParsing(false);
        chip.setAccessibleText(type.label(i18n) + ": " + option.label());
        chip.getStyleClass().add("chip");
        chip.setAlignment(Pos.CENTER);
        chip.setWrapText(true);
        chip.setMaxWidth(Double.MAX_VALUE);
        chip.setMinHeight(Region.USE_PREF_SIZE);
        return chip;
    }

    /** Deja marcado el botón del valor activo de un grupo, si sigue en la lista. */
    private void markActive(AnuarioController.FilterType type, ToggleGroup group) {
        String value = selection.get(type);
        if (value == null) {
            return;
        }
        for (var toggle : group.getToggles()) {
            if (toggle.getUserData() instanceof Picked picked && value.equals(picked.value())) {
                toggle.setSelected(true);
                return;
            }
        }
    }
}
