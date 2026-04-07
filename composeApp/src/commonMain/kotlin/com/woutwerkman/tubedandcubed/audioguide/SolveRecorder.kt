package com.woutwerkman.tubedandcubed.audioguide

import com.woutwerkman.tubedandcubed.cube.CubeState
import kotlin.time.Duration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningFold

data class RecorderState(
    val previousPhase: Phase? = null,
    val scrambleMoves: List<ScrambleMove> = emptyList(),
    val solveMoves: List<TimestampedMove> = emptyList(),
    val solveStartTimeMs: Long? = null,
    val emittedRecord: SolveRecord? = null,
)

fun solveRecords(transitions: Flow<TransitionResult>): Flow<SolveRecord> =
    transitions
        .runningFold(RecorderState()) { state, result ->
            val prevPhase = state.previousPhase
            val nextPhase = result.nextPhase

            when {
                // Entering Solving from Inspection: capture scramble + start time
                prevPhase is Phase.Inspection && nextPhase is Phase.Solving -> state.copy(
                    previousPhase = nextPhase,
                    scrambleMoves = nextPhase.scrambleMoves,
                    solveMoves = nextPhase.moves,
                    solveStartTimeMs = nextPhase.startTimeMs,
                    emittedRecord = null,
                )
                // Still solving: accumulate moves
                nextPhase is Phase.Solving -> state.copy(
                    previousPhase = nextPhase,
                    solveMoves = nextPhase.moves,
                    emittedRecord = null,
                )
                // Solving → Done: check if solved (not gave up)
                prevPhase is Phase.Solving && nextPhase is Phase.Done -> {
                    val solveTimeSound = result.audioToPlay as? PlayableSound.SolveTime
                    val wasSolved = prevPhase.cubeState != CubeState.SOLVED && solveTimeSound != null
                    if (wasSolved) {
                        val solveTime = solveTimeSound.time
                        state.copy(
                            previousPhase = nextPhase,
                            emittedRecord = SolveRecord(
                                scramble = state.scrambleMoves,
                                moves = state.solveMoves,
                                solveTime = solveTime,
                                timestamp = (state.solveStartTimeMs ?: 0L) + solveTime.inWholeMilliseconds,
                            ),
                        )
                    } else {
                        state.copy(previousPhase = nextPhase, emittedRecord = null)
                    }
                }
                // Inspection → Done (instant solve): emit record
                prevPhase is Phase.Inspection && nextPhase is Phase.Done
                    && result.audioToPlay is PlayableSound.SolveTime -> {
                    state.copy(
                        previousPhase = nextPhase,
                        emittedRecord = SolveRecord(
                            scramble = prevPhase.scrambleMoves,
                            moves = emptyList(),
                            solveTime = Duration.ZERO,
                            timestamp = 0L,
                        ),
                    )
                }
                else -> state.copy(previousPhase = nextPhase, emittedRecord = null)
            }
        }
        .filter { it.emittedRecord != null }
        .map { it.emittedRecord!! }
