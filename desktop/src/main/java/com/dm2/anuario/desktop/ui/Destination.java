package com.dm2.anuario.desktop.ui;

/** Pantallas del cliente (§6.2). Informes y Medios llegan con #11; aquí están las de #10. */
public enum Destination {
    ANUARIO("anuario", "nav.anuario"),
    FICHA("ficha", "nav.ficha"),
    EDITOR("editor", "nav.editor"),
    AJUSTES("ajustes", "nav.ajustes"),
    USUARIOS("usuarios", "nav.usuarios"),
    CAPAS("capas", "nav.capas"),
    COPIAS("copias", "nav.copias");

    /** Nombre del FXML de la pantalla, sin extensión. */
    private final String fxml;

    /** Clave del título en el bundle de traducciones. */
    private final String titleKey;

    /** @param fxml nombre del FXML en {@code /fxml} @param titleKey clave del título en el bundle */
    Destination(String fxml, String titleKey) {
        this.fxml = fxml;
        this.titleKey = titleKey;
    }

    /** Fichero FXML que hay que cargar para esta pantalla. */
    public String fxml() {
        return fxml + ".fxml";
    }

    /** Clave de traducción del título que se muestra en la cabecera. */
    public String titleKey() {
        return titleKey;
    }
}
