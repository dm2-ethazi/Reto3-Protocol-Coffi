package com.dm2.anuario.desktop.ui;

import javafx.scene.Scene;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Tema claro (pergamino) u oscuro (tinta) sobre el mismo CSS (contrato §7.1). */
public final class Theme {

    /** Utilidad estática: no se instancia. */
    private Theme() {
    }

    /**
     * Aplica el tema: la hoja base siempre y, encima, la oscura. Cambiar de tema es solo
     * cambiar la lista de hojas, sin reconstruir la escena.
     */
    public static void apply(Scene scene, String theme) {
        if (scene == null) {
            return;
        }
        List<String> sheets = new ArrayList<>();
        sheets.add(Objects.requireNonNull(Theme.class.getResource("/css/anuario.css")).toExternalForm());
        if ("dark".equalsIgnoreCase(theme)) {
            sheets.add(Objects.requireNonNull(Theme.class.getResource("/css/dark.css")).toExternalForm());
        }
        scene.getStylesheets().setAll(sheets);
    }
}
