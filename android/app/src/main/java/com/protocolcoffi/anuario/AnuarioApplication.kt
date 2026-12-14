package com.protocolcoffi.anuario

import android.app.Application
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.protocolcoffi.anuario.data.ApiHttp
import com.protocolcoffi.anuario.data.SettingsStore
import java.io.File

/**
 * Punto de arranque del proceso.
 *
 * Sella y recupera la sesión segura antes de la primera pantalla, configura Coil con caché
 * acotada sobre el mismo cliente HTTP fijado al origen autorizado y purga temporales huérfanos.
 */
class AnuarioApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        SettingsStore(this).loadIntoSession()
        cleanupOrphanMediaCache()
        Coil.setImageLoader(
            ImageLoader.Builder(this)
                .okHttpClient { ApiHttp.client }
                .memoryCache {
                    MemoryCache.Builder(this)
                        .maxSizePercent(0.20)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(File(cacheDir, "image_cache"))
                        .maxSizeBytes(48L * 1024L * 1024L)
                        .build()
                }
                .crossfade(true)
                .build()
        )
    }

    private fun cleanupOrphanMediaCache() {
        val cacheRoot = cacheDir
        val startup = System.currentTimeMillis()
        Thread({
            listOf("videos", "camara", "capturas").forEach { folder ->
                File(cacheRoot, folder).listFiles()?.forEach { file ->
                    if (file.isFile && file.lastModified() < startup) file.delete()
                }
            }
        }, "anuario-cache-cleanup").start()
    }
}
