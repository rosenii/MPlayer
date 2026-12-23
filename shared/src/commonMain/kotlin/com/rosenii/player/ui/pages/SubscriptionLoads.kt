package com.rosenii.player.ui.pages

import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Which subscriptions are being downloaded / parsed and why the last attempt failed, as observable state.
 * [F] is how a platform describes a failure. What a load does is up to the caller.
 */
class SubscriptionLoads<F : Any> {
    private val jobs = mutableStateMapOf<Long, Job>()
    private val issues = mutableStateMapOf<Long, F>()

    fun isLoading(id: Long): Boolean = id in jobs

    fun failure(id: Long): F? = issues[id]

    fun clearFailure(id: Long) {
        issues.remove(id)
    }

    /** Stops the load of [id] and forgets its failure, e.g. when the subscription is deleted. */
    fun cancel(id: Long) {
        jobs.remove(id)?.cancel()
        issues.remove(id)
    }

    /** Stops showing [id] as loading without cancelling, so the running block can start the next load. */
    fun release(id: Long) {
        jobs.remove(id)
    }

    /**
     * Runs [block] as the load of [id], replacing a running one. An exception other than cancellation is turned
     * into the failure by [classify]; [onFailed] is told about it.
     */
    fun start(
        scope: CoroutineScope,
        id: Long,
        classify: (Exception) -> F,
        onFailed: () -> Unit = {},
        block: suspend () -> Unit,
    ) {
        cancel(id)
        var job: Job? = null
        val task = scope.launch(start = CoroutineStart.LAZY) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                issues[id] = classify(e)
                onFailed()
            } finally {
                // A replaced or released load must not clear its successor's entry.
                if (jobs[id] === job) jobs.remove(id)
            }
        }
        job = task
        jobs[id] = task
        task.start()
    }
}
