package com.rosenii.player.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Process-lifetime scope for work that builds or extends the play queue (resolving the songs after the playing one,
 * appending the next pages of a music source). It is deliberately independent of Compose's composition scope:
 * those jobs must keep going while the activity is in the background or has been destroyed, with the playback
 * service still playing.
 */
val PlaybackQueueScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
