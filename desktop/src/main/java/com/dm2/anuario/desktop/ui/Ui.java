package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiException;
import com.dm2.anuario.desktop.i18n.I18n;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.ComboBox;
import javafx.scene.control.skin.TableColumnHeader;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.control.Control;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.stage.WindowEvent;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import java.util.Optional;

/** Utilidades de presentación: errores por {@code code}, confirmaciones y descargas. */
public final class Ui {

    /** Ancho máximo del texto de un diálogo: más allá, la línea se vuelve incómoda de leer. */
    private static final double DIALOG_TEXT_WIDTH = 548;

    /** Imágenes de marca compartidas por todas las ventanas. */
    private static final List<Image> ICONS = List.of(16, 24, 32, 48, 64, 128, 256).stream()
            .map(size -> new Image(Ui.class.getResource("/img/icon/icon-" + size + ".png").toExternalForm()))
            .toList();

    /** Aplica la colección de iconos al Stage. */
    public static void applyIcon(Stage stage) {
        stage.getIcons().setAll(ICONS);
    }

    /** Crea una representación de la marca para una vista. */
    public static ImageView logo(double size) {
        ImageView logo = new ImageView(ICONS.getLast());
        logo.setPreserveRatio(true);
        logo.setFitWidth(size);
        logo.setFitHeight(size);
        return logo;
    }

    /** Aplica los iconos y calcula el mínimo cuando ya se conoce el marco de la ventana. */
    public static void prepareStage(Stage stage, double width, double height) {
        applyIcon(stage);
        stage.addEventHandler(WindowEvent.WINDOW_SHOWN, event -> fitStage(stage, width, height));
    }

    /** Recalcula el mínimo a partir del contenido maquetado y de la decoración nativa. */
    public static void fitStage(Stage stage, double width, double height) {
        if (!stage.isShowing()) {
            return;
        }
        Scene scene = stage.getScene();
        Parent root = scene.getRoot();
        root.applyCss();
        root.layout();
        fitTableHeaders(root);
        double frameWidth = Math.max(0, stage.getWidth() - scene.getWidth());
        double frameHeight = Math.max(0, stage.getHeight() - scene.getHeight());
        double minWidth = Math.max(width, Math.ceil(root.minWidth(-1) + frameWidth));
        double layoutWidth = minWidth - frameWidth;
        double minHeight = Math.max(height, Math.ceil(root.minHeight(layoutWidth) + frameHeight));
        stage.setMinWidth(minWidth);
        stage.setMinHeight(minHeight);
        if (stage.getWidth() < minWidth) {
            stage.setWidth(minWidth);
        }
        if (stage.getHeight() < minHeight) {
            stage.setHeight(minHeight);
        }
    }

    /** Ajusta las cabeceras después de maquetar la tabla y aplicar el CSS. */
    static void fitTableHeaders(Parent root) {
        for (Node node : root.lookupAll(".column-header")) {
            if (node instanceof TableColumnHeader header && header.getTableColumn() != null
                    && header.lookup(".label") instanceof Label label) {
                // Reserva espacio para la flecha y el ordinal de ordenación.
                header.getTableColumn().setMinWidth(Math.ceil(label.prefWidth(-1)) + 36);
            }
        }
    }

    /** Utilidad estática: no se instancia. */
    private Ui() {
    }

    /** Diálogo de error por {@code code}, sin mostrar: el llamante decide cuándo abrirlo. */
    public static Dialog<ButtonType> errorDialog(I18n i18n, Window owner, Throwable throwable) {
        String header;
        String message;
        String hint = null;

        if (throwable instanceof ApiException api) {
            header = i18n.error(api.code());
            // El mensaje de una caída de red trae host y puerto: se sustituye por uno genérico.
            message = "NETWORK_ERROR".equals(api.code()) || api.getMessage() == null
                    ? "" : api.getMessage();
            if ("UNAUTHORIZED".equals(api.code())) {
                hint = i18n.t("error.unauthorizedHint");
            } else if ("NETWORK_ERROR".equals(api.code())) {
                hint = i18n.t("error.networkHint");
            }
        } else {
            header = i18n.t("error.UNKNOWN");
            // No se muestra el mensaje crudo: puede contener rutas del sistema.
            message = "";
        }

        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle(i18n.t("error.title"));
        Dialog<ButtonType> dialog = finish(alert, i18n, owner, header, body(message, null, hint));
        // El error se reconoce por el icono y el texto, no solo por el color.
        alert.setGraphic(Icons.of("error", 26));
        alert.getDialogPane().setAccessibleText(i18n.t("error.title") + ": " + header);
        return dialog;
    }

    /** Versión bloqueante de {@link #errorDialog}: construye el diálogo y lo muestra. */
    public static void error(I18n i18n, Window owner, Throwable throwable) {
        errorDialog(i18n, owner, throwable).showAndWait();
    }

    /** Aviso informativo con un único botón de cierre. */
    public static void info(I18n i18n, Window owner, String header, String content) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(i18n.t("app.shortTitle"));
        finish(alert, i18n, owner, header, body(content, null, null)).showAndWait();
    }

    /**
     * Pregunta de sí/no. Devuelve {@code true} solo si se pulsa confirmar: la X y Escape cuentan
     * como cancelar, que es lo seguro para un borrado.
     *
     * <p>Ventana propia con la misma decoración nativa que Ayuda y Acerca de: el contenido llena
     * la ventana entera con esquinas cuadradas, sin huecos claros en las esquinas.</p>
     */
    public static boolean confirm(I18n i18n, Window owner, String header, String content) {
        boolean[] accepted = {false};

        Label title = new Label(header == null ? "" : header);
        title.getStyleClass().add("confirm-title");
        title.setWrapText(true);
        title.setMaxWidth(DIALOG_TEXT_WIDTH);
        HBox.setHgrow(title, Priority.ALWAYS);

        javafx.scene.layout.Pane crest = Svg.fit("/img/escudo.svg", 34, 40);
        A11y.image(crest, i18n.t("a11y.crest"));
        HBox headerRow = new HBox(16, title, crest);
        headerRow.setAlignment(Pos.CENTER_LEFT);
        headerRow.setMaxWidth(Double.MAX_VALUE);
        VBox headerPanel = new VBox(headerRow);
        headerPanel.getStyleClass().add("confirm-header");

        Label message = new Label(content == null ? "" : content);
        message.setWrapText(true);
        message.setMaxWidth(DIALOG_TEXT_WIDTH);
        message.getStyleClass().add("value");

        Button cancel = new Button(i18n.t("action.cancel"));
        cancel.setOnAction(event -> closeWindow(cancel));
        // La acción por defecto de una confirmación es la segura: Enter y Esc cancelan.
        cancel.setDefaultButton(true);
        cancel.setCancelButton(true);
        Button accept = new Button(i18n.t("action.confirm"));
        accept.getStyleClass().add("primary");
        accept.setOnAction(event -> {
            accepted[0] = true;
            closeWindow(accept);
        });

        HBox buttons = new HBox(10, cancel, accept);
        buttons.setAlignment(Pos.CENTER_RIGHT);

        VBox body = new VBox(18, message, buttons);
        body.getStyleClass().add("confirm-body");

        BorderPane root = new BorderPane();
        root.getStyleClass().add("confirm-root");
        root.setTop(headerPanel);
        root.setCenter(body);
        root.setPrefWidth(480);

        Scene scene = new Scene(root);
        Theme.apply(scene, Theme.isDark() ? "dark" : "light");
        // Mismo color que el papel: cualquier borde de la escena queda limpio.
        scene.setFill(Color.web(Theme.isDark() ? "#1B2130" : "#FBF7EC"));
        scene.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                closeWindow(cancel);
            } else if (event.getCode() == KeyCode.ENTER && scene.getFocusOwner() instanceof Button focused) {
                focused.fire();
                event.consume();
            }
        });

        Stage stage = new Stage();
        if (owner != null) {
            stage.initOwner(owner);
            stage.initModality(Modality.WINDOW_MODAL);
        }
        stage.setTitle(i18n.t("confirm.title"));
        stage.setScene(scene);
        stage.setResizable(false);
        protectText(root);
        A11y.apply(root);
        scene.getRoot().setAccessibleText(title.getText() + " " + message.getText());
        cancel.setAccessibleHelp(title.getText() + " " + message.getText());
        prepareStage(stage, 480, 0);
        stage.sizeToScene();
        stage.setOnShown(event -> cancel.requestFocus());
        stage.showAndWait();
        return accepted[0];
    }

    /** Cierra la ventana que contiene el nodo. */
    private static void closeWindow(Node node) {
        if (node.getScene() != null && node.getScene().getWindow() != null) {
            node.getScene().getWindow().hide();
        }
    }

    /**
     * Diálogo de texto largo, que es como se edita la reseña de la capa documental. Devuelve el
     * texto aceptado o vacío si se cancela.
     */
    public static Optional<String> multilineInput(I18n i18n, Window owner, String header, String current) {
        Dialog<String> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle(i18n.t("resena.title"));
        dialog.setHeaderText(header);

        TextArea area = new TextArea(current == null ? "" : current);
        area.setPrefRowCount(8);
        area.setWrapText(true);
        Label hint = line(i18n.t("resena.hint"), "muted");
        hint.setLabelFor(area);
        area.setAccessibleHelp(header);
        dialog.getDialogPane().setContent(new VBox(8, hint, area));

        ButtonType accept = new ButtonType(i18n.t("action.save"), ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType(i18n.t("action.cancel"), ButtonBar.ButtonData.CANCEL_CLOSE);
        dialog.getDialogPane().getButtonTypes().setAll(accept, cancel);
        prepare(dialog);
        dialog.setOnShown(event -> javafx.application.Platform.runLater(area::requestFocus));
        dialog.setResultConverter(button -> button == accept ? area.getText() : null);
        return dialog.showAndWait();
    }

    /** Guarda los bytes (CSV, JSON, XML o medios) donde elija el usuario, avisando si falla. */
    public static void saveFile(I18n i18n, Window owner, String suggestedName, byte[] content) {
        FileChooser chooser = new FileChooser();
        chooser.setInitialFileName(suggestedName);
        File file = chooser.showSaveDialog(owner);
        if (file == null) {
            return;
        }
        try {
            Files.write(file.toPath(), content);
        } catch (Exception exception) {
            error(i18n, owner, exception);
        }
    }

    /**
     * Deja cualquier diálogo sin recortes: el texto manda sobre el tamaño y los botones conservan su
     * ancho natural, así que ninguna etiqueta se elide.
     */
    public static void prepare(Dialog<?> dialog) {
        DialogPane pane = dialog.getDialogPane();
        pane.getStylesheets().addAll(Theme.sheets());
        pane.getStyleClass().add("app-dialog");
        // Conserva también el alto preferido del contenido, incluido el pie de botones.
        pane.setMinHeight(Region.USE_PREF_SIZE);
        dialog.setResizable(false);
        // La cabecera también se envuelve: en ruso o alemán puede ocupar dos líneas.
        if (pane.getHeader() instanceof Label header) {
            header.setWrapText(true);
            header.setMaxWidth(DIALOG_TEXT_WIDTH);
        }
        protectText(pane);
        protectDialogButtons(pane);
        A11y.apply(pane);
        Scene scene = pane.getScene();
        A11y.install(scene);
        if (scene != null && scene.getWindow() instanceof Stage stage) {
            scene.setFill(Color.web(Theme.isDark() ? "#1B2130" : "#FBF7EC"));
            prepareStage(stage, 480, 0);
        }
        dialog.setOnShowing(event -> protectDialogButtons(pane));
    }

    /** Rellena un {@link Alert} de un solo botón y lo deja preparado sin recortes. */
    private static Dialog<ButtonType> finish(Alert alert, I18n i18n, Window owner, String header, Node content) {
        alert.initOwner(owner);
        alert.setHeaderText(header);
        alert.setGraphic(null);
        alert.getDialogPane().setContent(content);
        alert.getDialogPane().getButtonTypes().setAll(closeButton(i18n));
        prepare(alert);
        return alert;
    }

    /** Botón de cierre con el texto del idioma activo. */
    private static ButtonType closeButton(I18n i18n) {
        return new ButtonType(i18n.t("action.close"), ButtonBar.ButtonData.OK_DONE);
    }

    /** Cuerpo del diálogo: mensaje, metadatos técnicos y sugerencia, en ese orden. */
    private static VBox body(String message, String meta, String hint) {
        VBox box = new VBox(10);
        box.getChildren().addAll(line(message, "value"), line(meta, "muted"), line(hint, "muted"));
        ScrollPane scroll = new ScrollPane(box);
        scroll.getStyleClass().add("dialog-text-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPrefViewportWidth(DIALOG_TEXT_WIDTH);
        scroll.setMaxHeight(360);
        return new VBox(scroll);
    }

    /** Etiqueta de diálogo: se envuelve, no se recorta y no ocupa sitio si no hay texto. */
    private static Label line(String text, String styleClass) {
        Label label = new Label(text == null ? "" : text);
        label.setWrapText(true);
        label.setMaxWidth(DIALOG_TEXT_WIDTH);
        label.getStyleClass().add(styleClass);
        boolean visible = text != null && !text.isBlank();
        label.setVisible(visible);
        label.setManaged(visible);
        return label;
    }

    /** Los botones del diálogo conservan su ancho preferido: su texto no se recorta. */
    private static void protectDialogButtons(DialogPane pane) {
        for (ButtonType type : pane.getButtonTypes()) {
            if (pane.lookupButton(type) instanceof ButtonBase button) {
                // ButtonBar puede fijar un ancho uniforme antes de que se aplique el CSS.
                ButtonBar.setButtonUniformSize(button, false);
                button.setPrefWidth(Region.USE_COMPUTED_SIZE);
                button.setMinWidth(Region.USE_PREF_SIZE);
                button.setWrapText(false);
                if (type.getButtonData() == ButtonBar.ButtonData.OK_DONE
                        && !button.getStyleClass().contains("primary")) {
                    button.getStyleClass().add("primary");
                }
            }
        }
    }

    /** Añade un icono decorativo a un botón sin ocultar su texto ni su etiqueta accesible. */
    public static void icon(ButtonBase button, String name) {
        if (button == null) {
            return;
        }
        Node graphic = Icons.of(name);
        button.setGraphic(graphic);
        button.setContentDisplay(ContentDisplay.LEFT);
        button.setGraphicTextGap(7);
    }

    /**
     * Tooltip localizado. Además se reutiliza como ayuda accesible, que es el equivalente nativo
     * de {@code aria-describedby} en JavaFX (contrato §7.2).
     */
    public static void tooltip(Control control, I18n i18n, String key) {
        if (control == null) {
            return;
        }
        String text = i18n.t(key);
        if (text == null || text.isBlank() || key.equals(text)) {
            return;
        }
        Tooltip tooltip = new Tooltip(text);
        tooltip.setWrapText(true);
        tooltip.setMaxWidth(360);
        tooltip.getStyleClass().add("app-tooltip");
        control.setTooltip(tooltip);
        control.setAccessibleHelp(text);
    }

    /** Texto que anuncia el lector de pantalla; nunca sustituye al texto visible. */
    public static void accessible(Control control, String text) {
        if (control != null && text != null && !text.isBlank()) {
            control.setAccessibleText(text);
        }
    }

    /** Conserva el ancho natural de los textos fijos y el alto de los textos que envuelven. */
    public static void protectText(Parent root) {
        if (root instanceof ScrollPane scroll && scroll.getContent() instanceof Parent content) {
            protectText(content);
            return;
        }
        if (root instanceof TabPane tabs) {
            tabs.getTabs().forEach(tab -> {
                if (tab.getContent() instanceof Parent content) {
                    protectText(content);
                }
            });
            return;
        }
        for (Node node : root.getChildrenUnmodifiable()) {
            if (node instanceof Label label) {
                if (label.isWrapText()) {
                    label.setMinHeight(Region.USE_PREF_SIZE);
                } else if (label.getMinWidth() == Region.USE_COMPUTED_SIZE) {
                    label.setMinWidth(Region.USE_PREF_SIZE);
                }
            } else if (node instanceof ButtonBase button && button.getMinWidth() == Region.USE_COMPUTED_SIZE) {
                if (button.isWrapText()) {
                    button.setMinHeight(Region.USE_PREF_SIZE);
                } else {
                    button.setMinWidth(Region.USE_PREF_SIZE);
                }
            } else if (node instanceof ComboBox<?> combo && combo.getMinWidth() == Region.USE_COMPUTED_SIZE) {
                combo.setMinWidth(Region.USE_PREF_SIZE);
            }
            if (node instanceof Parent parent) {
                protectText(parent);
            }
        }
    }

    /** Valor para una celda vacía: una raya en vez de un hueco. */
    public static String orDash(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }

    /** Lista lista para mostrar, o raya si viene vacía. */
    public static String list(List<String> values) {
        return values == null || values.isEmpty() ? "—" : String.join(", ", values);
    }
}
