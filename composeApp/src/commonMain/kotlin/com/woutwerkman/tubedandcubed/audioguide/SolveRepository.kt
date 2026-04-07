package com.woutwerkman.tubedandcubed.audioguide

interface SolveRepository {
    suspend fun save(record: SolveRecord)
    suspend fun loadAll(): List<SolveRecord>
}
