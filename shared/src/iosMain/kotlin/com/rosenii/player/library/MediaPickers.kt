@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.rosenii.player.library

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSURL
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTTypeAudio
import platform.UniformTypeIdentifiers.UTTypeData
import platform.UniformTypeIdentifiers.UTTypeMovie
import platform.UniformTypeIdentifiers.UTTypePlainText
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

// UIKit only keeps its delegate weakly, so the one that is showing is held here until the picker is done.
private var activeDelegate: NSObject? = null

private fun topViewController(): UIViewController? {
    var top = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (true) {
        val next = top?.presentedViewController ?: break
        top = next
    }
    return top
}

/** Files app picker (iCloud Drive, On My iPhone, SMB shares, …). The system hands over copies, which are moved into the library. */
fun pickMediaFiles(onImported: () -> Unit) {
    val presenter = topViewController() ?: return
    val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOfNotNull(UTTypeMovie, UTTypeAudio, UTTypePlainText, UTTypeData), asCopy = true)
    picker.allowsMultipleSelection = true
    val delegate = FilePickerDelegate { urls ->
        var any = false
        urls.forEach { if (MediaStorage.importFile(it, move = true)) any = true }
        if (any) onImported()
    }
    activeDelegate = delegate
    picker.delegate = delegate
    presenter.presentViewController(picker, animated = true, completion = null)
}

/** Photos picker for videos. PHPicker runs out of process, so no photo-library permission is needed. */
fun pickPhotoVideos(onImported: () -> Unit) {
    val presenter = topViewController() ?: return
    val configuration = PHPickerConfiguration()
    configuration.filter = PHPickerFilter.videosFilter
    configuration.selectionLimit = 0 // no limit
    val picker = PHPickerViewController(configuration = configuration)
    val delegate = PhotoPickerDelegate(onImported)
    activeDelegate = delegate
    picker.delegate = delegate
    presenter.presentViewController(picker, animated = true, completion = null)
}

private class FilePickerDelegate(private val onPicked: (List<NSURL>) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        onPicked(didPickDocumentsAtURLs.filterIsInstance<NSURL>())
        activeDelegate = null
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        activeDelegate = null
    }
}

private class PhotoPickerDelegate(private val onImported: () -> Unit) : NSObject(), PHPickerViewControllerDelegateProtocol {
    override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
        picker.dismissViewControllerAnimated(true, completion = null)
        activeDelegate = null
        val done = onImported
        for (result in didFinishPicking.filterIsInstance<PHPickerResult>()) {
            // The temporary file is deleted when this handler returns, so it is copied right here (on a background queue).
            result.itemProvider.loadFileRepresentationForTypeIdentifier("public.movie") { url, _ ->
                val imported = url?.let { MediaStorage.importFile(it, move = false) } ?: false
                if (imported) dispatch_async(dispatch_get_main_queue()) { done() }
            }
        }
    }
}
