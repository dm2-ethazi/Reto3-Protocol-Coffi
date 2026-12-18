package com.dm2.anuario.desktop.ui;

import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;

/**
 * Ayuda: la misma cabecera verde que Acerca de, con los atajos por secciones.
 *
 * <p>El contenido de las secciones vive en {@link Shortcuts}, que también usa la capa que abre
 * Alt: así las dos vistas dicen siempre lo mismo.</p>
 */
public final class AyudaController extends BaseController {

    @FXML private Pane crestSlot;
    @FXML private Label titleLabel;
    @FXML private Label subtitleLabel;
    @FXML private Label introLabel;
    @FXML private VBox sections;

    /** Pinta el logo de la app y monta las tarjetas de atajos del idioma activo. */
    @FXML
    private void initialize() {
        javafx.scene.image.ImageView logo = Ui.logo(62);
        A11y.image(logo, i18n.t("a11y.appIcon"));
        crestSlot.getChildren().setAll(logo);
        titleLabel.setText(i18n.t("shortcuts.title"));
        subtitleLabel.setText(i18n.t("shortcuts.header"));
        introLabel.setText(i18n.t("shortcuts.intro"));
        sections.getChildren().setAll(Shortcuts.sections(i18n, "admin".equalsIgnoreCase(config.rol())));
    }

}
