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
 * pestaña y tres pantallas hijas: [Detail], [Capture] y [Settings].
 */
sealed interface AppDestination {
    /** Pantalla de la barra inferior. */
    data class Tab(val tab: TabId) : AppDestination
    /** Ficha de un personaje. */
    data class Detail(val slug: String) : AppDestination

    /** Retrato, vídeo o GPS abierto desde una ficha: el personaje queda fijo y Atrás vuelve a ella. */
    data class Capture(val tab: TabId, val slug: String) : AppDestination
    /** Pantalla de ajustes. */
    data object Settings : AppDestination

    /** Pestaña a la que pertenece este destino (para la barra inferior). */
    fun tabOrNull(): TabId? = (this as? Tab)?.tab
}

/** Guarda la pila completa en rememberSaveable con profundidad acotada y escape seguro de delimitadores. */
class AppNavigator(initial: AppDestination = AppDestination.Tab(TabId.ANUARIO)) {

    var current: AppDestination by mutableStateOf(initial)
        private set

    private var backStack: List<AppDestination> by mutableStateOf(emptyList())

    /** Pestaña que debe quedar activa en la barra inferior. */
    val activeTab: TabId
        get() = current.tabOrNull() ?: backStack.lastOrNull { it is AppDestination.Tab }?.tabOrNull() ?: TabId.ANUARIO

    /** Estamos en una pestaña raíz (no en ficha ni ajustes). */
    val isRoot: Boolean get() = current is AppDestination.Tab

    val retainedDetailSlug: String?
        get() = (current as? AppDestination.Detail)?.slug
            ?: backStack.filterIsInstance<AppDestination.Detail>().lastOrNull()?.slug

    internal val depth: Int get() = backStack.size + 1

    /** Selecciona una pestaña raíz y vacía la pila secundaria. */
    fun selectTab(tab: TabId) {
        backStack = emptyList()
        current = AppDestination.Tab(tab)
    }

    /** Navega a la ficha del personaje [slug]. */
    fun openDetail(slug: String) = open(AppDestination.Detail(slug))

    /** Abre la captura de [tab] fijada al personaje [slug]. */
    fun openCapture(tab: TabId, slug: String) = open(AppDestination.Capture(tab, slug))

    /** Abre la pantalla de ajustes. */
    fun openSettings() = open(AppDestination.Settings)

    /** Abre un destino; si ya estaba en la pila, vuelve a él. */
    private fun open(destination: AppDestination) {
        if (destination == current) return
        val existingIndex = backStack.indexOf(destination)
        if (existingIndex >= 0) {
            backStack = backStack.take(existingIndex)
            current = destination
            return
        }
        val nextStack = backStack + current
        backStack = if (nextStack.size > MAX_BACKSTACK) {
            val root = nextStack.firstOrNull { it is AppDestination.Tab }
            val tail = nextStack.takeLast(MAX_BACKSTACK - if (root != null) 1 else 0)
            if (root != null && tail.firstOrNull() != root) listOf(root) + tail else tail
        } else {
            nextStack
        }
        current = destination
    }

    /** Retrocede un nivel en la pila o vuelve a la pestaña del anuario. */
    fun back() {
        current = backStack.lastOrNull() ?: AppDestination.Tab(TabId.ANUARIO)
        backStack = backStack.dropLast(1)
    }

    /** Serializa la pila de navegación actual para conservarla entre recreaciones. */
    fun encode(): String =
        (backStack + current).joinToString("#") { it.encodeDestination() }

    /** Convierte el destino en texto para guardarlo. */
    private fun AppDestination.encodeDestination(): String = when (this) {
        is AppDestination.Tab -> "tab:${tab.name}"
        is AppDestination.Detail -> "detail:${escapeSegment(slug)}"
        is AppDestination.Capture -> "capture:${tab.name}:${escapeSegment(slug)}"
        AppDestination.Settings -> "settings"
    }

    companion object {
        internal const val MAX_BACKSTACK = 32

        /** Protege los caracteres que separan los destinos guardados. */
        private fun escapeSegment(value: String): String =
            value.replace("%", "%25").replace("#", "%23")

        /** Recupera el texto original de un segmento protegido. */
        private fun unescapeSegment(value: String): String =
            value.replace("%23", "#").replace("%25", "%")

        /** Reconstruye un destino guardado; devuelve `null` si no es válido. */
        private fun decodeDestination(raw: String): AppDestination? = when {
            raw.startsWith("detail:") -> {
                val slug = unescapeSegment(raw.removePrefix("detail:"))
                if (slug.isEmpty()) null else AppDestination.Detail(slug)
            }
            raw.startsWith("capture:") -> {
                val parts = raw.removePrefix("capture:").split(':', limit = 2)
                val tab = runCatching { TabId.valueOf(parts[0]) }.getOrNull()
                val slug = unescapeSegment(parts.getOrElse(1) { "" })
                if (tab == null || slug.isEmpty()) null else AppDestination.Capture(tab, slug)
            }
            raw == "settings" -> AppDestination.Settings
            raw.startsWith("tab:") -> AppDestination.Tab(
                runCatching { TabId.valueOf(raw.removePrefix("tab:")) }.getOrDefault(TabId.ANUARIO)
            )
            else -> null
        }

        /** Reconstruye un [AppNavigator] desde la cadena generada por [encode]. */
        fun decode(raw: String): AppNavigator {
            val parts = raw.split('#').takeLast(MAX_BACKSTACK + 1)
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
