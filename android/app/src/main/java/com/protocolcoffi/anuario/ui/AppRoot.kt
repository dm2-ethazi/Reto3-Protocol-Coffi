package com.protocolcoffi.anuario.ui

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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.ui.a11y.rememberReducedMotion
import com.protocolcoffi.anuario.ui.components.AnuarioTopBar
import com.protocolcoffi.anuario.ui.components.BottomNav
import com.protocolcoffi.anuario.ui.components.rememberDetailPlayback
import com.protocolcoffi.anuario.ui.navigation.AppDestination
import com.protocolcoffi.anuario.ui.navigation.AppNavigator
import com.protocolcoffi.anuario.ui.navigation.TabId
import com.protocolcoffi.anuario.ui.screens.AnuarioScreen
import com.protocolcoffi.anuario.ui.screens.DetailScreen
import com.protocolcoffi.anuario.ui.screens.GpsScreen
import com.protocolcoffi.anuario.ui.screens.LoginScreen
import com.protocolcoffi.anuario.ui.screens.PortraitScreen
import com.protocolcoffi.anuario.ui.screens.SettingsScreen
import com.protocolcoffi.anuario.ui.screens.VideoScreen
import com.protocolcoffi.anuario.ui.state.OpOutcome
import com.protocolcoffi.anuario.ui.theme.AnuarioColors

/**
 * Raíz de la interfaz: puerta de inicio de sesión, cabecera editorial, transición entre
 * destinos y barra inferior.
 */
@Composable
fun AppRoot(vm: AppViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val navigator = rememberSaveable(saver = AppNavigator.StateSaver) { AppNavigator() }
    var lastLogoutEpoch by rememberSaveable { mutableIntStateOf(0) }
    val reducedMotion = rememberReducedMotion()

    LaunchedEffect(state.logoutEpoch) {
        if (state.logoutEpoch != lastLogoutEpoch) {
            lastLogoutEpoch = state.logoutEpoch
            navigator.selectTab(TabId.ANUARIO)
        }
    }

    if (!state.isAuthenticated) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(AnuarioColors.Pergamino)
                .imePadding()
                .navigationBarsPadding()
        ) {
            AnuarioTopBar(
                title = stringResource(R.string.app_name),
                languageTag = state.language,
                onBack = null,
                onSettings = null,
                onSelectLanguage = vm::setLanguage
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                contentAlignment = Alignment.TopCenter
            ) {
                LoginScreen(
                    state = state,
                    onLogin = vm::login,
                    onClearError = vm::clearLoginError
                )
            }
        }
        return
    }

    val destination = navigator.current
    val retainedCharacter = navigator.retainedDetailSlug?.let(state::personaje)
    val playback = rememberDetailPlayback(
        personaje = retainedCharacter,
        authEpoch = state.authEpoch,
        onUnauthorized = vm::onSessionUnauthorized
    )
    LaunchedEffect(destination, playback) {
        if (destination !is AppDestination.Detail) playback?.pause()
    }
    val showBottomNav = navigator.isRoot && WindowInsets.ime.getBottom(LocalDensity.current) == 0

    LaunchedEffect(destination, state.isAuthenticated) {
        if (!state.isAuthenticated) return@LaunchedEffect
        when (destination) {
            is AppDestination.Detail -> vm.openDetail(destination.slug)
            is AppDestination.Tab -> if (destination.tab != TabId.ANUARIO) vm.ensurePickerCharacters()
            is AppDestination.Capture -> vm.openDetail(destination.slug)
            AppDestination.Settings -> Unit
        }
    }

    BackHandler(enabled = !navigator.isRoot) { navigator.back() }

    val title = when (destination) {
        AppDestination.Settings -> stringResource(R.string.title_settings)
        is AppDestination.Detail -> stringResource(R.string.title_detail)
        is AppDestination.Capture -> tabTitle(destination.tab)
        is AppDestination.Tab -> tabTitle(destination.tab)
    }
    val accountSubtitle = if (destination == AppDestination.Tab(TabId.ANUARIO)) {
        state.activeAccount?.let { stringResource(R.string.active_account_subtitle, it) }
    } else {
        null
    }

    // Con `lockedSlug` la pantalla sale de una ficha: personaje fijo y vuelta a esa misma ficha.
    val captureScreen: @Composable (TabId, String?, AppDestination) -> Unit = { tab, lockedSlug, origin ->
        val active = origin == destination
        val openDetail: (String) -> Unit = { slug ->
            if (navigator.current == origin) navigator.openDetail(slug)
        }
        when (tab) {
            TabId.RETRATO -> PortraitScreen(
                state = state,
                active = active,
                vm = vm,
                lockedSlug = lockedSlug,
                onOpenDetail = openDetail
            )

            TabId.VIDEO -> VideoScreen(
                state = state,
                active = active,
                reducedMotion = reducedMotion,
                vm = vm,
                lockedSlug = lockedSlug,
                onOpenDetail = openDetail
            )

            TabId.GPS -> GpsScreen(
                state = state,
                active = active,
                reducedMotion = reducedMotion,
                vm = vm,
                lockedSlug = lockedSlug,
                onOpenDetail = openDetail
            )

            TabId.ANUARIO -> Unit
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
            subtitle = accountSubtitle,
            languageTag = state.language,
            onBack = if (navigator.isRoot) null else navigator::back,
            onSettings = if (destination is AppDestination.Settings) null else navigator::openSettings,
            onSelectLanguage = vm::setLanguage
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
                        personaje = state.personaje(currentDest.slug),
                        onRetry = { vm.openDetail(currentDest.slug, force = true) },
                        onOpenSettings = navigator::openSettings,
                        onOpenPortrait = { slug -> navigator.openCapture(TabId.RETRATO, slug) },
                        onOpenVideo = { slug -> navigator.openCapture(TabId.VIDEO, slug) },
                        onOpenGps = { slug -> navigator.openCapture(TabId.GPS, slug) },
                        playback = playback?.takeIf { it.slug == currentDest.slug }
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
                            onOpenSettings = navigator::openSettings,
                            onResumePendingUpload = {
                                val pendingSlug = state.pendingVideoUpload?.slug
                                navigator.selectTab(TabId.VIDEO)
                                vm.resumeVideoUpload { outcome ->
                                    if (outcome == OpOutcome.Ok && pendingSlug != null) {
                                        navigator.openDetail(pendingSlug)
                                    }
                                }
                            },
                            onDiscardPendingUpload = vm::discardPendingVideoUpload
                        )

                        else -> captureScreen(currentDest.tab, null, currentDest)
                    }

                    is AppDestination.Capture ->
                        captureScreen(currentDest.tab, currentDest.slug, currentDest)
                }
            }
        }

        if (showBottomNav) {
            BottomNav(current = navigator.activeTab, onSelect = navigator::selectTab)
        }
    }
}

/** Título de la cabecera para cada pestaña. */
@Composable
private fun tabTitle(tab: TabId): String = stringResource(
    when (tab) {
        TabId.ANUARIO -> R.string.title_anuario
        TabId.RETRATO -> R.string.title_retrato
        TabId.VIDEO -> R.string.title_video
        TabId.GPS -> R.string.title_gps
    }
)
