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

    @FXML
    /** Pinta el escudo y monta las tarjetas de atajos del idioma activo. */
    private void initialize() {
        javafx.scene.layout.Pane crest = Svg.fit("/img/escudo.svg", 62, 72);
        A11y.image(crest, i18n.t("a11y.crest"));
        crestSlot.getChildren().setAll(crest);
        titleLabel.setText(i18n.t("shortcuts.title"));
        subtitleLabel.setText(i18n.t("shortcuts.header"));
        introLabel.setText(i18n.t("shortcuts.intro"));
        sections.getChildren().setAll(Shortcuts.sections(i18n));
    }

}
