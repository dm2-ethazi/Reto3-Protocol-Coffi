package com.dm2.anuario.desktop.ui;

import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;

/** Acerca de: cabecera verde con el icono, autores, tecnología y versión. */
public final class AcercaController extends BaseController {

    @FXML private Pane crestSlot;
    @FXML private Label titleLabel;
    @FXML private Label subtitleLabel;
    @FXML private Label taglineLabel;
    @FXML private Label authorsTitle;
    @FXML private Label authorsLabel;
    @FXML private Label techTitle;
    @FXML private Label techLabel;
    @FXML private Label versionLabel;

    @FXML
    /** Pinta el icono y todos los textos del idioma activo. */
    private void initialize() {
        javafx.scene.image.ImageView logo = Ui.logo(62);
        A11y.image(logo, i18n.t("a11y.appIcon"));
        crestSlot.getChildren().setAll(logo);
        titleLabel.setText(i18n.t("action.about"));
        subtitleLabel.setText(i18n.t("app.brand"));
        taglineLabel.setText(i18n.t("about.tagline"));
        authorsTitle.setText(i18n.t("about.authorsTitle"));
        authorsLabel.setText(i18n.t("about.authors"));
        techTitle.setText(i18n.t("about.techTitle"));
        techLabel.setText(i18n.t("about.tech"));
        versionLabel.setText(i18n.t("app.version"));
    }

}
