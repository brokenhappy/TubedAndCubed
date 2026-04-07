package com.woutwerkman.tubedandcubed.audioguide

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val STORAGE_FILE_NAME = "solve_records.json"

private val json = Json { ignoreUnknownKeys = true }

object SolveRepository {
    fun save(records: List<SolveRecord>) {
        writeStorageFile(STORAGE_FILE_NAME, json.encodeToString(records))
    }

    fun loadAll(): List<SolveRecord> {
        val text = readStorageFile(STORAGE_FILE_NAME) ?: return emptyList()
        return try {
            json.decodeFromString<List<SolveRecord>>(text)
        } catch (_: Exception) {
            emptyList()
        }
    }
}
