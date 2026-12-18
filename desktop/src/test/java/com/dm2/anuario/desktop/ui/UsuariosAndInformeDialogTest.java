package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.config.AppConfig;
import com.dm2.anuario.desktop.i18n.I18n;
import com.dm2.anuario.desktop.model.Character;
import com.dm2.anuario.desktop.model.Usuario;
import javafx.scene.Scene;
import javafx.scene.control.ListView;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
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
import org.testfx.util.NodeQueryUtils;
import org.testfx.util.WaitForAsyncUtils;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/** Pruebas TestFX de {@link UsuariosController} y {@link InformeDialog}. */
@ExtendWith(ApplicationExtension.class)
final class UsuariosAndInformeDialogTest {

    @TempDir
    Path tempDir;

    private FakeApiServer server;
    private I18n i18n;
    private ApiClient api;
    private UsuariosController controller;
    private Stage stage;
    private final AtomicBoolean userCreated = new AtomicBoolean();
    private final AtomicBoolean userDeleted = new AtomicBoolean();

    @Start
    void start(Stage stage) throws Exception {
        Fonts.load();
        this.stage = stage;
        server = new FakeApiServer();
        server.on("GET /api/v1/auth/users", exchange -> FakeApiServer.json(exchange, 200, """
                [
                  {"usuario":"albus","rol":"admin","activo":true},
                  {"usuario":"filch","rol":"basico","activo":false}
                ]
                """));
        server.on("POST /api/v1/auth/users", exchange -> {
            userCreated.set(true);
            FakeApiServer.json(exchange, 201, "{\"usuario\":\"ron\"}");
        });
        server.on("PATCH /api/v1/auth/users/filch", exchange ->
                FakeApiServer.json(exchange, 200, "{\"usuario\":\"filch\"}"));
        server.on("DELETE /api/v1/auth/users/filch/sessions", exchange ->
                exchange.sendResponseHeaders(204, -1));
        server.on("DELETE /api/v1/auth/users/filch", exchange -> {
            userDeleted.set(true);
            FakeApiServer.respond(exchange, 204, "application/json", new byte[0]);
        });
        server.on("GET /api/v1/characters", exchange -> FakeApiServer.json(exchange, 200, """
                {
                  "items":[
                    {"slug":"harry-potter","nombre":"Harry Potter","casa":"Gryffindor","rol":"alumnado","patronus":"Stag"}
                  ],
                  "page":1,"size":100,"total":1
                }
                """));
        server.on("GET /api/v1/characters/harry-potter", exchange -> FakeApiServer.json(exchange, 200,
                "{\"slug\":\"harry-potter\",\"nombre\":\"Harry Potter\",\"casa\":\"Gryffindor\",\"rol\":\"alumnado\"}"));

        AppConfig config = server.newConfig(tempDir);
        config.token("tok");
        i18n = new I18n("es");
        api = server.newClient(config);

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
        controller = (UsuariosController) loaded.controller();
        Scene scene = new Scene(loaded.root(), 1000, 680);
        Theme.apply(scene, "light");
        stage.setScene(scene);
        stage.show();
        controller.onShown(Route.usuarios());
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void managesUsersAndOpensInformeDialog(FxRobot robot) throws Exception {
        @SuppressWarnings("unchecked")
        ListView<Usuario> list = robot.lookup("#usersList").queryAs(ListView.class);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> list.getItems().size() == 2);

        // Sin selección avisa
        robot.clickOn("#passwordButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(i18n.t("action.close")).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        robot.clickOn(i18n.t("action.close"));

        // Alta de usuario
        robot.clickOn("#newButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(i18n.t("action.save")).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        TextField userInput = robot.lookup(".dialog-pane .text-field").queryAs(TextField.class);
        PasswordField pwInput = robot.lookup(".dialog-pane .password-field").queryAs(PasswordField.class);
        robot.interact(() -> {
            userInput.setText("ron");
            pwInput.setText("chudley");
        });
        robot.clickOn(i18n.t("action.save"));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> userCreated.get() && robot.lookup(i18n.t("action.close")).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        robot.clickOn(i18n.t("action.close"));

        // Seleccionar filch y cambiar estado, contraseña, cerrar sesiones, borrar
        robot.interact(() -> list.getSelectionModel().select(1));

        robot.clickOn("#stateButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(i18n.t("action.confirm")).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        robot.clickOn(i18n.t("action.confirm"));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(i18n.t("action.close")).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        robot.clickOn(i18n.t("action.close"));

        robot.clickOn("#passwordButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(i18n.t("action.confirm")).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        robot.clickOn(i18n.t("action.confirm"));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(".confirm-body .password-field").match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        PasswordField newPw = robot.lookup(".confirm-body .password-field").queryAs(PasswordField.class);
        robot.interact(() -> newPw.setText("nueva123"));
        robot.clickOn(i18n.t("action.save"));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(i18n.t("action.close")).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        robot.clickOn(i18n.t("action.close"));

        robot.clickOn("#sessionsButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(i18n.t("action.confirm")).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        robot.clickOn(i18n.t("action.confirm"));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(i18n.t("action.close")).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        robot.clickOn(i18n.t("action.close"));

        robot.clickOn("#deleteButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(i18n.t("action.confirm")).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        robot.clickOn(i18n.t("action.confirm"));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, userDeleted::get);

        // InformeDialog: abrir, marcar todo y lanzar vista previa
        robot.interact(() -> InformeDialog.show(i18n, stage, api, List.of()));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(InformePdf.t(i18n, "pdf.all")).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        clickCuandoSeVea(robot, InformePdf.t(i18n, "pdf.none"));
        clickCuandoSeVea(robot, InformePdf.t(i18n, "pdf.all"));
        clickCuandoSeVea(robot, InformePdf.t(i18n, "pdf.preview"));

        // Espera a que se abra VistaPreviaInforme y la cierra con Escape
        WaitForAsyncUtils.waitFor(10, TimeUnit.SECONDS,
                () -> Window.getWindows().stream()
                        .filter(w -> w instanceof Stage s && s != stage && s.isShowing()
                                && s.getTitle() != null && s.getTitle().contains(InformePdf.t(i18n, "pdf.preview")))
                        .findFirst().isPresent());
        Stage preview = Window.getWindows().stream()
                .filter(w -> w instanceof Stage s && s != stage && s.isShowing()
                        && s.getTitle() != null && s.getTitle().contains(InformePdf.t(i18n, "pdf.preview")))
                .map(Stage.class::cast)
                .findFirst()
                .orElseThrow();
        robot.interact(preview::close);
    }

    /** Espera a que el control esté colocado dentro de su ventana: existir no basta para pulsarlo. */
    private static void clickCuandoSeVea(FxRobot robot, String texto) throws Exception {
        WaitForAsyncUtils.waitFor(10, TimeUnit.SECONDS,
                () -> robot.lookup(texto).queryAll().stream().anyMatch(n -> {
                    Scene scene = n.getScene();
                    return scene != null && NodeQueryUtils.isVisible().test(n)
                            && n.localToScene(n.getBoundsInLocal()).intersects(0, 0, scene.getWidth(), scene.getHeight());
                }));
        robot.clickOn(texto);
    }
}
