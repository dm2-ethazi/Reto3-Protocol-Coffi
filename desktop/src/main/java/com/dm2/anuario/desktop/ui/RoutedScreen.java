package com.dm2.anuario.desktop.ui;

/** Controlador que necesita saber con qué dato se ha abierto su pantalla. */
public interface RoutedScreen {

    /** Recibe la ruta con la que se ha abierto la pantalla (slug de ficha o personaje a editar). */
    void onShown(Route route);
}
