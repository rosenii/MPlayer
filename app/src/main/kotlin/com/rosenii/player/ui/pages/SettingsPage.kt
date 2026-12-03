package com.rosenii.player.ui.pages

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rosenii.player.BuildConfig
import com.rosenii.player.R
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

@Composable
fun SettingsPage(
    state: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    backdrop: Backdrop,
    themeMode: Int,
    onThemeModeChange: (Int) -> Unit,
    renderMode: Int,
    onRenderModeChange: (Int) -> Unit,
) {
    val themeItems = listOf(
        stringResource(R.string.settings_theme_system),
        stringResource(R.string.settings_theme_light),
        stringResource(R.string.settings_theme_dark),
    )
    val renderItems = listOf(
        stringResource(R.string.settings_render_surface),
        stringResource(R.string.settings_render_texture),
    )
    // TODO: persist with DataStore once there is more than one setting.
    var resume by rememberSaveable { mutableStateOf(true) }

    PageList(state, scrollBehavior, contentPadding) {
        item(key = "appearance-title") { SmallTitle(text = stringResource(R.string.settings_appearance)) }
        item(key = "appearance") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                GlassDropdownPreference(
                    title = stringResource(R.string.settings_theme),
                    items = themeItems,
                    selectedIndex = themeMode,
                    onSelectedIndexChange = onThemeModeChange,
                    backdrop = backdrop,
                )
            }
        }
        item(key = "playback-title") { SmallTitle(text = stringResource(R.string.settings_playback)) }
        item(key = "playback") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                GlassDropdownPreference(
                    title = stringResource(R.string.settings_render),
                    summary = stringResource(R.string.settings_render_summary),
                    items = renderItems,
                    selectedIndex = renderMode,
                    onSelectedIndexChange = onRenderModeChange,
                    backdrop = backdrop,
                )
                SwitchPreference(
                    title = stringResource(R.string.settings_resume),
                    summary = stringResource(R.string.settings_resume_summary),
                    checked = resume,
                    onCheckedChange = { resume = it },
                )
            }
        }
        item(key = "about-title") { SmallTitle(text = stringResource(R.string.settings_about)) }
        item(key = "about") {
            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                BasicComponent(
                    title = stringResource(R.string.settings_version),
                    summary = BuildConfig.VERSION_NAME,
                )
            }
        }
    }
}
