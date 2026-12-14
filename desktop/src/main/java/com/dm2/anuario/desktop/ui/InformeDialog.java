package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.i18n.I18n;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import javafx.util.StringConverter;

import java.util.List;
import java.util.Optional;

/**
 * Ventana del informe en PDF: se elige una casa o un patrónus y se genera solo eso.
 *
 * <p>Nunca hay una opción de «todos los personajes»: el informe siempre lleva lo que se ha
 * elegido aquí. Si no hay patrónus en el anuario, ese tipo queda apagado.</p>
 */
final class InformeDialog {

    /** Ancho de la ventana: la lista de casas cabe sin cortar nombres. */
    private static final double WIDTH = 460;

    /**
     * Lo elegido: el tipo de informe, el valor interno que entiende el anuario y su nombre visible,
     * que también da nombre al archivo.
     */
    record Choice(boolean byHouse, String value, String label) {

        /** Título de portada del informe, en el idioma activo. */
        String coverTitle(I18n i18n) {
            return i18n.t(byHouse ? "anuario.house" : "ficha.patronus");
        }

        /** Nombre de archivo propuesto: «Casa Gryffindor.pdf», «Patrónus Ciervo.pdf». */
        String fileName(I18n i18n) {
            String name = i18n.t(byHouse ? "report.house.cover" : "report.patronus.cover", label);
            return InformePdf.fileName(name, i18n);
        }
    }

    /** Utilidad estática: no se instancia. */
    private InformeDialog() {
    }

    /**
     * Abre la ventana y devuelve lo elegido, o vacío si se cancela.
     *
     * @param houses casas del anuario, sin «todas» ni «sin casa»
     * @param patronus patrónus conocidos; puede estar vacío
     */
    static Optional<Choice> show(I18n i18n, Window owner,
                                 List<FiltrosDialog.Option> houses,
                                 List<FiltrosDialog.Option> patronus) {
        return new Builder(i18n, owner, houses, patronus).open();
    }

    /** Monta la ventana y devuelve el resultado. */
    private static final class Builder {

        private final I18n i18n;
        private final Window owner;
        private final List<FiltrosDialog.Option> houses;
        private final List<FiltrosDialog.Option> patronus;
        private final ToggleGroup type = new ToggleGroup();
        private final ComboBox<FiltrosDialog.Option> values = new ComboBox<>();
        private final Button generate = new Button();
        private Dialog<Choice> dialog;

        Builder(I18n i18n, Window owner, List<FiltrosDialog.Option> houses,
                List<FiltrosDialog.Option> patronus) {
            this.i18n = i18n;
            this.owner = owner;
            this.houses = houses;
            this.patronus = patronus;
        }

        Optional<Choice> open() {
            build();
            return dialog.showAndWait();
        }

        /** Monta la ventana sin abrirla. */
        private Dialog<Choice> build() {
            dialog = new Dialog<>();
            dialog.initOwner(owner);
            dialog.setTitle(i18n.t("anuario.report"));
            dialog.setHeaderText(i18n.t("anuario.report"));
            dialog.getDialogPane().setGraphic(Svg.fit("/img/escudo.svg", 34, 40));

            ToggleButton house = new ToggleButton(i18n.t("anuario.house"));
            ToggleButton patronusButton = new ToggleButton(i18n.t("ficha.patronus"));
            for (ToggleButton button : List.of(house, patronusButton)) {
                button.getStyleClass().add("chip");
                button.setToggleGroup(type);
                button.setMinHeight(34);
                button.setAlignment(Pos.CENTER);
                button.setMaxWidth(Double.MAX_VALUE);
                HBox.setHgrow(button, Priority.ALWAYS);
                // Un tipo elegido no se puede dejar sin marcar: siempre hay uno activo.
                button.setOnAction(event -> {
                    if (!button.isSelected()) {
                        button.setSelected(true);
                    }
                });
            }
            house.setUserData(true);
            patronusButton.setUserData(false);
            patronusButton.setDisable(patronus.isEmpty());

            values.setMaxWidth(Double.MAX_VALUE);
            values.setConverter(new StringConverter<>() {
                @Override
                public String toString(FiltrosDialog.Option option) {
                    return option == null ? "" : option.label();
                }

                @Override
                public FiltrosDialog.Option fromString(String text) {
                    return null;
                }
            });
            type.selectedToggleProperty().addListener((observable, old, selected) -> paintValues());

            VBox content = new VBox(12, typeRow(house, patronusButton), values);
            content.setPrefWidth(WIDTH);
            content.setPadding(new Insets(2, 0, 0, 0));
            dialog.getDialogPane().setContent(content);

            Button cancel = new Button(i18n.t("action.cancel"));
            cancel.setOnAction(event -> dialog.close());
            generate.setText(i18n.t("anuario.report"));
            generate.getStyleClass().add("primary");
            generate.setOnAction(event -> {
                dialog.setResult(choice());
                dialog.close();
            });

            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            HBox footer = new HBox(10, spacer, cancel, generate);
            footer.setAlignment(Pos.CENTER_RIGHT);
            footer.setPadding(new Insets(6, 0, 0, 0));
            content.getChildren().add(footer);

            ButtonType escape = new ButtonType(i18n.t("action.close"),
                    ButtonBar.ButtonData.CANCEL_CLOSE);
            dialog.getDialogPane().getButtonTypes().setAll(escape);
            Ui.prepare(dialog);
            if (dialog.getDialogPane().lookupButton(escape) instanceof Node hidden) {
                hidden.setVisible(false);
                hidden.setManaged(false);
            }
            if (dialog.getDialogPane().lookup(".button-bar") instanceof Node bar) {
                bar.setVisible(false);
                bar.setManaged(false);
            }

            values.valueProperty().addListener((observable, old, value) ->
                    generate.setDisable(value == null));
            house.setSelected(true);
            paintValues();
            return dialog;
        }

        /** Los dos tipos, uno al lado del otro y del mismo ancho. */
        private HBox typeRow(ToggleButton house, ToggleButton patronusButton) {
            HBox row = new HBox(10, house, patronusButton);
            row.setAlignment(Pos.CENTER_LEFT);
            return row;
        }

        /** Rellena la lista con las casas o con los patrónus del tipo marcado. */
        private void paintValues() {
            boolean byHouse = !(type.getSelectedToggle() != null
                    && Boolean.FALSE.equals(type.getSelectedToggle().getUserData()));
            List<FiltrosDialog.Option> list = byHouse ? houses : patronus;
            values.getItems().setAll(list);
            values.setValue(list.isEmpty() ? null : list.get(0));
            generate.setDisable(list.isEmpty());
        }

        /** Lo elegido, o {@code null} si no hay nada que generar. */
        private Choice choice() {
            FiltrosDialog.Option option = values.getValue();
            if (option == null) {
                return null;
            }
            boolean byHouse = !(type.getSelectedToggle() != null
                    && Boolean.FALSE.equals(type.getSelectedToggle().getUserData()));
            return new Choice(byHouse, option.value(), option.label());
        }
    }
}
