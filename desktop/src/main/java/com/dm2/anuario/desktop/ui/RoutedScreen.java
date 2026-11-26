package com.dm2.anuario.desktop.ui;

/** Controlador que necesita saber con qué dato se ha abierto su pantalla. */
public interface RoutedScreen {

    void onShown(Route route);
}
