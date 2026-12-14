package com.protocolcoffi.anuario.ui

import androidx.compose.foundation.layout.ime
import androidx.compose.ui.platform.LocalDensity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.ui.a11y.rememberReducedMotion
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
 * Raíz de la interfaz: cabecera editorial, transición suave entre destinos y barra inferior.
 */
@Composable
fun AppRoot(vm: AppViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val navigator = rememberSaveable(saver = AppNavigator.StateSaver) { AppNavigator() }
    val destination = navigator.current
    val reducedMotion = rememberReducedMotion()
    val showBottomNav = navigator.isRoot && WindowInsets.ime.getBottom(LocalDensity.current) == 0

    LaunchedEffect(destination) {
        when (destination) {
            is AppDestination.Detail -> vm.openDetail(destination.slug)
            is AppDestination.Tab -> if (destination.tab != TabId.ANUARIO) vm.ensurePickerCharacters()
            AppDestination.Settings -> Unit
        }
    }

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
            .then(if (navigator.isRoot) Modifier else Modifier.navigationBarsPadding())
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

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
            contentAlignment = Alignment.TopCenter
        ) {
            AnimatedContent(
                targetState = destination,
                modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
                transitionSpec = {
                    if (reducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        fadeIn(tween(170)) togetherWith fadeOut(tween(130))
                    }
                },
                label = "destinationTransition"
            ) { currentDest ->
                when (currentDest) {
                    AppDestination.Settings -> SettingsScreen(state = state, vm = vm)

                    is AppDestination.Detail -> DetailScreen(
                        state = state,
                        personaje = state.detail?.takeIf { it.slug == currentDest.slug }
                            ?: state.characters.firstOrNull { it.slug == currentDest.slug }
                            ?: state.pickerCharacters.firstOrNull { it.slug == currentDest.slug },
                        onRetry = { vm.openDetail(currentDest.slug, force = true) },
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

                    is AppDestination.Tab -> when (currentDest.tab) {
                        TabId.ANUARIO -> AnuarioScreen(
                            state = state,
                            onQueryChange = vm::setQuery,
                            onRefresh = vm::refreshCharacters,
                            reducedMotion = reducedMotion,
                            onHouseChange = vm::setHouse,
                            onLoadMore = vm::loadMore,
                            onSelect = navigator::openDetail,
                            onClearFilters = vm::clearFilters,
                            onRetry = { vm.loadCharacters() },
                            onOpenSettings = navigator::openSettings
                        )

                        TabId.RETRATO -> PortraitScreen(
                            state = state,
                            active = currentDest == destination,
                            vm = vm,
                            onOpenDetail = { slug ->
                                if (navigator.current == currentDest) navigator.openDetail(slug)
                            }
                        )

                        TabId.VIDEO -> VideoScreen(
                            state = state,
                            active = currentDest == destination,
                            reducedMotion = reducedMotion,
                            vm = vm,
                            onOpenDetail = { slug ->
                                if (navigator.current == currentDest) navigator.openDetail(slug)
                            }
                        )

                        TabId.GPS -> GpsScreen(
                            state = state,
                            active = currentDest == destination,
                            reducedMotion = reducedMotion,
                            vm = vm,
                            onOpenDetail = { slug ->
                                if (navigator.current == currentDest) navigator.openDetail(slug)
                            }
                        )
                    }
                }
            }
        }

        if (showBottomNav) {
            BottomNav(current = navigator.activeTab, onSelect = navigator::selectTab)
        }
    }
}
