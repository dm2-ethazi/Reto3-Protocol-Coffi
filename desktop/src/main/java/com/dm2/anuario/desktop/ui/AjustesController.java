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
import java.text.NumberFormat;
import java.util.Locale;
import java.util.Objects;

/**
 * Ajustes: idioma, tema, servidor y sesión con vista previa. El idioma y el tema se aplican al
 * elegirlos; la dirección se guarda al salir del campo y al cerrar la pantalla (§6.2).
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
    @FXML private Label sessionLabel;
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
    @FXML private Label apiTokenLabel;
    @FXML private PasswordField apiTokenField;
    @FXML private ToggleButton lightButton;
    @FXML private ToggleButton darkButton;
    @FXML private ToggleGroup themeGroup;
    @FXML private Label scaleLabel;
    @FXML private ToggleGroup scaleGroup;
    @FXML private ToggleButton scale100;
    @FXML private ToggleButton scale115;
    @FXML private ToggleButton scale130;
    @FXML private javafx.scene.control.CheckBox motionBox;
    @FXML private Button logoutButton;
    @FXML private Button backButton;
    @FXML private javafx.scene.layout.HBox footerBar;

    /** Token con el que se rellenó el campo: solo se guarda si el usuario lo cambia. */
    private String shownToken = "";

    /** Evita aplicar un cambio mientras el propio formulario se está rellenando. */
    private boolean filling;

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
        Ui.tooltip(languageBox, i18n, "tip.language");
        Ui.tooltip(lightButton, i18n, "tip.theme");
        Ui.tooltip(darkButton, i18n, "tip.theme");
        languageBox.setConverter(languageConverter());
        urlField.setText(config.baseUrl());
        // La dirección se guarda al salir del campo: no hay botón Guardar.
        urlField.focusedProperty().addListener((observable, old, focused) -> {
            if (!focused) {
                storeServer();
            }
        });
        shownToken = config.token();
        apiTokenField.setText(shownToken);
        apiTokenField.focusedProperty().addListener((observable, old, focused) -> {
            if (!focused) {
                storeServer();
            }
        });
        fillLanguages();
        fillTheme();
        fillScale();
        motionBox.setSelected(config.reduceMotion());
        applyTexts();
        A11y.combo(languageBox, i18n.t("ajustes.language"));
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
        // El desplegable está dentro de una zona con barra y aún no tiene escena; el título sí.
        Scene scene = titleLabel.getScene();
        if (scene == null) {
            return;
        }
        String color = "dark".equals(config.theme()) ? "#161A24" : "#F5EFE1";
        scene.setFill(javafx.scene.paint.Color.web(color));
        if (scene.getRoot() instanceof javafx.scene.layout.Region root) {
            root.setStyle("-fx-background-color: " + color + ";");
        }
    }

    /** Marca el botón del tamaño de letra activo. */
    private void fillScale() {
        ToggleButton selected = config.textScale() == 130 ? scale130
                : config.textScale() == 115 ? scale115 : scale100;
        selected.setSelected(true);
    }

    @FXML
    /** Cambia el tamaño de letra en el acto. */
    private void scaleChanged() {
        if (filling) {
            return;
        }
        Toggle selected = scaleGroup.getSelectedToggle();
        if (selected == null) {
            fillScale();
            return;
        }
        config.textScale(Integer.parseInt(selected.getUserData().toString()));
        applyAccessibility();
    }

    @FXML
    /** Activa o quita el movimiento reducido. */
    private void motionChanged() {
        config.reduceMotion(motionBox.isSelected());
        applyAccessibility();
    }

    /** Guarda el tamaño y el movimiento y vuelve a aplicar las hojas de estilo. */
    private void applyAccessibility() {
        saveQuietly();
        Theme.configure(config.textScale(), config.reduceMotion());
        if (nav != null) {
            nav.themeChanged();
            return;
        }
        Theme.apply(languageBox.getScene(), config.theme());
        if (window() instanceof Stage stage) {
            Ui.fitStage(stage, 700, 500);
        }
        onThemeChanged.run();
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
        // La familia de letra depende del idioma (Inter o Noto Sans SC): se reaplica en todas
        // las ventanas abiertas antes de repintar los textos.
        Theme.configureLanguage(code);
        for (javafx.stage.Window open : javafx.stage.Window.getWindows()) {
            if (open.getScene() != null) {
                Theme.apply(open.getScene(), config.theme());
            }
        }
        if (nav != null) {
            nav.reloadI18n();
            return;
        }
        applyTexts();
        if (window() instanceof Stage stage) {
            stage.setTitle(i18n.t("ajustes.title"));
            Ui.fitStage(stage, 700, 500);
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
        if (nav == null && window() instanceof Stage stage) {
            Ui.fitStage(stage, 700, 500);
        }
        onThemeChanged.run();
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
     * Guarda la dirección y el token si han cambiado. Se llama al salir del campo y al cerrar la pantalla; si
     * la escritura falla, se avisa sin cortar el resto.
     */
    private void storeServer() {
        if (filling) {
            return;
        }
        String url = urlField.getText() == null ? "" : urlField.getText();
        boolean changed = !Objects.equals(url.trim(), config.baseUrl());
        if (changed) {
            config.baseUrl(url);
        }
        // Un campo vacío no borra la sesión: para eso está «Cerrar sesión».
        String token = apiTokenField.getText() == null ? "" : apiTokenField.getText().trim();
        if (!token.isEmpty() && !token.equals(shownToken)) {
            shownToken = token;
            config.token(token);
            changed = true;
        }
        if (changed) {
            saveQuietly();
        }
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
        tokenLabel.setText(i18n.t("ajustes.session"));
        sessionLabel.setText(config.usuario() + " · "
                + ("admin".equalsIgnoreCase(config.rol()) ? i18n.t("usuarios.rolAdmin")
                        : i18n.t("usuarios.rolBasico")));
        urlField.setPromptText(i18n.t("ajustes.urlPrompt"));
        apiTokenLabel.setText(i18n.t("ajustes.token"));
        apiTokenField.setPromptText(i18n.t("ajustes.tokenPrompt"));
        apiTokenField.setAccessibleText(i18n.t("ajustes.token"));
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

        scaleLabel.setText(i18n.t("ajustes.textScale"));
        motionBox.setText(i18n.t("ajustes.reduceMotion"));
        motionBox.setAccessibleText(motionBox.getText());
        motionBox.setAccessibleHelp(i18n.t("ajustes.reduceMotionHelp"));
        lightButton.setAccessibleText(i18n.t("ajustes.theme") + ": " + i18n.t("theme.light"));
        darkButton.setAccessibleText(i18n.t("ajustes.theme") + ": " + i18n.t("theme.dark"));
        NumberFormat percent = NumberFormat.getPercentInstance(Locale.forLanguageTag(i18n.language()));
        for (ToggleButton button : java.util.List.of(scale100, scale115, scale130)) {
            button.setText(percent.format(Integer.parseInt(button.getUserData().toString()) / 100.0));
            button.setAccessibleText(i18n.t("ajustes.textScale") + ": " + button.getText());
        }
        Ui.tooltip(logoutButton, i18n, "tip.logout");
        Ui.tooltip(backButton, i18n, "tip.backAnuario");
        fillLanguages();
        A11y.apply(languageBox.getScene() == null ? titleLabel.getParent().getParent()
                : languageBox.getScene().getRoot());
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
