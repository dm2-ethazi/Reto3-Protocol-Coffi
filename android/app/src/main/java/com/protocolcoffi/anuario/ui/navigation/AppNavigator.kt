package com.protocolcoffi.anuario.ui.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue

/** Pestañas principales de la barra inferior. */
enum class TabId { ANUARIO, RETRATO, VIDEO, GPS }

/**
 * Destino único de la app.
 *
 * La navegación es deliberadamente plana (sin `navigation-compose`): un destino raíz por
 * pestaña y dos pantallas hijas, [Detail] y [Settings]. Así el botón «atrás» del sistema y
 * el de la cabecera comparten exactamente la misma lógica.
 */
sealed interface AppDestination {
    data class Tab(val tab: TabId) : AppDestination
    data class Detail(val slug: String) : AppDestination
    data object Settings : AppDestination

    /** Pestaña a la que pertenece este destino (para la barra inferior). */
    fun tabOrNull(): TabId? = (this as? Tab)?.tab
}

/**
 * Pila mínima de navegación con un solo nivel de profundidad.
 *
 * Guarda el destino anterior completo, de modo que «atrás» desde Ajustes vuelve a la ficha
 * si se abrió desde ella, y desde una ficha vuelve a su pestaña. Se serializa como texto en
 * `rememberSaveable`, por lo que sobrevive a rotaciones sin guardar objetos del dominio.
 */
class AppNavigator(initial: AppDestination = AppDestination.Tab(TabId.ANUARIO)) {

    var current: AppDestination by mutableStateOf(initial)
        private set

    private var previous: AppDestination? by mutableStateOf(null)

    /** Pestaña que debe quedar activa en la barra inferior. */
    val activeTab: TabId
        get() = current.tabOrNull() ?: previous?.tabOrNull() ?: TabId.ANUARIO

    /** Estamos en una pestaña raíz (no en ficha ni ajustes). */
    val isRoot: Boolean get() = current is AppDestination.Tab

    fun selectTab(tab: TabId) {
        previous = null
        current = AppDestination.Tab(tab)
    }

    fun openDetail(slug: String) {
        previous = current
        current = AppDestination.Detail(slug)
    }

    fun openSettings() {
        previous = current
        current = AppDestination.Settings
    }

    /** Vuelve a la pantalla desde la que se abrió la actual. */
    fun back() {
        current = previous ?: AppDestination.Tab(TabId.ANUARIO)
        previous = null
    }

    fun encode(): String =
        "${previous?.encodeDestination().orEmpty()}#${current.encodeDestination()}"

    private fun AppDestination.encodeDestination(): String = when (this) {
        is AppDestination.Tab -> "tab:${tab.name}"
        is AppDestination.Detail -> "detail:$slug"
        AppDestination.Settings -> "settings"
    }

    companion object {
        private fun decodeDestination(raw: String): AppDestination? = when {
            raw.startsWith("detail:") -> AppDestination.Detail(raw.removePrefix("detail:"))
            raw == "settings" -> AppDestination.Settings
            raw.startsWith("tab:") -> AppDestination.Tab(
                runCatching { TabId.valueOf(raw.removePrefix("tab:")) }.getOrDefault(TabId.ANUARIO)
            )
            else -> null
        }

        fun decode(raw: String): AppNavigator {
            val parts = raw.split('#', limit = 2)
            val navigator = AppNavigator(
                decodeDestination(parts.getOrNull(1).orEmpty())
                    ?: AppDestination.Tab(TabId.ANUARIO)
            )
            navigator.previous = decodeDestination(parts.firstOrNull().orEmpty())
            return navigator
        }

        /** `Saver` de Compose para sobrevivir a rotaciones y muerte del proceso. */
        val StateSaver: Saver<AppNavigator, String> = Saver(
            save = { it.encode() },
            restore = { decode(it) }
        )
    }
}
