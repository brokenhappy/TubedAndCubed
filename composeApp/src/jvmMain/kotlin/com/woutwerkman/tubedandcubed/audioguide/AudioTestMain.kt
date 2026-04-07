package com.woutwerkman.tubedandcubed.audioguide

import com.woutwerkman.tubedandcubed.cube.CubeFace
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.time.Duration.Companion.seconds

fun main() = runBlocking {
    val player = JvmAudioPlayer()

    val sounds = listOf(
        "AnnounceMove R CW" to PlayableSound.AnnounceMove(CubeFace.R, MoveType.CW),
        "AnnounceMove U CCW" to PlayableSound.AnnounceMove(CubeFace.U, MoveType.CCW),
        "AnnounceMove F DOUBLE" to PlayableSound.AnnounceMove(CubeFace.F, MoveType.DOUBLE),
        "AnnounceMove L CW" to PlayableSound.AnnounceMove(CubeFace.L, MoveType.CW),
        "AnnounceMove D CCW" to PlayableSound.AnnounceMove(CubeFace.D, MoveType.CCW),
        "AnnounceMove B DOUBLE" to PlayableSound.AnnounceMove(CubeFace.B, MoveType.DOUBLE),
        "Boop" to PlayableSound.Boop,
        "ConfirmationBeep" to PlayableSound.ConfirmationBeep,
        "Tick" to PlayableSound.Tick,
        "Tick" to PlayableSound.Tick,
        "Tick" to PlayableSound.Tick,
        "SolveTime 23.4s" to PlayableSound.SolveTime(23.4.seconds),
        "GivingUp" to PlayableSound.GivingUp,
    )

    for ((label, sound) in sounds) {
        println(">>> Playing: $label")
        player.play(sound)
        println("    Done.")
    }

    println("\nAll sounds played.")
}
