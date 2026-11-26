package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.model.Character;

/** Pantalla actual y el dato que la acompaña (slug de la ficha o personaje del editor). */
public record Route(Destination destination, String slug, Character character) {

    public static Route anuario() {
        return new Route(Destination.ANUARIO, null, null);
    }

    public static Route capas() {
        return new Route(Destination.CAPAS, null, null);
    }

    public static Route ajustes() {
        return new Route(Destination.AJUSTES, null, null);
    }

    public static Route ficha(String slug) {
        return new Route(Destination.FICHA, slug, null);
    }

    public static Route editor(Character character) {
        return new Route(Destination.EDITOR, null, character);
    }
}
