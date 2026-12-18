package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.config.AppConfig;
import com.dm2.anuario.desktop.i18n.I18n;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.Pane;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.testfx.api.FxRobot;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.Start;
import org.testfx.util.NodeQueryUtils;
import org.testfx.util.WaitForAsyncUtils;

import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/** Pruebas TestFX de {@link ShellController}, {@link AjustesController}, {@link AcercaController}, {@link AyudaController} y {@link ShortcutsOverlay}. */
@ExtendWith(ApplicationExtension.class)
final class ShellAndAjustesTest {

    @TempDir
    Path tempDir;

    private FakeApiServer server;
    private AppConfig config;
    private I18n i18n;
    private ShellController shell;
    private Stage primaryStage;
    private final AtomicBoolean loggedOut = new AtomicBoolean();

    @Start
    void start(Stage stage) throws Exception {
        Fonts.load();
        primaryStage = stage;
        server = new FakeApiServer();
        server.on("GET /health", exchange -> FakeApiServer.json(exchange, 200, "{\"status\":\"ok\"}"));
        server.on("GET /api/v1/houses", exchange -> FakeApiServer.json(exchange, 200, "[]"));
        server.on("GET /api/v1/characters", exchange ->
                FakeApiServer.json(exchange, 200, "{\"items\":[],\"page\":1,\"size\":25,\"total\":0}"));
        server.on("GET /api/v1/characters/harry-potter", exchange ->
                FakeApiServer.json(exchange, 200, "{\"slug\":\"harry-potter\",\"nombre\":\"Harry Potter\"}"));
        server.on("GET /api/v1/sources/xml/characters", exchange ->
                FakeApiServer.text(exchange, 200, "application/xml", "<anuario/>"));
        server.on("GET /api/v1/auth/users", exchange ->
                FakeApiServer.json(exchange, 200, "[]"));

        server.on("GET /api/v1/snapshots", exchange -> FakeApiServer.json(exchange, 200, """
                {"items":[{"snapshot_id":"example","creado_en":"2026-12-18T10:24:00Z",
                 "bytes":4096,"estado":"ok","entradas":12,"incluye_medios":true}]}
                """));
        server.on("POST /api/v1/snapshots", exchange ->
                FakeApiServer.json(exchange, 202, """
                        {"snapshot_id":"example"}
                        """));
        server.on("GET /api/v1/snapshots/example", exchange ->
                FakeApiServer.json(exchange, 200, """
                        {"estado":"ok","resumen":{"entradas":12}}
                        """));

        config = server.newConfig(tempDir);
        config.token("tok");
        config.usuario("albus");
        config.rol("admin");
        i18n = new I18n("es");
        ShortcutsOverlay.install(i18n);
        ApiClient api = server.newClient(config);

        ViewLoader.Loaded loaded = new ViewLoader(api, i18n, config, null).load("shell.fxml");
        shell = (ShellController) loaded.controller();
        shell.setLogoutAction(() -> loggedOut.set(true));

        Scene scene = new Scene(loaded.root(), 1100, 740);
        Theme.apply(scene, "light");
        stage.setScene(scene);
        stage.show();
        shell.show(Destination.ANUARIO);
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void navigatesScreensOpensModalsAndChangesThemeAndLanguage(FxRobot robot) throws Exception {
        Label statusLabel = robot.lookup("#statusLabel").queryAs(Label.class);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> i18n.t("status.connected").equals(statusLabel.getText()));

        // Acerca de y Ayuda
        robot.clickOn("#aboutButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> Window.getWindows().stream().filter(Window::isShowing).count() > 1);
        robot.press(KeyCode.ESCAPE).release(KeyCode.ESCAPE);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> Window.getWindows().stream().filter(Window::isShowing).count() == 1);

        robot.clickOn("#helpButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> Window.getWindows().stream().filter(Window::isShowing).count() > 1);
        robot.press(KeyCode.ESCAPE).release(KeyCode.ESCAPE);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> Window.getWindows().stream().filter(Window::isShowing).count() == 1);

        // Ribbon Tips: las etiquetas se colocan sobre los controles con atajo
        robot.interact(() -> {
            Pane layer = ShortcutsOverlay.buildTips(primaryStage.getScene(), i18n);
            assertNotNull(layer);
            assertTrue(layer.getChildren().stream()
                    .anyMatch(node -> node.getStyleClass().contains("keytip")));
        });

        // Mantener Alt abre las etiquetas y soltarla las cierra
        robot.press(KeyCode.ALT);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () ->
                Window.getWindows().stream().filter(Window::isShowing).count() > 1);
        assertTrue(Window.getWindows().stream().filter(Window::isShowing)
                .anyMatch(window -> window.getScene() != null
                        && !window.getScene().getRoot().lookupAll(".keytip").isEmpty()));
        robot.release(KeyCode.ALT);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () ->
                Window.getWindows().stream().filter(Window::isShowing).count() == 1);

        // Navegación Capas, Usuarios, Editor, Ficha, Back
        robot.clickOn("#layersButton");
        WaitForAsyncUtils.waitForFxEvents();
        assertTip(robot, "F5");
        assertTip(robot, "Ctrl+Enter");
        robot.clickOn("#usersButton");
        WaitForAsyncUtils.waitForFxEvents();
        assertTip(robot, "Ctrl+N");
        assertTip(robot, "F5");

        robot.interact(() -> {
            shell.showEditor(null);
            shell.back();
            shell.showFicha("harry-potter");
            shell.back();
            shell.focusInitial();
        });

        // Ajustes: cambiar tema e idioma y cancelar / confirmar logout
        robot.clickOn("#settingsButton");
        WaitForAsyncUtils.waitForFxEvents();
        assertTip(robot, "Esc");

        ToggleButton darkButton = robot.lookup("#darkButton").queryAs(ToggleButton.class);
        robot.clickOn(darkButton);
        assertEquals("dark", config.theme());
        assertTrue(Theme.isDark());

        @SuppressWarnings("unchecked")
        ComboBox<String> languageBox = robot.lookup("#languageBox").queryAs(ComboBox.class);
        robot.interact(() -> languageBox.setValue("en"));
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals("en", config.language());
        assertEquals("en", i18n.language());

        assertTrue(robot.lookup("#urlField").tryQuery().isEmpty());

        // Logout con confirmación
        robot.clickOn("#logoutButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(i18n.t("action.confirm")).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        robot.interact(() -> {
            Window dialog = Window.getWindows().stream()
                    .filter(Window::isShowing).filter(w -> w != primaryStage)
                    .findFirst().orElse(null);
            assertNotNull(dialog);
            Pane layer = ShortcutsOverlay.buildTips(dialog.getScene(), i18n);
            assertTrue(layer.getChildren().stream()
                    .filter(Label.class::isInstance).map(Label.class::cast)
                    .anyMatch(label -> label.getText().contains("Enter")));
        });
        robot.clickOn(i18n.t("action.confirm"));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, loggedOut::get);

        // Restaurar tema e idioma
        robot.interact(() -> {
            Theme.apply(primaryStage.getScene(), "light");
            i18n.setLanguage("es");
        });
    }

    /** Comprueba el acceso exclusivo y las operaciones as?ncronas de la pantalla de copias. */
    @Test
    void backupsAreAdminOnlyAndCanBeCreatedAndVerified(FxRobot robot) throws Exception {
        robot.clickOn("#backupsButton");
        var table = robot.lookup(".copias-table").queryAs(javafx.scene.control.TableView.class);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> table.getItems().size() == 1);
        assertEquals(i18n.t("copias.table"), table.getAccessibleText());

        robot.clickOn("#mediaBox");
        robot.clickOn("#createButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> !robot.lookup("#createButton").queryButton().isDisabled());
        robot.interact(() -> table.getSelectionModel().selectFirst());
        robot.clickOn("#verifyButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(i18n.t("copias.done.verify", 12)).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        robot.clickOn(i18n.t("action.close"));

        robot.interact(() -> {
            config.rol("basico");
            shell.show(Destination.ANUARIO);
            shell.show(Destination.COPIAS);
        });
        assertTrue(robot.lookup(".copias-table").tryQuery().isEmpty());
        assertFalse(robot.lookup("#backupsButton").queryButton().isVisible());
    }

    /** Comprueba que la escena principal tiene una etiqueta de atajo con ese texto. */
    private void assertTip(FxRobot robot, String expected) {
        robot.interact(() -> {
            Pane layer = ShortcutsOverlay.buildTips(primaryStage.getScene(), i18n);
            assertTrue(layer.getChildren().stream()
                            .filter(Label.class::isInstance).map(Label.class::cast)
                            .anyMatch(label -> label.getText().equals(expected)),
                    "Falta la etiqueta " + expected);
        });
    }
}
