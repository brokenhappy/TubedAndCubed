package com.woutwerkman.tubedandcubed.audioguide

expect fun readStorageFile(name: String): String?
expect fun writeStorageFile(name: String, content: String)
expect fun currentEpochMillis(): Long
