package com.woutwerkman.tubedandcubed.audioguide

import com.woutwerkman.tubedandcubed.cube.CubeFace
import com.woutwerkman.tubedandcubed.cube.CubeMove
import com.woutwerkman.tubedandcubed.cube.CubeState
import com.woutwerkman.tubedandcubed.cube.MoveDirection
import com.woutwerkman.tubedandcubed.cube.applyMove
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

sealed class PlayableSound {
    data class AnnounceMove(val face: CubeFace, val type: MoveType) : PlayableSound()
    data object Boop : PlayableSound()
    data object ConfirmationBeep : PlayableSound()
    data object Tick : PlayableSound()
    data class SolveTime(val time: Duration) : PlayableSound()
    data object GivingUp : PlayableSound()
}

sealed class Event {
    data class MovePerformed(val move: CubeMove, val timeMs: Long, val randomSeed: Long) : Event()
    data object Tick : Event()
    data class PlaySound(val sound: PlayableSound) : Event()
}

data class TransitionResult(
    val nextPhase: Phase,
    val audioToPlay: PlayableSound? = null,
    val scheduledEvent: ScheduledEvent? = null,
)

data class ScheduledEvent(val delay: Duration, val event: Event)

data class GiveUpTracker(
    val face: CubeFace? = null,
    val direction: MoveDirection? = null,
    val count: Int = 0,
) {
    fun onMove(move: CubeMove): GiveUpTracker =
        if (move.face == face && move.direction == direction) copy(count = count + 1)
        else GiveUpTracker(move.face, move.direction, 1)

    val isGivingUp: Boolean get() = count >= 12
}

data class NewRoundTracker(val moves: List<CubeMove> = emptyList()) {
    fun onMove(move: CubeMove): NewRoundTracker {
        if (moves.isNotEmpty()) {
            val last = moves.last()
            if (move.face != last.face || move.direction == last.direction) {
                return NewRoundTracker(listOf(move))
            }
        }
        return NewRoundTracker(moves + move)
    }

    val isNewRound: Boolean get() = moves.size >= 4
}

val INSPECTION_TICK_DELAYS: List<Duration> = listOf(
    5.seconds,       // 0s → 5s
    5.seconds,       // 5s → 10s
    1.seconds,       // 10s → 11s
    1.seconds,       // 11s → 12s
    1.seconds,       // 12s → 13s
    1.seconds,       // 13s → 14s
    500.milliseconds, // 14s → 14.5s
    500.milliseconds, // 14.5s → 15s (final: beep, not tick)
)

sealed class Phase {
    fun after(event: Event): TransitionResult = when (event) {
        is Event.PlaySound -> TransitionResult(this, audioToPlay = event.sound)
        is Event.MovePerformed -> afterMove(event)
        is Event.Tick -> afterTick()
    }

    protected open fun afterMove(event: Event.MovePerformed): TransitionResult =
        TransitionResult(this)

    protected open fun afterTick(): TransitionResult =
        TransitionResult(this)

    data class Scrambling(
        val scrambleMoves: List<ScrambleMove>,
        val expectedTurns: List<CubeMove>,
        val turnIndex: Int,
        val pendingCorrections: List<CubeMove>,
        val cubeState: CubeState,
    ) : Phase() {

        override fun afterMove(event: Event.MovePerformed): TransitionResult {
            val move = event.move
            val newCubeState = cubeState.applyMove(move)

            if (pendingCorrections.isNotEmpty()) {
                val expected = pendingCorrections.first()
                return if (move.face == expected.face && move.direction == expected.direction) {
                    val remaining = pendingCorrections.drop(1)
                    if (remaining.isEmpty()) {
                        val announcement = announceAtIndex(turnIndex)
                        TransitionResult(
                            copy(pendingCorrections = emptyList(), cubeState = newCubeState),
                            audioToPlay = announcement,
                        )
                    } else {
                        TransitionResult(copy(pendingCorrections = remaining, cubeState = newCubeState))
                    }
                } else {
                    val correction = move.inverse()
                    TransitionResult(
                        copy(
                            pendingCorrections = listOf(correction) + pendingCorrections,
                            cubeState = newCubeState,
                        ),
                        audioToPlay = PlayableSound.Boop,
                        scheduledEvent = ScheduledEvent(Duration.ZERO, Event.PlaySound(correction.toAnnouncement())),
                    )
                }
            }

            val expected = expectedTurns[turnIndex]
            val (smIdx, isFirst) = scrambleMoveAtIndex(turnIndex)
            val isDouble = scrambleMoves[smIdx].type == MoveType.DOUBLE
            val isFirstOfDouble = isDouble && isFirst
            return if (move.face == expected.face && (isFirstOfDouble || move.direction == expected.direction)) {
                advanceScramble(newCubeState, event.timeMs, move.direction)
            } else {
                val correction = move.inverse()
                TransitionResult(
                    copy(pendingCorrections = listOf(correction), cubeState = newCubeState),
                    audioToPlay = PlayableSound.Boop,
                    scheduledEvent = ScheduledEvent(Duration.ZERO, Event.PlaySound(correction.toAnnouncement())),
                )
            }
        }

        private fun advanceScramble(newCubeState: CubeState, timeMs: Long, actualDirection: MoveDirection): TransitionResult {
            val newIndex = turnIndex + 1
            if (newIndex >= expectedTurns.size) {
                return TransitionResult(
                    Inspection(newCubeState, scrambleMoves, tickIndex = 0),
                    audioToPlay = PlayableSound.ConfirmationBeep,
                    scheduledEvent = ScheduledEvent(INSPECTION_TICK_DELAYS[0], Event.Tick),
                )
            }
            // If we just completed the first QT of a double, lock the second QT to the same direction
            val (curSmIdx, curIsFirst) = scrambleMoveAtIndex(turnIndex)
            val updatedTurns = if (curIsFirst && scrambleMoves[curSmIdx].type == MoveType.DOUBLE) {
                expectedTurns.toMutableList().also { it[newIndex] = CubeMove(it[newIndex].face, actualDirection) }
            } else expectedTurns
            val (_, isFirst) = scrambleMoveAtIndex(newIndex)
            val announcement = if (isFirst) {
                val smIdx = scrambleMoveAtIndex(newIndex).first
                scrambleMoves[smIdx].toAnnouncement()
            } else null
            return TransitionResult(
                copy(turnIndex = newIndex, cubeState = newCubeState, expectedTurns = updatedTurns),
                audioToPlay = announcement,
            )
        }

        private fun announceAtIndex(index: Int): PlayableSound.AnnounceMove {
            val (smIdx, isFirst) = scrambleMoveAtIndex(index)
            return if (isFirst) {
                scrambleMoves[smIdx].toAnnouncement()
            } else {
                expectedTurns[index].toAnnouncement()
            }
        }

        private fun scrambleMoveAtIndex(turnIndex: Int): Pair<Int, Boolean> {
            var qtStart = 0
            for ((i, move) in scrambleMoves.withIndex()) {
                val qtCount = if (move.type == MoveType.DOUBLE) 2 else 1
                if (turnIndex < qtStart + qtCount) return Pair(i, turnIndex == qtStart)
                qtStart += qtCount
            }
            error("turnIndex $turnIndex out of bounds for ${scrambleMoves.size} scramble moves")
        }
    }

    data class Inspection(
        val cubeState: CubeState,
        val scrambleMoves: List<ScrambleMove>,
        val tickIndex: Int,
    ) : Phase() {

        override fun afterMove(event: Event.MovePerformed): TransitionResult {
            val newCubeState = cubeState.applyMove(event.move)
            val solving = Solving(
                cubeState = newCubeState,
                startTimeMs = event.timeMs,
                moves = listOf(TimestampedMove(event.move, Duration.ZERO)),
                giveUpTracker = GiveUpTracker().onMove(event.move),
                scrambleMoves = scrambleMoves,
            )
            return if (newCubeState == CubeState.SOLVED) {
                TransitionResult(
                    Done(NewRoundTracker()),
                    audioToPlay = PlayableSound.SolveTime(Duration.ZERO),
                )
            } else {
                TransitionResult(solving, audioToPlay = PlayableSound.ConfirmationBeep)
            }
        }

        override fun afterTick(): TransitionResult {
            val isLastTick = tickIndex >= INSPECTION_TICK_DELAYS.size - 1
            return if (isLastTick) {
                // 15s reached: confirmation beep, start solving
                // startTimeMs = null: timer starts on first move (cube timestamps are relative to power-on,
                // not system time, so we cannot capture a meaningful start time here)
                TransitionResult(
                    Solving(cubeState, startTimeMs = null, emptyList(), GiveUpTracker(), scrambleMoves),
                    audioToPlay = PlayableSound.ConfirmationBeep,
                )
            } else {
                val nextIndex = tickIndex + 1
                TransitionResult(
                    copy(tickIndex = nextIndex),
                    audioToPlay = PlayableSound.Tick,
                    scheduledEvent = ScheduledEvent(INSPECTION_TICK_DELAYS[nextIndex], Event.Tick),
                )
            }
        }
    }

    data class Solving(
        val cubeState: CubeState,
        val startTimeMs: Long?,
        val moves: List<TimestampedMove>,
        val giveUpTracker: GiveUpTracker,
        val scrambleMoves: List<ScrambleMove>,
    ) : Phase() {

        override fun afterMove(event: Event.MovePerformed): TransitionResult {
            val newCubeState = cubeState.applyMove(event.move)
            val resolvedStart = startTimeMs ?: event.timeMs
            val relativeTime = (event.timeMs - resolvedStart).milliseconds
            val newMoves = moves + TimestampedMove(event.move, relativeTime)
            val newTracker = giveUpTracker.onMove(event.move)

            if (newCubeState == CubeState.SOLVED) {
                return TransitionResult(
                    Done(NewRoundTracker()),
                    audioToPlay = PlayableSound.SolveTime(relativeTime),
                )
            }

            if (newTracker.isGivingUp) {
                return TransitionResult(
                    Done(NewRoundTracker()),
                    audioToPlay = PlayableSound.GivingUp,
                )
            }

            return TransitionResult(
                copy(cubeState = newCubeState, moves = newMoves, giveUpTracker = newTracker, startTimeMs = resolvedStart),
            )
        }
    }

    data class Done(val tracker: NewRoundTracker) : Phase() {

        override fun afterMove(event: Event.MovePerformed): TransitionResult {
            val newTracker = tracker.onMove(event.move)
            return if (newTracker.isNewRound) {
                newSession(generateScramble(random = Random(event.randomSeed)))
            } else {
                TransitionResult(copy(tracker = newTracker))
            }
        }
    }
}

fun newSession(scramble: List<ScrambleMove>): TransitionResult {
    require(scramble.isNotEmpty()) { "Scramble must not be empty" }
    val expectedTurns = scramble.flatMap { it.toQuarterTurns() }
    return TransitionResult(
        Phase.Scrambling(
            scrambleMoves = scramble,
            expectedTurns = expectedTurns,
            turnIndex = 0,
            pendingCorrections = emptyList(),
            cubeState = CubeState.SOLVED,
        ),
        audioToPlay = scramble.first().toAnnouncement(),
    )
}

private fun CubeMove.toAnnouncement() = PlayableSound.AnnounceMove(
    face = face,
    // GAN directions are inverted: GAN CW = standard CCW, GAN CCW = standard CW
    type = if (direction == MoveDirection.CW) MoveType.CCW else MoveType.CW,
)

private fun ScrambleMove.toAnnouncement() = PlayableSound.AnnounceMove(face, type)
