package com.rosenii.player.ui.pages

import com.rosenii.player.network.EmbyBackend
import com.rosenii.player.network.VodSiteEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

private const val SEARCH_PARALLELISM = 3
private const val SEARCH_TIMEOUT_MS = 20_000L

/**
 * The「站点」row of a VOD title: looks the title up on the [siblings] of the site [current] (the other sites of the
 * same subscription). [onFound] is told about every site that has it, before the row offers it.
 */
fun vodDetailSites(
    current: String,
    siblings: suspend () -> List<VodSiteEntry>,
    providerFor: (VodSiteEntry) -> EmbyBackend,
    onFound: (VodSiteEntry) -> Unit,
    onSelect: (DetailSiteMatch) -> Unit,
): DetailSites {
    val found = HashMap<String, VodSiteEntry>()
    return DetailSites(
        current = current,
        find = { title, report ->
            val wanted = normalizeVodTitle(title)
            val others = siblings().filter { it.name != current }
            val gate = Semaphore(SEARCH_PARALLELISM)
            coroutineScope {
                others.map { other ->
                    async {
                        gate.withPermit {
                            val hit = try {
                                withTimeoutOrNull(SEARCH_TIMEOUT_MS) { providerFor(other).search(title) }
                                    ?.firstOrNull { normalizeVodTitle(it.displayTitle) == wanted }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                            if (hit != null) {
                                found[other.name] = other
                                onFound(other)
                                report(DetailSiteMatch(other.name, hit.id))
                            }
                        }
                    }
                }.awaitAll()
            }
        },
        onSelect = onSelect,
        // The detail page switches site in place: only its lines and episodes change.
        open = open@{ match ->
            val entry = found[match.site] ?: return@open null
            val provider = providerFor(entry)
            val detail = provider.detail(match.itemId) ?: return@open null
            provider to detail
        },
    )
}
