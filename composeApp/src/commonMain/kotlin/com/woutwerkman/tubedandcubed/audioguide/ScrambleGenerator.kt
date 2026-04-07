package com.woutwerkman.tubedandcubed.audioguide

import com.woutwerkman.tubedandcubed.cube.CubeFace
import com.woutwerkman.tubedandcubed.cube.CubeMove
import com.woutwerkman.tubedandcubed.cube.MoveDirection
import kotlin.random.Random

@kotlinx.serialization.Serializable
enum class MoveType { CW, CCW, DOUBLE }

@kotlinx.serialization.Serializable
data class ScrambleMove(val face: CubeFace, val type: MoveType) {
    /**
     * Converts to expected quarter turns using GAN cube direction convention.
     * GAN directions are inverted from standard notation:
     *   standard CW = GAN CCW, standard CCW = GAN CW.
     * For doubles, direction doesn't matter (both give 180°), so we use CCW arbitrarily.
     */
    fun toQuarterTurns(): List<CubeMove> = when (type) {
        MoveType.CW -> listOf(CubeMove(face, MoveDirection.CCW))
        MoveType.CCW -> listOf(CubeMove(face, MoveDirection.CW))
        MoveType.DOUBLE -> listOf(
            CubeMove(face, MoveDirection.CCW),
            CubeMove(face, MoveDirection.CCW),
        )
    }

    override fun toString(): String = when (type) {
        MoveType.CW -> face.notation
        MoveType.CCW -> "${face.notation}'"
        MoveType.DOUBLE -> "${face.notation}2"
    }
}

fun CubeMove.inverse() = CubeMove(
    face = face,
    direction = if (direction == MoveDirection.CW) MoveDirection.CCW else MoveDirection.CW,
)

fun generateScramble(length: Int = 20, random: Random = Random): List<ScrambleMove> {
    val result = mutableListOf<ScrambleMove>()
    while (result.size < length) {
        val face = CubeFace.entries[random.nextInt(CubeFace.entries.size)]
        val type = MoveType.entries[random.nextInt(MoveType.entries.size)]

        if (result.isNotEmpty() && result.last().face == face) continue

        if (result.size >= 2) {
            val axis = face.axis
            if (axis == result.last().face.axis && axis == result[result.size - 2].face.axis) continue
        }

        result.add(ScrambleMove(face, type))
    }
    return result
}

val CubeFace.axis: Int get() = when (this) {
    CubeFace.U, CubeFace.D -> 0
    CubeFace.R, CubeFace.L -> 1
    CubeFace.F, CubeFace.B -> 2
}
