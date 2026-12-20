package com.rosenii.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter

/** What the About page shows about the running build; each platform supplies its own (Android: BuildConfig, iOS: the bundle). */
class AppInfo(
    val versionName: String,
    /** Android versionCode / iOS CFBundleVersion. */
    val buildNumber: String,
    /** `key=version` pairs of the components the build was made with (see AboutLibs for the keys). */
    val dependencyVersions: Map<String, String>,
)

/** The picture of the app icon for the About page; null when the platform cannot supply one. */
@Composable
expect fun rememberAppIcon(): Painter?
