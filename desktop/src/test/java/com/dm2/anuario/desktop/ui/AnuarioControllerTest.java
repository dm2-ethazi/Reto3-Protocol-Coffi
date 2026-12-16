package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.config.AppConfig;
import com.dm2.anuario.desktop.i18n.I18n;
import com.dm2.anuario.desktop.model.Character;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.VBox;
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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Pruebas TestFX de {@link AnuarioController} con API simulada. */
@ExtendWith(ApplicationExtension.class)
final class AnuarioControllerTest {

    @TempDir
    Path tempDir;

    private FakeApiServer server;
    private I18n i18n;
    private AnuarioController controller;
    private final AtomicReference<String> openedFicha = new AtomicReference<>();
    private final AtomicReference<Character> openedEditor = new AtomicReference<>();
    private final AtomicReference<String> lastQuery = new AtomicReference<>("");

    @Start
    void start(Stage stage) throws Exception {
        Fonts.load();
        server = new FakeApiServer();
        server.on("GET /api/v1/houses", exchange -> FakeApiServer.json(exchange, 200, """
                [
                  {"nombre":"Gryffindor","personajes":2},
                  {"nombre":"Slytherin","personajes":1}
                ]
                """));
        server.on("GET /api/v1/characters", exchange -> {
            String query = exchange.getRequestURI().getRawQuery();
            lastQuery.set(query == null ? "" : query);
            if (query != null && query.contains("q=hermione")) {
                FakeApiServer.json(exchange, 200, """
                        {
                          "items":[
                            {"slug":"hermione-granger","nombre":"Hermione Granger","casa":"Gryffindor","rol":"alumnado","especie":"Human","genero":"Female","patronus":"Otter","actualizado_en":"2026-03-20T10:00:00Z"}
                          ],
                          "page":1,"size":25,"total":1
                        }
                        """);
                return;
            }
            if (query != null && query.contains("page=2")) {
                FakeApiServer.json(exchange, 200, """
                        {
                          "items":[
                            {"slug":"draco-malfoy","nombre":"Draco Malfoy","casa":"Slytherin","rol":"alumnado","especie":"Human","genero":"Male","actualizado_en":"2026-03-21T10:00:00Z"}
                          ],
                          "page":2,"size":25,"total":26
                        }
                        """);
                return;
            }
            FakeApiServer.json(exchange, 200, """
                    {
                      "items":[
                        {"slug":"harry-potter","nombre":"Harry Potter","casa":"Gryffindor","rol":"alumnado","especie":"Human","genero":"Male","patronus":"Stag","actualizado_en":"2026-03-20T10:00:00Z"},
                        {"slug":"dobby","nombre":"Dobby","casa":"","rol":"resto","especie":"House-elf","genero":"","patronus":"","actualizado_en":"2026-03-19T10:00:00Z"}
                      ],
                      "page":1,"size":25,"total":26
                    }
                    """);
        });

        AppConfig config = server.newConfig(tempDir);
        config.token("tok");
        i18n = new I18n("es");
        ApiClient api = server.newClient(config);

        Navigator nav = new Navigator() {
            @Override public void show(Destination destination) {}
            @Override public void showFicha(String slug) { openedFicha.set(slug); }
            @Override public void showEditor(Character character) { openedEditor.set(character); }
            @Override public void back() {}
            @Override public void reloadI18n() {}
            @Override public void themeChanged() {}
            @Override public void logout() {}
        };

        ViewLoader.Loaded loaded = new ViewLoader(api, i18n, config, nav).load("anuario.fxml");
        controller = (AnuarioController) loaded.controller();
        Scene scene = new Scene(loaded.root(), 1100, 720);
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
    void queuedRequestKeepsTheSearchThatWasAskedFor(FxRobot robot) throws Exception {
        @SuppressWarnings("unchecked")
        TableView<Character> table = robot.lookup("#table").queryAs(TableView.class);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> table.getItems().size() == 2);
        TextField searchField = robot.lookup("#searchField").queryAs(TextField.class);
        Button searchButton = robot.lookup("#searchButton").queryAs(Button.class);

        // Con los cuatro hilos ocupados, la búsqueda se queda en cola.
        var release = new java.util.concurrent.CountDownLatch(1);
        robot.interact(() -> {
            for (int n = 0; n < 4; n++) {
                Async.run(() -> release.await(10, TimeUnit.SECONDS), done -> { }, error -> { });
            }
            searchField.setText("hermione");
            searchButton.fire();
            searchField.setText("otra cosa");
        });
        release.countDown();

        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> lastQuery.get().contains("q=hermione"));
    }

    @Test
    void loadsTableSearchesFiltersLocallyPaginatesAndNavigates(FxRobot robot) throws Exception {
        @SuppressWarnings("unchecked")
        TableView<Character> table = robot.lookup("#table").queryAs(TableView.class);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> table.getItems().size() == 2);

        Label totalLabel = robot.lookup("#totalLabel").queryAs(Label.class);
        assertEquals(i18n.t("anuario.total", 26L), totalLabel.getText());

        // Búsqueda
        TextField searchField = robot.lookup("#searchField").queryAs(TextField.class);
        robot.interact(() -> searchField.setText("hermione"));
        robot.clickOn("#searchButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> table.getItems().size() == 1 && "hermione-granger".equals(table.getItems().getFirst().slug));

        // Borrar búsqueda
        robot.clickOn("#clearSearchButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> table.getItems().size() == 2);

        // Paginación siguiente y anterior
        robot.clickOn("#nextButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> table.getItems().size() == 1 && "draco-malfoy".equals(table.getItems().getFirst().slug));
        robot.clickOn("#prevButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> table.getItems().size() == 2);

        // Filtro local por "Sin casa"
        VBox houseIndex = robot.lookup("#houseIndex").queryAs(VBox.class);
        ToggleButton noHouseBtn = (ToggleButton) houseIndex.getChildren().getLast();
        robot.clickOn(noHouseBtn);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> table.getItems().size() == 1 && "dobby".equals(table.getItems().getFirst().slug));

        // Volver a "Todas"
        ToggleButton allBtn = (ToggleButton) houseIndex.getChildren().getFirst();
        robot.clickOn(allBtn);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> table.getItems().size() == 2);

        // Ordenar por columna local con 1 fila (nota: con >1 fila TableColumn.setComparator(null) lanzaría NPE en DEFAULT_SORT_POLICY)
        robot.interact(() -> searchField.setText("hermione"));
        robot.clickOn("#searchButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> table.getItems().size() == 1 && "hermione-granger".equals(table.getItems().getFirst().slug));

        robot.interact(() -> {
            table.getSortOrder().setAll(table.getColumns().get(1));
        });
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> !table.getItems().isEmpty());
        robot.interact(() -> table.getSortOrder().clear());

        robot.clickOn("#clearSearchButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> table.getItems().size() == 2);

        // Abrir ficha con Enter y editor con selección / nuevo
        robot.interact(() -> {
            table.getSelectionModel().clearAndSelect(0);
            table.requestFocus();
        });
        robot.press(KeyCode.ENTER).release(KeyCode.ENTER);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> openedFicha.get() != null);

        robot.interact(() -> controller.editSelected());
        assertNotNull(openedEditor.get());

        robot.clickOn("#newButton");
        assertNull(openedEditor.get());

        // Cambio de tamaño de página y recarga
        @SuppressWarnings("unchecked")
        ComboBox<Integer> sizeBox = robot.lookup("#sizeBox").queryAs(ComboBox.class);
        robot.interact(() -> sizeBox.setValue(50));
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> lastQuery.get().contains("size=50"));

        robot.clickOn("#refreshButton");
        WaitForAsyncUtils.waitForFxEvents();
    }

    @Test
    void serverErrorShowsCodeAndRequestIdInsteadOfOffline(FxRobot robot) throws Exception {
        server.on("GET /api/v1/characters", exchange -> FakeApiServer.json(exchange, 500,
                "{\"code\":\"INTERNAL_ERROR\",\"message\":\"Error interno\",\"request_id\":\"req-500\"}"));
        TableView<?> table = robot.lookup("#table").queryAs(TableView.class);
        robot.interact(() -> controller.refresh());
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> table.getPlaceholder() instanceof Aviso);

        var texts = ((Aviso) table.getPlaceholder()).getChildren().stream()
                .filter(node -> node instanceof javafx.scene.control.Label)
                .map(node -> ((javafx.scene.control.Label) node).getText())
                .collect(java.util.stream.Collectors.joining());
        assertTrue(texts.contains("INTERNAL_ERROR"), texts);
        assertTrue(texts.contains("Error interno"), texts);
        assertTrue(texts.contains("req-500"), texts);
        assertFalse(texts.contains(i18n.t("status.offline")), texts);

        // Sin respuesta, y solo entonces, la tabla dice «Sin conexión».
        server.close();
        robot.interact(() -> controller.refresh());
        WaitForAsyncUtils.waitFor(10, TimeUnit.SECONDS, () -> table.getPlaceholder()
                instanceof javafx.scene.control.Label label
                && label.getText().equals(i18n.t("status.offline")));
    }

    @Test
    void staticNormalizersForGenderAndPatronus() {
        assertEquals("female", AnuarioController.genderKey("Female (likely)"));
        assertEquals("male", AnuarioController.genderKey("At least one male"));
        assertNotEquals("female", AnuarioController.genderKey("Unknown"));
        assertNotEquals("male", AnuarioController.genderKey(null));

        assertEquals("stag", AnuarioController.patronusKey("Stag (1994)"));
        assertEquals("terrier", AnuarioController.patronusKey("Jack Russell terrier"));
        assertEquals("doe", AnuarioController.patronusKey("Doe / Hind"));
        assertNull(AnuarioController.patronusKey("Stag or Otter"));
        assertNull(AnuarioController.patronusKey("   "));
    }
}
