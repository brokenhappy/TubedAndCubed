package com.woutwerkman.tubedandcubed.audioguide

import com.woutwerkman.tubedandcubed.cube.CubeFace
import com.woutwerkman.tubedandcubed.cube.CubeMove
import com.woutwerkman.tubedandcubed.cube.CubeState
import com.woutwerkman.tubedandcubed.cube.MoveDirection
import com.woutwerkman.tubedandcubed.cube.MoveDirection.CCW
import com.woutwerkman.tubedandcubed.cube.MoveDirection.CW
import com.woutwerkman.tubedandcubed.cube.applyMove
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

class AudioGuideStateMachineTest {

    private fun move(face: CubeFace, dir: MoveDirection) = CubeMove(face, dir)
    private fun sm(face: CubeFace, type: MoveType) = ScrambleMove(face, type)
    private fun moveEvent(face: CubeFace, dir: MoveDirection, timeMs: Long = 0, seed: Long = 0) =
        Event.MovePerformed(move(face, dir), timeMs, seed)

    // --- newSession ---

    @Test
    fun newSessionCreatesScrambling() {
        val result = newSession(listOf(sm(CubeFace.R, MoveType.CW)))
        assertIs<Phase.Scrambling>(result.nextPhase)
        assertEquals(PlayableSound.AnnounceMove(CubeFace.R, MoveType.CW), result.audioToPlay)
    }

    @Test
    fun newSessionWithDoubleAnnouncesDouble() {
        val result = newSession(listOf(sm(CubeFace.U, MoveType.DOUBLE)))
        assertEquals(PlayableSound.AnnounceMove(CubeFace.U, MoveType.DOUBLE), result.audioToPlay)
        val scrambling = assertIs<Phase.Scrambling>(result.nextPhase)
        assertEquals(2, scrambling.expectedTurns.size) // double = 2 QTs
    }

    // --- Scrambling: correct moves ---

    @Test
    fun correctMoveAdvancesToNextScrambleMove() {
        val session = newSession(listOf(sm(CubeFace.R, MoveType.CW), sm(CubeFace.U, MoveType.CCW)))
        // GAN CCW = standard CW
        val result = session.nextPhase.after(moveEvent(CubeFace.R, CCW))
        val scrambling = assertIs<Phase.Scrambling>(result.nextPhase)
        assertEquals(1, scrambling.turnIndex)
        assertEquals(PlayableSound.AnnounceMove(CubeFace.U, MoveType.CCW), result.audioToPlay)
    }

    @Test
    fun correctMoveCompletesScrambleTransitionsToInspection() {
        val session = newSession(listOf(sm(CubeFace.R, MoveType.CW)))
        // GAN CCW = standard CW
        val result = session.nextPhase.after(moveEvent(CubeFace.R, CCW, timeMs = 1000))
        assertIs<Phase.Inspection>(result.nextPhase)
        assertEquals(PlayableSound.ConfirmationBeep, result.audioToPlay)
        assertNotNull(result.scheduledEvent) // first inspection tick scheduled
    }

    @Test
    fun doubleMoveMidwayNoAnnouncement() {
        val session = newSession(listOf(sm(CubeFace.R, MoveType.DOUBLE), sm(CubeFace.U, MoveType.CW)))
        // First QT of double
        val r1 = session.nextPhase.after(moveEvent(CubeFace.R, CW))
        val scrambling1 = assertIs<Phase.Scrambling>(r1.nextPhase)
        assertEquals(1, scrambling1.turnIndex)
        assertNull(r1.audioToPlay) // mid-double, no announcement
    }

    @Test
    fun doubleMoveCompletionAnnouncesNext() {
        val session = newSession(listOf(sm(CubeFace.R, MoveType.DOUBLE), sm(CubeFace.U, MoveType.CW)))
        val phase1 = session.nextPhase.after(moveEvent(CubeFace.R, CW)).nextPhase
        val r2 = phase1.after(moveEvent(CubeFace.R, CW))
        val scrambling2 = assertIs<Phase.Scrambling>(r2.nextPhase)
        assertEquals(2, scrambling2.turnIndex)
        assertEquals(PlayableSound.AnnounceMove(CubeFace.U, MoveType.CW), r2.audioToPlay)
    }

    @Test
    fun doubleMoveFirstQtAcceptsEitherDirection() {
        // First QT of a double accepts either direction
        val session = newSession(listOf(sm(CubeFace.R, MoveType.DOUBLE)))
        // First QT with CW (opposite of expectedTurns which is CCW) — should be accepted
        val r1 = session.nextPhase.after(moveEvent(CubeFace.R, CW))
        assertIs<Phase.Scrambling>(r1.nextPhase)
        // Second QT must match the first (CW), not the opposite
        val r2 = r1.nextPhase.after(moveEvent(CubeFace.R, CW))
        assertIs<Phase.Inspection>(r2.nextPhase)
    }

    @Test
    fun doubleMoveSecondQtMustMatchFirst() {
        // If first QT is CW, second QT must also be CW (not CCW — that would be identity)
        val session = newSession(listOf(sm(CubeFace.R, MoveType.DOUBLE)))
        val r1 = session.nextPhase.after(moveEvent(CubeFace.R, CW))
        assertIs<Phase.Scrambling>(r1.nextPhase)
        // Second QT with opposite direction — should be rejected as wrong move
        val r2 = r1.nextPhase.after(moveEvent(CubeFace.R, CCW))
        val scrambling = assertIs<Phase.Scrambling>(r2.nextPhase)
        assertEquals(1, scrambling.pendingCorrections.size) // wrong move, needs correction
        assertEquals(PlayableSound.Boop, r2.audioToPlay)
    }

    // --- Scrambling: wrong moves ---

    @Test
    fun wrongMovePlaysBoop() {
        val session = newSession(listOf(sm(CubeFace.R, MoveType.CW)))
        val result = session.nextPhase.after(moveEvent(CubeFace.L, CW))
        val scrambling = assertIs<Phase.Scrambling>(result.nextPhase)
        assertEquals(listOf(move(CubeFace.L, CCW)), scrambling.pendingCorrections)
        assertEquals(PlayableSound.Boop, result.audioToPlay)
        // Counter move scheduled as 0-delay PlaySound
        val scheduled = assertNotNull(result.scheduledEvent)
        assertEquals(Duration.ZERO, scheduled.delay)
        val playSound = assertIs<Event.PlaySound>(scheduled.event)
        // Correction is GAN CCW → announces as standard CW
        assertEquals(
            PlayableSound.AnnounceMove(CubeFace.L, MoveType.CW),
            playSound.sound,
        )
    }

    @Test
    fun correctionClearsAndReannounces() {
        val session = newSession(listOf(sm(CubeFace.R, MoveType.CW)))
        val afterWrong = session.nextPhase.after(moveEvent(CubeFace.L, CW))
        val afterCorrection = afterWrong.nextPhase.after(moveEvent(CubeFace.L, CCW))
        val scrambling = assertIs<Phase.Scrambling>(afterCorrection.nextPhase)
        assertTrue(scrambling.pendingCorrections.isEmpty())
        assertEquals(0, scrambling.turnIndex) // still at R
        assertEquals(PlayableSound.AnnounceMove(CubeFace.R, MoveType.CW), afterCorrection.audioToPlay)
    }

    @Test
    fun nestedWrongMovesDuringCorrection() {
        val session = newSession(listOf(sm(CubeFace.R, MoveType.CW)))
        // Wrong: L instead of R
        val r1 = session.nextPhase.after(moveEvent(CubeFace.L, CW))
        // Wrong correction: U instead of L'
        val r2 = r1.nextPhase.after(moveEvent(CubeFace.U, CW))
        val s2 = assertIs<Phase.Scrambling>(r2.nextPhase)
        assertEquals(2, s2.pendingCorrections.size)
        assertEquals(move(CubeFace.U, CCW), s2.pendingCorrections[0])
        assertEquals(move(CubeFace.L, CCW), s2.pendingCorrections[1])
        assertEquals(PlayableSound.Boop, r2.audioToPlay)

        // Correct U'
        val r3 = r2.nextPhase.after(moveEvent(CubeFace.U, CCW))
        val s3 = assertIs<Phase.Scrambling>(r3.nextPhase)
        assertEquals(1, s3.pendingCorrections.size) // L' still pending
        assertNull(r3.audioToPlay) // not fully cleared yet

        // Correct L'
        val r4 = r3.nextPhase.after(moveEvent(CubeFace.L, CCW))
        val s4 = assertIs<Phase.Scrambling>(r4.nextPhase)
        assertTrue(s4.pendingCorrections.isEmpty())
        assertEquals(PlayableSound.AnnounceMove(CubeFace.R, MoveType.CW), r4.audioToPlay)
    }

    @Test
    fun cubeStateTrackedThroughWrongMovesAndCorrections() {
        val session = newSession(listOf(sm(CubeFace.R, MoveType.CW)))
        val initial = assertIs<Phase.Scrambling>(session.nextPhase)
        assertEquals(CubeState.SOLVED, initial.cubeState)

        // Wrong move L
        val r1 = session.nextPhase.after(moveEvent(CubeFace.L, CW))
        val s1 = assertIs<Phase.Scrambling>(r1.nextPhase)
        assertEquals(CubeState.SOLVED.applyMove(move(CubeFace.L, CW)), s1.cubeState)

        // Correction L'
        val r2 = r1.nextPhase.after(moveEvent(CubeFace.L, CCW))
        val s2 = assertIs<Phase.Scrambling>(r2.nextPhase)
        assertEquals(CubeState.SOLVED, s2.cubeState) // back to start
    }

    @Test
    fun wrongMoveDuringSecondHalfOfDoubleReannouncesSingleQT() {
        val session = newSession(listOf(sm(CubeFace.R, MoveType.DOUBLE)))
        // First R correct
        val r1 = session.nextPhase.after(moveEvent(CubeFace.R, CW))
        // Wrong move L instead of second R
        val r2 = r1.nextPhase.after(moveEvent(CubeFace.L, CW))
        val s2 = assertIs<Phase.Scrambling>(r2.nextPhase)
        assertEquals(1, s2.pendingCorrections.size)

        // Correct L'
        val r3 = r2.nextPhase.after(moveEvent(CubeFace.L, CCW))
        val s3 = assertIs<Phase.Scrambling>(r3.nextPhase)
        // Re-announces single QT matching the direction used for the first half (GAN CW → standard CCW)
        assertEquals(PlayableSound.AnnounceMove(CubeFace.R, MoveType.CCW), r3.audioToPlay)
    }

    // --- Scrambling: tick has no effect ---

    @Test
    fun tickDuringScramblingDoesNothing() {
        val session = newSession(listOf(sm(CubeFace.R, MoveType.CW)))
        val result = session.nextPhase.after(Event.Tick)
        assertEquals(session.nextPhase, result.nextPhase)
        assertNull(result.audioToPlay)
    }

    // --- PlaySound event works in any phase ---

    @Test
    fun playSoundEventPlaysSound() {
        val session = newSession(listOf(sm(CubeFace.R, MoveType.CW)))
        val sound = PlayableSound.AnnounceMove(CubeFace.L, MoveType.CCW)
        val result = session.nextPhase.after(Event.PlaySound(sound))
        assertEquals(session.nextPhase, result.nextPhase) // phase unchanged
        assertEquals(sound, result.audioToPlay)
    }

    // --- Inspection: ticks ---

    @Test
    fun firstInspectionTickPlaysTick() {
        val inspection = Phase.Inspection(CubeState.SOLVED, listOf(sm(CubeFace.R, MoveType.CW)), tickIndex = 0)
        val result = inspection.after(Event.Tick)
        assertIs<Phase.Inspection>(result.nextPhase)
        assertEquals(PlayableSound.Tick, result.audioToPlay)
        assertNotNull(result.scheduledEvent) // next tick scheduled
    }

    @Test
    fun inspectionTicksAdvanceIndex() {
        var phase: Phase = Phase.Inspection(CubeState.SOLVED, listOf(sm(CubeFace.R, MoveType.CW)), tickIndex = 0)
        var tickCount = 0
        // Process all ticks until transition to Solving
        while (phase is Phase.Inspection) {
            val result = phase.after(Event.Tick)
            phase = result.nextPhase
            if (result.audioToPlay != null) tickCount++
        }
        assertIs<Phase.Solving>(phase)
        // 7 ticks + 1 confirmation beep = 8 sounds total
        assertEquals(8, tickCount)
    }

    @Test
    fun lastInspectionTickPlaysConfirmationBeepAndTransitionsToSolving() {
        // Fast-forward to last tick index
        val inspection = Phase.Inspection(
            CubeState.SOLVED,
            listOf(sm(CubeFace.R, MoveType.CW)),
            tickIndex = INSPECTION_TICK_DELAYS.size - 1,
        )
        val result = inspection.after(Event.Tick)
        assertIs<Phase.Solving>(result.nextPhase)
        assertEquals(PlayableSound.ConfirmationBeep, result.audioToPlay)
        assertNull(result.scheduledEvent) // no more ticks
    }

    @Test
    fun inspectionSchedulesCorrectFirstDelay() {
        val session = newSession(listOf(sm(CubeFace.R, MoveType.CW)))
        val scrambling = session.nextPhase
        // GAN CCW = standard CW
        val result = scrambling.after(moveEvent(CubeFace.R, CCW, timeMs = 1000))
        val scheduled = assertNotNull(result.scheduledEvent)
        assertEquals(INSPECTION_TICK_DELAYS[0], scheduled.delay)
    }

    // --- Inspection: move starts solve ---

    @Test
    fun moveDuringInspectionStartsSolving() {
        // Use a state that is NOT one move from solved (R+U scramble, F move won't solve it)
        val scrambledState = CubeState.SOLVED
            .applyMove(move(CubeFace.R, CW))
            .applyMove(move(CubeFace.U, CW))
        val inspection = Phase.Inspection(
            scrambledState,
            listOf(sm(CubeFace.R, MoveType.CW), sm(CubeFace.U, MoveType.CW)),
            tickIndex = 0,
        )
        val result = inspection.after(moveEvent(CubeFace.F, CW, timeMs = 5000))
        assertIs<Phase.Solving>(result.nextPhase)
        assertEquals(PlayableSound.ConfirmationBeep, result.audioToPlay)
        assertNull(result.scheduledEvent) // inspection ticks cancelled
    }

    @Test
    fun moveDuringInspectionThatSolvesGoesDirectlyToDone() {
        // Cube is in state after R; moving R' solves it
        val scrambledState = CubeState.SOLVED.applyMove(move(CubeFace.R, CW))
        val inspection = Phase.Inspection(scrambledState, listOf(sm(CubeFace.R, MoveType.CW)), tickIndex = 0)
        val result = inspection.after(moveEvent(CubeFace.R, CCW, timeMs = 5000))
        assertIs<Phase.Done>(result.nextPhase)
        assertEquals(PlayableSound.SolveTime(Duration.ZERO), result.audioToPlay)
    }

    // --- Solving: normal moves ---

    @Test
    fun solvingMoveTracksState() {
        val scrambledState = CubeState.SOLVED.applyMove(move(CubeFace.R, CW))
        val solving = Phase.Solving(
            scrambledState, startTimeMs = 1000, emptyList(), GiveUpTracker(),
            listOf(sm(CubeFace.R, MoveType.CW)),
        )
        // Make a non-solving move
        val result = solving.after(moveEvent(CubeFace.U, CW, timeMs = 2000))
        val s = assertIs<Phase.Solving>(result.nextPhase)
        assertEquals(1, s.moves.size)
        assertEquals(1000.milliseconds, s.moves[0].relativeTime)
        assertNull(result.audioToPlay) // no audio for regular solve moves
    }

    // --- Solving: cube solved ---

    @Test
    fun solvingDetectsSolved() {
        val scrambledState = CubeState.SOLVED.applyMove(move(CubeFace.R, CW))
        val solving = Phase.Solving(
            scrambledState, startTimeMs = 1000, emptyList(), GiveUpTracker(),
            listOf(sm(CubeFace.R, MoveType.CW)),
        )
        val result = solving.after(moveEvent(CubeFace.R, CCW, timeMs = 6000))
        assertIs<Phase.Done>(result.nextPhase)
        assertEquals(PlayableSound.SolveTime(5000.milliseconds), result.audioToPlay)
    }

    // --- Solving: give up ---
    // Use a state scrambled with U so R moves alone never return to SOLVED

    private val unsolvableByR = CubeState.SOLVED.applyMove(move(CubeFace.U, CW))

    @Test
    fun elevenConsecutiveSameMovesDoesNotGiveUp() {
        val solving = Phase.Solving(
            unsolvableByR, startTimeMs = 0, emptyList(), GiveUpTracker(),
            listOf(sm(CubeFace.R, MoveType.CW)),
        )
        var phase: Phase = solving
        repeat(11) {
            val result = phase.after(moveEvent(CubeFace.R, CW, timeMs = (it + 1) * 100L))
            phase = result.nextPhase
        }
        assertIs<Phase.Solving>(phase)
    }

    @Test
    fun twelveConsecutiveSameMovesGivesUp() {
        val solving = Phase.Solving(
            unsolvableByR, startTimeMs = 0, emptyList(), GiveUpTracker(),
            listOf(sm(CubeFace.R, MoveType.CW)),
        )
        var phase: Phase = solving
        var lastResult: TransitionResult? = null
        repeat(12) {
            lastResult = phase.after(moveEvent(CubeFace.R, CW, timeMs = (it + 1) * 100L))
            phase = lastResult.nextPhase
        }
        assertIs<Phase.Done>(phase)
        assertEquals(PlayableSound.GivingUp, lastResult!!.audioToPlay)
    }

    @Test
    fun mixedDirectionsDoNotTriggerGiveUp() {
        val solving = Phase.Solving(
            unsolvableByR, startTimeMs = 0, emptyList(), GiveUpTracker(),
            listOf(sm(CubeFace.R, MoveType.CW)),
        )
        var phase: Phase = solving
        repeat(12) {
            val dir = if (it % 2 == 0) CW else CCW
            phase = phase.after(moveEvent(CubeFace.R, dir, timeMs = (it + 1) * 100L)).nextPhase
        }
        assertIs<Phase.Solving>(phase) // alternating directions don't give up
    }

    @Test
    fun solvedTakesPriorityOverGiveUp() {
        // Build a state where 11 R moves have been done and the 12th R solves it
        // This is contrived - we just need to verify priority
        val solving = Phase.Solving(
            CubeState.SOLVED, startTimeMs = 0, emptyList(),
            GiveUpTracker(CubeFace.R, CW, 11), // 11 already
            listOf(sm(CubeFace.R, MoveType.CW)),
        )
        // The 12th R would trigger give-up, but if it somehow solves (SOLVED.applyMove(R) != SOLVED, so it won't)
        // Let's test with a state that IS one move from solved
        val oneFromSolved = CubeState.SOLVED.applyMove(move(CubeFace.R, CW))
        val solving2 = Phase.Solving(
            oneFromSolved, startTimeMs = 0, emptyList(),
            GiveUpTracker(CubeFace.R, CCW, 11),
            listOf(sm(CubeFace.R, MoveType.CW)),
        )
        val result = solving2.after(moveEvent(CubeFace.R, CCW, timeMs = 1000))
        // R' solves it AND would be the 12th consecutive R' → solved wins
        assertIs<Phase.Done>(result.nextPhase)
        assertIs<PlayableSound.SolveTime>(result.audioToPlay)
    }

    // --- Done: new round pattern ---

    @Test
    fun fourAlternatingMovesTriggersNewRound() {
        var phase: Phase = Phase.Done(NewRoundTracker())
        val faces = CubeFace.R
        val moves = listOf(CW, CCW, CW, CCW)
        var lastResult: TransitionResult? = null
        for ((i, dir) in moves.withIndex()) {
            lastResult = phase.after(moveEvent(faces, dir, seed = 42))
            phase = lastResult.nextPhase
        }
        assertIs<Phase.Scrambling>(phase) // new round started
        assertNotNull(lastResult!!.audioToPlay) // first scramble move announced
    }

    @Test
    fun threeAlternatingMovesDoesNotTrigger() {
        var phase: Phase = Phase.Done(NewRoundTracker())
        for (dir in listOf(CW, CCW, CW)) {
            phase = phase.after(moveEvent(CubeFace.R, dir)).nextPhase
        }
        assertIs<Phase.Done>(phase)
    }

    @Test
    fun differentFacesResetTracker() {
        var phase: Phase = Phase.Done(NewRoundTracker())
        // R R' then L L' — different faces, should NOT trigger
        phase = phase.after(moveEvent(CubeFace.R, CW)).nextPhase
        phase = phase.after(moveEvent(CubeFace.R, CCW)).nextPhase
        phase = phase.after(moveEvent(CubeFace.L, CW)).nextPhase
        phase = phase.after(moveEvent(CubeFace.L, CCW)).nextPhase
        assertIs<Phase.Done>(phase)
    }

    @Test
    fun sameDirectionTwiceResetsTracker() {
        var phase: Phase = Phase.Done(NewRoundTracker())
        // R R (same direction) then R' R' — should NOT trigger (resets at R R)
        phase = phase.after(moveEvent(CubeFace.R, CW)).nextPhase
        phase = phase.after(moveEvent(CubeFace.R, CW)).nextPhase // reset
        phase = phase.after(moveEvent(CubeFace.R, CCW)).nextPhase
        phase = phase.after(moveEvent(CubeFace.R, CW)).nextPhase
        assertIs<Phase.Done>(phase)
    }

    @Test
    fun counterClockwiseStartPatternWorks() {
        // L' L L' L should also trigger
        var phase: Phase = Phase.Done(NewRoundTracker())
        var lastResult: TransitionResult? = null
        for (dir in listOf(CCW, CW, CCW, CW)) {
            lastResult = phase.after(moveEvent(CubeFace.L, dir, seed = 99))
            phase = lastResult.nextPhase
        }
        assertIs<Phase.Scrambling>(phase)
    }

    @Test
    fun newRoundUsesSeedFromEvent() {
        val phase = Phase.Done(NewRoundTracker(listOf(
            move(CubeFace.R, CW), move(CubeFace.R, CCW), move(CubeFace.R, CW),
        )))
        val r1 = phase.after(moveEvent(CubeFace.R, CCW, seed = 42))
        val s1 = assertIs<Phase.Scrambling>(r1.nextPhase)

        val phase2 = Phase.Done(NewRoundTracker(listOf(
            move(CubeFace.R, CW), move(CubeFace.R, CCW), move(CubeFace.R, CW),
        )))
        val r2 = phase2.after(moveEvent(CubeFace.R, CCW, seed = 42))
        val s2 = assertIs<Phase.Scrambling>(r2.nextPhase)

        // Same seed → same scramble
        assertEquals(s1.scrambleMoves, s2.scrambleMoves)
    }

    // --- Done: tick has no effect ---

    @Test
    fun tickDuringDoneDoesNothing() {
        val done = Phase.Done(NewRoundTracker())
        val result = done.after(Event.Tick)
        assertEquals(done, result.nextPhase)
        assertNull(result.audioToPlay)
    }

    // --- GiveUpTracker unit tests ---

    @Test
    fun giveUpTrackerCountsConsecutive() {
        val t = GiveUpTracker()
            .onMove(move(CubeFace.R, CW))
            .onMove(move(CubeFace.R, CW))
            .onMove(move(CubeFace.R, CW))
        assertEquals(3, t.count)
        assertEquals(false, t.isGivingUp)
    }

    @Test
    fun giveUpTrackerResetsOnFaceChange() {
        val t = GiveUpTracker(CubeFace.R, CW, 5)
            .onMove(move(CubeFace.L, CW))
        assertEquals(1, t.count)
        assertEquals(CubeFace.L, t.face)
    }

    @Test
    fun giveUpTrackerResetsOnDirectionChange() {
        val t = GiveUpTracker(CubeFace.R, CW, 5)
            .onMove(move(CubeFace.R, CCW))
        assertEquals(1, t.count)
        assertEquals(CCW, t.direction)
    }

    // --- NewRoundTracker unit tests ---

    @Test
    fun newRoundTrackerAccumulatesAlternating() {
        val t = NewRoundTracker()
            .onMove(move(CubeFace.R, CW))
            .onMove(move(CubeFace.R, CCW))
            .onMove(move(CubeFace.R, CW))
        assertEquals(3, t.moves.size)
        assertEquals(false, t.isNewRound)
    }

    @Test
    fun newRoundTrackerTriggersAtFour() {
        val t = NewRoundTracker()
            .onMove(move(CubeFace.R, CW))
            .onMove(move(CubeFace.R, CCW))
            .onMove(move(CubeFace.R, CW))
            .onMove(move(CubeFace.R, CCW))
        assertEquals(true, t.isNewRound)
    }

    @Test
    fun newRoundTrackerResetsOnDifferentFace() {
        val t = NewRoundTracker()
            .onMove(move(CubeFace.R, CW))
            .onMove(move(CubeFace.R, CCW))
            .onMove(move(CubeFace.L, CW)) // different face → reset
        assertEquals(1, t.moves.size)
    }

    @Test
    fun newRoundTrackerResetsOnSameDirection() {
        val t = NewRoundTracker()
            .onMove(move(CubeFace.R, CW))
            .onMove(move(CubeFace.R, CW)) // same direction → reset
        assertEquals(1, t.moves.size)
    }

    // --- Full flow integration ---

    @Test
    fun fullFlowScrambleThroughInspectionToSolve() {
        // Scramble: R (standard CW)
        val session = newSession(listOf(sm(CubeFace.R, MoveType.CW)))

        // Apply R to scramble (GAN CCW = standard CW)
        val afterScramble = session.nextPhase.after(moveEvent(CubeFace.R, CCW, timeMs = 100))
        val inspection = assertIs<Phase.Inspection>(afterScramble.nextPhase)

        // Move during inspection (GAN CW = standard R' to solve)
        val afterInspectionMove = inspection.after(moveEvent(CubeFace.R, CW, timeMs = 500))
        // Should go to Done since R then R' = solved
        assertIs<Phase.Done>(afterInspectionMove.nextPhase)
    }

    @Test
    fun fullFlowWithInspectionTimeout() {
        val session = newSession(listOf(sm(CubeFace.R, MoveType.CW)))
        // GAN CCW = standard CW
        val afterScramble = session.nextPhase.after(moveEvent(CubeFace.R, CCW, timeMs = 100))
        var phase = afterScramble.nextPhase

        // Process all ticks until solving starts
        while (phase is Phase.Inspection) {
            phase = phase.after(Event.Tick).nextPhase
        }
        val solving = assertIs<Phase.Solving>(phase)
        assertEquals(0, solving.moves.size)

        // Now solve with R' (GAN CW = standard CCW)
        val result = solving.after(moveEvent(CubeFace.R, CW, timeMs = 20000))
        assertIs<Phase.Done>(result.nextPhase)
        assertIs<PlayableSound.SolveTime>(result.audioToPlay)
    }
}
