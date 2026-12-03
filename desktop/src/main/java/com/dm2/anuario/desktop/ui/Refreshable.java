package com.dm2.anuario.desktop.ui;

/** Pantalla que se puede recargar con F5. */
public interface Refreshable {

    /** Vuelve a pedir los datos al servidor conservando filtros y página (F5). */
    void refresh();
}
