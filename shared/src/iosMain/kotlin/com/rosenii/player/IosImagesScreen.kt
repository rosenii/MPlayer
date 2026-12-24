package com.rosenii.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rosenii.player.library.FavoriteKind
import com.rosenii.player.library.LibraryKind
import com.rosenii.player.library.MediaEntry
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.library.favoriteKey
import com.rosenii.player.ui.ViewerImage
import com.rosenii.player.ui.pages.ImagesScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterLongStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.dateWithTimeIntervalSince1970

/**
 * iOS side of the shared [ImagesScreen]: reads the Photos library (permission, listing, deletion), formats dates and
 * passes the in-app hidden-picture set of the private space. The grid, menus, selection and viewer are shared.
 */
@Composable
fun IosImagesScreen(
    state: IosAppState,
    embedded: Boolean,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onOpenImage: (List<ViewerImage>, Int) -> Unit,
) {
    var granted by remember { mutableStateOf(IosPhotos.hasAccess()) }
    var images by remember { mutableStateOf<List<MediaEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(granted) }
    var refresh by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(granted, state.hiddenPhotos, refresh) {
        if (!granted) {
            images = emptyList()
            loading = false
            return@LaunchedEffect
        }
        loading = true
        images = withContext(Dispatchers.Default) {
            runCatching { IosPhotos.loadImages(excluded = state.hiddenPhotos) }.getOrDefault(emptyList())
        }
        loading = false
    }
    val dateFormat = remember {
        NSDateFormatter().apply {
            dateStyle = NSDateFormatterLongStyle
            timeStyle = NSDateFormatterNoStyle
        }
    }
    val hiddenKeys = remember(state.hiddenPhotos) {
        state.hiddenPhotos.mapTo(HashSet()) { favoriteKey(FavoriteKind.LocalMedia, 0L, it) }
    }
    fun remove(entries: List<MediaEntry>) {
        if (entries.isEmpty()) return
        scope.launch {
            runCatching { IosPhotos.delete(entries.map { it.uri }) }
            refresh++
        }
    }
    ImagesScreen(
        library = MediaLibrary(images = images),
        loading = loading,
        hasPermission = granted,
        onRequestPermission = {
            IosPhotos.requestAccess { allowed ->
                granted = allowed
                if (allowed) refresh++
            }
        },
        onRefreshLibrary = { refresh++ },
        onBack = onBack,
        onOpenImage = onOpenImage,
        formatDate = { millis ->
            dateFormat.stringFromDate(NSDate.dateWithTimeIntervalSince1970(millis / 1000.0))
        },
        allowRename = false,
        privateKeys = hiddenKeys,
        onSetPrivate = { item, hidden -> state.setPhotoHidden(item.target, hidden) },
        onSetPrivateMany = { items -> items.forEach { state.setPhotoHidden(it.target, true) } },
        onDeleteMedia = { remove(listOf(it)) },
        onDeleteMediaMany = { remove(it) },
        embedded = embedded,
        bottomPadding = bottomPadding,
        isHomePage = LibraryKind.Images in state.homePages.pages,
        onToggleHomePage = { state.toggleHomePage(LibraryKind.Images) },
    )
}

