package com.rosenii.player.ui.pages

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.rosenii.player.R
import com.rosenii.player.library.MediaLibrary
import com.rosenii.player.library.canReadImages
import com.rosenii.player.library.imagePermissionRequest
import com.rosenii.player.ui.ImageThumb
import com.rosenii.player.ui.PageHorizontalPadding
import com.rosenii.player.ui.PageList
import com.rosenii.player.ui.ShellHost
import com.rosenii.player.ui.ViewerImage
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** "图像和写真": every picture of the device in a grid, newest first; a tap opens the viewer at that picture. */
@Composable
fun ImagesScreen(
    library: MediaLibrary,
    loading: Boolean,
    onRefreshLibrary: () -> Unit,
    onBack: () -> Unit,
    onOpenImage: (images: List<ViewerImage>, index: Int) -> Unit,
) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(context.canReadImages()) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = context.canReadImages()
        onRefreshLibrary()
    }

    val images = library.images
    val viewerImages = remember(images) { images.map { ViewerImage(it.fileName, it.uri) } }
    val columns = if (LocalConfiguration.current.screenWidthDp >= 600) 5 else 3
    val rows = remember(images, columns) { images.indices.toList().chunked(columns) }

    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val style = GlassDefaults.style(isDark)
    val blurEnabled = isRuntimeShaderSupported()
    val backdrop = rememberLayerBackdrop()
    val lazyState = rememberLazyListState()
    val scrollBehavior = MiuixScrollBehavior()
    val contentUnderTopBar = remember(lazyState, scrollBehavior) {
        computedStateOf { lazyState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f }
    }

    ShellHost(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = stringResource(R.string.browse_images),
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
                    actions = {
                        GlassIconButton(onClick = onRefreshLibrary) {
                            if (loading) {
                                InfiniteProgressIndicator(
                                    color = MiuixTheme.colorScheme.onSurface,
                                    size = 22.dp,
                                    strokeWidth = 2.dp,
                                    orbitingDotSize = 2.5.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Refresh.toImageVector(),
                                    contentDescription = stringResource(R.string.network_refresh),
                                    tint = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                    },
                )
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
                    PageList(lazyState, scrollBehavior, innerPadding) {
                        if (!granted) {
                            item(key = "images-permission") {
                                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                                    BasicComponent(
                                        title = stringResource(R.string.media_permission_title),
                                        summary = stringResource(R.string.media_permission_summary),
                                        endActions = {
                                            TextButton(
                                                text = stringResource(R.string.media_permission_grant),
                                                onClick = { permissionLauncher.launch(imagePermissionRequest()) },
                                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                            )
                                        },
                                        onClick = { permissionLauncher.launch(imagePermissionRequest()) },
                                    )
                                }
                            }
                        } else if (images.isEmpty()) {
                            item(key = "images-empty") {
                                Card(modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 12.dp)) {
                                    BasicComponent(title = stringResource(R.string.library_empty_images))
                                }
                            }
                        } else {
                            item(key = "images-title") {
                                SmallTitle(text = stringResource(R.string.images_count, images.size))
                            }
                            items(rows.size, key = { "images-row-${rows[it].first()}" }) { rowIndex ->
                                Row(
                                    modifier = Modifier.padding(horizontal = PageHorizontalPadding).padding(bottom = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    val row = rows[rowIndex]
                                    row.forEach { index ->
                                        ImageThumb(
                                            source = images[index].uri,
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(1f)
                                                .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                                                .clickable { onOpenImage(viewerImages, index) },
                                        )
                                    }
                                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
