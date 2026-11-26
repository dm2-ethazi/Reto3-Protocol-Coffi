package com.dm2.anuario.desktop.ui;

/** Pantallas del cliente (§6.2). Informes y Medios llegan con #11; aquí están las de #10. */
public enum Destination {
    ANUARIO("anuario", "nav.anuario"),
    FICHA("ficha", "nav.ficha"),
    EDITOR("editor", "nav.editor"),
    CAPAS("capas", "nav.capas"),
    AJUSTES("ajustes", "nav.ajustes");

    private final String fxml;
    private final String titleKey;

    Destination(String fxml, String titleKey) {
        this.fxml = fxml;
        this.titleKey = titleKey;
    }

    public String fxml() {
        return fxml + ".fxml";
    }

    public String titleKey() {
        return titleKey;
    }
}
