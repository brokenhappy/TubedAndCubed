package com.woutwerkman.tubedandcubed.audioguide

import com.woutwerkman.tubedandcubed.cube.CubeMove
import kotlin.time.Duration

data class TimestampedMove(
    val move: CubeMove,
    val relativeTime: Duration,
)

data class SolveRecord(
    val scramble: List<ScrambleMove>,
    val moves: List<TimestampedMove>,
    val solveTime: Duration,
    val timestamp: Long,
)
