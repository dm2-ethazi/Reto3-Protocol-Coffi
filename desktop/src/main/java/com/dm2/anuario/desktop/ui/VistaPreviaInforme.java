package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.i18n.I18n;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.*;
import javafx.stage.*;
import net.sf.jasperreports.engine.JRPrintElement;
import net.sf.jasperreports.engine.JRPrintFrame;
import net.sf.jasperreports.engine.JRPrintImage;
import net.sf.jasperreports.engine.JRPrintPage;
import net.sf.jasperreports.engine.JRPrintText;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperPrintManager;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import static com.dm2.anuario.desktop.ui.InformePdf.t;

/** Previsualiza una página cada vez sin volver a consultar el servidor. */
final class VistaPreviaInforme {
    /** Una página densa del listado cabe entera. */
    private static final int MAX_PAGE_TEXT = 4000;

    private final Stage stage = new Stage();
    private final ImageView image = new ImageView();
    private final ScrollPane scroll = new ScrollPane(new StackPane(image));
    private final Label position = new Label();
    private final JasperPrint print;
    private final I18n i;
    private final Button prev;
    private final Button next;
    private final String filename;
    private int page;
    private boolean fit = true;

    /** Abre la ventana modal sin detener el hilo FX. */
    static Stage show(I18n i, Window owner, JasperPrint print, String filename) {
        var preview = new VistaPreviaInforme(i, owner, print, filename);
        preview.stage.show();
        preview.go(0);
        return preview.stage;
    }

    /** Construye la barra de navegación y las acciones del documento. */
    private VistaPreviaInforme(I18n i, Window owner, JasperPrint print, String filename) {
        this.print = print;
        this.i = i;
        this.filename = filename;
        stage.initOwner(owner);
        stage.initModality(Modality.WINDOW_MODAL);
        stage.setTitle(t(i, "pdf.preview") + " · " + print.getName());
        image.setPreserveRatio(true);
        scroll.getStyleClass().add("report-preview");
        scroll.setFitToWidth(true);
        scroll.setPannable(true);
        scroll.setAccessibleText(t(i, "pdf.preview"));
        scroll.setAccessibleHelp(i.t("a11y.previewHelp"));
        scroll.setFocusTraversable(true);
        image.setAccessibleRole(javafx.scene.AccessibleRole.IMAGE_VIEW);
        position.setAccessibleRole(javafx.scene.AccessibleRole.TEXT);
        scroll.viewportBoundsProperty().addListener((o, old, bounds) -> {
            if (fit) image.setFitWidth(Math.max(1, bounds.getWidth() - 28));
        });
        prev = button("prev", "‹", () -> go(page - 1));
        next = button("next", "›", () -> go(page + 1));
        var save = button("save", null, this::save);
        save.getStyleClass().add("primary");
        save.setDefaultButton(true);
        var tools = new FlowPane(8, 6, prev, position, next, button("out", "−", () -> zoom(.8)),
                button("reset", null, () -> zoom(0)), button("in", "+", () -> zoom(1.25)),
                button("fit", null, this::fitWidth), button("print", null, this::printReport), save);
        tools.getStyleClass().add("report-toolbar");
        tools.setPadding(new Insets(10));
        tools.setAlignment(Pos.CENTER);
        var bounds = Screen.getPrimary().getVisualBounds();
        var scene = new Scene(new BorderPane(scroll, tools, null, null, null),
                Math.min(960, bounds.getWidth() * .9), Math.min(850, bounds.getHeight() * .85));
        scene.getStylesheets().addAll(Theme.sheets());
        scene.addEventFilter(KeyEvent.KEY_PRESSED, this::key);
        stage.setScene(scene);
        A11y.install(scene);
        Ui.protectText(scene.getRoot());
        Ui.prepareStage(stage, 650, 440);
    }

    /** Asigna una etiqueta accesible también a los botones simbólicos. */
    private Button button(String key, String symbol, Runnable action) {
        String label = t(i, "pdf." + key);
        var button = new Button(symbol == null ? label : symbol);
        button.setId("preview-" + key);
        button.setAccessibleText(label);
        button.setTooltip(new Tooltip(label));
        button.setOnAction(e -> action.run());
        return button;
    }

    /** Gestiona atajos antes de que el desplazamiento consuma el evento. */
    private void key(KeyEvent e) {
        switch (e.getCode()) {
            case ESCAPE -> stage.close();
            case PAGE_UP -> go(page - 1);
            case PAGE_DOWN -> go(page + 1);
            default -> {
                if (!e.isControlDown()) return;
                switch (e.getCode()) {
                    case PLUS, ADD, EQUALS -> zoom(1.25);
                    case MINUS, SUBTRACT -> zoom(.8);
                    case DIGIT0, NUMPAD0 -> fitWidth();
                    case S -> save();
                    case P -> printReport();
                    default -> { return; }
                }
            }
        }
        e.consume();
    }

    /** La página ocupa el ancho de la ventana. */
    private void fitWidth() {
        fit = true;
        image.setFitWidth(Math.max(1, scroll.getViewportBounds().getWidth() - 28));
    }

    /** Ajusta la escala respecto al tamaño físico de la página en puntos. */
    private void zoom(double factor) {
        fit = false;
        double width = print.getPageWidth();
        image.setFitWidth(factor == 0 ? width : Math.clamp(image.getFitWidth() * factor, width / 4, width * 4));
    }

    /** Renderiza fuera del hilo FX y evita mostrar una página anterior tras navegar. */
    private void go(int index) {
        int count = print.getPages().size();
        if (index < 0 || index >= count) return;
        page = index;
        position.setText(t(i, "pdf.position", index + 1, count));
        A11y.announce(position, position.getText());
        String reading = position.getText() + ". " + pageText(print.getPages().get(index));
        image.setAccessibleText(reading);
        // El área desplazable es la que recibe el foco: también lee la página.
        scroll.setAccessibleText(t(i, "pdf.preview") + ". " + reading);
        boolean first = index == 0;
        boolean last = index == count - 1;
        if (!first) prev.setDisable(false);
        if (!last) next.setDisable(false);
        // El foco sale del botón antes de desactivarlo, para que no se pierda.
        if (first && prev.isFocused()) (last ? scroll : next).requestFocus();
        if (last && next.isFocused()) (first ? scroll : prev).requestFocus();
        prev.setDisable(first);
        next.setDisable(last);
        image.setImage(null);
        scroll.setVvalue(0);
        Async.run(() -> {
            var out = new ByteArrayOutputStream();
            ImageIO.write((BufferedImage) JasperPrintManager.printPageToImage(print, index, 2f), "png", out);
            return new Image(new ByteArrayInputStream(out.toByteArray()));
        }, result -> {
            if (page == index) image.setImage(result);
        }, error -> Ui.error(i, stage, error));
    }

    /** Texto de una página en orden de lectura, recortado para el lector de pantalla. */
    static String pageText(JRPrintPage sheet) {
        List<TextAt> found = new ArrayList<>();
        collect(sheet.getElements(), 0, 0, found);
        found.sort(Comparator.comparingInt(TextAt::y).thenComparingInt(TextAt::x));
        String text = found.stream().map(TextAt::text).collect(Collectors.joining(". "));
        return text.length() <= MAX_PAGE_TEXT ? text : text.substring(0, MAX_PAGE_TEXT) + "…";
    }

    /** Recorre los marcos acumulando su posición. */
    private static void collect(List<JRPrintElement> elements, int left, int top, List<TextAt> found) {
        for (JRPrintElement element : elements) {
            if (element instanceof JRPrintFrame frame) {
                collect(frame.getElements(), left + frame.getX(), top + frame.getY(), found);
            } else {
                String value = element instanceof JRPrintText label ? label.getFullText()
                        : element instanceof JRPrintImage image ? image.getHyperlinkTooltip() : null;
                if (value != null && !value.isBlank()) {
                    found.add(new TextAt(left + element.getX(), top + element.getY(), value.strip()));
                }
            }
        }
    }

    /** Texto y posición dentro de la página. */
    private record TextAt(int x, int y, String text) {}

    /** Exporta el documento revisado al fichero elegido. */
    private void save() {
        var chooser = new FileChooser();
        chooser.setTitle(t(i, "pdf.save"));
        chooser.setInitialFileName(filename);
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PDF", "*.pdf"));
        var file = chooser.showSaveDialog(stage);
        if (file != null) Async.run(() -> Files.write(InformePdf.pdfPath(file.toPath()), InformePdf.export(print)),
                ignored -> {}, error -> Ui.error(i, stage, error));
    }

    /** Delega el diálogo de impresión en JasperReports. */
    private void printReport() {
        Async.run(() -> JasperPrintManager.printReport(print, true), ignored -> {}, error -> Ui.error(i, stage, error));
    }
}
