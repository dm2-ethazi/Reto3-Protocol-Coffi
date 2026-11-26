package com.dm2.anuario.desktop.i18n;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/** Traducciones de la interfaz: español e inglés (contrato §6.2). */
public final class I18n {

    private static final String BUNDLE = "i18n.messages";

    private String language;
    private ResourceBundle bundle;

    public I18n(String language) {
        setLanguage(language);
    }

    public String language() {
        return language;
    }

    public void setLanguage(String value) {
        this.language = "en".equalsIgnoreCase(value) ? "en" : "es";
        this.bundle = ResourceBundle.getBundle(BUNDLE, Locale.of(this.language));
    }

    public ResourceBundle bundle() {
        return bundle;
    }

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

    public String house(String house) {
        if (house == null || house.isBlank()) {
            return t("house.none");
        }
        return house;
    }
}
