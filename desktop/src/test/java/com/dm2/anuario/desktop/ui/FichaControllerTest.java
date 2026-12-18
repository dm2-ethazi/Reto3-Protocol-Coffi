package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.config.AppConfig;
import com.dm2.anuario.desktop.i18n.I18n;
import com.dm2.anuario.desktop.model.Character;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.Slider;
import javafx.scene.control.TextArea;
import javafx.scene.media.MediaView;
import javafx.scene.image.ImageView;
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

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Pruebas TestFX de {@link FichaController}. */
@ExtendWith(ApplicationExtension.class)
final class FichaControllerTest {

    @TempDir
    Path tempDir;

    private FakeApiServer server;
    private I18n i18n;
    private FichaController controller;
    private final AtomicReference<Destination> navigated = new AtomicReference<>();
    private final AtomicReference<Character> editedChar = new AtomicReference<>();
    private final AtomicBoolean deleted = new AtomicBoolean();
    private final AtomicReference<String> updatedReview = new AtomicReference<>();
    private final AtomicReference<String> restoreBody = new AtomicReference<>();

    @Start
    void start(Stage stage) throws Exception {
        Fonts.load();
        BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        var g = img.createGraphics();
        g.setColor(Color.GREEN);
        g.fillRect(0, 0, 16, 16);
        g.dispose();
        ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
        ImageIO.write(img, "png", pngOut);
        byte[] pngBytes = pngOut.toByteArray();

        server = new FakeApiServer();
        server.on("GET /api/v1/characters/harry-potter", exchange -> FakeApiServer.json(exchange, 200, """
                {
                  "slug": "harry-potter",
                  "import_id": "00000000-0000-4000-8000-000000000001",
                  "nombre": "Harry Potter",
                  "nombre_original": "Harry James Potter",
                  "casa": "Gryffindor",
                  "rol": "alumnado",
                  "especie": "Human",
                  "genero": "Male",
                  "patronus": "Stag",
                  "alias": ["Elegido"],
                  "varitas": ["Acebo · Fénix · 28 cm"],
                  "ubicacion": {"latitud": 51.5, "longitud": -0.1, "nombre_lugar": "Londres", "muggle": true},
                  "descripcion": "Estudiante de Hogwarts.",
                  "actualizado_en": "2026-03-20T10:00:00Z",
                  "retrato_ref": "media/harry.png",
                  "campos_editados": ["nombre", "casa", "especie"]
                }
                """));
        server.on("GET /api/v1/sources/xml/characters/harry-potter", exchange -> FakeApiServer.text(exchange, 200,
                "application/xml",
                "<personaje><nacimiento>1980-07-31</nacimiento><muerte/>"
                        + "<familia><f>James</f></familia><puestos><p>Buscador</p></puestos>"
                        + "<titulos><t>Elegido</t></titulos><resena>Reseña inicial</resena></personaje>"));
        server.on("GET /api/v1/characters/harry-potter/media/retrato", exchange ->
                FakeApiServer.respond(exchange, 200, "image/png", pngBytes));
        server.on("PUT /api/v1/sources/xml/characters/harry-potter", exchange -> {
            updatedReview.set(FakeApiServer.body(exchange));
            FakeApiServer.json(exchange, 200, "{\"ok\":true}");
        });
        server.on("POST /api/v1/characters/harry-potter/restore-source", exchange -> {
            restoreBody.set(FakeApiServer.body(exchange));
            FakeApiServer.json(exchange, 200,
                    "{\"restaurados\":{\"postgres\":[\"nombre\",\"casa\",\"especie\"],\"xml\":[]},\"omitidos\":[]}");
        });
        server.on("DELETE /api/v1/characters/harry-potter", exchange -> {
            deleted.set(true);
            FakeApiServer.respond(exchange, 204, "application/json", new byte[0]);
        });

        AppConfig config = server.newConfig(tempDir);
        config.token("tok");
        i18n = new I18n("es");
        ApiClient api = server.newClient(config);

        Navigator nav = new Navigator() {
            @Override public void show(Destination destination) { navigated.set(destination); }
            @Override public void showFicha(String slug) {}
            @Override public void showEditor(Character character) { editedChar.set(character); }
            @Override public void back() { navigated.set(Destination.ANUARIO); }
            @Override public void reloadI18n() {}
            @Override public void themeChanged() {}
            @Override public void logout() {}
        };

        ViewLoader.Loaded loaded = new ViewLoader(api, i18n, config, nav).load("ficha.fxml");
        controller = (FichaController) loaded.controller();
        Scene scene = new Scene(loaded.root(), 1060, 740);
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

    /** La recarga fallida conserva incluso la misma instancia de imagen. */
    @Test
    void failedPortraitRefreshKeepsImageAndRetriesOnce(FxRobot robot) throws Exception {
        ImageView portrait = robot.lookup("#portrait").queryAs(ImageView.class);
        robot.interact(() -> controller.onShown(Route.ficha("harry-potter")));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> portrait.getImage() != null);
        var original = portrait.getImage();
        AtomicInteger attempts = new AtomicInteger();
        server.on("GET /api/v1/characters/harry-potter/media/retrato", exchange -> {
            attempts.incrementAndGet();
            FakeApiServer.json(exchange, 503, "{}");
        });
        robot.interact(controller::refresh);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> attempts.get() == 2);
        WaitForAsyncUtils.waitForFxEvents();
        assertSame(original, portrait.getImage());
        assertTrue(portrait.isVisible());
    }

    /** Al cambiar de ruta los dos huecos pasan inmediatamente al estado de carga. */
    @Test
    void switchingClearsPortraitBeforeResponse(FxRobot robot) throws Exception {
        ImageView portrait = robot.lookup("#portrait").queryAs(ImageView.class);
        robot.interact(() -> controller.onShown(Route.ficha("harry-potter")));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> portrait.getImage() != null);
        server.on("GET /api/v1/characters/ana", exchange -> FakeApiServer.json(exchange, 200,
                "{\"slug\":\"ana\"}"));
        robot.interact(() -> {
            controller.onShown(Route.ficha("ana"));
            assertNull(portrait.getImage());
            for (String id : List.of("#portraitEmpty", "#videoEmptyLabel")) {
                Label label = (Label) portrait.getScene().lookup(id);
                assertTrue(label.isVisible());
                assertInstanceOf(ProgressIndicator.class, label.getGraphic());
                assertEquals(label.getText(), label.getAccessibleText());
            }
        });
        Label empty = robot.lookup("#portraitEmpty").queryAs(Label.class);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> i18n.t("ficha.noPortrait").equals(empty.getText()));
        assertNull(portrait.getImage());
    }

    /** Un fallo de descarga ofrece otro intento en vez de indicar que falta el vídeo. */
    @Test
    void videoErrorAllowsRetry(FxRobot robot) throws Exception {
        AtomicInteger attempts = new AtomicInteger();
        server.on("GET /api/v1/characters/ana", exchange -> FakeApiServer.json(exchange, 200,
                "{\"slug\":\"ana\",\"video_ref\":\"v.mp4\"}"));
        server.on("GET /api/v1/characters/ana/media/video", exchange -> {
            attempts.incrementAndGet();
            FakeApiServer.json(exchange, 404, "{}");
        });
        Button retry = robot.lookup("#retryVideoButton").queryAs(Button.class);
        robot.interact(() -> controller.onShown(Route.ficha("ana")));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, retry::isVisible);
        assertEquals(i18n.t("ficha.videoError"), robot.lookup("#videoEmptyLabel").queryAs(Label.class).getText());
        robot.interact(retry::fire);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> attempts.get() == 2 && retry.isVisible());
    }

    /** Al reincorporar la misma vista se vuelven a pedir ambos medios. */
    @Test
    void reattachingSceneReloadsBothMedia(FxRobot robot) throws Exception {
        AtomicInteger portraits = new AtomicInteger();
        AtomicInteger videos = new AtomicInteger();
        String route = "GET /api/v1/characters/ana";
        server.on(route, exchange -> FakeApiServer.json(exchange, 200,
                "{\"slug\":\"ana\",\"video_ref\":\"v.mp4\",\"retrato_ref\":\"p.jpg\"}"));
        server.on(route + "/media/retrato", exchange -> {
            portraits.incrementAndGet();
            FakeApiServer.json(exchange, 404, "{}");
        });
        server.on(route + "/media/video", exchange -> {
            videos.incrementAndGet();
            FakeApiServer.json(exchange, 404, "{}");
        });
        robot.interact(() -> controller.onShown(Route.ficha("ana")));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> portraits.get() == 1 && videos.get() == 1);
        Scene scene = robot.lookup("#portrait").query().getScene();
        robot.interact(() -> {
            var root = scene.getRoot();
            scene.setRoot(new javafx.scene.layout.StackPane());
            scene.setRoot(root);
        });
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> portraits.get() == 2 && videos.get() == 2);
    }

    /** Monocle no decodifica vídeo. La vista se traslada sin reasignar su reproductor. */
    @Test
    void fullscreenReturnsSameViewWithoutChangingPlayer(FxRobot robot) {
        MediaView view = robot.lookup("#videoView").queryAs(MediaView.class);
        var parent = view.getParent();
        AtomicInteger changes = new AtomicInteger();
        AtomicInteger closed = new AtomicInteger();
        robot.interact(() -> {
            view.mediaPlayerProperty().addListener(obs -> changes.incrementAndGet());
            for (int i = 0; i < 10; i++) {
                controller.showFullscreen(new Slider(), new Label(), closed::incrementAndGet);
                assertNotSame(parent, view.getParent());
                ((Button) view.getScene().lookup("#fullscreenClose")).fire();
                assertSame(parent, view.getParent());
            }
        });
        assertEquals(10, closed.get());
        assertEquals(0, changes.get());
    }

    @Test
    void failedRefreshKeepsDataAndActions(FxRobot robot) throws Exception {
        robot.interact(() -> controller.onShown(Route.ficha("harry-potter")));
        Label nameLabel = robot.lookup("#nameLabel").queryAs(Label.class);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> "Harry Potter".equals(nameLabel.getText()));

        server.on("GET /api/v1/characters/harry-potter", exchange ->
                FakeApiServer.json(exchange, 500, "{\"code\":\"UNKNOWN\"}"));
        robot.interact(() -> controller.refresh());
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(i18n.t("action.close")).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        robot.clickOn(i18n.t("action.close"));

        assertEquals("Harry Potter", nameLabel.getText());
        for (String id : List.of("#editButton", "#deleteButton", "#reviewButton", "#reportButton")) {
            assertFalse(robot.lookup(id).queryAs(Button.class).isDisabled(), id);
        }
    }

    @Test
    void videoArrivingAfterLeavingIsDiscardedWithItsTemporaryFile(FxRobot robot) throws Exception {
        var requested = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        server.on("GET /api/v1/characters/harry-potter", exchange -> FakeApiServer.json(exchange, 200,
                "{\"slug\":\"harry-potter\",\"nombre\":\"Harry Potter\",\"video_ref\":\"media/h.mp4\"}"));
        server.on("GET /api/v1/characters/harry-potter/media/video", exchange -> {
            requested.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            FakeApiServer.respond(exchange, 200, "video/mp4", new byte[]{1, 2, 3});
        });
        long before = temporaryVideos();
        robot.interact(() -> controller.onShown(Route.ficha("harry-potter")));
        assertTrue(requested.await(5, TimeUnit.SECONDS));
        Scene scene = robot.lookup("#nameLabel").query().getScene();
        robot.interact(() -> scene.setRoot(new javafx.scene.layout.StackPane()));
        release.countDown();

        Thread.sleep(1000);
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals(before, temporaryVideos());
    }

    private static long temporaryVideos() throws java.io.IOException {
        try (var files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.filter(file -> file.getFileName().toString().startsWith("anuario-video-")).count();
        }
    }

    @Test
    void loadsPortraitXmlDocumentRestoresEditsReviewAndDeletes(FxRobot robot) throws Exception {
        robot.interact(() -> controller.onShown(Route.ficha("harry-potter")));

        Label nameLabel = robot.lookup("#nameLabel").queryAs(Label.class);
        ImageView portrait = robot.lookup("#portrait").queryAs(ImageView.class);
        TextArea reviewArea = robot.lookup("#reviewArea").queryAs(TextArea.class);

        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> "Harry Potter".equals(nameLabel.getText())
                        && portrait.getImage() != null
                        && "Reseña inicial".equals(reviewArea.getText()));

        // Restaurar todos los campos editados
        robot.clickOn("#restoreAllButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(i18n.t("action.confirm")).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        robot.clickOn(i18n.t("action.confirm"));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> restoreBody.get() != null && robot.lookup(i18n.t("action.close")).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        robot.clickOn(i18n.t("action.close"));

        // Editar reseña (asegurando que el botón sea visible en el ScrollPane)
        javafx.scene.control.ScrollPane scroll = robot.lookup(".screen-scroll").queryAs(javafx.scene.control.ScrollPane.class);
        robot.interact(() -> scroll.setVvalue(1.0));
        WaitForAsyncUtils.waitForFxEvents();
        robot.clickOn("#reviewButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(i18n.t("action.save")).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        TextArea modalArea = robot.lookup(".dialog-pane .text-area").queryAs(TextArea.class);
        robot.interact(() -> modalArea.setText("Nueva reseña"));
        robot.clickOn(i18n.t("action.save"));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> updatedReview.get() != null && robot.lookup(i18n.t("action.close")).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        robot.clickOn(i18n.t("action.close"));
        assertEquals("Nueva reseña", reviewArea.getText());

        // Volver arriba del ScrollPane y editar, refrescar y borrar personaje
        robot.interact(() -> scroll.setVvalue(0.0));
        WaitForAsyncUtils.waitForFxEvents();
        robot.clickOn("#editButton");
        assertNotNull(editedChar.get());
        robot.clickOn("#refreshButton");
        WaitForAsyncUtils.waitForFxEvents();

        // Borrar personaje
        robot.clickOn("#deleteButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(i18n.t("action.confirm")).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        robot.clickOn(i18n.t("action.confirm"));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> deleted.get() && navigated.get() == Destination.ANUARIO);
    }
}
