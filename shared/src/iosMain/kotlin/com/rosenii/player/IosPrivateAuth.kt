package com.rosenii.player

import kotlinx.cinterop.ExperimentalForeignApi
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

enum class IosAuthResult { Success, Cancelled, Unavailable }

/** Face ID / Touch ID / passcode before the private space opens, like Android's PrivateAuth. */
@OptIn(ExperimentalForeignApi::class)
fun authenticateOwner(reason: String, onResult: (IosAuthResult) -> Unit) {
    val context = LAContext()
    if (!context.canEvaluatePolicy(LAPolicyDeviceOwnerAuthentication, error = null)) {
        onResult(IosAuthResult.Unavailable)
        return
    }
    context.evaluatePolicy(LAPolicyDeviceOwnerAuthentication, localizedReason = reason) { success, _ ->
        dispatch_async(dispatch_get_main_queue()) {
            // Using the context here also keeps it alive until the answer: releasing it cancels the prompt.
            context.invalidate()
            onResult(if (success) IosAuthResult.Success else IosAuthResult.Cancelled)
        }
    }
}
