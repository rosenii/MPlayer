package com.rosenii.player.ui.pages

import androidx.compose.runtime.Immutable
import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.EmbyDetail

class DetailSiteMatch(val site: String, val itemId: String)

/**
 * The detail page's「站点」row: [find] searches the other sites of this site's subscription for the title and calls
 * `onFound` for each one that has it; [onSelect] opens the title on the chosen site in place of this page.
 */
@Immutable
class DetailSites(
    val current: String,
    val find: suspend (title: String, onFound: (DetailSiteMatch) -> Unit) -> Unit,
    val onSelect: (DetailSiteMatch) -> Unit,
    /**
     * Opens the title on another site without leaving the page: the site's provider and the title's detail there.
     * Null = not supported, [onSelect] replaces the page instead.
     */
    val open: (suspend (DetailSiteMatch) -> Pair<EmbyBackend, EmbyDetail>?)? = null,
)
