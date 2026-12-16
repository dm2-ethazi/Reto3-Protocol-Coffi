package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.model.Usuario;
import com.fasterxml.jackson.databind.JsonNode;
import javafx.collections.FXCollections;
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
import javafx.scene.layout.GridPane;
import javafx.stage.Window;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Gestión de usuarios (solo rol admin): alta, contraseña, rol, estado, token y borrado. */
public final class UsuariosController extends BaseController implements RoutedScreen {

    @FXML private Label titleLabel;
    @FXML private Label hintLabel;
    @FXML private ListView<Usuario> usersList;
    @FXML private Button newButton;
    @FXML private Button passwordButton;
    @FXML private Button roleButton;
    @FXML private Button stateButton;
    @FXML private Button tokenButton;
    @FXML private Button deleteButton;
    @FXML private Label statusLabel;

    @FXML
    /** Pinta textos, iconos y la fábrica de filas. */
    private void initialize() {
        titleLabel.setText(i18n.t("usuarios.title"));
        hintLabel.setText(i18n.t("usuarios.hint"));
        newButton.setText(i18n.t("usuarios.new"));
        passwordButton.setText(i18n.t("usuarios.password"));
        roleButton.setText(i18n.t("usuarios.role"));
        stateButton.setText(i18n.t("usuarios.state"));
        tokenButton.setText(i18n.t("usuarios.token"));
        deleteButton.setText(i18n.t("action.delete"));
        Ui.icon(newButton, "add");
        Ui.icon(tokenButton, "key");
        Ui.icon(deleteButton, "delete");
        applyCellFactory();
    }

    @Override
    /** Al mostrarse la pantalla recarga la lista de cuentas. */
    public void onShown(Route route) {
        refresh();
    }

    /** Cada fila se muestra como «usuario · rol · estado». */
    private void applyCellFactory() {
        usersList.setCellFactory(list -> new ListCell<>() {
            @Override
            protected void updateItem(Usuario item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else {
                    setText(item.etiqueta(
                            i18n.t("usuarios.rolAdmin"),
                            i18n.t("usuarios.rolBasico"),
                            i18n.t("usuarios.activo"),
                            i18n.t("usuarios.inactivo")));
                }
            }
        });
    }

    @FXML
    /** Recarga las cuentas desde GET /auth/users. */
    private void refresh() {
        statusLabel.setText(i18n.t("usuarios.loading"));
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
        statusLabel.setText(i18n.t("usuarios.total", usuarios.size()));
    }

    /** Muestra el error al usuario sin tumbar la pantalla. */
    private void fallo(Throwable throwable) {
        statusLabel.setText(i18n.t("usuarios.fail"));
        Ui.error(i18n, ventana(), throwable);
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

    @FXML
    /** Alta de un usuario con contraseña y rol. */
    private void nuevo() {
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
                            i18n.t("usuarios.createdBody", formulario.usuario(),
                                    creado.path("token").asText("")));
                },
                this::fallo);
    }

    @FXML
    /** Cambia la contraseña de la cuenta seleccionada. */
    private void cambiarPassword() {
        Usuario usuario = seleccionado();
        if (usuario == null) {
            return;
        }
        if (!Ui.confirm(i18n, ventana(), i18n.t("usuarios.passwordConfirmHeader"),
                i18n.t("usuarios.passwordConfirmBody", usuario.nombre()))) {
            return;
        }
        Optional<String> password = pedirPassword(i18n.t("usuarios.passwordHeader", usuario.nombre()));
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

    @FXML
    /** Cambia el rol entre admin y básico. */
    private void cambiarRol() {
        Usuario usuario = seleccionado();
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

    @FXML
    /** Activa o desactiva la cuenta seleccionada. */
    private void cambiarEstado() {
        Usuario usuario = seleccionado();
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

    @FXML
    /** Rota el token fijo y muestra el nuevo para entregarlo. */
    private void rotarToken() {
        Usuario usuario = seleccionado();
        if (usuario == null) {
            return;
        }
        if (!Ui.confirm(i18n, ventana(), i18n.t("usuarios.tokenConfirmHeader"),
                i18n.t("usuarios.tokenConfirmBody", usuario.nombre()))) {
            return;
        }
        Async.run(
                () -> api.rotarToken(usuario.nombre()),
                resultado -> Ui.info(i18n, ventana(), i18n.t("usuarios.tokenRotated"),
                        i18n.t("usuarios.tokenBody", usuario.nombre(),
                                resultado.path("token").asText(""))),
                this::fallo);
    }

    @FXML
    /** Borra la cuenta seleccionada tras confirmar. */
    private void borrar() {
        Usuario usuario = seleccionado();
        if (usuario == null) {
            return;
        }
        if (!Ui.confirm(i18n, ventana(), i18n.t("usuarios.deleteHeader", usuario.nombre()),
                i18n.t("usuarios.deleteBody"))) {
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
        grid.add(new Label(i18n.t("login.user")), 0, 0);
        grid.add(usuario, 1, 0);
        grid.add(new Label(i18n.t("login.password")), 0, 1);
        grid.add(password, 1, 1);
        grid.add(new Label(i18n.t("usuarios.role")), 0, 2);
        grid.add(rol, 1, 2);
        dialogo.getDialogPane().setContent(grid);
        ButtonType guardar = new ButtonType(i18n.t("action.save"), ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelar = new ButtonType(i18n.t("action.cancel"), ButtonBar.ButtonData.CANCEL_CLOSE);
        dialogo.getDialogPane().getButtonTypes().setAll(guardar, cancelar);
        Ui.prepare(dialogo);
        dialogo.setResultConverter(boton -> boton == guardar
                ? new Formulario(usuario.getText().trim(), password.getText(),
                        rol.getSelectionModel().getSelectedItem())
                : null);
        return dialogo.showAndWait();
    }

    /** Pide una contraseña nueva en un diálogo. */
    private Optional<String> pedirPassword(String cabecera) {
        Dialog<String> dialogo = new Dialog<>();
        dialogo.initOwner(ventana());
        dialogo.setTitle(i18n.t("usuarios.password"));
        dialogo.setHeaderText(cabecera);
        PasswordField campo = new PasswordField();
        dialogo.getDialogPane().setContent(campo);
        ButtonType guardar = new ButtonType(i18n.t("action.save"), ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelar = new ButtonType(i18n.t("action.cancel"), ButtonBar.ButtonData.CANCEL_CLOSE);
        dialogo.getDialogPane().getButtonTypes().setAll(guardar, cancelar);
        Ui.prepare(dialogo);
        dialogo.setResultConverter(boton -> boton == guardar ? campo.getText() : null);
        return dialogo.showAndWait();
    }
}
