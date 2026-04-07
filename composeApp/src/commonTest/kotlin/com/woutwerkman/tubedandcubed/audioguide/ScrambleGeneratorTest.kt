package com.woutwerkman.tubedandcubed.audioguide

import com.woutwerkman.tubedandcubed.cube.CubeFace
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ScrambleGeneratorTest {

    @Test
    fun generatesCorrectLength() {
        val scramble = generateScramble(20, Random(42))
        assertEquals(20, scramble.size)
    }

    @Test
    fun noConsecutiveSameFace() {
        val scramble = generateScramble(20, Random(42))
        for (i in 1 until scramble.size) {
            assertNotEquals(
                scramble[i - 1].face, scramble[i].face,
                "Consecutive same face at index $i: ${scramble[i - 1]} ${scramble[i]}",
            )
        }
    }

    @Test
    fun noThreeConsecutiveSameAxis() {
        val scramble = generateScramble(20, Random(42))
        for (i in 2 until scramble.size) {
            val axis0 = scramble[i - 2].face.axis
            val axis1 = scramble[i - 1].face.axis
            val axis2 = scramble[i].face.axis
            assertTrue(
                !(axis0 == axis1 && axis1 == axis2),
                "Three consecutive same axis at index $i: ${scramble[i - 2]} ${scramble[i - 1]} ${scramble[i]}",
            )
        }
    }

    @Test
    fun deterministicWithSameSeed() {
        val a = generateScramble(20, Random(123))
        val b = generateScramble(20, Random(123))
        assertEquals(a, b)
    }

    @Test
    fun differentSeedsProduceDifferentScrambles() {
        val a = generateScramble(20, Random(1))
        val b = generateScramble(20, Random(2))
        assertNotEquals(a, b)
    }

    @Test
    fun allFacesAppearOverMultipleScrambles() {
        val faces = mutableSetOf<CubeFace>()
        repeat(10) { i ->
            generateScramble(20, Random(i.toLong())).forEach { faces.add(it.face) }
        }
        assertEquals(CubeFace.entries.toSet(), faces)
    }

    @Test
    fun allMoveTypesAppearOverMultipleScrambles() {
        val types = mutableSetOf<MoveType>()
        repeat(10) { i ->
            generateScramble(20, Random(i.toLong())).forEach { types.add(it.type) }
        }
        assertEquals(MoveType.entries.toSet(), types)
    }

    @Test
    fun scrambleMoveToStringFormatsCorrectly() {
        assertEquals("R", ScrambleMove(CubeFace.R, MoveType.CW).toString())
        assertEquals("U'", ScrambleMove(CubeFace.U, MoveType.CCW).toString())
        assertEquals("F2", ScrambleMove(CubeFace.F, MoveType.DOUBLE).toString())
    }

    @Test
    fun toQuarterTurnsCwProducesGanCcw() {
        val turns = ScrambleMove(CubeFace.R, MoveType.CW).toQuarterTurns()
        assertEquals(1, turns.size)
        assertEquals(CubeFace.R, turns[0].face)
        // GAN directions are inverted: standard CW = GAN CCW
        assertEquals(com.woutwerkman.tubedandcubed.cube.MoveDirection.CCW, turns[0].direction)
    }

    @Test
    fun toQuarterTurnsCcwProducesGanCw() {
        val turns = ScrambleMove(CubeFace.L, MoveType.CCW).toQuarterTurns()
        assertEquals(1, turns.size)
        assertEquals(CubeFace.L, turns[0].face)
        // GAN directions are inverted: standard CCW = GAN CW
        assertEquals(com.woutwerkman.tubedandcubed.cube.MoveDirection.CW, turns[0].direction)
    }

    @Test
    fun toQuarterTurnsDoubleProducesTwoGanCcw() {
        val turns = ScrambleMove(CubeFace.U, MoveType.DOUBLE).toQuarterTurns()
        assertEquals(2, turns.size)
        assertTrue(turns.all { it.face == CubeFace.U })
        assertTrue(turns.all { it.direction == com.woutwerkman.tubedandcubed.cube.MoveDirection.CCW })
    }

    @Test
    fun inverseFlipsDirection() {
        val cw = com.woutwerkman.tubedandcubed.cube.CubeMove(
            CubeFace.R, com.woutwerkman.tubedandcubed.cube.MoveDirection.CW,
        )
        val inv = cw.inverse()
        assertEquals(CubeFace.R, inv.face)
        assertEquals(com.woutwerkman.tubedandcubed.cube.MoveDirection.CCW, inv.direction)

        val doubleInv = inv.inverse()
        assertEquals(com.woutwerkman.tubedandcubed.cube.MoveDirection.CW, doubleInv.direction)
    }

    @Test
    fun customLengthWorks() {
        assertEquals(5, generateScramble(5, Random(0)).size)
        assertEquals(1, generateScramble(1, Random(0)).size)
        assertEquals(50, generateScramble(50, Random(0)).size)
    }
}
