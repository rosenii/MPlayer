package com.rosenii.player.ui.pages

import androidx.compose.foundation.background
import com.rosenii.player.ui.AppGlass
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.ui.CenterDoubleTapActions
import com.rosenii.player.ui.CenterTapActions
import com.rosenii.player.ui.GestureAction
import com.rosenii.player.ui.GestureSettings
import com.rosenii.player.ui.DefaultSpeeds
import com.rosenii.player.ui.GestureSpeeds
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.Sensitivity
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.SideDoubleTapActions
import com.rosenii.player.ui.SideTapActions
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Settings → Playback → Player gestures. Built only from Miuix components. */
@Composable
fun GestureSettingsScreen(
    settings: GestureSettings,
    onChange: (GestureSettings) -> Unit,
    onBack: () -> Unit,
) {
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = AppGlass.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val listState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(listState, scrollBehavior) {
        computedStateOf { listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }

    val sensitivityItems = listOf(
        stringResource(R.string.gesture_sens_low),
        stringResource(R.string.gesture_sens_medium),
        stringResource(R.string.gesture_sens_high),
    )
    val speedItems = GestureSpeeds.map { "%.2f X".format(it) }
    val defaultSpeedItems = DefaultSpeeds.map { "%.2f X".format(it) }
    // stringResource is composable, so resolve every label up front; the lookup itself is plain.
    val actionLabels = mapOf(
        GestureAction.None to stringResource(R.string.gesture_action_none),
        GestureAction.ToggleControls to stringResource(R.string.gesture_action_toggle_controls),
        GestureAction.PlayPause to stringResource(R.string.gesture_action_play_pause),
        GestureAction.SeekStep to stringResource(R.string.gesture_action_seek),
        GestureAction.Speed to stringResource(R.string.gesture_action_speed),
    )
    fun actionLabel(action: GestureAction): String = actionLabels.getValue(action)
    val cardModifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(R.string.gesture_title),
                    isContentScrolled = contentUnderTopBar.value,
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    progressiveBlur = blurEnabled,
                    style = style,
                    navigationIcon = {
                        GlassIconButton(onClick = onBack) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                contentDescription = stringResource(R.string.player_back),
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                    },
            material = AppGlass.buttonMaterial(),
            stroke = AppGlass.buttonStroke(),
            buttonShadow = AppGlass.buttonShadow(),
            buttonShape = AppGlass.buttonShape(),
        )
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    PageList(listState, scrollBehavior, innerPadding) {
                        item(key = "speed-title") { SmallTitle(text = stringResource(R.string.gesture_speed_section)) }
                        item(key = "speed") {
                            Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding)) {
                                GlassDropdownPreference(
                                    title = stringResource(R.string.gesture_speed_default),
                                    items = defaultSpeedItems,
                                    selectedIndex = DefaultSpeeds.indexOf(settings.defaultSpeed).coerceAtLeast(0),
                                    onSelectedIndexChange = { onChange(settings.copy(defaultSpeed = DefaultSpeeds[it])) },
                                    backdrop = backdrop,
                                )
                                GlassDropdownPreference(
                                    title = stringResource(R.string.gesture_speed_left),
                                    items = speedItems,
                                    selectedIndex = GestureSpeeds.indexOf(settings.leftSpeed).coerceAtLeast(0),
                                    onSelectedIndexChange = { onChange(settings.copy(leftSpeed = GestureSpeeds[it])) },
                                    backdrop = backdrop,
                                )
                                GlassDropdownPreference(
                                    title = stringResource(R.string.gesture_speed_right),
                                    items = speedItems,
                                    selectedIndex = GestureSpeeds.indexOf(settings.rightSpeed).coerceAtLeast(0),
                                    onSelectedIndexChange = { onChange(settings.copy(rightSpeed = GestureSpeeds[it])) },
                                    backdrop = backdrop,
                                )
                            }
                        }
                        item(key = "speed-hint") {
                            Text(
                                text = stringResource(R.string.gesture_speed_footer),
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                fontSize = MiuixTheme.textStyles.body2.fontSize,
                                modifier = Modifier.padding(start = PageHorizontalPadding + 12.dp, end = PageHorizontalPadding, top = 8.dp, bottom = 12.dp),
                            )
                        }

                        item(key = "picture-title") { SmallTitle(text = stringResource(R.string.gesture_section_picture)) }
                        item(key = "two-finger") {
                            Card(modifier = cardModifier) {
                                SwitchPreference(
                                    title = stringResource(R.string.gesture_pinch_zoom),
                                    checked = settings.pinchZoom,
                                    onCheckedChange = { onChange(settings.copy(pinchZoom = it)) },
                                )
                                SwitchPreference(
                                    title = stringResource(R.string.gesture_two_finger_pan),
                                    checked = settings.twoFingerPan,
                                    onCheckedChange = { onChange(settings.copy(twoFingerPan = it)) },
                                )
                                SwitchPreference(
                                    title = stringResource(R.string.gesture_two_finger_reset),
                                    checked = settings.twoFingerTapReset,
                                    onCheckedChange = { onChange(settings.copy(twoFingerTapReset = it)) },
                                )
                            }
                        }
                        item(key = "seek-title") { SmallTitle(text = stringResource(R.string.gesture_section_seek)) }
                        item(key = "horizontal") {
                            Card(modifier = cardModifier) {
                                SwitchPreference(
                                    title = stringResource(R.string.gesture_horizontal_seek),
                                    checked = settings.horizontalSeek,
                                    onCheckedChange = { onChange(settings.copy(horizontalSeek = it)) },
                                )
                                GlassDropdownPreference(
                                    title = stringResource(R.string.gesture_horizontal_sensitivity),
                                    items = sensitivityItems,
                                    selectedIndex = settings.horizontalSensitivity.ordinal,
                                    onSelectedIndexChange = {
                                        onChange(settings.copy(horizontalSensitivity = Sensitivity.entries[it]))
                                    },
                                    backdrop = backdrop,
                                )
                            }
                        }
                        item(key = "vertical-title") { SmallTitle(text = stringResource(R.string.gesture_section_vertical)) }
                        item(key = "vertical") {
                            Card(modifier = cardModifier) {
                                SwitchPreference(
                                    title = stringResource(R.string.gesture_left_brightness),
                                    checked = settings.leftBrightness,
                                    onCheckedChange = { onChange(settings.copy(leftBrightness = it)) },
                                )
                                SwitchPreference(
                                    title = stringResource(R.string.gesture_right_volume),
                                    checked = settings.rightVolume,
                                    onCheckedChange = { onChange(settings.copy(rightVolume = it)) },
                                )
                                SwitchPreference(
                                    title = stringResource(R.string.gesture_center_switch),
                                    checked = settings.centerSwitchMedia,
                                    onCheckedChange = { onChange(settings.copy(centerSwitchMedia = it)) },
                                )
                                GlassDropdownPreference(
                                    title = stringResource(R.string.gesture_vertical_sensitivity),
                                    items = sensitivityItems,
                                    selectedIndex = settings.verticalSensitivity.ordinal,
                                    onSelectedIndexChange = {
                                        onChange(settings.copy(verticalSensitivity = Sensitivity.entries[it]))
                                    },
                                    backdrop = backdrop,
                                )
                            }
                        }
                        item(key = "tap-title") { SmallTitle(text = stringResource(R.string.gesture_tap_section)) }
                        item(key = "tap") {
                            Card(modifier = cardModifier) {
                                GlassDropdownPreference(
                                    title = stringResource(R.string.gesture_tap_center),
                                    items = CenterTapActions.map { actionLabel(it) },
                                    selectedIndex = CenterTapActions.indexOf(settings.tapCenter).coerceAtLeast(0),
                                    onSelectedIndexChange = { onChange(settings.copy(tapCenter = CenterTapActions[it])) },
                                    backdrop = backdrop,
                                )
                                GlassDropdownPreference(
                                    title = stringResource(R.string.gesture_tap_sides),
                                    items = SideTapActions.map { actionLabel(it) },
                                    selectedIndex = SideTapActions.indexOf(settings.tapSides).coerceAtLeast(0),
                                    onSelectedIndexChange = { onChange(settings.copy(tapSides = SideTapActions[it])) },
                                    backdrop = backdrop,
                                )
                            }
                        }

                        item(key = "double-title") { SmallTitle(text = stringResource(R.string.gesture_double_section)) }
                        item(key = "double") {
                            Card(modifier = cardModifier) {
                                GlassDropdownPreference(
                                    title = stringResource(R.string.gesture_double_center),
                                    items = CenterDoubleTapActions.map { actionLabel(it) },
                                    selectedIndex = CenterDoubleTapActions.indexOf(settings.doubleTapCenter).coerceAtLeast(0),
                                    onSelectedIndexChange = { onChange(settings.copy(doubleTapCenter = CenterDoubleTapActions[it])) },
                                    backdrop = backdrop,
                                )
                                GlassDropdownPreference(
                                    title = stringResource(R.string.gesture_double_sides),
                                    items = SideDoubleTapActions.map { actionLabel(it) },
                                    selectedIndex = SideDoubleTapActions.indexOf(settings.doubleTapSides).coerceAtLeast(0),
                                    onSelectedIndexChange = { onChange(settings.copy(doubleTapSides = SideDoubleTapActions[it])) },
                                    backdrop = backdrop,
                                )
                            }
                        }

                        item(key = "haptic-title") { SmallTitle(text = stringResource(R.string.gesture_haptic_section)) }
                        item(key = "haptic") {
                            Card(modifier = cardModifier) {
                                SwitchPreference(
                                    title = stringResource(R.string.gesture_haptic_long_press),
                                    checked = settings.hapticLongPress,
                                    onCheckedChange = { onChange(settings.copy(hapticLongPress = it)) },
                                )
                                SwitchPreference(
                                    title = stringResource(R.string.gesture_haptic_swipe),
                                    checked = settings.hapticSwipeSeek,
                                    onCheckedChange = { onChange(settings.copy(hapticSwipeSeek = it)) },
                                )
                                SwitchPreference(
                                    title = stringResource(R.string.gesture_haptic_slider),
                                    checked = settings.hapticSliderDrag,
                                    onCheckedChange = { onChange(settings.copy(hapticSliderDrag = it)) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
