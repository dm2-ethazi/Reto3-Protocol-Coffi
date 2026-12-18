package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.config.AppConfig;
import com.dm2.anuario.desktop.i18n.I18n;
import com.dm2.anuario.desktop.model.Character;
import com.dm2.anuario.desktop.model.Usuario;
import com.fasterxml.jackson.databind.ObjectMapper;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.stage.Stage;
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
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pruebas TestFX de la fila protegida de {@link UsuariosController}. */
@ExtendWith(ApplicationExtension.class)
final class UsuariosProtegidoTest {

    private static final List<String> ACCIONES = List.of(
            "#passwordButton", "#roleButton", "#stateButton", "#sessionsButton", "#deleteButton");

    @TempDir
    Path tempDir;

    private FakeApiServer server;
    private I18n i18n;

    @Start
    void start(Stage stage) throws Exception {
        Fonts.load();
        server = new FakeApiServer();
        server.on("GET /api/v1/auth/users", exchange -> FakeApiServer.json(exchange, 200, """
                [
                  {"usuario":"director","rol":"admin","activo":true,"protegido":true},
                  {"usuario":"ana","rol":"basico","activo":true,"protegido":false},
                  {"usuario":"antiguo","rol":"admin","activo":true}
                ]
                """));
        server.on("PATCH /api/v1/auth/users/ana", exchange -> FakeApiServer.json(exchange, 403,
                "{\"code\":\"USER_PROTECTED\",\"message\":\"cuenta protegida\"}"));
        AppConfig config = server.newConfig(tempDir);
        config.token("tok");
        i18n = new I18n("es");
        ApiClient api = server.newClient(config);
        Navigator nav = new Navigator() {
            @Override public void show(Destination destination) {}
            @Override public void showFicha(String slug) {}
            @Override public void showEditor(Character character) {}
            @Override public void back() {}
            @Override public void reloadI18n() {}
            @Override public void themeChanged() {}
            @Override public void logout() {}
        };
        ViewLoader.Loaded loaded = new ViewLoader(api, i18n, config, nav).load("usuarios.fxml");
        Scene scene = new Scene(loaded.root(), 1000, 680);
        Theme.apply(scene, "light");
        stage.setScene(scene);
        stage.show();
        ((UsuariosController) loaded.controller()).onShown(Route.usuarios());
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void camposAusentesSeTomanComoNoProtegidos() throws Exception {
        var mapper = new ObjectMapper();
        assertTrue(Usuario.from(mapper.readTree("{\"usuario\":\"d\",\"protegido\":true}")).protegido());
        assertFalse(Usuario.from(mapper.readTree("{\"usuario\":\"d\"}")).protegido());
        assertFalse(new Usuario("d", "admin", true).protegido());
    }

    @Test
    void laFilaProtegidaMuestraCandadoYTextoYBloqueaLasAcciones(FxRobot robot) throws Exception {
        @SuppressWarnings("unchecked")
        ListView<Usuario> list = robot.lookup("#usersList").queryAs(ListView.class);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> list.getItems().size() == 3);
        Label nota = robot.lookup("#protectedLabel").queryAs(Label.class);
        assertFalse(nota.isVisible());
        ACCIONES.forEach(id -> assertFalse(robot.lookup(id).queryAs(Button.class).isDisabled()));

        robot.interact(() -> list.getSelectionModel().select(0));
        WaitForAsyncUtils.waitForFxEvents();

        ListCell<?> fila = filaDe(robot, "director");
        assertTrue(fila.getText().contains(i18n.t("usuarios.protegido")), fila.getText());
        assertNotNull(fila.getGraphic(), "la fila lleva candado");
        assertTrue(fila.getAccessibleText().contains(i18n.t("usuarios.protegido")));
        assertTrue(nota.isVisible() && nota.isManaged());
        assertEquals(i18n.t("usuarios.protegidoNote"), nota.getText());
        for (String id : ACCIONES) {
            Button boton = robot.lookup(id).queryAs(Button.class);
            assertTrue(boton.isDisabled(), id);
            assertEquals(i18n.t("usuarios.protegidoNote"), boton.getAccessibleHelp(), id);
        }

        robot.interact(() -> list.getSelectionModel().select(1));
        WaitForAsyncUtils.waitForFxEvents();
        assertFalse(nota.isVisible());
        ACCIONES.forEach(id -> {
            Button boton = robot.lookup(id).queryAs(Button.class);
            assertFalse(boton.isDisabled(), id);
            assertNull(boton.getAccessibleHelp(), id);
        });
        ListCell<?> normal = filaDe(robot, "ana");
        assertFalse(normal.getText().contains(i18n.t("usuarios.protegido")));
        assertNull(normal.getGraphic());
        ListCell<?> antigua = filaDe(robot, "antiguo");
        assertFalse(antigua.getText().contains(i18n.t("usuarios.protegido")));
    }

    @Test
    void siElServidorRespondeUserProtectedMuestraUnMensajeClaro(FxRobot robot) throws Exception {
        @SuppressWarnings("unchecked")
        ListView<Usuario> list = robot.lookup("#usersList").queryAs(ListView.class);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> list.getItems().size() == 3);
        robot.interact(() -> list.getSelectionModel().select(1));

        robot.clickOn("#stateButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(i18n.t("action.confirm")).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        robot.clickOn(i18n.t("action.confirm"));

        String esperado = i18n.t("error.USER_PROTECTED");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(esperado).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        assertTrue(robot.lookup(esperado).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        robot.clickOn(i18n.t("action.close"));
    }

    /** Celda que muestra la cuenta con ese nombre. */
    private static ListCell<?> filaDe(FxRobot robot, String nombre) {
        return robot.lookup(".list-cell").queryAllAs(ListCell.class).stream()
                .filter(c -> c.getText() != null && c.getText().startsWith(nombre))
                .findFirst().orElseThrow();
    }
}
