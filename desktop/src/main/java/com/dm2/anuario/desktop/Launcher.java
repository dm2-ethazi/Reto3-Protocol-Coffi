package com.dm2.anuario.desktop;

/**
 * Punto de entrada del fat JAR.
 *
 * <p>Arranca la aplicación desde una clase que no hereda de {@code Application}: así el JAR
 * sombreado se puede ejecutar con {@code java -jar} sin el módulo de JavaFX en el módulo path.</p>
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        App.main(args);
    }
}
