package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.i18n.I18n;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Atajos de teclado de la aplicación, agrupados por lo que hacen.
 *
 * <p>El mismo contenido lo usan la pantalla de Ayuda y la capa que abre Alt: cada sección lleva
 * su título y cada combinación es una tarjeta con las teclas dibujadas y un «+» entre ellas.</p>
 */
final class Shortcuts {

    /** Combinación de teclas y clave de la explicación. */
    record Shortcut(String[] keys, String actionKey) {
    }

    /** Sección de la ayuda: título y atajos. */
    record Section(String titleKey, List<Shortcut> shortcuts) {
    }

    /** Atajos del contrato §6.2, agrupados por lo que hacen. */
    private static final List<Section> SECTIONS = List.of(
            new Section("shortcuts.group.general", List.of(
                    new Shortcut(new String[]{"F5"}, "shortcuts.act.refresh"),
                    new Shortcut(new String[]{"Ctrl", "B"}, "shortcuts.act.search"),
                    new Shortcut(new String[]{"F1"}, "shortcuts.act.help"),
                    new Shortcut(new String[]{"Alt"}, "shortcuts.act.overlay"))),
            new Section("shortcuts.group.nav", List.of(
                    new Shortcut(new String[]{"Ctrl", "1"}, "shortcuts.act.yearbook"),
                    new Shortcut(new String[]{"Ctrl", "2"}, "shortcuts.act.settings"),
                    new Shortcut(new String[]{"Ctrl", "3"}, "shortcuts.act.layers"),
                    new Shortcut(new String[]{"Ctrl", "4"}, "shortcuts.act.backups"),
                    new Shortcut(new String[]{"Esc"}, "shortcuts.act.back"))),
            new Section("shortcuts.group.edit", List.of(
                    new Shortcut(new String[]{"Ctrl", "N"}, "shortcuts.act.new"),
                    new Shortcut(new String[]{"Ctrl", "E"}, "shortcuts.act.edit"),
                    new Shortcut(new String[]{"Ctrl", "S"}, "shortcuts.act.save"))),
            new Section("shortcuts.group.table", List.of(
                    new Shortcut(new String[]{"Enter"}, "shortcuts.act.open"),
                    new Shortcut(new String[]{"Shift", "F10"}, "shortcuts.act.sort"))),
            new Section("shortcuts.group.layers", List.of(
                    new Shortcut(new String[]{"F5"}, "shortcuts.act.reloadLayer"),
                    new Shortcut(new String[]{"Ctrl", "B"}, "shortcuts.act.searchLayer"),
                    new Shortcut(new String[]{"Ctrl", "Tab"}, "shortcuts.act.nextTab"),
                    new Shortcut(new String[]{"Ctrl", "Enter"}, "shortcuts.act.runQuery"),
                    new Shortcut(new String[]{"Ctrl", "S"}, "shortcuts.act.saveDocument"))),
            new Section("shortcuts.group.preview", List.of(
                    new Shortcut(new String[]{"PgUp"}, "shortcuts.act.prevPage"),
                    new Shortcut(new String[]{"PgDn"}, "shortcuts.act.nextPage"),
                    new Shortcut(new String[]{"Ctrl", "+"}, "shortcuts.act.zoomIn"),
                    new Shortcut(new String[]{"Ctrl", "-"}, "shortcuts.act.zoomOut"),
                    new Shortcut(new String[]{"Ctrl", "0"}, "shortcuts.act.fitWidth"),
                    new Shortcut(new String[]{"Ctrl", "S"}, "shortcuts.act.savePdf"),
                    new Shortcut(new String[]{"Ctrl", "P"}, "shortcuts.act.print"),
                    new Shortcut(new String[]{"Esc"}, "shortcuts.act.close"))));

    /** Utilidad estática: no se instancia. */
    private Shortcuts() {
    }

    /** Secciones ya montadas, con el título y una tarjeta por combinación. */
    static List<Node> sections(I18n i18n, boolean admin) {
        return SECTIONS.stream().map(section -> (Node) section(i18n, section, admin)).toList();
    }

    /** Una sección: su título y una tarjeta por atajo. */
    private static VBox section(I18n i18n, Section section, boolean admin) {
        VBox box = new VBox(8);
        Label title = new Label(i18n.t(section.titleKey()));
        title.getStyleClass().add("section-title");
        VBox cards = new VBox(8);
        for (Shortcut shortcut : section.shortcuts()) {
            if (admin || !"shortcuts.act.backups".equals(shortcut.actionKey())) {
                cards.getChildren().add(card(i18n, shortcut));
            }
        }
        box.getChildren().addAll(title, cards);
        return box;
    }

    /** Una tarjeta: las teclas a la izquierda y la explicación a la derecha. */
    private static Node card(I18n i18n, Shortcut shortcut) {
        HBox keys = new HBox(6);
        keys.setAlignment(Pos.CENTER_LEFT);
        keys.getStyleClass().add("help-keys");
        keys.getChildren().addAll(caps(i18n, shortcut.keys()));

        Label action = new Label(i18n.t(shortcut.actionKey()));
        action.getStyleClass().add("help-action");
        action.setWrapText(true);
        HBox.setHgrow(action, Priority.ALWAYS);

        HBox card = new HBox(14, keys, action);
        card.setAlignment(Pos.CENTER_LEFT);
        card.getStyleClass().add("help-card");
        return card;
    }

    /** Recuadros de una combinación, con un «+» entre ellos. */
    private static List<Node> caps(I18n i18n, String[] keys) {
        List<Node> nodes = new ArrayList<>();
        for (int index = 0; index < keys.length; index++) {
            if (index > 0) {
                Label plus = new Label("+");
                plus.getStyleClass().add("help-plus");
                nodes.add(plus);
            }
            nodes.add(cap(keyLabel(i18n, keys[index])));
        }
        return nodes;
    }

    /** Un recuadro de tecla. */
    private static Label cap(String text) {
        Label cap = new Label(text);
        cap.getStyleClass().add("keycap");
        return cap;
    }

    /** Nombre de la tecla traducido si el bundle lo trae; si no, el nombre tal cual. */
    private static String keyLabel(I18n i18n, String key) {
        String bundleKey = "shortcuts.key." + key.toLowerCase(Locale.ROOT);
        return i18n.bundle().containsKey(bundleKey) ? i18n.t(bundleKey) : key;
    }
}
