package com.dm2.anuario.desktop.i18n;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/** Traducciones de la interfaz: español e inglés (contrato §6.2). */
public final class I18n {

    /** Ruta base de los bundles: {@code i18n/messages_es.properties} y {@code _en}. */
    private static final String BUNDLE = "i18n.messages";

    /** Código del idioma activo ({@code es} o {@code en}). */
    private String language;

    /** Bundle cargado para el idioma activo. */
    private ResourceBundle bundle;

    /** Carga el bundle del idioma pedido (español si el valor no se reconoce). */
    public I18n(String language) {
        setLanguage(language);
    }

    /** Código del idioma activo. */
    public String language() {
        return language;
    }

    /** Cambia de bundle en caliente: Ajustes lo aplica sin reiniciar la aplicación. */
    public void setLanguage(String value) {
        this.language = "en".equalsIgnoreCase(value) ? "en" : "es";
        this.bundle = ResourceBundle.getBundle(BUNDLE, Locale.of(this.language));
    }

    /** Bundle activo, que es el que recibe el {@code FXMLLoader} para los textos de los FXML. */
    public ResourceBundle bundle() {
        return bundle;
    }

    /**
     * Traduce una clave. Si la clave falta se devuelve la propia clave: en la pantalla se ve qué
     * texto falta, en vez de romperse la vista.
     */
    public String t(String key, Object... arguments) {
        String pattern;
        try {
            pattern = bundle.getString(key);
        } catch (MissingResourceException missing) {
            return key;
        }
        return arguments.length == 0 ? pattern : MessageFormat.format(pattern, arguments);
    }

    /** Texto localizado de un código de error del catálogo del contrato (§3.1). */
    public String error(String code) {
        String key = "error." + (code == null || code.isBlank() ? "UNKNOWN" : code);
        try {
            return bundle.getString(key);
        } catch (MissingResourceException missing) {
            return code == null ? bundle.getString("error.UNKNOWN") : code;
        }
    }

    /** Nombre de casa, o el texto «sin casa» cuando el campo llega vacío. */
    public String house(String house) {
        if (house == null || house.isBlank()) {
            return t("house.none");
        }
        return house;
    }

    /** Etiqueta del rol canónico; un valor heredado que no esté en la lista se muestra tal cual. */
    public String role(String role) {
        if (role == null || role.isBlank()) {
            return t("role.none");
        }
        String key = "role." + role.toLowerCase(Locale.ROOT);
        String label = t(key);
        return label.equals(key) ? role : label;
    }
}
