package com.woutwerkman.tubedandcubed.audioguide

import java.io.File

actual fun readStorageFile(name: String): String? {
    val file = storageFile(name)
    return if (file.exists()) file.readText() else null
}

actual fun writeStorageFile(name: String, content: String) {
    storageFile(name).writeText(content)
}

actual fun currentEpochMillis(): Long = System.currentTimeMillis()

private fun storageFile(name: String): File {
    val dir = File(System.getProperty("user.home"), ".tubedandcubed")
    dir.mkdirs()
    return File(dir, name)
}
