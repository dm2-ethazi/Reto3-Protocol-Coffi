package com.dm2.anuario.desktop.ui;

import javafx.scene.AccessibleAttribute;
import javafx.scene.AccessibleRole;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Control;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextArea;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;

import java.util.HashSet;
import java.util.Set;

/**
 * Accesibilidad común del escritorio (contrato §7.2): nombres para el lector de pantalla,
 * mnemónicos, anuncios de estado y los arreglos de teclado que JavaFX no trae.
 */
public final class A11y {

    /** Marca de las escenas que ya tienen instalado el teclado. */
    private static final String INSTALLED = "a11y.installed";

    /** Último nombre puesto automáticamente: permite seguir al texto sin pisar uno explícito. */
    private static final String AUTO_NAME = "a11y.autoName";

    /** Utilidad estática: no se instancia. */
    private A11y() {
    }

    /** Recorre un árbol recién montado: nombra los botones y pone mnemónicos en los formularios. */
    public static void apply(Node root) {
        apply(root, java.util.Map.of());
    }

    /**
     * Como {@link #apply(Node)}, uniendo además cada etiqueta con su campo. En el FXML el campo se
     * declara después que la etiqueta y {@code labelFor="$campo"} quedaría nulo, así que la
     * etiqueta guarda el id en userData.
     */
    static void apply(Node root, java.util.Map<String, Object> namespace) {
        walk(root, new HashSet<>(), namespace);
    }

    /** Recorrido en profundidad, entrando en los contenidos que aún no tienen piel. */
    private static void walk(Node node, Set<Character> used, java.util.Map<String, Object> namespace) {
        if (node instanceof Label label && label.getUserData() instanceof String id
                && namespace.get(id) instanceof Node target) {
            label.setLabelFor(target);
        }
        if (node instanceof ButtonBase button) {
            follow(button);
        }
        if (node instanceof Label label && label.getLabelFor() instanceof Control) {
            if (!(label.getLabelFor() instanceof Label)) {
                mnemonic(label, used);
            }
        }
        if (node instanceof ScrollPane scroll && scroll.getContent() != null) {
            walk(scroll.getContent(), used, namespace);
        } else if (node instanceof TabPane tabs) {
            tabs.getTabs().forEach(tab -> {
                if (tab.getContent() != null) {
                    walk(tab.getContent(), used, namespace);
                }
            });
        } else if (node instanceof javafx.scene.control.DialogPane pane) {
            if (pane.getContent() != null) {
                walk(pane.getContent(), used, namespace);
            }
            pane.getButtonTypes().forEach(type -> walk(pane.lookupButton(type), used, namespace));
        } else if (node instanceof Parent parent && !(node instanceof Control)) {
            parent.getChildrenUnmodifiable().forEach(child -> walk(child, used, namespace));
        }
    }

    /** El nombre accesible de un botón sigue a su texto, salvo que la pantalla haya puesto otro. */
    private static void follow(ButtonBase button) {
        if (button.getProperties().containsKey(AUTO_NAME)) {
            return;
        }
        if (button.getAccessibleText() != null && !button.getAccessibleText().isEmpty()) {
            return;
        }
        Runnable update = () -> {
            Object previous = button.getProperties().get(AUTO_NAME);
            String current = button.getAccessibleText();
            if (current == null || current.isEmpty() || current.equals(previous)) {
                String text = plain(button.getText());
                button.setAccessibleText(text);
                button.getProperties().put(AUTO_NAME, text);
            }
        };
        button.getProperties().put(AUTO_NAME, "");
        button.textProperty().addListener((observable, old, value) -> update.run());
        update.run();
    }

    /** Texto sin el guion bajo del mnemónico. */
    private static String plain(String text) {
        return text == null ? "" : text.replace("_", "");
    }

    /** Antepone «_» a la primera letra libre de la etiqueta: Alt + letra lleva a su campo. */
    private static void mnemonic(Label label, Set<Character> used) {
        String text = label.getText();
        if (text == null || text.indexOf('_') >= 0) {
            return;
        }
        for (int index = 0; index < text.length(); index++) {
            char letter = java.lang.Character.toLowerCase(text.charAt(index));
            if (letter >= 'a' && letter <= 'z' && used.add(letter)) {
                label.setMnemonicParsing(true);
                label.setText(text.substring(0, index) + "_" + text.substring(index));
                return;
            }
        }
    }

    /**
     * Nombre «etiqueta: valor» de un desplegable: un nombre fijo taparía la opción elegida al
     * lector de pantalla.
     */
    static <T> void combo(ComboBox<T> box, String name) {
        Runnable update = () -> {
            T value = box.getValue();
            String text = value == null ? ""
                    : box.getConverter() == null ? value.toString() : box.getConverter().toString(value);
            box.setAccessibleText(text == null || text.isBlank() ? name : name + ": " + text);
        };
        box.valueProperty().addListener((observable, old, value) -> update.run());
        update.run();
    }

    /** Nombre «etiqueta: fecha» de un calendario. */
    static void date(DatePicker picker, String name) {
        Runnable update = () -> picker.setAccessibleText(picker.getValue() == null
                ? name : name + ": " + picker.getValue());
        picker.valueProperty().addListener((observable, old, value) -> update.run());
        update.run();
    }

    /** Área de solo lectura: el nombre incluye el contenido para que se pueda escuchar. */
    static void readOnly(TextArea area, String name) {
        Runnable update = () -> area.setAccessibleText(area.getText() == null || area.getText().isEmpty()
                ? name : name + ": " + area.getText());
        area.textProperty().addListener((observable, old, value) -> update.run());
        update.run();
    }

    /** Imagen que transmite información: rol de imagen y descripción. */
    static void image(Node node, String text) {
        node.setAccessibleRole(AccessibleRole.IMAGE_VIEW);
        node.setAccessibleText(text);
    }

    /** Cambia el texto accesible de un nodo de estado y avisa al lector de pantalla. */
    static void announce(Node node, String text) {
        if (node.getAccessibleRole() == AccessibleRole.PARENT) {
            node.setAccessibleRole(AccessibleRole.TEXT);
        }
        node.setAccessibleText(text);
        node.notifyAccessibleAttributeChanged(AccessibleAttribute.TEXT);
    }

    /** Aviso de error con icono además del color, y anunciado al aparecer. */
    static void errorMark(Label label) {
        label.setGraphic(Icons.of("error", 14));
        label.getStyleClass().add("with-error-icon");
        label.textProperty().addListener((observable, old, value) -> announce(label, value));
        if (label.getText() != null && !label.getText().isEmpty()) {
            announce(label, label.getText());
        }
    }

    /**
     * Teclado de una escena: Tab no queda atrapado en las áreas de texto y el control que recibe
     * el foco se desplaza hasta quedar a la vista.
     */
    public static void install(Scene scene) {
        if (scene == null || scene.getProperties().putIfAbsent(INSTALLED, Boolean.TRUE) != null) {
            return;
        }
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.TAB && !event.isControlDown()
                    && scene.getFocusOwner() instanceof TextArea area) {
                event.consume();
                // Ctrl+Tab es la salida nativa del área de texto.
                area.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.TAB,
                        event.isShiftDown(), true, false, false));
            }
        });
        scene.focusOwnerProperty().addListener((observable, old, owner) -> reveal(owner));
    }

    /** Desplaza las zonas con barra que contienen el nodo para que no quede fuera de la vista. */
    private static void reveal(Node node) {
        if (node == null) {
            return;
        }
        for (Node parent = node.getParent(); parent != null; parent = parent.getParent()) {
            if (parent instanceof ScrollPane scroll && scroll.getContent() != null) {
                Node content = scroll.getContent();
                double viewport = scroll.getViewportBounds().getHeight();
                double total = content.getBoundsInLocal().getHeight();
                if (total <= viewport) {
                    continue;
                }
                var bounds = content.sceneToLocal(node.localToScene(node.getBoundsInLocal()));
                double top = scroll.getVvalue() * (total - viewport);
                double target = top;
                if (bounds.getMinY() - 8 < top) {
                    target = bounds.getMinY() - 8;
                } else if (bounds.getMaxY() + 8 > top + viewport) {
                    target = Math.min(bounds.getMinY() - 8, bounds.getMaxY() + 8 - viewport);
                }
                scroll.setVvalue(Math.clamp(target / (total - viewport), 0, 1));
            }
        }
    }
}
