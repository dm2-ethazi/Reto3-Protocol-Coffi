package com.dm2.anuario.desktop.ui;

/** Navegación que el shell ofrece a las pantallas. */
public interface Navigator {

    void show(Destination destination);

    void showFicha(String slug);

    void showEditor(com.dm2.anuario.desktop.model.Character character);

    void back();

    /** Recarga la pantalla actual con el idioma ya cambiado. */
    void reloadI18n();

    /** Aplica el tema claro u oscuro a la escena. */
    void themeChanged();
}
