package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.i18n.I18n;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.StringConverter;

import java.io.IOException;
import java.util.Objects;

/**
 * Ajustes: idioma, tema, servidor y token con vista previa. El idioma y el tema se aplican al
 * elegirlos; la dirección y el token se guardan al salir del campo y al cerrar la pantalla (§6.2).
 * Desde el shell ofrece «Cerrar sesión» y «Volver al anuario»; abierto desde la portada es una
 * ventana pequeña que solo se cierra.
 */
public final class AjustesController extends BaseController implements RoutedScreen {

    @FXML private Label titleLabel;
    @FXML private Label languageLabel;
    @FXML private Label languageIcon;
    @FXML private Label themeLabel;
    @FXML private Label hintLabel;
    @FXML private Label serverLabel;
    @FXML private Label urlLabel;
    @FXML private Label tokenLabel;
    @FXML private Label urlIcon;
    @FXML private Label tokenIcon;
    @FXML private Label previewTitle;
    @FXML private Label previewHint;
    @FXML private Label previewColName;
    @FXML private Label previewColHouse;
    @FXML private Label previewColRole;
    @FXML private Label previewRole1;
    @FXML private Label previewRole2;
    @FXML private Label previewRole3;
    @FXML private ComboBox<String> languageBox;
    @FXML private TextField urlField;
    @FXML private PasswordField tokenField;
    @FXML private TextField tokenShowField;
    @FXML private Button showTokenButton;
    @FXML private ToggleButton lightButton;
    @FXML private ToggleButton darkButton;
    @FXML private ToggleGroup themeGroup;
    @FXML private Button logoutButton;
    @FXML private Button backButton;
    @FXML private javafx.scene.layout.HBox footerBar;

    /** Evita aplicar un cambio mientras el propio formulario se está rellenando. */
    private boolean filling;

    /** {@code true} mientras el token se ve en claro. */
    private boolean tokenVisible;

    /** Ventana pequeña abierta desde la portada: sin sesión que cerrar ni anuario al que volver. */
    private boolean standalone;

    /** Aviso de cambio de tema a la ventana principal; lo conecta la aplicación. */
    private Runnable onThemeChanged = () -> { };

    @FXML
    /** Rellena idioma, tema, servidor y vista previa con los valores activos. */
    private void initialize() {
        filling = true;
        Ui.icon(logoutButton, "logout");
        Ui.icon(backButton, "home");
        languageIcon.setGraphic(Icons.of("language", 14));
        urlIcon.setGraphic(Icons.of("link", 14));
        tokenIcon.setGraphic(Icons.of("key", 14));
        Ui.tooltip(urlField, i18n, "tip.url");
        Ui.tooltip(tokenField, i18n, "tip.token");
        Ui.tooltip(tokenShowField, i18n, "tip.token");
        Ui.tooltip(showTokenButton, i18n, "tip.showToken");
        Ui.tooltip(languageBox, i18n, "tip.language");
        Ui.tooltip(lightButton, i18n, "tip.theme");
        Ui.tooltip(darkButton, i18n, "tip.theme");
        languageBox.setConverter(languageConverter());
        // El campo visible comparte el texto del oculto: se alternan sin copiar valores.
        tokenShowField.textProperty().bindBidirectional(tokenField.textProperty());
        urlField.setText(config.baseUrl());
        tokenField.setText(config.token());
        // La dirección y el token se guardan al salir del campo: no hay botón Guardar.
        urlField.focusedProperty().addListener((observable, old, focused) -> {
            if (!focused) {
                storeServer();
            }
        });
        tokenField.focusedProperty().addListener((observable, old, focused) -> {
            if (!focused) {
                storeServer();
            }
        });
        tokenShowField.focusedProperty().addListener((observable, old, focused) -> {
            if (!focused) {
                storeServer();
            }
        });
        Ui.icon(showTokenButton, "visibility");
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
        // Abierta desde la portada no hay acciones de sesión: el pie no deja un hueco vacío.
        footerBar.setVisible(!standalone);
        footerBar.setManaged(!standalone);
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
    /** Alterna el token oculto y el visible sin perder lo escrito. */
    private void toggleToken() {
        tokenVisible = !tokenVisible;
        tokenField.setVisible(!tokenVisible);
        tokenField.setManaged(!tokenVisible);
        tokenShowField.setVisible(tokenVisible);
        tokenShowField.setManaged(tokenVisible);
        Ui.icon(showTokenButton, tokenVisible ? "visibilityOff" : "visibility");
        Ui.tooltip(showTokenButton, i18n, tokenVisible ? "tip.hideToken" : "tip.showToken");
        Ui.accessible(showTokenButton, i18n.t(tokenVisible ? "tip.hideToken" : "tip.showToken"));
        (tokenVisible ? tokenShowField : tokenField).requestFocus();
    }

    @FXML
    /** Pregunta antes de cerrar la sesión; si se cancela, no pasa nada. */
    private void logout() {
        if (nav == null) {
            return;
        }
        storeServer();
        boolean confirmed = Ui.confirm(i18n, window(),
                i18n.t("logout.header"), i18n.t("logout.body"));
        if (confirmed) {
            nav.logout();
        }
    }

    @FXML
    /** Vuelve a la ventana del anuario; solo existe cuando se abre desde el shell. */
    private void back() {
        storeServer();
        if (nav != null) {
            nav.show(Destination.ANUARIO);
        }
    }

    /** Guarda la dirección y el token antes de que la X cierre la ventana pequeña. */
    public void saveServerOnClose() {
        storeServer();
    }

    /**
     * Guarda la dirección y el token si han cambiado. Se llama al salir de cada campo y al cerrar
     * la pantalla; si la escritura falla, se avisa sin cortar el resto.
     */
    private void storeServer() {
        if (filling) {
            return;
        }
        String url = urlField.getText() == null ? "" : urlField.getText();
        String token = tokenField.getText() == null ? "" : tokenField.getText();
        if (Objects.equals(url.trim(), config.baseUrl()) && Objects.equals(token, config.token())) {
            return;
        }
        config.baseUrl(url);
        config.token(token);
        saveQuietly();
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
        serverLabel.setText(i18n.t("ajustes.server"));
        urlLabel.setText(i18n.t("ajustes.url"));
        tokenLabel.setText(i18n.t("ajustes.token"));
        urlField.setPromptText(i18n.t("ajustes.urlPrompt"));
        tokenField.setPromptText(i18n.t("ajustes.tokenPrompt"));
        tokenShowField.setPromptText(i18n.t("ajustes.tokenPrompt"));
        previewTitle.setText(i18n.t("ajustes.preview"));
        previewHint.setText(i18n.t("ajustes.previewHint"));
        previewColName.setText(i18n.t("anuario.col.name"));
        previewColHouse.setText(i18n.t("anuario.col.house"));
        previewColRole.setText(i18n.t("anuario.col.role"));
        lightButton.setText(i18n.t("theme.light"));
        darkButton.setText(i18n.t("theme.dark"));
        logoutButton.setText(i18n.t("ajustes.logout"));
        backButton.setText(i18n.t("ajustes.back"));
        previewRole1.setText(i18n.role("alumnado"));
        previewRole2.setText(i18n.role("alumnado"));
        previewRole3.setText(i18n.role("alumnado"));

        Ui.accessible(languageBox, i18n.t("ajustes.language"));
        Ui.accessible(lightButton, i18n.t("theme.light"));
        Ui.accessible(darkButton, i18n.t("theme.dark"));
        Ui.accessible(urlField, i18n.t("ajustes.url"));
        Ui.accessible(tokenField, i18n.t("ajustes.token"));
        Ui.tooltip(logoutButton, i18n, "tip.logout");
        Ui.tooltip(backButton, i18n, "tip.backAnuario");
        Ui.tooltip(showTokenButton, i18n, tokenVisible ? "tip.hideToken" : "tip.showToken");
        Ui.accessible(showTokenButton, i18n.t(tokenVisible ? "tip.hideToken" : "tip.showToken"));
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

    /** Guarda idioma, tema, dirección y token en el perfil; si falla, avisa sin cortar el cambio. */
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
