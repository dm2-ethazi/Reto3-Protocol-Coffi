package com.dm2.anuario.desktop.ui;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.stage.Window;

/** Portada: tarjeta de entrada al anuario y ajustes en la esquina. */
public final class InicioController extends BaseController {

    @FXML private Button yearbookCard;
    @FXML private StackPane cardIcon;
    @FXML private Button settingsButton;
    @FXML private Button aboutButton;
    @FXML private Label brandLabel;
    @FXML private Label brandSubLabel;

    /** Abre el anuario; lo conecta la aplicación al montar la portada. */
    private Runnable openYearbook = () -> { };

    /** Abre los ajustes; lo conecta la aplicación al montar la portada. */
    private Runnable openSettings = () -> { };

    @FXML
    /** Pinta la tarjeta, el acceso a ajustes y los textos del idioma activo. */
    private void initialize() {
        cardIcon.getChildren().setAll(Icons.of("book", 44));
        Ui.icon(settingsButton, "settings");
        Ui.tooltip(settingsButton, i18n, "tip.navAjustes");
        Ui.accessible(settingsButton, i18n.t("home.settings"));
        Ui.icon(aboutButton, "info");
        Ui.tooltip(aboutButton, i18n, "tip.about");
        Ui.accessible(aboutButton, i18n.t("action.about"));
        brandLabel.setText(i18n.t("app.brand"));
        brandSubLabel.setText(i18n.t("app.brandSub"));
        yearbookCard.setAccessibleText(i18n.t("home.card.title"));
        yearbookCard.setAccessibleHelp(i18n.t("home.card.action"));
    }

    /** Conecta la tarjeta y el botón de ajustes con la navegación de la aplicación. */
    public void setActions(Runnable openYearbook, Runnable openSettings) {
        this.openYearbook = openYearbook;
        this.openSettings = openSettings;
    }

    /** El foco arranca en la tarjeta: Enter abre el anuario. */
    public void focusInitial() {
        yearbookCard.requestFocus();
    }

    @FXML
    /** Tarjeta de la portada: consulta el anuario. */
    private void onYearbook() {
        openYearbook.run();
    }

    @FXML
    /** Ajustes de conexión, idioma y tema. */
    private void onSettings() {
        openSettings.run();
    }

    @FXML
    /** Información de la aplicación, sus autores y sus datos. */
    private void onAbout() {
        Ui.info(i18n, window(), i18n.t("about.header"), i18n.t("about.body"));
    }

    /** Ventana de la escena, o {@code null} si la vista aún no está montada. */
    private Window window() {
        return yearbookCard.getScene() == null ? null : yearbookCard.getScene().getWindow();
    }
}
