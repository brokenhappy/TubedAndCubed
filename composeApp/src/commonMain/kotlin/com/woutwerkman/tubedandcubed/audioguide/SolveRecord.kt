package com.woutwerkman.tubedandcubed.audioguide

import com.woutwerkman.tubedandcubed.cube.CubeMove
import kotlinx.serialization.Serializable
import kotlin.time.Duration

@Serializable
data class TimestampedMove(
    val move: CubeMove,
    val relativeTime: Duration,
)

@Serializable
data class SolveRecord(
    val scramble: List<ScrambleMove>,
    val moves: List<TimestampedMove>,
    val solveTime: Duration,
    val timestamp: Long,
)
