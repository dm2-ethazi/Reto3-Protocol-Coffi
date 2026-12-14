package com.dm2.anuario.desktop.ui;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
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
    @FXML private Button closeButton;

    @FXML
    /** Pinta el escudo y monta las tarjetas de atajos del idioma activo. */
    private void initialize() {
        crestSlot.getChildren().setAll(Svg.fit("/img/escudo.svg", 62, 72));
        titleLabel.setText(i18n.t("shortcuts.title"));
        subtitleLabel.setText(i18n.t("shortcuts.header"));
        introLabel.setText(i18n.t("shortcuts.intro"));
        sections.getChildren().setAll(Shortcuts.sections(i18n));
        Ui.icon(closeButton, "close");
    }

    @FXML
    /** Cierra la ventana de ayuda; la X y Escape hacen lo mismo. */
    private void closeWindow() {
        if (closeButton.getScene() != null
                && closeButton.getScene().getWindow() instanceof javafx.stage.Stage stage) {
            stage.close();
        }
    }
}
