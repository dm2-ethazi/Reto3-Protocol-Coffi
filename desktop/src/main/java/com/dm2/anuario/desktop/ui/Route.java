package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.model.Character;

/** Pantalla actual y el dato que la acompaña (slug de la ficha o personaje del editor). */
public record Route(Destination destination, String slug, Character character) {

    /** Anuario: listado con filtros y paginación. */
    public static Route anuario() {
        return new Route(Destination.ANUARIO, null, null);
    }

    /** Ajustes: URL del servidor, token, idioma y tema. */
    public static Route ajustes() {
        return new Route(Destination.AJUSTES, null, null);
    }

    /** Usuarios: lista y gestión de cuentas (solo rol admin). */
    public static Route usuarios() {
        return new Route(Destination.USUARIOS, null, null);
    }

    /** Capas de persistencia, consultas XQuery e informe de importación. */
    public static Route capas() {
        return new Route(Destination.CAPAS, null, null);
    }

    /** Ficha de lectura de un personaje. */
    public static Route ficha(String slug) {
        return new Route(Destination.FICHA, slug, null);
    }

    /** Editor de un personaje existente o, con {@code null}, alta de uno nuevo. */
    public static Route editor(Character character) {
        return new Route(Destination.EDITOR, null, character);
    }
}
