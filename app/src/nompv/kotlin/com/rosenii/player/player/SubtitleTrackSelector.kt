package com.rosenii.player.player

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.TrackGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.trackselection.MappingTrackSelector

/**
 * A [DefaultTrackSelector] that can keep two subtitle tracks selected at once, one on each text renderer.
 *
 * Stock Media3 cannot do this: it maps every text group to the first text renderer, and track overrides are
 * collected per track *type*, so with a primary and a secondary override only one of them is applied (which one
 * depends on the group order). That is why one subtitle or the other showed up, never both.
 *
 * After the normal selection, the primary group is pinned to the first text renderer and the secondary group to the
 * second one. [Tracks] reports both as selected because selection flags are matched by group, not by renderer.
 */
@UnstableApi
class SubtitleTrackSelector(context: Context) : DefaultTrackSelector(context) {
    @Volatile
    var primary: TrackGroup? = null

    @Volatile
    var secondary: TrackGroup? = null

    /** Re-runs the track selection with the current [primary] / [secondary] (safe from any thread). */
    fun reselect() = invalidate(null)

    override fun selectAllTracks(
        definitions: Array<ExoTrackSelection.Definition?>,
        mappedTrackInfo: MappingTrackSelector.MappedTrackInfo,
        rendererFormatSupports: Array<Array<IntArray>>,
        rendererMixedMimeTypeAdaptationSupports: IntArray,
        params: DefaultTrackSelector.Parameters,
    ) {
        super.selectAllTracks(
            definitions,
            mappedTrackInfo,
            rendererFormatSupports,
            rendererMixedMimeTypeAdaptationSupports,
            params,
        )
        val textRenderers = (0 until mappedTrackInfo.rendererCount)
            .filter { mappedTrackInfo.getRendererType(it) == C.TRACK_TYPE_TEXT }
        if (textRenderers.size < 2) return

        // A group from an earlier item is not part of this one; ignore it instead of selecting a foreign group.
        fun present(group: TrackGroup?): TrackGroup? =
            group?.takeIf { g -> textRenderers.any { mappedTrackInfo.getTrackGroups(it).indexOf(g) != -1 } }

        val p = present(primary)
        val s = present(secondary)
        if (p == null && s == null) {
            SubtitleBus.setSlots(-1, -1)
            return
        }
        SubtitleBus.setSlots(if (p != null) 0 else -1, if (s != null) 1 else -1)
        definitions[textRenderers[0]] = p?.let { ExoTrackSelection.Definition(it, 0) }
        definitions[textRenderers[1]] = s?.let { ExoTrackSelection.Definition(it, 0) }
    }
}
