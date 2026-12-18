package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.config.AppConfig;
import com.dm2.anuario.desktop.i18n.I18n;

/** Dependencias compartidas por los controladores FXML. */
public abstract class BaseController {

    /** Cliente HTTP del contrato. */
    protected ApiClient api;

    /** Traducciones del idioma activo. */
    protected I18n i18n;

    /** Configuración: preferencias locales y sesión en memoria. */
    protected AppConfig config;

    /** Navegación entre pantallas; nulo en el propio shell. */
    protected Navigator nav;

    /**
     * Inyecta las dependencias de la aplicación; lo llama {@code ViewLoader} al crear el
     * controlador, antes de que FXML llame a {@code initialize()}.
     */
    public void init(ApiClient api, I18n i18n, AppConfig config, Navigator nav) {
        this.api = api;
        this.i18n = i18n;
        this.config = config;
        this.nav = nav;
    }
}
