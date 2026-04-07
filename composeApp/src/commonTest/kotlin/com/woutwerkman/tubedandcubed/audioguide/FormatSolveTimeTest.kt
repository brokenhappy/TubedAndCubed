package com.woutwerkman.tubedandcubed.audioguide

import com.woutwerkman.tubedandcubed.cube.applyMove
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class FormatSolveTimeTest {

    @Test
    fun zeroSeconds() {
        assertEquals("zero point zero seconds", formatSolveTime(Duration.ZERO))
    }

    @Test
    fun oneSecondIsSingular() {
        assertEquals("one point zero second", formatSolveTime(1000.milliseconds))
    }

    @Test
    fun subSecond() {
        assertEquals("zero point nine seconds", formatSolveTime(900.milliseconds))
    }

    @Test
    fun typicalSubMinute() {
        assertEquals("twenty five point four seconds", formatSolveTime(25400.milliseconds))
    }

    @Test
    fun roundsTenthDown() {
        // 25.44s → rounds to 25.4
        assertEquals("twenty five point four seconds", formatSolveTime(25440.milliseconds))
    }

    @Test
    fun roundsTenthUp() {
        // 25.45s → rounds to 25.5
        assertEquals("twenty five point five seconds", formatSolveTime(25450.milliseconds))
    }

    @Test
    fun oneMinute() {
        // Exactly 1 minute 0.0 seconds
        assertEquals("one minute zero point zero seconds", formatSolveTime(60.seconds))
    }

    @Test
    fun oneMinutePlural() {
        // 1 minute uses singular "minute"
        val result = formatSolveTime(75300.milliseconds)
        assertEquals("one minute fifteen point three seconds", result)
    }

    @Test
    fun multipleMinutes() {
        // 2 minutes 3.0 seconds
        assertEquals("two minutes three point zero seconds", formatSolveTime(123000.milliseconds))
    }

    @Test
    fun tenMinutes() {
        // 10 minutes 5.1 seconds
        assertEquals("ten minutes five point one seconds", formatSolveTime(605100.milliseconds))
    }

    @Test
    fun solveTimeAfterInspectionTimeoutNotInflatedByCubeUptime() {
        // Regression: when inspection times out, startTimeMs was 0L so solve time was
        // incorrectly set to the cube's uptime (e.g. 54 minutes if cube was on that long).
        // The fix: startTimeMs = null, resolved on first move.
        val scrambledState = com.woutwerkman.tubedandcubed.cube.CubeState.SOLVED
            .applyMove(com.woutwerkman.tubedandcubed.cube.CubeMove(
                com.woutwerkman.tubedandcubed.cube.CubeFace.R,
                com.woutwerkman.tubedandcubed.cube.MoveDirection.CW,
            ))
        val solving = Phase.Solving(
            cubeState = scrambledState,
            startTimeMs = null,
            moves = emptyList(),
            giveUpTracker = GiveUpTracker(),
            scrambleMoves = listOf(ScrambleMove(com.woutwerkman.tubedandcubed.cube.CubeFace.R, MoveType.CW)),
        )
        // Cube has been on for ~54 minutes; first move comes at 3_265_400 ms
        val cubeUptime = 3_265_400L
        val result = solving.after(
            Event.MovePerformed(
                com.woutwerkman.tubedandcubed.cube.CubeMove(
                    com.woutwerkman.tubedandcubed.cube.CubeFace.R,
                    com.woutwerkman.tubedandcubed.cube.MoveDirection.CCW,
                ),
                timeMs = cubeUptime,
                randomSeed = 0,
            )
        )
        // Solve time should be 0 (first move solved it), NOT 54 minutes
        assertEquals(PlayableSound.SolveTime(Duration.ZERO), result.audioToPlay)
    }
}
