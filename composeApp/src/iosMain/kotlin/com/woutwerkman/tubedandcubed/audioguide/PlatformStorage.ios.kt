@file:OptIn(ExperimentalForeignApi::class)

package com.woutwerkman.tubedandcubed.audioguide

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.NSString
import platform.Foundation.NSUserDomainMask
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile

actual fun readStorageFile(name: String): String? {
    val path = storageFilePath(name) ?: return null
    return NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)
}

actual fun writeStorageFile(name: String, content: String) {
    val path = storageFilePath(name) ?: return
    @Suppress("CAST_NEVER_SUCCEEDS")
    (content as NSString).writeToFile(path, atomically = true, encoding = NSUTF8StringEncoding, error = null)
}

actual fun currentEpochMillis(): Long =
    (NSDate().timeIntervalSince1970 * 1000).toLong()

private fun storageFilePath(name: String): String? {
    val paths = NSFileManager.defaultManager.URLsForDirectory(NSDocumentDirectory, NSUserDomainMask)
    val documentsUrl = paths.firstOrNull() as? NSURL ?: return null
    return documentsUrl.path?.plus("/$name")
}
