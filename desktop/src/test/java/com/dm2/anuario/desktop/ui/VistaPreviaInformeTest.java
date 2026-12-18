package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.i18n.I18n;
import com.dm2.anuario.desktop.model.Character;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import net.sf.jasperreports.engine.JasperPrint;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.api.FxRobot;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.Start;
import org.testfx.util.WaitForAsyncUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** Pruebas TestFX de la ventana de previsualización ({@link VistaPreviaInforme}). */
@ExtendWith(ApplicationExtension.class)
final class VistaPreviaInformeTest {

    private Stage owner;
    private I18n i18n;
    private JasperPrint print;

    @Start
    void start(Stage stage) throws Exception {
        Fonts.load();
        i18n = new I18n("es");
        owner = stage;
        stage.setScene(new Scene(new StackPane(), 400, 300));
        stage.show();

        List<InformePdf.Entry> entries = new ArrayList<>();
        for (int n = 0; n < 45; n++) {
            Character c = new Character();
            c.slug = "p-" + n;
            c.nombre = "Personaje " + (n + 1);
            c.casa = n % 2 == 0 ? "Gryffindor" : "Ravenclaw";
            c.rol = "alumnado";
            c.especie = "Human";
            c.patronus = "Stag";
            entries.add(new InformePdf.Entry(c, null));
        }
        print = InformePdf.fill(entries, i18n);
    }

    @Test
    void navigatesPagesZoomsAndClosesWithEscape(FxRobot robot) throws Exception {
        int totalPages = print.getPages().size();
        assertTrue(totalPages >= 2);

        Stage[] previewHolder = new Stage[1];
        robot.interact(() -> previewHolder[0] = VistaPreviaInforme.show(i18n, owner, print, "anuario.pdf"));
        Stage preview = previewHolder[0];

        ImageView imageView = (ImageView) preview.getScene().lookup(".image-view");
        WaitForAsyncUtils.waitFor(10, TimeUnit.SECONDS, () -> imageView.getImage() != null);

        Label pos = robot.from(preview.getScene().getRoot()).lookup("Página 1 de " + totalPages).queryAs(Label.class);
        assertNotNull(pos);

        // El lector de pantalla recibe el texto de la página, no solo su número
        assertTrue(imageView.getAccessibleText().contains("Personaje 1"), imageView.getAccessibleText());

        // Siguiente página con botón y luego con teclado
        Button next = robot.from(preview.getScene().getRoot()).lookup("›").queryAs(Button.class);
        Button prev = robot.from(preview.getScene().getRoot()).lookup("‹").queryAs(Button.class);
        assertTrue(prev.isDisabled());
        robot.clickOn(next);
        WaitForAsyncUtils.waitFor(10, TimeUnit.SECONDS,
                () -> ("Página 2 de " + totalPages).equals(pos.getText()) && imageView.getImage() != null);

        robot.clickOn(prev);
        WaitForAsyncUtils.waitFor(10, TimeUnit.SECONDS,
                () -> ("Página 1 de " + totalPages).equals(pos.getText()));
        // Anterior queda desactivado y el foco pasa a Siguiente
        assertTrue(next.isFocused());

        // Zoom y ajuste al ancho
        robot.clickOn("+");
        double zoomedIn = imageView.getFitWidth();
        robot.clickOn("−");
        assertTrue(imageView.getFitWidth() < zoomedIn);
        robot.clickOn(InformePdf.t(i18n, "pdf.reset"));
        assertEquals(print.getPageWidth(), imageView.getFitWidth(), 0.5);
        robot.clickOn(InformePdf.t(i18n, "pdf.fit"));

        // Atajos de teclado PAGE_DOWN, PAGE_UP y ESCAPE
        robot.interact(() -> preview.requestFocus());
        robot.press(KeyCode.PAGE_DOWN).release(KeyCode.PAGE_DOWN);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> ("Página 2 de " + totalPages).equals(pos.getText()));
        robot.press(KeyCode.PAGE_UP).release(KeyCode.PAGE_UP);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS,
                () -> ("Página 1 de " + totalPages).equals(pos.getText()));

        robot.press(KeyCode.ESCAPE).release(KeyCode.ESCAPE);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> !preview.isShowing());
    }
}
