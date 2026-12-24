package com.rosenii.player.ui.pages

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.FavoriteItem
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.library.canReadImages
import com.rosenii.player.library.imagePermissionRequest
import com.rosenii.player.ui.ViewerImage
import java.text.DateFormat
import java.util.Date

/**
 * Android side of the shared [ImagesScreen]: requests the picture permission and passes the device locale's date
 * format. Everything else (grid, view menu, selection, private space, viewer) is shared.
 */
@Composable
fun AndroidImagesScreen(
    library: MediaLibrary,
    loading: Boolean,
    onRefreshLibrary: () -> Unit,
    onBack: () -> Unit,
    onOpenImage: (images: List<ViewerImage>, index: Int) -> Unit,
    privateKeys: Set<String> = emptySet(),
    onSetPrivate: (FavoriteItem, Boolean) -> Unit = { _, _ -> },
    onSetPrivateMany: (List<FavoriteItem>) -> Unit = { list -> list.forEach { onSetPrivate(it, true) } },
    onRenameMedia: (MediaEntry, String) -> Unit = { _, _ -> },
    onDeleteMedia: (MediaEntry) -> Unit = {},
    onDeleteMediaMany: (List<MediaEntry>) -> Unit = { list -> list.forEach(onDeleteMedia) },
    embedded: Boolean = false,
    bottomPadding: Dp = 0.dp,
    isHomePage: Boolean = false,
    onToggleHomePage: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(context.canReadImages()) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = context.canReadImages()
        onRefreshLibrary()
    }
    val locale = LocalConfiguration.current.locales[0]
    val dateFormat = remember(locale) { DateFormat.getDateInstance(DateFormat.LONG, locale) }
    ImagesScreen(
        library = library,
        loading = loading,
        hasPermission = granted,
        onRequestPermission = {
            permissionLauncher.launch(imagePermissionRequest())
        },
        onRefreshLibrary = onRefreshLibrary,
        onBack = onBack,
        onOpenImage = onOpenImage,
        formatDate = { dateFormat.format(Date(it)) },
        privateKeys = privateKeys,
        onSetPrivate = onSetPrivate,
        onSetPrivateMany = onSetPrivateMany,
        onRenameMedia = onRenameMedia,
        onDeleteMedia = onDeleteMedia,
        onDeleteMediaMany = onDeleteMediaMany,
        embedded = embedded,
        bottomPadding = bottomPadding,
        isHomePage = isHomePage,
        onToggleHomePage = onToggleHomePage,
    )
}
