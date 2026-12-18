package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.config.AppConfig;
import com.dm2.anuario.desktop.i18n.I18n;
import com.dm2.anuario.desktop.model.Character;
import javafx.scene.Scene;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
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
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/** Pruebas TestFX de {@link EditorController}. */
@ExtendWith(ApplicationExtension.class)
final class EditorControllerTest {

    @TempDir
    Path tempDir;

    private FakeApiServer server;
    private I18n i18n;
    private EditorController controller;
    private final AtomicInteger postAttempts = new AtomicInteger();
    private final AtomicReference<String> lastPatchBody = new AtomicReference<>();
    private final AtomicReference<String> openedFicha = new AtomicReference<>();
    private final AtomicReference<Destination> navigated = new AtomicReference<>();

    @Start
    void start(Stage stage) throws Exception {
        Fonts.load();
        server = new FakeApiServer();
        server.on("GET /api/v1/houses", exchange -> FakeApiServer.json(exchange, 200,
                "[{\"nombre\":\"Gryffindor\",\"personajes\":5}]"));
        server.on("POST /api/v1/characters", exchange -> {
            String body = FakeApiServer.body(exchange);
            if (postAttempts.incrementAndGet() == 1) {
                FakeApiServer.json(exchange, 409,
                        "{\"code\":\"SLUG_ALREADY_EXISTS\",\"message\":\"Duplicado\"}");
                return;
            }
            FakeApiServer.json(exchange, 201, body);
        });
        server.on("PATCH /api/v1/characters/luna-lovegood", exchange -> {
            String body = FakeApiServer.body(exchange);
            lastPatchBody.set(body);
            FakeApiServer.json(exchange, 200, "{\"slug\":\"luna-lovegood\",\"nombre\":\"Luna Lovegood\"}");
        });

        AppConfig config = server.newConfig(tempDir);
        config.token("tok");
        i18n = new I18n("es");
        ApiClient api = server.newClient(config);

        Navigator nav = new Navigator() {
            @Override public void show(Destination destination) { navigated.set(destination); }
            @Override public void showFicha(String slug) { openedFicha.set(slug); }
            @Override public void showEditor(Character character) {}
            @Override public void back() {}
            @Override public void reloadI18n() {}
            @Override public void themeChanged() {}
            @Override public void logout() {}
        };

        ViewLoader.Loaded loaded = new ViewLoader(api, i18n, config, nav).load("editor.fxml");
        controller = (EditorController) loaded.controller();
        Scene scene = new Scene(loaded.root(), 1000, 740);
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
    void validatesCreatesShowsDuplicateSlugAndEditsOnlyChanges(FxRobot robot) throws Exception {
        robot.interact(() -> controller.onShown(Route.editor(null)));

        // Guardar vacío muestra errores de campos obligatorios
        robot.clickOn("#saveButton");
        assertTrue(robot.lookup("#nameError").queryAs(Label.class).isVisible());
        assertTrue(robot.lookup("#roleError").queryAs(Label.class).isVisible());
        assertTrue(robot.lookup("#speciesError").queryAs(Label.class).isVisible());
        assertTrue(robot.lookup("#patronusError").queryAs(Label.class).isVisible());

        TextField nameField = robot.lookup("#nameField").queryAs(TextField.class);
        @SuppressWarnings("unchecked")
        ComboBox<String> roleBox = robot.lookup("#roleBox").queryAs(ComboBox.class);
        @SuppressWarnings("unchecked")
        ComboBox<String> speciesBox = robot.lookup("#speciesBox").queryAs(ComboBox.class);
        @SuppressWarnings("unchecked")
        ComboBox<String> patronusBox = robot.lookup("#patronusBox").queryAs(ComboBox.class);
        @SuppressWarnings("unchecked")
        ComboBox<String> genderBox = robot.lookup("#genderBox").queryAs(ComboBox.class);
        @SuppressWarnings("unchecked")
        ComboBox<String> houseBox = robot.lookup("#houseBox").queryAs(ComboBox.class);
        TextField latField = robot.lookup("#latField").queryAs(TextField.class);
        TextField lonField = robot.lookup("#lonField").queryAs(TextField.class);
        TextField placeField = robot.lookup("#placeField").queryAs(TextField.class);
        TextField wandCmField = robot.lookup("#wandCmField").queryAs(TextField.class);
        Label errorLabel = robot.lookup("#errorLabel").queryAs(Label.class);

        robot.interact(() -> {
            nameField.setText("Álvaro Ñuño");
            roleBox.setValue("alumnado");
            speciesBox.setValue("Human");
            patronusBox.setValue("Stag");
            genderBox.setValue("male");
            houseBox.setValue("Gryffindor");
            latField.setText("40.4");
        });

        // Latitud sin longitud falla
        robot.clickOn("#saveButton");
        assertEquals(i18n.t("editor.error.locationPair"), errorLabel.getText());

        // Rango inválido
        robot.interact(() -> {
            latField.setText("99");
            lonField.setText("0");
        });
        robot.clickOn("#saveButton");
        assertEquals(i18n.t("editor.error.locationRange"), errorLabel.getText());

        // Falta nombre de lugar
        robot.interact(() -> latField.setText("40.4"));
        robot.clickOn("#saveButton");
        assertEquals(i18n.t("editor.error.place"), errorLabel.getText());

        // El slug ya existe: un solo intento y el 409 junto al nombre, sin inventar sufijos.
        robot.interact(() -> {
            placeField.setText("Madrid");
            wandCmField.setText("28,5");
        });
        robot.clickOn("#saveButton");
        Label nameError = robot.lookup("#nameError").queryAs(Label.class);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, nameError::isVisible);
        assertEquals(i18n.error("SLUG_ALREADY_EXISTS"), nameError.getText());
        assertEquals(1, postAttempts.get());
        assertNull(openedFicha.get());

        // Con otro nombre el alta sale adelante.
        robot.interact(() -> nameField.setText("Álvaro Ñuño Segundo"));
        robot.clickOn("#saveButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> "alvaro-nuno-segundo".equals(openedFicha.get()));
        assertEquals(2, postAttempts.get());

        // Cancelar en modo alta vuelve al Anuario
        robot.clickOn("#cancelButton");
        assertEquals(Destination.ANUARIO, navigated.get());

        // Edición de personaje existente
        Character existing = new Character();
        existing.slug = "luna-lovegood";
        existing.nombre = "Luna Lovegood";
        existing.casa = "Ravenclaw";
        existing.rol = "alumnado";
        existing.especie = "Magizoologist";
        existing.genero = "Female";
        existing.patronus = "Hare";
        existing.alias = List.of("Loony");
        existing.varitaMadera = "Abedul";
        existing.varitaNucleo = "Unicornio";
        existing.varitaCm = 27.0;
        existing.latitud = 51.5;
        existing.longitud = -0.1;
        existing.nombreLugar = "Ottery";

        // Guardar sin tocar nada no escribe: vuelve a la ficha.
        robot.interact(() -> controller.onShown(Route.editor(existing)));
        openedFicha.set(null);
        robot.clickOn("#saveButton");
        assertEquals("luna-lovegood", openedFicha.get());
        assertNull(lastPatchBody.get());

        // Cambiar solo el nombre envía solo el nombre: ni especie, ni género, ni casa, ni alias.
        robot.interact(() -> {
            controller.onShown(Route.editor(existing));
            nameField.setText("Luna Scamander");
        });
        robot.clickOn("#saveButton");
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> lastPatchBody.get() != null);
        assertEquals(com.dm2.anuario.desktop.api.Json.mapper().readTree("{\"nombre\":\"Luna Scamander\"}"),
                com.dm2.anuario.desktop.api.Json.mapper().readTree(lastPatchBody.get()));

        robot.clickOn("#cancelButton");
        assertEquals("luna-lovegood", openedFicha.get());
    }

    @Test
    void lateSaveResponseDoesNotNavigateOnceTheFormIsGone(FxRobot robot) throws Exception {
        var release = new java.util.concurrent.CountDownLatch(1);
        server.on("PATCH /api/v1/characters/luna-lovegood", exchange -> {
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            lastPatchBody.set(FakeApiServer.body(exchange));
            FakeApiServer.json(exchange, 200, "{\"slug\":\"luna-lovegood\"}");
        });
        Character existing = new Character();
        existing.slug = "luna-lovegood";
        existing.nombre = "Luna Lovegood";
        robot.interact(() -> {
            controller.onShown(Route.editor(existing));
            robot.lookup("#nameField").queryAs(TextField.class).setText("Luna Scamander");
        });
        robot.clickOn("#saveButton");
        Scene scene = robot.lookup("#nameField").query().getScene();
        robot.interact(() -> scene.setRoot(new javafx.scene.layout.StackPane()));
        release.countDown();

        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> lastPatchBody.get() != null);
        Thread.sleep(500);
        WaitForAsyncUtils.waitForFxEvents();
        assertNull(openedFicha.get());
    }

    @Test
    void slugifyNormalizesAccentsPunctuationAndEmpty() {
        assertEquals("alvaro-nuno", EditorController.slugify("Álvaro Ñuño!"));
        assertEquals("personaje", EditorController.slugify("???"));
        assertEquals("personaje", EditorController.slugify(null));
        assertTrue(EditorController.slugify("a".repeat(200)).length() <= 120);
    }
}
