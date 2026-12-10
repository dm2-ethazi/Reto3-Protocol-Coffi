package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.i18n.I18n;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.StringConverter;

import java.io.IOException;

/**
 * Ajustes: idioma y tema con vista previa; los dos se aplican al elegirlos y se guardan en el
 * perfil (§6.2). Desde el shell ofrece «Cerrar sesión» y «Volver al anuario»; abierto desde la
 * portada es una ventana pequeña que solo se cierra.
 */
public final class AjustesController extends BaseController implements RoutedScreen {

    @FXML private Label titleLabel;
    @FXML private Label languageLabel;
    @FXML private Label themeLabel;
    @FXML private Label hintLabel;
    @FXML private Label previewTitle;
    @FXML private Label previewHint;
    @FXML private Label previewColName;
    @FXML private Label previewColHouse;
    @FXML private Label previewColRole;
    @FXML private Label previewRole1;
    @FXML private Label previewRole2;
    @FXML private Label previewRole3;
    @FXML private ComboBox<String> languageBox;
    @FXML private ToggleButton lightButton;
    @FXML private ToggleButton darkButton;
    @FXML private ToggleGroup themeGroup;
    @FXML private Button logoutButton;
    @FXML private Button backButton;
    @FXML private Button closeButton;

    /** Evita aplicar un cambio mientras el propio formulario se está rellenando. */
    private boolean filling;

    /** Ventana pequeña abierta desde la portada: sin sesión que cerrar ni anuario al que volver. */
    private boolean standalone;

    /** Cierre de la ventana pequeña; lo conecta la aplicación. */
    private Runnable onClose = () -> { };

    /** Aviso de cambio de tema a la ventana principal; lo conecta la aplicación. */
    private Runnable onThemeChanged = () -> { };

    @FXML
    /** Rellena idioma, tema y vista previa con los valores activos. */
    private void initialize() {
        filling = true;
        Ui.icon(logoutButton, "logout");
        Ui.icon(backButton, "home");
        Ui.icon(closeButton, "close");
        Ui.tooltip(languageBox, i18n, "tip.language");
        Ui.tooltip(lightButton, i18n, "tip.theme");
        Ui.tooltip(darkButton, i18n, "tip.theme");
        languageBox.setConverter(languageConverter());
        fillLanguages();
        fillTheme();
        applyTexts();
        applyMode();
        filling = false;
    }

    /** Sin datos por ruta: idioma y tema salen de la configuración local. */
    @Override
    public void onShown(Route route) {
        // El idioma y el tema salen de la configuración local.
    }

    /** La aplicación marca si la pantalla es la ventana pequeña de la portada. */
    public void setStandalone(boolean standalone) {
        this.standalone = standalone;
        applyMode();
    }

    /** Conecta el cierre de la ventana pequeña. */
    public void setOnClose(Runnable onClose) {
        this.onClose = onClose;
    }

    /**
     * Pinta el fondo de la ventana con el tema activo. En la ventana pequeña de la portada el CSS
     * del nodo raíz no se recalcula al cambiar de hoja y asomaba el gris de JavaFX; el color se
     * pone directamente para que toda la ventana quede en el tema elegido.
     */
    public void paintWindow() {
        Scene scene = languageBox.getScene();
        if (scene == null) {
            return;
        }
        String color = "dark".equals(config.theme()) ? "#161A24" : "#F5EFE1";
        scene.setFill(javafx.scene.paint.Color.web(color));
        if (scene.getRoot() instanceof javafx.scene.layout.Region root) {
            root.setStyle("-fx-background-color: " + color + ";");
        }
    }

    /** Conecta el aviso de cambio de tema para la ventana principal. */
    public void setOnThemeChanged(Runnable onThemeChanged) {
        this.onThemeChanged = onThemeChanged;
    }

    /** Muestra u oculta los botones según se abra desde el shell o desde la portada. */
    private void applyMode() {
        logoutButton.setVisible(!standalone);
        logoutButton.setManaged(!standalone);
        backButton.setVisible(!standalone);
        backButton.setManaged(!standalone);
        closeButton.setVisible(standalone);
        closeButton.setManaged(standalone);
    }

    @FXML
    /** Cambia el idioma en el acto: se guarda y toda la interfaz se vuelve a pintar. */
    private void languageChanged() {
        if (filling) {
            return;
        }
        String code = languageBox.getValue();
        if (code == null || code.equals(i18n.language())) {
            return;
        }
        config.language(code);
        saveQuietly();
        i18n.setLanguage(code);
        if (nav != null) {
            nav.reloadI18n();
            return;
        }
        applyTexts();
        if (window() instanceof Stage stage) {
            stage.setTitle(i18n.t("ajustes.title"));
        }
    }

    @FXML
    /** Cambia el tema en el acto: solo se cambian las hojas de estilo de la escena. */
    private void themeChanged() {
        if (filling) {
            return;
        }
        Toggle selected = themeGroup.getSelectedToggle();
        if (selected == null) {
            // Un grupo de botones permite quedarse sin selección: se restaura la del perfil.
            fillTheme();
            return;
        }
        String value = selected == darkButton ? "dark" : "light";
        if (value.equals(config.theme())) {
            return;
        }
        config.theme(value);
        saveQuietly();
        if (nav != null) {
            nav.themeChanged();
            return;
        }
        Theme.apply(languageBox.getScene(), value);
        paintWindow();
        onThemeChanged.run();
    }

    @FXML
    /** Pregunta antes de cerrar la sesión; si se cancela, no pasa nada. */
    private void logout() {
        if (nav == null) {
            return;
        }
        boolean confirmed = Ui.confirm(i18n, window(),
                i18n.t("logout.header"), i18n.t("logout.body"));
        if (confirmed) {
            nav.logout();
        }
    }

    @FXML
    /** Vuelve a la ventana del anuario; solo existe cuando se abre desde el shell. */
    private void back() {
        if (nav != null) {
            nav.show(Destination.ANUARIO);
        }
    }

    @FXML
    /** Cierra la ventana pequeña abierta desde la portada. */
    private void close() {
        onClose.run();
    }

    /** Rellena el desplegable con los doce idiomas y deja seleccionado el activo. */
    private void fillLanguages() {
        languageBox.setItems(FXCollections.observableArrayList(I18n.LANGUAGES));
        languageBox.setValue(i18n.language());
    }

    /** Marca el botón del tema activo. */
    private void fillTheme() {
        boolean dark = "dark".equals(config.theme());
        lightButton.setSelected(!dark);
        darkButton.setSelected(dark);
    }

    /** Traduce todas las etiquetas de la pantalla y de la vista previa. */
    private void applyTexts() {
        titleLabel.setText(i18n.t("ajustes.title"));
        languageLabel.setText(i18n.t("ajustes.language"));
        themeLabel.setText(i18n.t("ajustes.theme"));
        hintLabel.setText(i18n.t("ajustes.hint"));
        previewTitle.setText(i18n.t("ajustes.preview"));
        previewHint.setText(i18n.t("ajustes.previewHint"));
        previewColName.setText(i18n.t("anuario.col.name"));
        previewColHouse.setText(i18n.t("anuario.col.house"));
        previewColRole.setText(i18n.t("anuario.col.role"));
        lightButton.setText(i18n.t("theme.light"));
        darkButton.setText(i18n.t("theme.dark"));
        logoutButton.setText(i18n.t("ajustes.logout"));
        backButton.setText(i18n.t("ajustes.back"));
        closeButton.setText(i18n.t("ajustes.close"));
        previewRole1.setText(i18n.role("alumnado"));
        previewRole2.setText(i18n.role("alumnado"));
        previewRole3.setText(i18n.role("alumnado"));

        Ui.accessible(languageBox, i18n.t("ajustes.language"));
        Ui.accessible(lightButton, i18n.t("theme.light"));
        Ui.accessible(darkButton, i18n.t("theme.dark"));
        Ui.tooltip(logoutButton, i18n, "tip.logout");
        Ui.tooltip(backButton, i18n, "tip.backAnuario");
        Ui.tooltip(closeButton, i18n, "tip.closeSettings");
        fillLanguages();
    }

    /** El desplegable guarda el código y muestra el nombre del idioma en su propia lengua. */
    private StringConverter<String> languageConverter() {
        return new StringConverter<>() {
            @Override
            public String toString(String code) {
                return code == null ? "" : i18n.t("lang." + code);
            }

            @Override
            public String fromString(String text) {
                return text == null ? "" : text.trim();
            }
        };
    }

    /** Guarda el idioma y el tema en el perfil; si falla, avisa sin cortar el cambio. */
    private void saveQuietly() {
        try {
            config.save();
        } catch (IOException exception) {
            Ui.error(i18n, window(), exception);
        }
    }

    /** Ventana del control, que es la dueña de los diálogos. */
    private Window window() {
        return languageBox.getScene() == null ? null : languageBox.getScene().getWindow();
    }
}
