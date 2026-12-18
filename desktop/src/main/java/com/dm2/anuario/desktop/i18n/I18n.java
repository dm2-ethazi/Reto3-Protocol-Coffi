package com.dm2.anuario.desktop.i18n;

import java.text.MessageFormat;
import java.util.List;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/** Traducciones de la interfaz: doce idiomas (contrato §6.2). */
public final class I18n {

    /** Ruta base de los bundles: {@code i18n/messages_es.properties}, {@code _en}, {@code _zh}… */
    private static final String BUNDLE = "i18n.messages";

    /** Idiomas soportados, en el orden en que se muestran en Ajustes. */
    public static final List<String> LANGUAGES =
            List.of("es", "en", "eu", "ca", "gl", "fr", "de", "it", "pt", "zh", "ja", "ru");

    /** Código del idioma activo. */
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

    /** ¿Es un código de idioma soportado? */
    public static boolean supports(String code) {
        return code != null && LANGUAGES.contains(code.trim().toLowerCase(Locale.ROOT));
    }

    /** Cambia de bundle en caliente: Ajustes lo aplica sin reiniciar la aplicación. */
    public void setLanguage(String value) {
        String code = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        this.language = supports(code) ? code : "es";
        ResourceBundle own = ResourceBundle.getBundle(BUNDLE, Locale.of(this.language));
        this.bundle = "en".equals(this.language) ? own : new Fallback(own, englishBundle());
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

    /**
     * Etiqueta del rol canónico. Un personaje sin rol cae en «Otros», que es el cajón del contrato
     * para quien no es profesorado ni alumnado; así la ficha, la tabla y el filtro dicen lo mismo.
     * Un valor heredado que no esté en la lista se muestra tal cual.
     */
    public String role(String role) {
        if (role == null || role.isBlank()) {
            return t("role.none");
        }
        // El servidor llama «resto» al grupo que la interfaz llama «Otros».
        String value = "resto".equalsIgnoreCase(role) ? "otros" : role;
        String key = "role." + value.toLowerCase(Locale.ROOT);
        String label = t(key);
        return label.equals(key) ? role : label;
    }

    /** Bundle inglés, que es la recaída de cualquier clave que falte en el idioma activo. */
    private static ResourceBundle englishBundle() {
        return ResourceBundle.getBundle(BUNDLE, Locale.ENGLISH);
    }

    /**
     * Bundle del idioma activo que, si le falta una clave, la toma del inglés. Así una traducción
     * pendiente nunca rompe un FXML (que exige todas sus claves) ni enseña la clave en pantalla.
     */
    private static final class Fallback extends ResourceBundle {

        private final ResourceBundle own;

        /** Combina el idioma activo con los textos de respaldo en inglés. */
        Fallback(ResourceBundle own, ResourceBundle english) {
            this.own = own;
            setParent(english);
        }

        /** Busca la clave primero en el idioma activo. */
        @Override
        protected Object handleGetObject(String key) {
            return own.containsKey(key) ? own.getObject(key) : null;
        }

        /** Enumera las claves de ambos catálogos sin duplicarlas. */
        @Override
        public java.util.Enumeration<String> getKeys() {
            java.util.Set<String> keys = new java.util.LinkedHashSet<>(own.keySet());
            keys.addAll(parent.keySet());
            return java.util.Collections.enumeration(keys);
        }

        /** Devuelve la localidad del catálogo activo. */
        @Override
        public Locale getLocale() {
            return own.getLocale();
        }
    }
}
