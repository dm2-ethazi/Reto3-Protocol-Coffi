package com.dm2.anuario.desktop.ui;

import com.dm2.anuario.desktop.api.ApiClient;
import com.dm2.anuario.desktop.config.AppConfig;
import com.dm2.anuario.desktop.i18n.I18n;

/** Dependencias compartidas por los controladores FXML. */
public abstract class BaseController {

    protected ApiClient api;
    protected I18n i18n;
    protected AppConfig config;
    protected Navigator nav;

    public void init(ApiClient api, I18n i18n, AppConfig config, Navigator nav) {
        this.api = api;
        this.i18n = i18n;
        this.config = config;
        this.nav = nav;
    }
}
