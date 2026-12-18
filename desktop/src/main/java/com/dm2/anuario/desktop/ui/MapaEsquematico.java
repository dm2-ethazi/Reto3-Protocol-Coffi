package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.i18n.I18n;
import com.dm2.anuario.desktop.model.Character;
import javafx.geometry.Point2D;
import javafx.scene.control.Label;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.transform.Scale;

import java.util.Locale;

/** Mapamundi de la ficha con una diana y su equivalente textual. */
public final class MapaEsquematico extends VBox {

    /** Proyección equirrectangular en el lienzo de 360 × 180 del SVG. */
    public static Point2D proyectar(double latitud, double longitud) {
        return new Point2D(180 + longitud, 90 - latitud);
    }

    /** Construye el dibujo común a la pantalla y al informe. */
    static Svg.Drawing dibujo(Character c) {
        var mapa = Svg.load("/img/mapamundi.svg");
        var punto = proyectar(c.latitud, c.longitud);
        mapa.group().getChildren().addAll(
                new Circle(punto.getX(), punto.getY(), 8, Color.web("#1B1B1B")),
                new Circle(punto.getX(), punto.getY(), 6, Color.WHITE),
                new Circle(punto.getX(), punto.getY(), 4, Color.web("#7F0909")));
        return mapa;
    }

    /** Devuelve el nombre y ambas coordenadas con hemisferios en el idioma activo. */
    static String ubicacion(Character c, I18n i) {
        if (!c.tieneUbicacion()) return FichaFormat.location(c);
        String punto = String.format(Locale.of(i.language()), "%.2f %s · %.2f %s",
                Math.abs(c.latitud), i.t(c.latitud < 0 ? "map.south" : "map.north"),
                Math.abs(c.longitud), i.t(c.longitud < 0 ? "map.west" : "map.east"));
        String lugar = FichaFormat.placeName(c.nombreLugar);
        return lugar.isEmpty() ? punto : lugar + " · " + punto;
    }

    /** Texto alternativo del mapa en ambos soportes. */
    static String alternativa(Character c, I18n i) {
        return i.t("map.title") + ": " + ubicacion(c, i);
    }

    /** Ajusta las costas y el marcador juntos, reservando margen en los polos y el antimeridiano. */
    private Pane lienzo(Character c) {
        var grupo = dibujo(c).group();
        grupo.setManaged(false);
        var escala = new Scale();
        grupo.getTransforms().add(escala);
        Pane panel = new Pane(grupo);
        escala.xProperty().bind(panel.widthProperty().divide(376));
        escala.yProperty().bind(escala.xProperty());
        grupo.layoutXProperty().bind(escala.xProperty().multiply(8));
        grupo.layoutYProperty().bind(escala.xProperty().multiply(8));
        panel.prefHeightProperty().bind(escala.xProperty().multiply(196));
        panel.setMinHeight(USE_PREF_SIZE);
        return panel;
    }

    /** Sustituye también el texto accesible al recargar o perder la ubicación. */
    public void mostrar(Character c, I18n i) {
        setSpacing(6);
        Label titulo = new Label(i.t("map.title"));
        titulo.getStyleClass().add("media-title");
        VBox tarjeta = new VBox(4);
        tarjeta.getStyleClass().add("map-card");
        setVgrow(tarjeta, Priority.ALWAYS);
        getChildren().setAll(titulo, tarjeta);
        String lugar = ubicacion(c, i);
        // Sin rol, un Pane no aparece en el árbol de accesibilidad y el lector se salta el mapa.
        setAccessibleRole(javafx.scene.AccessibleRole.IMAGE_VIEW);
        if (c.tieneUbicacion()) {
            tarjeta.getChildren().add(lienzo(c));
            setAccessibleText(alternativa(c, i));
        } else {
            lugar = lugar.isBlank() ? i.t("map.empty") : lugar + " · " + i.t("map.empty");
            setAccessibleText(lugar);
        }
        Label texto = new Label(lugar);
        texto.getStyleClass().add("value");
        texto.setWrapText(true);
        tarjeta.getChildren().add(texto);
        if (c.tieneUbicacion() || c.muggle != null) {
            String valor = i.t(c.muggle == null ? "ficha.unknown" : c.muggle ? "capas.yes" : "capas.no");
            Label muggle = new Label(i.t("editor.muggle") + ": " + valor);
            muggle.getStyleClass().add("value");
            muggle.setWrapText(true);
            tarjeta.getChildren().add(muggle);
        }
    }
}
