package com.protocolcoffi.anuario

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.protocolcoffi.anuario.data.SettingsStore
import com.protocolcoffi.anuario.ui.AppRoot
import com.protocolcoffi.anuario.ui.theme.AnuarioTheme

/**
 * Actividad única de la app.
 *
 * Aplica el idioma guardado (ES/EN) antes de componer y delega toda la interfaz en
 * [AppRoot]. Es `AppCompatActivity` porque `AppCompatDelegate` necesita un contexto con
 * preferencias por app para cambiar de idioma sin reiniciar.
 */
class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Idioma de interfaz ES/EN sin reiniciar la app a mano (AppCompat per-app locales).
        val stored = SettingsStore(this).language
        val current = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        if (current.substringBefore('-').substringBefore('_') != stored) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(stored))
        }

        setContent {
            AnuarioTheme {
                AppRoot()
            }
        }
    }
}
