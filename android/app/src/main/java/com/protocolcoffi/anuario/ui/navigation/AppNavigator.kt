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

/** Guarda la pila completa en rememberSaveable. */
class AppNavigator(initial: AppDestination = AppDestination.Tab(TabId.ANUARIO)) {

    var current: AppDestination by mutableStateOf(initial)
        private set

    private var backStack: List<AppDestination> by mutableStateOf(emptyList())

    /** Pestaña que debe quedar activa en la barra inferior. */
    val activeTab: TabId
        get() = current.tabOrNull() ?: backStack.lastOrNull { it is AppDestination.Tab }?.tabOrNull() ?: TabId.ANUARIO

    /** Estamos en una pestaña raíz (no en ficha ni ajustes). */
    val isRoot: Boolean get() = current is AppDestination.Tab

    fun selectTab(tab: TabId) {
        backStack = emptyList()
        current = AppDestination.Tab(tab)
    }

    fun openDetail(slug: String) = open(AppDestination.Detail(slug))

    fun openSettings() = open(AppDestination.Settings)

    private fun open(destination: AppDestination) {
        if (destination == current) return
        backStack = backStack + current
        current = destination
    }

    fun back() {
        current = backStack.lastOrNull() ?: AppDestination.Tab(TabId.ANUARIO)
        backStack = backStack.dropLast(1)
    }

    fun encode(): String =
        (backStack + current).joinToString("#") { it.encodeDestination() }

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
            val parts = raw.split('#')
            val navigator = AppNavigator(
                decodeDestination(parts.last()) ?: AppDestination.Tab(TabId.ANUARIO)
            )
            navigator.backStack = parts.dropLast(1).mapNotNull(::decodeDestination)
            return navigator
        }

        /** `Saver` de Compose para sobrevivir a rotaciones y muerte del proceso. */
        val StateSaver: Saver<AppNavigator, String> = Saver(
            save = { it.encode() },
            restore = { decode(it) }
        )
    }
}
