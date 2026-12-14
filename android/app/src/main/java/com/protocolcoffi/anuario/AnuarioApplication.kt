package com.protocolcoffi.anuario

import android.app.Application
import coil.Coil
import coil.ImageLoader
import com.protocolcoffi.anuario.data.ApiHttp
import com.protocolcoffi.anuario.data.SettingsStore

/**
 * Punto de arranque del proceso.
 *
 * Recupera la sesión (URL y token) antes de la primera pantalla y configura Coil con el
 * mismo cliente OkHttp de la API, de modo que los retratos y el vídeo viajen con Bearer.
 */
class AnuarioApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        SettingsStore(this).loadIntoSession()
        Coil.setImageLoader(
            ImageLoader.Builder(this)
                .okHttpClient { ApiHttp.client }
                .crossfade(true)
                .build()
        )
    }
}
