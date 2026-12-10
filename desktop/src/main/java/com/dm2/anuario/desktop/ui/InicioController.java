package com.dm2.anuario.desktop.ui;

import javafx.fxml.FXML;
import javafx.scene.Group;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Pane;
import javafx.scene.transform.Scale;

/** Ventana principal: login con usuario y contraseña antes de entrar al anuario. */
public final class InicioController extends BaseController {

    /** Ancho del mapa de fondo en sus propias coordenadas. */
    private static final double MAP_WIDTH = 960;

    /** Alto del mapa de fondo en sus propias coordenadas. */
    private static final double MAP_HEIGHT = 620;

    @FXML private TextField userField;
    @FXML private PasswordField passwordField;
    @FXML private TextField passwordVisible;
    @FXML private Button revealButton;
    @FXML private Button loginButton;
    @FXML private Button settingsButton;
    @FXML private Label errorLabel;
    @FXML private Label brandLabel;
    @FXML private Label brandSubLabel;
    @FXML private Pane crestSlot;
    @FXML private Pane mapLayer;

    /** Entrada al anuario; la conecta la aplicación al montar la ventana. */
    private Runnable onLogin = () -> { };

    /** Ajustes antes de entrar; la conecta la aplicación al montar la ventana. */
    private Runnable onSettings = () -> { };

    /** Estado del ojo: la contraseña se muestra en claro cuando vale {@code true}. */
    private boolean passwordShown;

    @FXML
    /** Pinta la marca, el escudo, el mapa y los textos accesibles del formulario. */
    private void initialize() {
        Ui.tooltip(loginButton, i18n, "tip.login");
        Ui.icon(settingsButton, "settings");
        Ui.tooltip(settingsButton, i18n, "tip.navAjustes");
        Ui.accessible(settingsButton, i18n.t("home.settings"));
        brandLabel.setText(i18n.t("login.brand"));
        brandSubLabel.setText(i18n.t("login.brandSub"));
        userField.setAccessibleText(i18n.t("login.user"));
        passwordField.setAccessibleText(i18n.t("login.password"));
        passwordVisible.setAccessibleText(i18n.t("login.password"));
        loginButton.setAccessibleText(i18n.t("login.enter"));
        revealButton.setOnAction(event -> togglePassword());
        passwordField.setOnAction(event -> attemptLogin());
        passwordVisible.setOnAction(event -> attemptLogin());
        userField.setOnAction(event -> passwordInUse().requestFocus());
        paintReveal();
        paintCrest();
        paintMap();
    }

    /** Muestra u oculta la contraseña sin perder lo escrito y con el foco en su sitio. */
    private void togglePassword() {
        String text = passwordInUse().getText();
        passwordShown = !passwordShown;
        passwordField.setText(text);
        passwordVisible.setText(text);
        passwordField.setVisible(!passwordShown);
        passwordField.setManaged(!passwordShown);
        passwordVisible.setVisible(passwordShown);
        passwordVisible.setManaged(passwordShown);
        passwordInUse().requestFocus();
        passwordInUse().positionCaret(text.length());
        paintReveal();
    }

    /** Pinta el ojo y su ayuda con el estado actual: mostrar u ocultar. */
    private void paintReveal() {
        String key = passwordShown ? "login.hidePassword" : "login.showPassword";
        revealButton.setGraphic(Icons.of(passwordShown ? "visibilityOff" : "visibility", 18));
        Tooltip tooltip = new Tooltip(i18n.t(key));
        tooltip.getStyleClass().add("app-tooltip");
        revealButton.setTooltip(tooltip);
        revealButton.setAccessibleText(i18n.t(key));
        revealButton.setAccessibleHelp(i18n.t(key));
    }

    /** Dibuja el escudo del panel verde con el SVG del anuario. */
    private void paintCrest() {
        crestSlot.getChildren().setAll(Svg.fit("/img/escudo.svg", 146, 170));
    }

    /** Pinta el mapa antiguo tenue y lo reescala cuando cambia el tamaño de la ventana. */
    private void paintMap() {
        Svg.Drawing drawing = Svg.load("/img/mapa-fondo.svg");
        Group map = drawing.group();
        Scale scale = new Scale(1, 1);
        map.getTransforms().add(scale);
        mapLayer.getChildren().add(map);

        Runnable resize = () -> {
            double width = mapLayer.getWidth();
            double height = mapLayer.getHeight();
            if (width <= 0 || height <= 0) {
                return;
            }
            double factor = Math.max(width / MAP_WIDTH, height / MAP_HEIGHT);
            scale.setX(factor);
            scale.setY(factor);
            map.setTranslateX((width - MAP_WIDTH * factor) / 2);
            map.setTranslateY((height - MAP_HEIGHT * factor) / 2);
        };
        mapLayer.widthProperty().addListener((observable, old, value) -> resize.run());
        mapLayer.heightProperty().addListener((observable, old, value) -> resize.run());
        resize.run();
    }

    /** Conecta el login correcto con la apertura del anuario. */
    public void setOnLogin(Runnable onLogin) {
        this.onLogin = onLogin;
    }

    /** Conecta el botón de ajustes con la ventana pequeña de idioma y tema. */
    public void setOnSettings(Runnable onSettings) {
        this.onSettings = onSettings;
    }

    @FXML
    /** Abre los ajustes antes de entrar: idioma y tema se aplican al instante. */
    private void openSettings() {
        onSettings.run();
    }

    /** El foco arranca en el usuario: se puede entrar solo con el teclado. */
    public void focusInitial() {
        userField.requestFocus();
    }

    /** Campo de contraseña que está a la vista: el oculto o el que muestra el texto. */
    private TextField passwordInUse() {
        return passwordShown ? passwordVisible : passwordField;
    }

    /** Vacía la contraseña en los dos campos: no queda escrita al cambiar de pantalla. */
    private void clearPassword() {
        passwordField.clear();
        passwordVisible.clear();
    }

    @FXML
    /** Exige usuario y contraseña; con los dos campos escritos entra al anuario. */
    private void attemptLogin() {
        hideError();
        if (config.validCredentials(userField.getText(), passwordInUse().getText())) {
            clearPassword();
            onLogin.run();
            return;
        }
        errorLabel.setText(i18n.t("login.error"));
        errorLabel.setVisible(true);
        errorLabel.setManaged(true);
        // El foco va al primer campo vacío, que es el que falta rellenar.
        if (userField.getText() == null || userField.getText().isBlank()) {
            userField.requestFocus();
        } else {
            clearPassword();
            passwordInUse().requestFocus();
        }
    }

    /** Quita el aviso anterior al escribir de nuevo. */
    private void hideError() {
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);
    }
}
