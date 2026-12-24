package com.rosenii.player.player

import com.rosenii.player.KeyValueStore

/** What is shown above the progress bar while it is being dragged. */
enum class DragPreview { Off, Time, Thumbnail }

/** The drag-preview choice, stored under the key Android has always used for it. */
object DragPreviewSetting {
    const val KEY = "m3_drag_preview"

    fun read(store: KeyValueStore): DragPreview =
        DragPreview.entries.getOrElse(store.getInt(KEY, DragPreview.Off.ordinal)) { DragPreview.Off }

    fun write(store: KeyValueStore, value: DragPreview) {
        store.edit().putInt(KEY, value.ordinal).apply()
    }
}
