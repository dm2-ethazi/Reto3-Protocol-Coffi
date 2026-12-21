package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.i18n.I18n;
import com.dm2.anuario.desktop.model.Character;
import javafx.geometry.Point2D;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.api.FxRobot;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.Start;

import static org.junit.jupiter.api.Assertions.*;

/** Geometría y lectura de la ubicación en la ficha. */
@ExtendWith(ApplicationExtension.class)
final class MapaEsquematicoTest {
    private MapaEsquematico mapa;

    /** Monta el mapa en una escena real. */
    @Start
    void iniciar(Stage stage) {
        mapa = new MapaEsquematico();
        stage.setScene(new Scene(mapa, 320, 260));
        stage.show();
    }

    /** Comprueba el origen, los extremos y una ciudad al oeste de Greenwich. */
    @Test
    void proyeccion() {
        assertEquals(new Point2D(180, 90), MapaEsquematico.proyectar(0, 0));
        assertEquals(new Point2D(0, 0), MapaEsquematico.proyectar(90, -180));
        assertEquals(new Point2D(360, 180), MapaEsquematico.proyectar(-90, 180));
        assertEquals(0, MapaEsquematico.proyectar(55.95, -3.19).distance(176.81, 34.05), 1e-9);
    }

    /** La recarga sin datos elimina tanto el marcador como su descripción. */
    @Test
    void conYSinUbicacion(FxRobot robot) {
        var i = new I18n("es");
        var c = new Character();
        c.nombreLugar = "Edimburgo";
        c.latitud = 55.95;
        c.longitud = -3.19;
        c.muggle = true;
        robot.interact(() -> mapa.mostrar(c, i));
        assertEquals("Mapa: Edimburgo · 55,95 N · 3,19 O", mapa.getAccessibleText());
        assertEquals(3, mapa.lookupAll("Circle").size());
        assertFalse(robot.lookup("Lugar muggle: sí").tryQuery().isPresent());
        robot.interact(() -> mapa.mostrar(new Character(), i));
        assertEquals(i.t("map.empty"), mapa.getAccessibleText());
        assertTrue(mapa.lookupAll("Circle").isEmpty());
    }

    /** Un nombre genérico («Muggle») no se antepone a las coordenadas, igual que en la ficha. */
    @Test
    void lugarGenericoNoSeMuestra() {
        var i = new com.dm2.anuario.desktop.i18n.I18n("es");
        var c = new com.dm2.anuario.desktop.model.Character();
        c.latitud = 51.51;
        c.longitud = -0.13;
        c.nombreLugar = "Muggle";
        assertEquals("51,51 N · 0,13 O", MapaEsquematico.ubicacion(c, i));
        c.nombreLugar = ", Londres";
        assertEquals("Londres · 51,51 N · 0,13 O", MapaEsquematico.ubicacion(c, i));
    }
}
