package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.i18n.I18n;
import com.dm2.anuario.desktop.model.Character;
import javafx.application.Platform;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.FXCollections;
import javafx.collections.transformation.FilteredList;
import javafx.scene.control.*;
import javafx.scene.control.cell.CheckBoxListCell;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import javafx.util.StringConverter;
import net.sf.jasperreports.engine.JasperPrint;

import java.util.*;
import java.util.concurrent.FutureTask;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import static com.dm2.anuario.desktop.ui.InformePdf.t;

/** Selección persistente al buscar y carga cancelable de los datos. */
final class InformeDialog {
    /** Recupera el índice por páginas para permitir elegir fuera de la tabla visible. */
    static void show(I18n i, Window owner, ApiClient api, List<Character> selected) {
        run(i, owner, progress -> {
            List<Character> rows = new ArrayList<>();
            for (int page = 1; ; page++) {
                check();
                var result = api.characters("", null, null, page, 100, null);
                rows.addAll(result.items());
                if (page >= result.pages() || result.items().isEmpty()) break;
                progress.accept((double) page / result.pages());
            }
            return rows;
        }, rows -> choose(i, owner, api, selected, rows));
    }

    /** Conserva una propiedad por fila aunque el filtro la oculte. */
    private static void choose(I18n i, Window owner, ApiClient api, List<Character> selected, List<Character> rows) {
        if (rows.isEmpty()) {
            Ui.info(i, owner, i.t("report.title"), i.t("report.empty"));
            return;
        }
        var dialog = new Dialog<ButtonType>();
        dialog.initOwner(owner);
        dialog.setTitle(i.t("report.title"));
        var pane = dialog.getDialogPane();
        var ok = new ButtonType(t(i, "pdf.preview"), ButtonBar.ButtonData.OK_DONE);
        pane.getButtonTypes().addAll(ok, new ButtonType(i.t("action.cancel"), ButtonBar.ButtonData.CANCEL_CLOSE));
        var submit = pane.lookupButton(ok);
        submit.setAccessibleText(ok.getText());
        var count = new Label();
        var marked = new LinkedHashSet<Character>();
        var checks = new HashMap<Character, SimpleBooleanProperty>();
        var ids = selected.stream().map(c -> c.slug).toList();
        Runnable update = () -> {
            count.setText(t(i, "pdf.selected", marked.size()));
            submit.setDisable(marked.isEmpty());
        };
        for (Character c : rows) {
            var flag = new SimpleBooleanProperty();
            checks.put(c, flag);
            flag.addListener((o, old, on) -> {
                if (on) marked.add(c);
                else marked.remove(c);
                update.run();
            });
            flag.set(ids.contains(c.slug));
        }
        update.run();
        var visible = new FilteredList<>(FXCollections.observableArrayList(rows));
        var list = new ListView<>(visible);
        list.setId("reportList");
        list.setAccessibleText(t(i, "pdf.list"));
        list.setPrefSize(530, 300);
        list.getStyleClass().add("report-list");
        StringConverter<Character> names = new StringConverter<>() {
            /** Distingue homónimos mediante la casa. */
            public String toString(Character c) { return c == null ? "" : c.nombre + " · " + i.house(c.casa); }
            /** La lista es de solo lectura. */
            public Character fromString(String value) { throw new UnsupportedOperationException(); }
        };
        list.setCellFactory(view -> new CheckBoxListCell<>(checks::get, names) {
            /** La celda dice el nombre, la casa y si está marcada. */
            @Override
            public void updateItem(Character item, boolean empty) {
                super.updateItem(item, empty);
                setAccessibleText(empty || item == null ? "" : names.toString(item) + ", "
                        + i.t(checks.get(item).get() ? "a11y.checked" : "a11y.unchecked"));
                if (getGraphic() instanceof CheckBox box) {
                    box.setFocusTraversable(false);
                    box.setAccessibleText(empty || item == null ? "" : names.toString(item));
                }
            }
        });
        list.setAccessibleHelp(i.t("a11y.reportListHelp"));
        // Las casillas no reciben Tab: con la lista enfocada, Espacio marca la fila.
        list.setOnKeyPressed(e -> {
            Character row = list.getSelectionModel().getSelectedItem();
            if (e.getCode() == javafx.scene.input.KeyCode.SPACE && row != null) {
                checks.get(row).set(!checks.get(row).get());
                list.refresh();
                e.consume();
            }
        });
        var search = new TextField();
        search.setPromptText(t(i, "pdf.search"));
        search.setAccessibleText(search.getPromptText());
        search.setAccessibleHelp(search.getPromptText());
        search.textProperty().addListener((o, old, value) -> {
            String q = value.strip().toLowerCase(Locale.ROOT);
            visible.setPredicate(c -> (c.nombre + " " + String.join(" ", c.alias)).toLowerCase(Locale.ROOT).contains(q));
        });
        var all = new Button(t(i, "pdf.all"));
        all.setOnAction(e -> visible.forEach(c -> checks.get(c).set(true)));
        var none = new Button(t(i, "pdf.none"));
        none.setOnAction(e -> checks.values().forEach(flag -> flag.set(false)));
        var applied = new LinkedHashMap<String, Predicate<Character>>();
        var house = shortcut(i.t("anuario.house"), checks, c -> i.house(c.casa),
                value -> i.t("report.criteria.house", value), applied);
        var patronus = shortcut(i.t("ficha.patronus"), checks, c -> InformePdf.patronus(c.patronus, i),
                value -> i.t("report.criteria.patronus", value), applied);
        pane.setContent(new VBox(10, search, new FlowPane(10, 6, house, patronus), list, new FlowPane(10, 6, all, none), count));
        Ui.prepare(dialog);
        dialog.setOnShown(e -> Platform.runLater(search::requestFocus));
        if (dialog.showAndWait().orElse(null) == ok) {
            preview(i, owner, api, List.copyOf(marked), false, InformePdf.criterion(marked, rows, applied, i));
        }
    }

    /** Un menú permite repetir el mismo atajo tras desmarcar filas. */
    private static MenuButton shortcut(String title, Map<Character, SimpleBooleanProperty> checks,
                                       Function<Character, String> key, Function<String, String> describe,
                                       Map<String, Predicate<Character>> applied) {
        var menu = new MenuButton(title);
        menu.setAccessibleText(title);
        checks.keySet().stream().map(key).filter(s -> !s.isBlank()).distinct().sorted().forEach(value -> {
            var item = new MenuItem(value);
            item.setOnAction(e -> {
                applied.put(describe.apply(value), c -> key.apply(c).equals(value));
                checks.forEach((c, flag) -> {
                    if (key.apply(c).equals(value)) flag.set(true);
                });
            });
            menu.getItems().add(item);
        });
        menu.setDisable(menu.getItems().isEmpty());
        return menu;
    }

    /** Solo una selección individual del índice necesita consultar la ficha completa. */
    static void preview(I18n i, Window owner, ApiClient api, List<Character> rows, boolean loaded) {
        preview(i, owner, api, rows, loaded, null);
    }

    /** Carga fichas y retratos, rellena el informe con su criterio y abre la vista previa. */
    private static void preview(I18n i, Window owner, ApiClient api, List<Character> rows, boolean loaded,
                                String criterion) {
        if (rows.isEmpty()) {
            Ui.info(i, owner, i.t("report.title"), i.t("report.empty"));
            return;
        }
        boolean single = rows.size() == 1;
        run(i, owner, progress -> {
            List<InformePdf.Entry> data = new ArrayList<>();
            for (var row : rows) {
                check();
                var c = single && !loaded ? api.character(row.slug) : row;
                check();
                var photo = InformePdf.scale(InformePdf.retrato(api, c), single ? 320 : 72);
                data.add(new InformePdf.Entry(c, photo));
                progress.accept((double) data.size() / (rows.size() + 1));
            }
            check();
            // El nombre propuesto sale de la misma ficha que rellena el documento.
            String name = single ? data.getFirst().person().nombre : i.t("report.title");
            return new Filled(InformePdf.fill(data, i, criterion), InformePdf.fileName(name, i));
        }, filled -> VistaPreviaInforme.show(i, owner, filled.print(), filled.fileName()));
    }

    /** Documento listo y el nombre de archivo que se propone. */
    private record Filled(JasperPrint print, String fileName) {}

    /** Trabajo con notificación de progreso. */
    private interface Job<T> {
        /** Ejecuta la carga en el pool de Async. */
        T load(Consumer<Double> progress) throws Exception;
    }

    /** Detiene el bucle entre peticiones. */
    private static void check() throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
    }

    /** Interrumpe la petición en curso al cerrar y descarta resultados tardíos. */
    private static <T> void run(I18n i, Window owner, Job<T> job, Consumer<T> done) {
        var dialog = new Dialog<ButtonType>();
        dialog.initOwner(owner);
        dialog.setTitle(i.t("report.title"));
        dialog.setHeaderText(t(i, "pdf.loading"));
        var bar = new ProgressBar(Theme.reduceMotion() ? 0 : ProgressBar.INDETERMINATE_PROGRESS);
        bar.setMaxWidth(Double.MAX_VALUE);
        bar.setAccessibleText(dialog.getHeaderText());
        dialog.getDialogPane().setContent(bar);
        dialog.getDialogPane().getButtonTypes().add(new ButtonType(i.t("action.cancel"), ButtonBar.ButtonData.CANCEL_CLOSE));
        Ui.prepare(dialog);
        var task = new FutureTask<T>(() -> job.load(value -> Platform.runLater(() -> bar.setProgress(value))));
        dialog.setOnHidden(e -> task.cancel(true));
        dialog.show();
        Async.run(() -> {
            task.run();
            return task.get();
        }, value -> {
            if (!dialog.isShowing()) return;
            dialog.close();
            done.accept(value);
        }, error -> {
            if (!dialog.isShowing()) return;
            dialog.close();
            Ui.error(i, owner, error.getCause() == null ? error : error.getCause());
        });
    }
}
