package com.rosenii.player.ui.pages

import androidx.compose.runtime.Immutable
import com.rosenii.player.KeyValueStore

const val MIN_COLUMNS = 1
const val MAX_COLUMNS = 16

enum class ImageGroup { Folder, Date, Flat }

enum class ImageSortKey { Taken, Added }

/** The "图像和写真" page's own view choice (grouping, sort key, direction), kept in the settings preferences. */
@Immutable
data class ImagesView(
    val group: ImageGroup = ImageGroup.Flat,
    val sort: ImageSortKey = ImageSortKey.Added,
    val ascending: Boolean = false,
) {
    companion object {
        private const val KEY = "images_view"
        private const val KEY_COLUMNS = "images_columns"

        fun read(store: KeyValueStore): ImagesView {
            val parts = store.getString(KEY, null)?.split(',') ?: return ImagesView()
            if (parts.size != 3) return ImagesView()
            return ImagesView(
                group = parts[0].toIntOrNull()?.let { ImageGroup.entries.getOrNull(it) } ?: ImageGroup.Flat,
                sort = parts[1].toIntOrNull()?.let { ImageSortKey.entries.getOrNull(it) } ?: ImageSortKey.Added,
                ascending = parts[2] == "1",
            )
        }

        fun write(store: KeyValueStore, view: ImagesView) {
            store.edit().putString(KEY, "${view.group.ordinal},${view.sort.ordinal},${if (view.ascending) 1 else 0}").apply()
        }

        /** Pictures per row of the grid, [default] until the user pinched it to something else. */
        fun loadColumns(store: KeyValueStore, default: Int): Int =
            store.getInt(KEY_COLUMNS, default).coerceIn(MIN_COLUMNS, MAX_COLUMNS)

        fun saveColumns(store: KeyValueStore, columns: Int) {
            store.edit().putInt(KEY_COLUMNS, columns.coerceIn(MIN_COLUMNS, MAX_COLUMNS)).apply()
        }
    }
}
