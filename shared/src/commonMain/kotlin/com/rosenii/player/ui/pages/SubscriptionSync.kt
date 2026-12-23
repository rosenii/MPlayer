package com.rosenii.player.ui.pages

import com.rosenii.player.network.Subscription
import com.rosenii.player.network.SubscriptionContent
import com.rosenii.player.network.SubscriptionEdits
import com.rosenii.player.network.SubscriptionLoader
import com.rosenii.player.network.VodConfigException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** The add / edit dialog's fields. */
interface SubscriptionFields {
    val showSubscriptionDialog: Boolean
    val editingSubscriptionId: Long?
    var subscriptionName: String
    var subscriptionAddress: String
    fun closeSubscriptionDialog()
    fun requestDeleteSubscription()
}

/** Editing preserves the last successful parse and the user's per-entry switches. */
fun SubscriptionFields.entryForSave(previous: List<Subscription>, name: String, audio: Boolean): Subscription? {
    val address = subscriptionAddress.trim().ifEmpty { return null }
    val editing = editingSubscriptionId
    if (editing != null) return previous.firstOrNull { it.id == editing }?.copy(name = name, address = address)
    return Subscription((previous.maxOfOrNull { it.id } ?: 0L) + 1L, name, address, audio = audio)
}

/**
 * Saving and (re)loading subscriptions, shared by the Android network page and [SubscriptionController].
 * [onCollection] is told how many entries of a collection were added and skipped, and which subscription the
 * collection replaced; [onLoaded] runs after every successful load.
 */
class SubscriptionSync(
    private val book: SubscriptionBook,
    private val loads: SubscriptionLoads<VodConfigException.Kind>,
    private val loader: SubscriptionLoader,
    private val onCollection: (added: Int, skipped: Int, replaced: Long?) -> Unit,
    private val onLoaded: () -> Unit = {},
) {
    /**
     * Saves the dialog's content and starts loading it; a new collection becomes one subscription per entry.
     * False when there was nothing to save. The caller closes the dialog.
     */
    fun save(
        scope: CoroutineScope,
        fields: SubscriptionFields,
        jsonName: String,
        iptvName: String,
        audioName: String,
        audio: Boolean = false,
        onUpdated: (Subscription) -> Unit = {},
        onFailed: (Subscription) -> Unit = {},
    ): Boolean {
        val address = fields.subscriptionAddress.trim()
        if (address.isEmpty()) return false
        val adding = fields.editingSubscriptionId == null
        if (adding && !SubscriptionContent.remote(address)) {
            val items = SubscriptionContent.collection(address, null) { _, ref -> ref }
            if (items.isNotEmpty()) {
                addCollection(scope, items, audio)
                return true
            }
        }
        val name = fields.subscriptionName.trim()
            .ifEmpty { SubscriptionEdits.defaultName(address, jsonName, iptvName, audioName) }
        val entry = fields.entryForSave(book.entries, name, audio) ?: return false
        if (adding) book.commit(book.entries + entry) else book.change(entry.id) { entry }
        reload(scope, entry.id, expand = adding, onUpdated = onUpdated, onFailed = onFailed)
        return true
    }

    /**
     * Downloads / parses subscription [id] again, replacing a load that is still running. A switched-off one only
     * has its running load stopped. With [expand] (just added) a collection address is replaced by its entries.
     */
    fun reload(
        scope: CoroutineScope,
        id: Long,
        expand: Boolean = false,
        onUpdated: (Subscription) -> Unit = {},
        onFailed: (Subscription) -> Unit = {},
    ) {
        loads.cancel(id)
        val entry = book.entries.firstOrNull { it.id == id } ?: return
        if (!entry.enabled) return
        loads.start(
            scope, id,
            classify = { (it as? VodConfigException)?.kind ?: VodConfigException.Kind.Parse },
            onFailed = { onFailed(entry) },
        ) {
            val base = entry.address.trim().takeIf(SubscriptionContent::remote)
            val text = if (base != null) loader.download(base) else entry.address
            if (expand && base != null) {
                val items = loader.collection(text, base)
                currentCoroutineContext().ensureActive()
                if (items.isNotEmpty()) {
                    addCollection(scope, items, entry.audio, replace = id)
                    return@start
                }
            }
            val config = loader.parse(text, base)
            currentCoroutineContext().ensureActive()
            book.change(id) { it.withConfig(config) }
            onLoaded()
            onUpdated(entry)
        }
    }

    private fun addCollection(
        scope: CoroutineScope,
        items: List<SubscriptionContent.CollectionItem>,
        audio: Boolean,
        replace: Long? = null,
    ) {
        val existing = book.entries.filterNot { it.id == replace }
        // Ids continue after the replaced entry's too, so that its running load cannot be mistaken for a new one.
        val added = SubscriptionEdits.fromCollection(existing, items, book.entries.maxOfOrNull { it.id } ?: 0L, audio)
        if (replace != null || added.isNotEmpty()) book.commit(existing + added)
        if (replace != null) loads.clearFailure(replace)
        onCollection(added.size, items.size - added.size, replace)
        added.forEach { reload(scope, it.id) }
    }
}
