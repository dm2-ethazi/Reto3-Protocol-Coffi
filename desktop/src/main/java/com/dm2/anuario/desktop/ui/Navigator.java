package com.dm2.anuario.desktop.ui;

/** Navegación que el shell ofrece a las pantallas. */
public interface Navigator {

    /** Abre una pantalla principal del menú lateral. */
    void show(Destination destination);

    /** Abre la ficha de lectura de un personaje concreto. */
    void showFicha(String slug);

    /** Abre el editor; {@code null} significa «alta de un personaje nuevo». */
    void showEditor(com.dm2.anuario.desktop.model.Character character);

    /** Vuelve a la pantalla anterior del historial o al Anuario si no hay vuelta. */
    void back();

    /** Recarga la pantalla actual con el idioma ya cambiado. */
    void reloadI18n();

    /** Aplica el tema claro u oscuro a la escena. */
    void themeChanged();

    /** Cierra la sesión y vuelve a la portada; es la única salida del shell. */
    void logout();
}
