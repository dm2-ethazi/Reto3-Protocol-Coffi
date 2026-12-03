package com.dm2.anuario.desktop;

/**
 * Punto de entrada del fat JAR.
 *
 * <p>
 * Arranca la aplicación desde una clase que no hereda de {@code Application}:
 * así el JAR
 * sombreado se puede ejecutar con {@code java -jar} sin el módulo de JavaFX en
 * el módulo path.
 * </p>
 */
public final class Launcher {

    /** Clase de arranque: solo expone {@code main}, no se instancia. */
    private Launcher() {
    }

    /** Delega en {@link App#main(String[])} sin cargar JavaFX desde esta clase. */
    public static void main(String[] args) {
        App.main(args);
    }
}
