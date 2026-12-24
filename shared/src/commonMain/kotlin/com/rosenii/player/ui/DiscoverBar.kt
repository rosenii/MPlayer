package com.rosenii.player.ui

import androidx.compose.runtime.Stable

/**
 * A search that lives inside the floating bar: while [active] the capsule turns into a text field and the right
 * button into a close button. Used by pages that filter their own list instead of opening a search overlay.
 */
@Stable
class DiscoverBarSearch(
    val active: Boolean,
    val query: String,
    val hint: String,
    val onQueryChange: (String) -> Unit,
    val onClose: () -> Unit,
)
