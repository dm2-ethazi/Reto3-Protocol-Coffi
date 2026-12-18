package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.i18n.I18n;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.DatePicker;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.api.FxRobot;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.Start;
import org.testfx.util.NodeQueryUtils;
import org.testfx.util.WaitForAsyncUtils;

import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** Pruebas TestFX de {@link FiltrosDialog}. */
@ExtendWith(ApplicationExtension.class)
final class FiltrosDialogTest {

    private Stage owner;
    private I18n i18n;

    @Start
    void start(Stage stage) {
        Fonts.load();
        i18n = new I18n("es");
        owner = stage;
        stage.setScene(new Scene(new StackPane(), 400, 300));
        stage.show();
    }

    @Test
    void selectsOptionsClearsAndAppliesFilters(FxRobot robot) throws Exception {
        Map<AnuarioController.FilterType, List<FiltrosDialog.Option>> options = new EnumMap<>(AnuarioController.FilterType.class);
        options.put(AnuarioController.FilterType.ROLE, List.of(
                new FiltrosDialog.Option("profesorado", "Profesorado"),
                new FiltrosDialog.Option("alumnado", "Alumnado")));
        options.put(AnuarioController.FilterType.GENDER, List.of(
                new FiltrosDialog.Option("male", "Hombre"),
                new FiltrosDialog.Option("female", "Mujer")));
        options.put(AnuarioController.FilterType.PATRONUS, List.of(
                new FiltrosDialog.Option("stag", "Ciervo")));
        options.put(AnuarioController.FilterType.UPDATED, List.of());

        Map<AnuarioController.FilterType, String> current = Map.of(AnuarioController.FilterType.ROLE, "profesorado");
        LocalDate initialDate = LocalDate.of(2026, 3, 20);

        CompletableFuture<Optional<FiltrosDialog.Choice>> future = new CompletableFuture<>();
        Platform.runLater(() -> future.complete(
                FiltrosDialog.show(i18n, owner, options, current, initialDate)));

        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(i18n.t("filters.apply")).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(i18n.t("filter.clear")).match(javafx.scene.Node::isVisible)
                        .tryQuery().map(n -> n.getScene() != null && n.getScene().getWindow().isShowing())
                        .orElse(false));
        WaitForAsyncUtils.waitForFxEvents();

        // Limpiar todo y luego elegir nuevos valores
        robot.clickOn(i18n.t("filter.clear"));
        robot.clickOn("Alumnado");
        robot.clickOn("Mujer");
        robot.clickOn("Ciervo");
        DatePicker picker = robot.lookup(".date-picker").queryAs(DatePicker.class);
        robot.interact(() -> picker.setValue(LocalDate.of(2026, 4, 1)));
        robot.clickOn(i18n.t("filters.apply"));

        Optional<FiltrosDialog.Choice> choice = future.get(5, TimeUnit.SECONDS);
        assertTrue(choice.isPresent());
        assertEquals("alumnado", choice.get().values().get(AnuarioController.FilterType.ROLE));
        assertEquals("female", choice.get().values().get(AnuarioController.FilterType.GENDER));
        assertEquals("stag", choice.get().values().get(AnuarioController.FilterType.PATRONUS));
        assertEquals(LocalDate.of(2026, 4, 1), choice.get().date());
    }

    @Test
    void cancelReturnsEmptyChoice(FxRobot robot) throws Exception {
        Map<AnuarioController.FilterType, List<FiltrosDialog.Option>> options = new EnumMap<>(AnuarioController.FilterType.class);
        options.put(AnuarioController.FilterType.ROLE, List.of(new FiltrosDialog.Option("alumnado", "Alumnado")));
        options.put(AnuarioController.FilterType.UPDATED, List.of());

        CompletableFuture<Optional<FiltrosDialog.Choice>> future = new CompletableFuture<>();
        Platform.runLater(() -> future.complete(
                FiltrosDialog.show(i18n, owner, options, Map.of(), null)));

        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> robot.lookup(i18n.t("action.cancel")).match(NodeQueryUtils.isVisible()).tryQuery().isPresent());
        robot.clickOn(i18n.t("action.cancel"));

        assertTrue(future.get(5, TimeUnit.SECONDS).isEmpty());
    }
}
