package com.protocolcoffi.anuario.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.protocolcoffi.anuario.R
import com.protocolcoffi.anuario.ui.components.AnuarioTopBar
import com.protocolcoffi.anuario.ui.components.BottomNav
import com.protocolcoffi.anuario.ui.components.TabId
import com.protocolcoffi.anuario.ui.screens.AnuarioScreen
import com.protocolcoffi.anuario.ui.screens.DetailScreen
import com.protocolcoffi.anuario.ui.screens.GpsScreen
import com.protocolcoffi.anuario.ui.screens.PortraitScreen
import com.protocolcoffi.anuario.ui.screens.SettingsScreen
import com.protocolcoffi.anuario.ui.screens.VideoScreen
import com.protocolcoffi.anuario.ui.theme.AnuarioColors

@Composable
fun AppRoot(vm: AppViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()

    var tabName by rememberSaveable { mutableStateOf(TabId.ANUARIO.name) }
    var previousTabName by rememberSaveable { mutableStateOf(TabId.ANUARIO.name) }
    var detailSlug by rememberSaveable { mutableStateOf<String?>(null) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }

    val tab = runCatching { TabId.valueOf(tabName) }.getOrDefault(TabId.ANUARIO)
    val isTab = detailSlug == null && !settingsOpen

    val title = when {
        settingsOpen -> stringResource(R.string.title_settings)
        detailSlug != null -> stringResource(R.string.title_detail)
        tab == TabId.ANUARIO -> stringResource(R.string.title_anuario)
        tab == TabId.RETRATO -> stringResource(R.string.title_retrato)
        tab == TabId.VIDEO -> stringResource(R.string.title_video)
        else -> stringResource(R.string.title_gps)
    }

    fun openTab(next: TabId) {
        previousTabName = tabName
        tabName = next.name
        detailSlug = null
        settingsOpen = false
    }

    fun openDetail(slug: String) {
        previousTabName = tabName
        detailSlug = slug
        settingsOpen = false
        vm.openDetail(slug)
    }

    fun openSettings() {
        previousTabName = tabName
        settingsOpen = true
        detailSlug = null
    }

    fun goBack() {
        settingsOpen = false
        detailSlug = null
        tabName = previousTabName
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
            onBack = if (isTab) null else ::goBack,
            onSettings = if (settingsOpen) null else ::openSettings,
            onToggleLanguage = {
                vm.setLanguage(if (state.language == "es") "en" else "es")
            }
        )

        Box(Modifier.weight(1f)) {
            when {
                settingsOpen -> SettingsScreen(state = state, vm = vm)
                detailSlug != null -> DetailScreen(
                    state = state,
                    personaje = state.detail?.takeIf { it.slug == detailSlug }
                        ?: state.characters.firstOrNull { it.slug == detailSlug },
                    onRetry = { detailSlug?.let(vm::openDetail) },
                    onOpenPortrait = { slug ->
                        vm.selectCharacter(slug)
                        openTab(TabId.RETRATO)
                    },
                    onOpenVideo = { slug ->
                        vm.selectCharacter(slug)
                        openTab(TabId.VIDEO)
                    },
                    onOpenGps = { slug ->
                        vm.selectCharacter(slug)
                        openTab(TabId.GPS)
                    }
                )
                tab == TabId.ANUARIO -> AnuarioScreen(
                    state = state,
                    onQueryChange = vm::setQuery,
                    onHouseChange = vm::setHouse,
                    onSelect = ::openDetail,
                    onRetry = vm::loadCharacters,
                    onOpenSettings = ::openSettings
                )
                tab == TabId.RETRATO -> PortraitScreen(
                    state = state,
                    vm = vm,
                    onOpenDetail = ::openDetail
                )
                tab == TabId.VIDEO -> VideoScreen(
                    state = state,
                    vm = vm,
                    onOpenDetail = ::openDetail
                )
                else -> GpsScreen(
                    state = state,
                    vm = vm,
                    onOpenDetail = ::openDetail
                )
            }
        }

        if (isTab) {
            BottomNav(current = tab, onSelect = ::openTab)
        }
    }
}
