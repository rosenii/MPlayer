package com.rosenii.player.ui.pages

import android.content.Context
import androidx.compose.runtime.Immutable

enum class ImageGroup { Folder, Date, Flat }

enum class ImageSortKey { Taken, Added }

/** The "图像和写真" page's own view choice (grouping, sort key, direction), kept in the settings preferences. */
@Immutable
data class ImagesView(
    val group: ImageGroup = ImageGroup.Flat,
    val sort: ImageSortKey = ImageSortKey.Added,
    val ascending: Boolean = false,
) {
    fun save(context: Context) {
        prefs(context).edit().putString(KEY, "${group.ordinal},${sort.ordinal},${if (ascending) 1 else 0}").apply()
    }

    companion object {
        private const val KEY = "images_view"

        private fun prefs(context: Context) =
            context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

        fun load(context: Context): ImagesView {
            val parts = prefs(context).getString(KEY, null)?.split(',') ?: return ImagesView()
            if (parts.size != 3) return ImagesView()
            return ImagesView(
                group = parts[0].toIntOrNull()?.let { ImageGroup.entries.getOrNull(it) } ?: ImageGroup.Flat,
                sort = parts[1].toIntOrNull()?.let { ImageSortKey.entries.getOrNull(it) } ?: ImageSortKey.Added,
                ascending = parts[2] == "1",
            )
        }
    }
}
