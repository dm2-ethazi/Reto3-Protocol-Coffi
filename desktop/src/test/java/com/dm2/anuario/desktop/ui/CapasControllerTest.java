package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.config.AppConfig;
import com.dm2.anuario.desktop.i18n.I18n;
import com.dm2.anuario.desktop.model.Character;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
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
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Pruebas TestFX de {@link CapasController} y {@link ImportacionView}. */
@ExtendWith(ApplicationExtension.class)
final class CapasControllerTest {

    @TempDir
    Path tempDir;

    private FakeApiServer server;
    private I18n i18n;
    private CapasController controller;
    private final AtomicReference<Destination> navigated = new AtomicReference<>();
    private final AtomicReference<String> xmlReview = new AtomicReference<>("Reseña inicial");
    private final AtomicReference<String> lastPutBody = new AtomicReference<>();

    @Start
    void start(Stage stage) throws Exception {
        Fonts.load();
        server = new FakeApiServer();
        server.on("GET /api/v1/sources/xml/characters", exchange ->
                FakeApiServer.text(exchange, 200, "application/xml",
                        "<anuario><personaje><slug>harry-potter</slug></personaje></anuario>"));
        server.on("GET /api/v1/sources/json/characters", exchange ->
                FakeApiServer.json(exchange, 200, "[{\"slug\":\"harry-potter\"}]"));
        server.on("GET /api/v1/sources/csv/characters", exchange ->
                FakeApiServer.text(exchange, 200, "text/csv", "slug,nombre\nharry-potter,Harry Potter\n"));
        server.on("GET /api/v1/sources/xml/characters/harry-potter", exchange ->
                FakeApiServer.text(exchange, 200, "application/xml",
                        "<personaje><nacimiento>1980-07-31</nacimiento><muerte/><familia><f>James</f></familia>"
                                + "<puestos><p>Buscador</p></puestos><titulos><t>Elegido</t></titulos>"
                                + "<resena>" + xmlReview.get() + "</resena></personaje>"));
        server.on("PUT /api/v1/sources/xml/characters/harry-potter", exchange -> {
            lastPutBody.set(FakeApiServer.body(exchange));
            xmlReview.set("Reseña editada");
            FakeApiServer.json(exchange, 200, "{\"ok\":true}");
        });
        server.on("GET /api/v1/characters/harry-potter", exchange ->
                FakeApiServer.json(exchange, 200, "{\"slug\":\"harry-potter\",\"nombre\":\"Harry Potter\"}"));
        server.on("GET /api/v1/characters", exchange ->
                FakeApiServer.json(exchange, 200,
                        "{\"items\":[{\"slug\":\"harry-potter\",\"nombre\":\"Harry Potter\"}],\"page\":1,\"size\":20,\"total\":1}"));
        server.on("POST /api/v1/sources/xml/query", exchange ->
                FakeApiServer.json(exchange, 200,
                        "{\"total\":1,\"filas\":[{\"slug\":\"harry-potter\",\"nombre\":\"Harry Potter\",\"activo\":true,\"alias\":[\"Elegido\"]}]}"));
        server.on("GET /api/v1/houses", exchange ->
                FakeApiServer.json(exchange, 200, "[{\"nombre\":\"Gryffindor\",\"personajes\":12}]"));
        server.on("GET /api/v1/imports", exchange ->
                FakeApiServer.json(exchange, 200, """
                        {
                          "items": [{
                            "import_id": "imp-2026",
                            "estado": "ok",
                            "iniciada_en": "2026-03-20T10:00:00Z",
                            "terminada_en": "2026-03-20T10:02:00Z",
                            "paginas": 3,
                            "altas": 5,
                            "actualizaciones": 2,
                            "conservados_por_edicion": {"postgres": 1, "xml": 1},
                            "descartes": 0,
                            "lapidas": 0,
                            "duracion_ms": 1500
                          }]
                        }
                        """));

        AppConfig config = server.newConfig(tempDir);
        config.token("tok");
        i18n = new I18n("es");
        ApiClient api = server.newClient(config);

        Navigator nav = new Navigator() {
            @Override public void show(Destination destination) { navigated.set(destination); }
            @Override public void showFicha(String slug) {}
            @Override public void showEditor(Character character) {}
            @Override public void back() {}
            @Override public void reloadI18n() {}
            @Override public void themeChanged() {}
            @Override public void logout() {}
        };

        ViewLoader.Loaded loaded = new ViewLoader(api, i18n, config, nav).load("capas.fxml");
        controller = (CapasController) loaded.controller();
        Scene scene = new Scene(loaded.root(), 1100, 740);
        Theme.apply(scene, "light");
        stage.setScene(scene);
        stage.show();
        controller.onShown(Route.capas());
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.close();
        }
    }

    /** La capa binaria muestra el retrato y los datos del vídeo del personaje. */
    @Test
    void binaryMedia(FxRobot robot) throws Exception {
        server.on("GET /api/v1/sources/binary/characters", exchange -> FakeApiServer.json(exchange, 200, "[]"));
        server.on("GET /api/v1/sources/binary/characters/harry-potter", exchange ->
                FakeApiServer.json(exchange, 200, """
                        [{"slug":"harry-potter","tipo":"retrato","mime":"image/png","ancho":128,"alto":128},
                         {"slug":"harry-potter","tipo":"video","mime":"video/mp4","duracion_s":42,"bytes":12582912}]
                        """));
        server.on("GET /api/v1/characters/harry-potter/media/retrato", exchange -> {
            try (var stream = getClass().getResourceAsStream("/img/icon/icon-128.png")) {
                FakeApiServer.respond(exchange, 200, "image/png", stream.readAllBytes());
            }
        });
        @SuppressWarnings("unchecked")
        ComboBox<String> layer = robot.lookup("#layerBox").queryAs(ComboBox.class);
        TextField search = robot.lookup("#searchField").queryAs(TextField.class);
        robot.interact(() -> {
            layer.setValue("binary");
            search.setText("harry-potter");
            robot.lookup("#searchButton").queryButton().fire();
        });
        var portrait = robot.lookup("#portraitImage").queryAs(javafx.scene.image.ImageView.class);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> portrait.getImage() != null);
        assertTrue(robot.lookup("#videoInfo").queryAs(Label.class).getText().contains("42"));
        assertFalse(robot.lookup("#deleteVideo").queryButton().isDisabled());
        robot.interact(() -> layer.setValue("json"));
        assertFalse(robot.lookup("#mediaPane").query().isVisible());
    }

    @Test
    void failedRereadKeepsTheDraftAndOffersToReadAgain(FxRobot robot) throws Exception {
        TextArea reviewField = robot.lookup("#reviewField").queryAs(TextArea.class);
        TextField searchField = robot.lookup("#searchField").queryAs(TextField.class);
        robot.interact(() -> searchField.setText("harry-potter"));
        robot.clickOn("#searchButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> "Reseña inicial".equals(reviewField.getText()));

        var release = new java.util.concurrent.CountDownLatch(1);
        server.on("PUT /api/v1/sources/xml/characters/harry-potter", exchange -> {
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            server.on("GET /api/v1/sources/xml/characters/harry-potter", failing ->
                    FakeApiServer.json(failing, 500, "{\"code\":\"UNKNOWN\"}"));
            FakeApiServer.json(exchange, 200, "{\"ok\":true}");
        });
        robot.interact(() -> reviewField.setText("Borrador"));
        robot.clickOn("#saveButton");
        assertFalse(reviewField.isEditable(), "El formulario se congela durante el PUT");
        release.countDown();

        Button reread = robot.lookup("#rereadButton").queryAs(Button.class);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, reread::isVisible);
        assertEquals("Borrador", reviewField.getText());
        assertTrue(reviewField.isEditable());
        assertFalse(robot.lookup("#saveButton").queryAs(Button.class).isDisabled());
    }

    @Test
    void loadsLayersEditsXmlRunsQueriesAndLoadsImportReport(FxRobot robot) throws Exception {
        TextArea documentArea = robot.lookup("#documentArea").queryAs(TextArea.class);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> documentArea.getText().contains("<anuario>"));

        // Cambiar a capa JSON (muestra aviso de solo lectura)
        @SuppressWarnings("unchecked")
        ComboBox<String> layerBox = robot.lookup("#layerBox").queryAs(ComboBox.class);
        robot.interact(() -> layerBox.setValue("json"));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> documentArea.getText().contains("harry-potter"));
        Label noticeLabel = robot.lookup("#noticeLabel").queryAs(Label.class);
        assertTrue(noticeLabel.isVisible());

        // Volver a XML y buscar personaje para activar el formulario XML
        robot.interact(() -> layerBox.setValue("xml"));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> documentArea.getText().contains("<anuario>"));

        TextField searchField = robot.lookup("#searchField").queryAs(TextField.class);
        robot.interact(() -> searchField.setText("harry-potter"));
        robot.clickOn("#searchButton");

        TextArea reviewField = robot.lookup("#reviewField").queryAs(TextArea.class);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> "Reseña inicial".equals(reviewField.getText()));

        // Guardar sin cambios y luego con cambios
        robot.clickOn("#saveButton");
        robot.interact(() -> reviewField.setText("Reseña editada"));
        robot.clickOn("#saveButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> lastPutBody.get() != null && documentArea.getText().contains("Reseña editada"));

        // Copiar documento
        robot.clickOn("#copyButton");

        // Cambiar a pestaña Consultas XQuery y ejecutar Q1 y Q3
        TabPane tabs = robot.lookup(".capas-tabs").queryAs(TabPane.class);
        robot.interact(() -> tabs.getSelectionModel().select(1));
        robot.clickOn("#runButton");

        @SuppressWarnings("unchecked")
        TableView<?> resultTable = robot.lookup("#resultTable").queryAs(TableView.class);
        Label compareLabel = robot.lookup("#compareLabel").queryAs(Label.class);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> resultTable.isVisible() && resultTable.getItems().size() == 1
                        && compareLabel.isVisible());

        @SuppressWarnings("unchecked")
        ComboBox<String> queryBox = robot.lookup("#queryBox").queryAs(ComboBox.class);
        robot.interact(() -> queryBox.setValue("Q3"));
        robot.clickOn("#runButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> compareLabel.getText().contains("Gryffindor"));

        // Cambiar a pestaña Última importación y verificar carga
        robot.interact(() -> tabs.getSelectionModel().select(2));
        WaitForAsyncUtils.waitForFxEvents();
        assertTrue(robot.lookup("imp-2026").tryQuery().isEmpty(), "Al abrir no se pide el listado");
        robot.interact(() -> controller.refresh());
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup("imp-2026").match(NodeQueryUtils.isVisible()).tryQuery().isPresent());

        robot.interact(() -> controller.refresh());
        WaitForAsyncUtils.waitForFxEvents();

        robot.clickOn("#backButton");
        assertEquals(Destination.ANUARIO, navigated.get());
    }
}
