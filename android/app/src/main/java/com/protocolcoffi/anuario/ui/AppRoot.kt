package com.protocolcoffi.anuario.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.ui.components.AnuarioTopBar
import com.protocolcoffi.anuario.ui.components.BottomNav
import com.protocolcoffi.anuario.ui.navigation.AppDestination
import com.protocolcoffi.anuario.ui.navigation.AppNavigator
import com.protocolcoffi.anuario.ui.navigation.TabId
import com.protocolcoffi.anuario.ui.screens.AnuarioScreen
import com.protocolcoffi.anuario.ui.screens.DetailScreen
import com.protocolcoffi.anuario.ui.screens.GpsScreen
import com.protocolcoffi.anuario.ui.screens.PortraitScreen
import com.protocolcoffi.anuario.ui.screens.SettingsScreen
import com.protocolcoffi.anuario.ui.screens.VideoScreen
import com.protocolcoffi.anuario.ui.theme.AnuarioColors

/**
 * Raíz de la interfaz: cabecera, contenido y barra inferior.
 *
 * Este archivo solo compone; la navegación está en [AppNavigator], el estado en
 * [AppViewModel] y cada pantalla en `ui/screens`. Añadir una pantalla nueva no obliga a
 * tocar las demás.
 */
@Composable
fun AppRoot(vm: AppViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val navigator = rememberSaveable(saver = AppNavigator.StateSaver) { AppNavigator() }
    val destination = navigator.current

    // El gesto o botón «atrás» del sistema cierra la ficha o los ajustes antes que la app.
    BackHandler(enabled = !navigator.isRoot) { navigator.back() }

    val title = when (destination) {
        AppDestination.Settings -> stringResource(R.string.title_settings)
        is AppDestination.Detail -> stringResource(R.string.title_detail)
        is AppDestination.Tab -> when (destination.tab) {
            TabId.ANUARIO -> stringResource(R.string.title_anuario)
            TabId.RETRATO -> stringResource(R.string.title_retrato)
            TabId.VIDEO -> stringResource(R.string.title_video)
            TabId.GPS -> stringResource(R.string.title_gps)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AnuarioColors.Pergamino)
            .imePadding()
    ) {
        AnuarioTopBar(
            title = title,
            languageTag = state.language,
            onBack = if (navigator.isRoot) null else navigator::back,
            onSettings = if (destination is AppDestination.Settings) null else navigator::openSettings,
            onToggleLanguage = {
                vm.setLanguage(if (state.language == "es") "en" else "es")
            }
        )

        Box(Modifier.weight(1f)) {
            when (destination) {
                AppDestination.Settings -> SettingsScreen(state = state, vm = vm)

                is AppDestination.Detail -> DetailScreen(
                    state = state,
                    personaje = state.detail?.takeIf { it.slug == destination.slug }
                        ?: state.characters.firstOrNull { it.slug == destination.slug },
                    onRetry = { vm.openDetail(destination.slug) },
                    onOpenSettings = navigator::openSettings,
                    onOpenPortrait = { slug ->
                        vm.selectCharacter(slug)
                        navigator.selectTab(TabId.RETRATO)
                    },
                    onOpenVideo = { slug ->
                        vm.selectCharacter(slug)
                        navigator.selectTab(TabId.VIDEO)
                    },
                    onOpenGps = { slug ->
                        vm.selectCharacter(slug)
                        navigator.selectTab(TabId.GPS)
                    }
                )

                is AppDestination.Tab -> when (destination.tab) {
                    TabId.ANUARIO -> AnuarioScreen(
                        state = state,
                        onQueryChange = vm::setQuery,
                        onHouseChange = vm::setHouse,
                        onLoadMore = vm::loadMore,
                        onSelect = navigator::openDetail,
                        onRetry = { vm.loadCharacters() },
                        onOpenSettings = navigator::openSettings
                    )

                    TabId.RETRATO -> PortraitScreen(
                        state = state,
                        vm = vm,
                        onOpenDetail = navigator::openDetail
                    )

                    TabId.VIDEO -> VideoScreen(
                        state = state,
                        vm = vm,
                        onOpenDetail = navigator::openDetail
                    )

                    TabId.GPS -> GpsScreen(
                        state = state,
                        vm = vm,
                        onOpenDetail = navigator::openDetail
                    )
                }
            }
        }

        if (navigator.isRoot) {
            BottomNav(current = navigator.activeTab, onSelect = navigator::selectTab)
        }
    }
}
