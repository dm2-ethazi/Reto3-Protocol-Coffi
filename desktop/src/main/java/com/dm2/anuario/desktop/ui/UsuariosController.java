package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.model.Usuario;
import com.fasterxml.jackson.databind.JsonNode;
import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ChoiceDialog;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Gestión de usuarios (solo rol admin): alta, contraseña, rol, estado, cierre de sesiones y borrado. */
public final class UsuariosController extends BaseController implements RoutedScreen, Refreshable {

    @FXML private Button backButton;
    @FXML private Label titleLabel;
    @FXML private Label hintLabel;
    @FXML private ListView<Usuario> usersList;
    @FXML private Button newButton;
    @FXML private Button passwordButton;
    @FXML private Button roleButton;
    @FXML private Button stateButton;
    @FXML private Button sessionsButton;
    @FXML private Button deleteButton;
    @FXML private Button refreshButton;
    @FXML private Label statusLabel;
    @FXML private Label protectedLabel;

    /** Pinta textos, iconos y la fábrica de filas. */
    @FXML
    private void initialize() {
        Ui.icon(backButton, "back");
        Ui.tooltip(backButton, i18n, "tip.backAnuario");
        titleLabel.setText(i18n.t("usuarios.title"));
        hintLabel.setText(i18n.t("usuarios.hint"));
        newButton.setText(i18n.t("usuarios.new"));
        passwordButton.setText(i18n.t("usuarios.password"));
        roleButton.setText(i18n.t("usuarios.role"));
        stateButton.setText(i18n.t("usuarios.state"));
        sessionsButton.setText(i18n.t("usuarios.sessions"));
        deleteButton.setText(i18n.t("action.delete"));
        Ui.icon(newButton, "add");
        Ui.icon(sessionsButton, "logout");
        Ui.icon(deleteButton, "delete");
        applyCellFactory();
        titleLabel.setLabelFor(usersList);
        usersList.setAccessibleText(i18n.t("usuarios.title"));
        usersList.setAccessibleHelp(i18n.t("usuarios.hint"));
        protectedLabel.setText(i18n.t("usuarios.protegidoNote"));
        protectedLabel.setGraphic(Icons.of("lock", 14));
        protectedLabel.setGraphicTextGap(8);
        usersList.getSelectionModel().selectedItemProperty()
                .addListener((observable, anterior, actual) -> actualizarAcciones(actual));
        actualizarAcciones(null);
    }

    /**
     * Desactiva las acciones sobre la cuenta protegida y deja a la vista el motivo: una nota
     * con candado y el mismo texto como ayuda accesible de cada botón.
     */
    private void actualizarAcciones(Usuario seleccion) {
        boolean protegida = seleccion != null && seleccion.protegido();
        protectedLabel.setVisible(protegida);
        protectedLabel.setManaged(protegida);
        String ayuda = protegida ? i18n.t("usuarios.protegidoNote") : null;
        for (Button boton : List.of(passwordButton, roleButton, stateButton, sessionsButton,
                deleteButton)) {
            boton.setDisable(protegida);
            boton.setAccessibleHelp(ayuda);
        }
        if (protegida) {
            A11y.announce(protectedLabel, protectedLabel.getText());
        }
    }

    /** Vuelve al anuario. */
    @FXML
    private void goBack() {
        if (nav != null) {
            nav.show(Destination.ANUARIO);
        }
    }

    /** Al mostrarse la pantalla recarga la lista de cuentas. */
    @Override
    public void onShown(Route route) {
        refresh();
    }

    /** Cada fila se muestra como «usuario · rol · estado», con candado y «Protegido» si lo es. */
    private void applyCellFactory() {
        usersList.setCellFactory(list -> new ListCell<>() {
            /** Actualiza la fila de la cuenta y sus atributos accesibles. */
            @Override
            protected void updateItem(Usuario item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    setAccessibleText("");
                } else {
                    setWrapText(true);
                    setText(item.etiqueta(
                            i18n.t("usuarios.rolAdmin"),
                            i18n.t("usuarios.rolBasico"),
                            i18n.t("usuarios.activo"),
                            i18n.t("usuarios.inactivo"),
                            i18n.t("usuarios.protegido")));
                    setGraphic(item.protegido() ? Icons.of("lock", 14) : null);
                    setAccessibleText(getText());
                }
            }
        });
    }

    /** Recarga las cuentas desde GET /auth/users; también con F5. */
    @FXML
    @Override
    public void refresh() {
        statusLabel.setGraphic(null);
        status(i18n.t("usuarios.loading"));
        Async.run(api::usuarios, this::pintar, this::fallo);
    }

    /** Pasa la respuesta JSON a la lista de la pantalla. */
    private void pintar(JsonNode respuesta) {
        List<Usuario> usuarios = new ArrayList<>();
        if (respuesta != null && respuesta.isArray()) {
            for (JsonNode item : respuesta) {
                usuarios.add(Usuario.from(item));
            }
        }
        usersList.setItems(FXCollections.observableArrayList(usuarios));
        actualizarAcciones(null);
        status(i18n.t("usuarios.total", usuarios.size()));
    }

    /** Muestra el error al usuario sin tumbar la pantalla. */
    private void fallo(Throwable throwable) {
        statusLabel.setGraphic(Icons.of("error", 14));
        status(i18n.t("usuarios.fail"));
        Ui.error(i18n, ventana(), throwable);
    }

    /** Texto de estado, anunciado al lector de pantalla. */
    private void status(String text) {
        statusLabel.setText(text);
        A11y.announce(statusLabel, text);
    }

    /** Ventana de la pantalla para los diálogos. */
    private Window ventana() {
        return usersList.getScene() == null ? null : usersList.getScene().getWindow();
    }

    /** Cuenta seleccionada o null (avisa si no hay ninguna). */
    private Usuario seleccionado() {
        Usuario usuario = usersList.getSelectionModel().getSelectedItem();
        if (usuario == null) {
            Ui.info(i18n, ventana(), i18n.t("usuarios.title"), i18n.t("usuarios.selectFirst"));
        }
        return usuario;
    }

    /** Cuenta seleccionada y editable: si es la protegida, explica por qué no se toca. */
    private Usuario seleccionadoEditable() {
        Usuario usuario = seleccionado();
        if (usuario != null && usuario.protegido()) {
            Ui.info(i18n, ventana(), i18n.t("usuarios.title"), i18n.t("usuarios.protegidoNote"));
            return null;
        }
        return usuario;
    }

    /** Alta de un usuario con contraseña y rol; también con Ctrl+N. */
    @FXML
    void nuevo() {
        Optional<Formulario> datos = pedirFormulario();
        if (datos.isEmpty()) {
            return;
        }
        Formulario formulario = datos.get();
        if (formulario.usuario().isBlank() || formulario.password().isBlank()) {
            Ui.info(i18n, ventana(), i18n.t("usuarios.title"), i18n.t("login.error"));
            return;
        }
        Async.run(
                () -> api.crearUsuario(formulario.usuario(), formulario.password(), formulario.rol()),
                creado -> {
                    refresh();
                    Ui.info(i18n, ventana(), i18n.t("usuarios.created"),
                            i18n.t("usuarios.createdBody", formulario.usuario()));
                },
                this::fallo);
    }

    /** Cambia la contraseña de la cuenta seleccionada. */
    @FXML
    private void cambiarPassword() {
        Usuario usuario = seleccionadoEditable();
        if (usuario == null) {
            return;
        }
        if (!Ui.confirm(i18n, ventana(), i18n.t("usuarios.passwordConfirmHeader"),
                i18n.t("usuarios.passwordConfirmBody", usuario.nombre()))) {
            return;
        }
        Optional<String> password = pedirPassword(usuario.nombre());
        if (password.isEmpty()) {
            return;
        }
        Async.run(
                () -> api.cambiarUsuario(usuario.nombre(), password.get(), null, null),
                resultado -> {
                    refresh();
                    Ui.info(i18n, ventana(), i18n.t("usuarios.savedHeader"),
                            i18n.t("usuarios.passwordSaved", usuario.nombre()));
                },
                this::fallo);
    }

    /** Cambia el rol entre admin y básico. */
    @FXML
    private void cambiarRol() {
        Usuario usuario = seleccionadoEditable();
        if (usuario == null) {
            return;
        }
        if (!Ui.confirm(i18n, ventana(), i18n.t("usuarios.roleConfirmHeader"),
                i18n.t("usuarios.roleConfirmBody", usuario.nombre()))) {
            return;
        }
        ChoiceDialog<String> dialogo = new ChoiceDialog<>(usuario.rol(), "admin", "basico");
        dialogo.initOwner(ventana());
        dialogo.setTitle(i18n.t("usuarios.title"));
        dialogo.setHeaderText(i18n.t("usuarios.roleHeader", usuario.nombre()));
        dialogo.setContentText(i18n.t("usuarios.role"));
        Ui.prepare(dialogo);
        Optional<String> rol = dialogo.showAndWait();
        if (rol.isEmpty() || rol.get().equals(usuario.rol())) {
            return;
        }
        Async.run(
                () -> api.cambiarUsuario(usuario.nombre(), null, rol.get(), null),
                resultado -> {
                    refresh();
                    Ui.info(i18n, ventana(), i18n.t("usuarios.savedHeader"),
                            i18n.t("usuarios.roleSaved", usuario.nombre()));
                },
                this::fallo);
    }

    /** Activa o desactiva la cuenta seleccionada. */
    @FXML
    private void cambiarEstado() {
        Usuario usuario = seleccionadoEditable();
        if (usuario == null) {
            return;
        }
        boolean nuevoEstado = !usuario.activo();
        String pregunta = i18n.t(nuevoEstado ? "usuarios.activateConfirmBody"
                : "usuarios.deactivateConfirmBody", usuario.nombre());
        if (!Ui.confirm(i18n, ventana(), i18n.t("usuarios.stateConfirmHeader"), pregunta)) {
            return;
        }
        Async.run(
                () -> api.cambiarUsuario(usuario.nombre(), null, null, nuevoEstado),
                resultado -> {
                    refresh();
                    Ui.info(i18n, ventana(), i18n.t("usuarios.savedHeader"),
                            i18n.t("usuarios.stateSaved", usuario.nombre()));
                },
                this::fallo);
    }

    /** Cierra todas las sesiones de la cuenta seleccionada tras confirmar; tendrá que volver a entrar. */
    @FXML
    private void cerrarSesiones() {
        Usuario usuario = seleccionadoEditable();
        if (usuario == null) {
            return;
        }
        if (!Ui.confirm(i18n, ventana(), i18n.t("usuarios.sessionsConfirmHeader"),
                i18n.t("usuarios.sessionsConfirmBody", usuario.nombre()))) {
            return;
        }
        Async.run(
                () -> {
                    api.cerrarSesiones(usuario.nombre());
                    return null;
                },
                resultado -> Ui.info(i18n, ventana(), i18n.t("usuarios.sessionsClosedHeader"),
                        i18n.t("usuarios.sessionsClosed", usuario.nombre())),
                this::fallo);
    }

    /** Borra la cuenta seleccionada tras confirmar. */
    @FXML
    private void borrar() {
        Usuario usuario = seleccionadoEditable();
        if (usuario == null) {
            return;
        }
        if (!Ui.confirm(i18n, ventana(), i18n.t("usuarios.deleteHeader", usuario.nombre()),
                i18n.t("usuarios.deleteBody", usuario.nombre()))) {
            return;
        }
        Async.run(
                () -> {
                    api.borrarUsuario(usuario.nombre());
                    return null;
                },
                resultado -> refresh(),
                this::fallo);
    }

    /** Formulario de alta: usuario, contraseña y rol. */
    private record Formulario(String usuario, String password, String rol) {
    }

    /** Pide los datos de un usuario nuevo en un diálogo. */
    private Optional<Formulario> pedirFormulario() {
        Dialog<Formulario> dialogo = new Dialog<>();
        dialogo.initOwner(ventana());
        dialogo.setTitle(i18n.t("usuarios.new"));
        dialogo.setHeaderText(i18n.t("usuarios.newHeader"));
        TextField usuario = new TextField();
        PasswordField password = new PasswordField();
        ComboBox<String> rol = new ComboBox<>(FXCollections.observableArrayList("basico", "admin"));
        rol.getSelectionModel().selectFirst();
        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        javafx.scene.layout.ColumnConstraints labels = new javafx.scene.layout.ColumnConstraints();
        labels.setMinWidth(Region.USE_PREF_SIZE);
        javafx.scene.layout.ColumnConstraints values = new javafx.scene.layout.ColumnConstraints();
        values.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().setAll(labels, values);
        String[] keys = {"login.user", "login.password", "usuarios.role"};
        javafx.scene.control.Control[] fields = {usuario, password, rol};
        for (int row = 0; row < keys.length; row++) {
            Label label = new Label(i18n.t(keys[row]));
            label.setLabelFor(fields[row]);
            grid.add(label, 0, row);
            grid.add(fields[row], 1, row);
        }
        A11y.combo(rol, i18n.t("usuarios.role"));
        dialogo.getDialogPane().setContent(grid);
        ButtonType guardar = new ButtonType(i18n.t("action.save"), ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelar = new ButtonType(i18n.t("action.cancel"), ButtonBar.ButtonData.CANCEL_CLOSE);
        dialogo.getDialogPane().getButtonTypes().setAll(guardar, cancelar);
        Ui.prepare(dialogo);
        dialogo.setOnShown(event -> javafx.application.Platform.runLater(usuario::requestFocus));
        dialogo.setResultConverter(boton -> boton == guardar
                ? new Formulario(usuario.getText().trim(), password.getText(),
                        rol.getSelectionModel().getSelectedItem())
                : null);
        return dialogo.showAndWait();
    }

    /** Resultado del último diálogo de contraseña; null si se cancela. */
    private String passwordResult;

    /** Pide la contraseña nueva de un usuario en una ventana con el diseño de la app. */
    private Optional<String> pedirPassword(String usuario) {
        passwordResult = null;

        Label title = new Label(i18n.t("usuarios.passwordIntro"));
        title.getStyleClass().add("confirm-title");
        title.setWrapText(true);
        title.setMaxWidth(548);
        HBox.setHgrow(title, Priority.ALWAYS);

        javafx.scene.layout.Pane crest = Svg.fit("/img/escudo.svg", 34, 40);
        A11y.image(crest, i18n.t("a11y.crest"));
        HBox headerRow = new HBox(16, title, crest);
        headerRow.setAlignment(Pos.CENTER_LEFT);
        headerRow.setMaxWidth(Double.MAX_VALUE);
        VBox headerPanel = new VBox(headerRow);
        headerPanel.getStyleClass().add("confirm-header");

        Label caption = new Label(i18n.t("usuarios.passwordHeader", usuario));
        caption.setWrapText(true);
        caption.setMaxWidth(548);
        caption.getStyleClass().add("value");

        PasswordField campo = new PasswordField();
        campo.setPromptText(i18n.t("usuarios.passwordPrompt"));
        campo.setMaxWidth(Double.MAX_VALUE);
        caption.setLabelFor(campo);
        Ui.accessible(campo, i18n.t("usuarios.passwordPrompt"));

        Label error = new Label(i18n.t("usuarios.passwordRequired"));
        error.getStyleClass().add("field-error");
        A11y.errorMark(error);
        error.setWrapText(true);
        error.setVisible(false);
        error.setManaged(false);
        campo.textProperty().addListener((observable, old, value) -> {
            if (!value.isBlank()) {
                error.setVisible(false);
                error.setManaged(false);
            }
        });

        Button cancel = new Button(i18n.t("action.cancel"));
        cancel.setOnAction(event -> {
            passwordResult = null;
            closeWindow(cancel);
        });
        cancel.setCancelButton(true);
        Button accept = new Button(i18n.t("action.save"));
        accept.getStyleClass().add("primary");
        accept.setDefaultButton(true);
        accept.setOnAction(event -> submitPassword(campo, error));
        campo.setOnAction(event -> submitPassword(campo, error));

        HBox buttons = new HBox(10, cancel, accept);
        buttons.setAlignment(Pos.CENTER_RIGHT);

        VBox body = new VBox(12, caption, campo, error, buttons);
        body.getStyleClass().add("confirm-body");
        VBox.setMargin(buttons, new javafx.geometry.Insets(6, 0, 0, 0));

        BorderPane root = new BorderPane();
        root.getStyleClass().add("confirm-root");
        root.setTop(headerPanel);
        root.setCenter(body);
        root.setPrefWidth(480);

        Scene scene = new Scene(root);
        Theme.apply(scene, Theme.isDark() ? "dark" : "light");
        scene.setFill(Color.web(Theme.isDark() ? "#1B2130" : "#FBF7EC"));
        scene.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ESCAPE) {
                passwordResult = null;
                closeWindow(cancel);
            }
        });

        Stage stage = new Stage();
        if (ventana() != null) {
            stage.initOwner(ventana());
            stage.initModality(Modality.WINDOW_MODAL);
        }
        stage.setTitle(i18n.t("usuarios.password"));
        stage.setScene(scene);
        stage.setResizable(false);
        Ui.protectText(root);
        A11y.apply(root);
        Ui.prepareStage(stage, 480, 0);
        stage.sizeToScene();
        stage.setOnShown(event -> campo.requestFocus());
        stage.showAndWait();
        return Optional.ofNullable(passwordResult);
    }

    /** Acepta la contraseña solo si no está vacía; si lo está, avisa y deja el foco en el campo. */
    private void submitPassword(PasswordField campo, Label error) {
        if (campo.getText() == null || campo.getText().isBlank()) {
            error.setVisible(true);
            error.setManaged(true);
            campo.requestFocus();
            return;
        }
        passwordResult = campo.getText();
        closeWindow(campo);
    }

    /** Cierra la ventana que contiene el nodo. */
    private void closeWindow(javafx.scene.Node node) {
        if (node.getScene() != null && node.getScene().getWindow() != null) {
            node.getScene().getWindow().hide();
        }
    }
}
