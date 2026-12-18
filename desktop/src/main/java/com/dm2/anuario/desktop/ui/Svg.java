package com.dm2.anuario.desktop.ui;

import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Ellipse;
import javafx.scene.shape.Line;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Polyline;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.Shape;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.transform.Scale;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.net.URL;

/**
 * Dibuja los SVG propios del cliente con formas vectoriales de JavaFX.
 *
 * <p>JavaFX 21 no sabe leer un SVG como imagen, así que se recorre el fichero y cada figura se
 * convierte en un nodo: el escudo y el mapa de la portada se ven nítidos a cualquier tamaño y no
 * dependen de imágenes externas. Se cubre el subconjunto que usan los SVG de {@code /img}:
 * grupos, trazados, círculos, elipses, rectángulos, líneas y polígonos.
 */
public final class Svg {

    /** Dibujo ya leído: el grupo de formas y el tamaño del lienzo original. */
    public record Drawing(Group group, double width, double height) {
    }

    /** Herramienta estática: no se instancia. */
    private Svg() {
    }

    /** Lee el SVG de recursos y devuelve sus formas en las coordenadas originales. */
    public static Drawing load(String resource) {
        URL url = Svg.class.getResource(resource);
        if (url == null) {
            throw new IllegalStateException("No se encuentra el SVG " + resource);
        }
        try (InputStream input = url.openStream()) {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            Document document = factory.newDocumentBuilder().parse(input);
            Element root = document.getDocumentElement();
            Group group = new Group();
            addChildren(root, group, Style.PLAIN);
            return new Drawing(group, number(root, "width", 0), number(root, "height", 0));
        } catch (Exception exception) {
            throw new IllegalStateException("No se puede leer el SVG " + resource, exception);
        }
    }

    /** Dibujo escalado para caber en el tamaño pedido, dentro de un panel de ese tamaño. */
    public static Pane fit(String resource, double width, double height) {
        return fit(load(resource), width, height);
    }

    /**
     * Coloca el dibujo encima de un panel del tamaño pedido, centrado y sin deformarlo.
     */
    public static Pane fit(Drawing drawing, double width, double height) {
        Group group = drawing.group();
        double scale = drawing.width() <= 0 || drawing.height() <= 0
                ? 1
                : Math.min(width / drawing.width(), height / drawing.height());
        group.getTransforms().add(new Scale(scale, scale));
        group.setTranslateX((width - drawing.width() * scale) / 2);
        group.setTranslateY((height - drawing.height() * scale) / 2);
        Pane pane = new Pane(group);
        pane.setMinSize(width, height);
        pane.setPrefSize(width, height);
        pane.setMaxSize(width, height);
        return pane;
    }

    /** Versión en mapa de bits del dibujo, para el icono de la ventana. */
    public static Image raster(Drawing drawing, int size) {
        Pane pane = fit(drawing, size, size);
        new Scene(pane);
        WritableImage image = new WritableImage(size, size);
        pane.snapshot(null, image);
        return image;
    }

    /** Recorre los hijos de un elemento y añade las figuras al grupo de destino. */
    private static void addChildren(Element parent, Group target, Style inherited) {
        NodeList nodes = parent.getChildNodes();
        for (int index = 0; index < nodes.getLength(); index++) {
            if (nodes.item(index) instanceof Element element) {
                Node figure = figure(element, inherited);
                if (figure != null) {
                    target.getChildren().add(figure);
                }
            }
        }
    }

    /** Convierte un elemento del SVG en la figura equivalente; devuelve {@code null} si no aplica. */
    private static Node figure(Element element, Style inherited) {
        Style style = style(element, inherited);
        String tag = element.getLocalName() == null ? element.getTagName() : element.getLocalName();
        switch (tag) {
            case "g":
                Group group = new Group();
                addChildren(element, group, style);
                return group;
            case "path":
                String data = element.getAttribute("d").trim();
                if (data.isEmpty()) {
                    return null;
                }
                SVGPath path = new SVGPath();
                path.setContent(data);
                return paint(path, style);
            case "circle":
                return paint(new Circle(
                        number(element, "cx", 0),
                        number(element, "cy", 0),
                        number(element, "r", 0)), style);
            case "ellipse":
                return paint(new Ellipse(
                        number(element, "cx", 0),
                        number(element, "cy", 0),
                        number(element, "rx", 0),
                        number(element, "ry", 0)), style);
            case "rect":
                return paint(new Rectangle(
                        number(element, "x", 0),
                        number(element, "y", 0),
                        number(element, "width", 0),
                        number(element, "height", 0)), style);
            case "line":
                return paint(new Line(
                        number(element, "x1", 0),
                        number(element, "y1", 0),
                        number(element, "x2", 0),
                        number(element, "y2", 0)), style);
            case "polygon":
                return paint(new Polygon(points(element)), style);
            case "polyline":
                return paint(new Polyline(points(element)), style);
            default:
                return null;
        }
    }

    /** Aplica relleno, trazo y remates al estilo del anuario. */
    private static <T extends Shape> T paint(T shape, Style style) {
        shape.setFill(style.fill());
        shape.setStroke(style.stroke());
        shape.setStrokeWidth(style.strokeWidth());
        shape.setStrokeLineCap(style.cap());
        shape.setStrokeLineJoin(style.join());
        return shape;
    }

    /** Lee los puntos de un polígono o una polilínea. */
    private static double[] points(Element element) {
        String[] parts = element.getAttribute("points").trim().split("[\\s,]+");
        double[] coordinates = new double[parts.length];
        for (int index = 0; index < parts.length; index++) {
            try {
                coordinates[index] = Double.parseDouble(parts[index]);
            } catch (NumberFormatException invalid) {
                return new double[0];
            }
        }
        return coordinates;
    }

    /** Estilo de una figura: lo propio, lo heredado del grupo o el valor por defecto. */
    private static Style style(Element element, Style inherited) {
        return new Style(
                colour(element, "fill", inherited.fill()),
                colour(element, "stroke", inherited.stroke()),
                number(element, "stroke-width", inherited.strokeWidth()),
                cap(element, inherited.cap()),
                join(element, inherited.join()));
    }

    /** Color del atributo indicado, con su opacidad; {@code none} es sin pintar. */
    private static Color colour(Element element, String name, Color fallback) {
        if (!element.hasAttribute(name)) {
            return fallback;
        }
        String value = element.getAttribute(name).trim();
        if (value.isEmpty() || "none".equalsIgnoreCase(value)) {
            return null;
        }
        double opacity = Math.max(0, Math.min(1, number(element, name + "-opacity", 1)));
        try {
            return Color.web(value, opacity);
        } catch (IllegalArgumentException invalid) {
            return fallback;
        }
    }

    /** Número de un atributo, sin la unidad de píxeles. */
    private static double number(Element element, String name, double fallback) {
        if (!element.hasAttribute(name)) {
            return fallback;
        }
        String value = element.getAttribute(name).trim().replace("px", "");
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException invalid) {
            return fallback;
        }
    }

    /** Remate del trazo. */
    private static StrokeLineCap cap(Element element, StrokeLineCap fallback) {
        return switch (element.getAttribute("stroke-linecap").trim()) {
            case "round" -> StrokeLineCap.ROUND;
            case "square" -> StrokeLineCap.SQUARE;
            case "butt" -> StrokeLineCap.BUTT;
            default -> fallback;
        };
    }

    /** Unión del trazo. */
    private static StrokeLineJoin join(Element element, StrokeLineJoin fallback) {
        return switch (element.getAttribute("stroke-linejoin").trim()) {
            case "round" -> StrokeLineJoin.ROUND;
            case "bevel" -> StrokeLineJoin.BEVEL;
            case "miter" -> StrokeLineJoin.MITER;
            default -> fallback;
        };
    }

    /** Estilo ya resuelto de una figura. */
    private record Style(Color fill, Color stroke, double strokeWidth,
                         StrokeLineCap cap, StrokeLineJoin join) {

        /** Estilo sin pintar: cada figura del SVG trae el suyo. */
        static final Style PLAIN = new Style(null, null, 1, StrokeLineCap.BUTT, StrokeLineJoin.MITER);
    }
}
