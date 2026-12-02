package com.protocolcoffi.anuario

import android.app.Application
import coil.Coil
import coil.ImageLoader
import com.protocolcoffi.anuario.data.ApiHttp
import com.protocolcoffi.anuario.data.SettingsStore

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
