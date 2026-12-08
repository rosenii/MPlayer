package com.rosenii.player.network

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resumeWithException

/**
 * The one way the app's coroutines run an OkHttp request: enqueued, and cancelled together with the coroutine,
 * also while [read] is still reading the body. [read] runs on OkHttp's thread; the response is closed when it
 * returns, so nothing of it may be kept. What the request or [read] throws is thrown here, for each protocol
 * to turn into its own errors.
 */
internal suspend fun <T> Call.fetch(read: (Response) -> T): T = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(
        object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                cont.resumeWith(runCatching { response.use(read) })
            }
        },
    )
}
