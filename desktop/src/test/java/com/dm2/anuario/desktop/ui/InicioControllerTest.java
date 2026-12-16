package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.config.AppConfig;
import com.dm2.anuario.desktop.i18n.I18n;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.testfx.api.FxRobot;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.Start;
import org.testfx.util.WaitForAsyncUtils;

import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/** Pruebas TestFX de la portada ({@link InicioController}). */
@ExtendWith(ApplicationExtension.class)
final class InicioControllerTest {

    @TempDir
    Path tempDir;

    private FakeApiServer server;
    private AppConfig config;
    private I18n i18n;
    private InicioController controller;
    private final AtomicBoolean loggedIn = new AtomicBoolean();
    private final AtomicBoolean settingsOpened = new AtomicBoolean();

    @Start
    void start(Stage stage) throws Exception {
        Fonts.load();
        server = new FakeApiServer();
        server.on("POST /api/v1/auth/token", exchange -> {
            String body = FakeApiServer.body(exchange);
            if (body.contains("\"harry\"") && body.contains("\"secreto\"")) {
                FakeApiServer.json(exchange, 200,
                        "{\"token\":\"tok-harry\",\"cliente\":\"harry\",\"rol\":\"admin\"}");
            } else {
                FakeApiServer.json(exchange, 401,
                        "{\"code\":\"UNAUTHORIZED\",\"message\":\"Credenciales inválidas\"}");
            }
        });
        config = server.newConfig(tempDir);
        i18n = new I18n("es");
        ApiClient api = server.newClient(config);

        ViewLoader.Loaded loaded = new ViewLoader(api, i18n, config, null).load("inicio.fxml");
        controller = (InicioController) loaded.controller();
        controller.setOnLogin(() -> loggedIn.set(true));
        controller.setOnSettings(() -> settingsOpened.set(true));

        Scene scene = new Scene(loaded.root(), 1024, 700);
        Theme.apply(scene, "light");
        stage.setScene(scene);
        stage.show();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void emptySubmitShowsValidationErrorAndSettingsCallbackWorks(FxRobot robot) {
        robot.interact(controller::focusInitial);
        robot.clickOn("#loginButton");

        Label errorLabel = robot.lookup("#errorLabel").queryAs(Label.class);
        assertTrue(errorLabel.isVisible());
        assertEquals(i18n.t("login.error"), errorLabel.getText());
        assertFalse(loggedIn.get());

        robot.clickOn("#settingsButton");
        assertTrue(settingsOpened.get());
    }

    @Test
    void revealPasswordUnauthorizedAndSuccessfulLogin(FxRobot robot) throws Exception {
        TextField userField = robot.lookup("#userField").queryAs(TextField.class);
        PasswordField passwordField = robot.lookup("#passwordField").queryAs(PasswordField.class);
        TextField passwordVisible = robot.lookup("#passwordVisible").queryAs(TextField.class);

        robot.interact(() -> {
            userField.setText("harry");
            passwordField.setText("mal");
        });
        robot.clickOn("#revealButton");
        assertTrue(passwordVisible.isVisible());
        assertEquals("mal", passwordVisible.getText());

        robot.clickOn("#loginButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> {
            Label errorLabel = robot.lookup("#errorLabel").queryAs(Label.class);
            return errorLabel.isVisible() && i18n.error("UNAUTHORIZED").equals(errorLabel.getText());
        });
        assertFalse(loggedIn.get());

        robot.interact(() -> passwordVisible.setText("secreto"));
        robot.clickOn("#loginButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, loggedIn::get);

        assertEquals("tok-harry", config.token());
        assertEquals("harry", config.usuario());
        assertEquals("admin", config.rol());
    }
}
