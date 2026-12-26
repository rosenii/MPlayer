package com.rosenii.player.ui.pages

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.rosenii.player.BuildConfig
import com.rosenii.player.R
import com.rosenii.player.AppInfo
import com.rosenii.player.player.VideoBackend
import com.rosenii.player.ui.UpdateDialogs
import com.rosenii.player.update.rememberUpdateController
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton

/** The components of the Android build: the ones every platform has ([CommonAboutLibs]) plus what only this build contains. */
private val AndroidAboutLibs = CommonAboutLibs + media3AboutLibs() + listOf(
    AboutLib("AndroidX Activity Compose", "androidx-activity", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/activity"),
    AboutLib("AndroidX NavigationEvent Compose", "androidx-navigationevent", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/navigationevent"),
    AboutLib("OkHttp", "okhttp", "Apache-2.0", "https://github.com/square/okhttp"),
    AboutLib("SMBJ", "smbj", "Apache-2.0", "https://github.com/hierynomus/smbj"),
    AboutLib("Apache Commons Net", "commons-net", "Apache-2.0", "https://commons.apache.org/proper/commons-net/"),
    AboutLib("Gson", "gson", "Apache-2.0", "https://github.com/google/gson"),
    AboutLib("QuickJS (wrapper-android)", "quickjs", "QuickJS: MIT", "https://github.com/HarlonWang/quickjs-android"),
    AboutLib("AndroidHiddenApiBypass", "hiddenapibypass", "Apache-2.0", "https://github.com/LSPosed/AndroidHiddenApiBypass"),
)

/** Only the default build contains Media3. */
private fun media3AboutLibs(): List<AboutLib> = if (VideoBackend.musicOnMpv) {
    emptyList()
} else {
    listOf(
        AboutLib("AndroidX Media3", "media3", "Apache-2.0", "https://github.com/androidx/media"),
        AboutLib("Media3 FFmpeg decoder", "media3", "Apache-2.0 · FFmpeg LGPL-2.1+", "https://github.com/FFmpeg/FFmpeg"),
    )
}

/** The versions the app was built with, read from [BuildConfig.DEPENDENCY_VERSIONS] (`key=version;key=version`). */
private val AndroidAboutVersions: Map<String, String> by lazy { parseDependencyVersions(BuildConfig.DEPENDENCY_VERSIONS) }

/** [AboutScreen] with what Android adds: the version from BuildConfig, the 检查更新 button and the update dialogs. */
@Composable
fun AndroidAboutScreen(
    onBack: () -> Unit,
    onOpenThirdParty: () -> Unit,
) {
    val updater = rememberUpdateController()
    val info = remember {
        AppInfo(
            versionName = BuildConfig.VERSION_NAME,
            buildNumber = BuildConfig.VERSION_CODE.toString(),
            dependencyVersions = AndroidAboutVersions,
        )
    }
    AboutScreen(
        info = info,
        onBack = onBack,
        onOpenThirdParty = onOpenThirdParty,
        belowVersion = {
            TextButton(
                text = stringResource(if (updater.checking) R.string.update_checking else R.string.update_check),
                onClick = { updater.check(manual = true) },
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(0.68f),
            )
        },
        overlay = { UpdateDialogs(updater, backdrop = null) },
    )
}

@Composable
fun AndroidThirdPartyLicensesScreen(onBack: () -> Unit) {
    ThirdPartyLicensesScreen(libs = AndroidAboutLibs, versions = AndroidAboutVersions, onBack = onBack)
}
