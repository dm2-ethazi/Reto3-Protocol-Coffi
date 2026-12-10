package com.dm2.anuario.desktop.ui;

import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;

/** Ayuda: la misma cabecera verde que Acerca de, con la lista de atajos de teclado. */
public final class AyudaController extends BaseController {

    @FXML private Pane crestSlot;
    @FXML private Label titleLabel;
    @FXML private Label subtitleLabel;
    @FXML private Label introLabel;
    @FXML private Label listLabel;

    @FXML
    /** Pinta el escudo y los textos del idioma activo. */
    private void initialize() {
        crestSlot.getChildren().setAll(Svg.fit("/img/escudo.svg", 62, 72));
        titleLabel.setText(i18n.t("shortcuts.title"));
        subtitleLabel.setText(i18n.t("shortcuts.header"));
        introLabel.setText(i18n.t("shortcuts.intro"));
        listLabel.setText(i18n.t("shortcuts.list"));
    }
}
