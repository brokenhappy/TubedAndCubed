package com.woutwerkman.tubedandcubed.audioguide

import android.annotation.SuppressLint
import android.content.Context
import java.io.File

@SuppressLint("StaticFieldLeak")
internal var appContext: Context? = null

actual fun readStorageFile(name: String): String? {
    val ctx = appContext ?: return null
    val file = File(ctx.filesDir, name)
    return if (file.exists()) file.readText() else null
}

actual fun writeStorageFile(name: String, content: String) {
    val ctx = appContext ?: return
    File(ctx.filesDir, name).writeText(content)
}

actual fun currentEpochMillis(): Long = System.currentTimeMillis()
