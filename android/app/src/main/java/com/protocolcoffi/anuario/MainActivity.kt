package com.protocolcoffi.anuario

import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.graphics.toArgb
import androidx.core.os.LocaleListCompat
import com.protocolcoffi.anuario.data.SettingsStore
import com.protocolcoffi.anuario.ui.AppRoot
import com.protocolcoffi.anuario.ui.theme.AnuarioColors
import com.protocolcoffi.anuario.ui.theme.AnuarioTheme

/**
 * Actividad única de la app.
 *
 * Aplica el idioma guardado (entre los 12 disponibles) antes de componer, habilita dibujo de
 * borde a borde coordinado con la paleta (verde profundo arriba, pergamino abajo) y delega toda
 * la interfaz en [AppRoot].
 */
class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, AnuarioColors.VerdeOscuro.toArgb())
        )

        // Idioma de interfaz en caliente sin reiniciar la app (AppCompat per-app locales).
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
