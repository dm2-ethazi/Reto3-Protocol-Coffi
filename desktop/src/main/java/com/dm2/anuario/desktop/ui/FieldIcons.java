package com.dm2.anuario.desktop.ui;

import javafx.geometry.Pos;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * Pone un icono pequeño delante de un campo de formulario y limita su anchura.
 *
 * <p>El campo está dentro de una rejilla; se sustituye por una fila con el icono y el campo, y se
 * conservan su columna, su fila y su alineación. Así el formulario del editor no repite la misma
 * estructura en el FXML y el icono siempre va pegado al campo.</p>
 */
final class FieldIcons {

    /** Utilidad estática: no se instancia. */
    private FieldIcons() {
    }

    /**
     * Envuelve el campo con un icono a su izquierda.
     *
     * @param field campo del formulario, ya colocado en la rejilla
     * @param icon  nombre del icono en {@link Icons}
     * @param width ancho máximo del campo, para que no se estire por toda la ventana
     */
    static void decorate(Control field, String icon, double width) {
        VBox stack = field.getParent() instanceof VBox parent
                && parent.getParent() instanceof GridPane ? parent : null;
        if (!(field.getParent() instanceof GridPane) && stack == null) {
            return;
        }
        GridPane grid = field.getParent() instanceof GridPane pane ? pane : null;
        Integer column = GridPane.getColumnIndex(field);
        Integer row = GridPane.getRowIndex(field);
        Integer columnSpan = GridPane.getColumnSpan(field);
        Integer rowSpan = GridPane.getRowSpan(field);
        javafx.geometry.VPos valignment = GridPane.getValignment(field);

        Label holder = new Label();
        holder.setGraphic(Icons.of(icon, 14));
        holder.getStyleClass().add("field-icon");
        holder.setMinWidth(Region.USE_PREF_SIZE);

        field.setMaxWidth(width);
        HBox.setHgrow(field, Priority.ALWAYS);

        // La fila ocupará la misma posición: el orden de los hijos es el orden de Tab. Se anota
        // antes de crear la fila, porque al meter el campo en ella sale de la rejilla.
        int position = grid == null ? -1 : grid.getChildren().indexOf(field);

        HBox box = new HBox(6, holder, field);
        box.setAlignment(valignment == javafx.geometry.VPos.TOP ? Pos.TOP_LEFT : Pos.CENTER_LEFT);
        box.getStyleClass().add("field-with-icon");

        if (stack != null) {
            // El campo va dentro de una pila con su aviso debajo; la pila ya ocupa la celda.
            stack.getChildren().remove(field);
            stack.getChildren().add(0, box);
            box.setMaxWidth(Double.MAX_VALUE);
            return;
        }
        GridPane.setConstraints(box, column == null ? 0 : column, row == null ? 0 : row,
                columnSpan == null ? 1 : columnSpan, rowSpan == null ? 1 : rowSpan);
        grid.getChildren().add(position, box);
        if (valignment != null) {
            GridPane.setValignment(box, valignment);
        }
    }
}
