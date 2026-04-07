package com.woutwerkman.tubedandcubed.audioguide

import com.woutwerkman.tubedandcubed.cube.CubeFace
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import javax.sound.sampled.LineEvent
import kotlin.math.PI
import kotlin.math.sin

class JvmAudioPlayer : AudioPlayer {

    private val sampleRate = 44100
    private val audioDir = File(System.getProperty("java.io.tmpdir"), "tubedandcubed-audio")
    private val cache = mutableMapOf<String, File>()

    init {
        audioDir.mkdirs()
        val jobs = mutableListOf<Triple<String, File, Process>>()

        // Tones
        for ((key, freq, ms) in listOf(
            Triple("boop", 200.0, 150),
            Triple("beep", 880.0, 200),
            Triple("tick", 600.0, 80),
        )) {
            val file = File(audioDir, "$key.wav")
            writeToneWav(file, freq, ms)
            cache[key] = file
        }

        // Speech: move announcements for all faces and types
        for (face in CubeFace.entries) {
            val name = face.spokenName
            for ((typeKey, text) in listOf(
                "cw" to name,
                "ccw" to "pee $name",
                "double" to "$name $name",
            )) {
                val key = "${face.name}_$typeKey"
                val file = File(audioDir, "$key.wav")
                if (!file.exists() || file.length() == 0L) {
                    val p = ProcessBuilder("say", "-r", "250", "--data-format=LEI16@44100", "-o", file.absolutePath, text).start()
                    jobs.add(Triple(key, file, p))
                } else {
                    cache[key] = file
                }
            }
        }

        // "Giving up"
        val givingUpFile = File(audioDir, "giving_up.wav")
        if (!givingUpFile.exists() || givingUpFile.length() == 0L) {
            val p = ProcessBuilder("say", "-r", "250", "--data-format=LEI16@44100", "-o", givingUpFile.absolutePath, "Giving up").start()
            jobs.add(Triple("giving_up", givingUpFile, p))
        } else {
            cache["giving_up"] = givingUpFile
        }

        for ((key, file, process) in jobs) {
            process.waitFor()
            cache[key] = file
        }
    }

    override suspend fun play(sound: PlayableSound) {
        when (sound) {
            is PlayableSound.AnnounceMove -> {
                val typeKey = when (sound.type) {
                    MoveType.CW -> "cw"; MoveType.CCW -> "ccw"; MoveType.DOUBLE -> "double"
                }
                playClip(cache["${sound.face.name}_$typeKey"])
            }
            is PlayableSound.Boop -> playClip(cache["boop"])
            is PlayableSound.ConfirmationBeep -> playClip(cache["beep"])
            is PlayableSound.Tick -> playClip(cache["tick"])
            is PlayableSound.SolveTime -> speak(formatSolveTime(sound.time))
            is PlayableSound.GivingUp -> playClip(cache["giving_up"])
        }
    }

    private suspend fun playClip(file: File?) = withContext(Dispatchers.IO) {
        if (file == null || !file.exists()) return@withContext
        try {
            val clip = AudioSystem.getClip()
            val ais = AudioSystem.getAudioInputStream(file)
            clip.open(ais)
            val done = CompletableDeferred<Unit>()
            clip.addLineListener { event ->
                if (event.type == LineEvent.Type.STOP) done.complete(Unit)
            }
            clip.start()
            done.await()
            clip.close()
        } catch (e: Exception) {
            System.err.println("[Audio ERROR] playClip failed: ${e::class.simpleName}: ${e.message}")
        }
    }

    private suspend fun speak(text: String) = withContext(Dispatchers.IO) {
        // Generate to temp file, then play via Clip for consistency
        val tempFile = File.createTempFile("tts", ".wav")
        try {
            val gen = ProcessBuilder("say", "-r", "250", "--data-format=LEI16@44100", "-o", tempFile.absolutePath, text).start()
            gen.waitFor()
            playClip(tempFile)
        } catch (e: Exception) {
            System.err.println("[Audio ERROR] speak failed: ${e::class.simpleName}: ${e.message}")
            delay(300) // Fallback pause when macOS `say` is unavailable, approximates speech duration
        } finally {
            tempFile.delete()
        }
    }

    private val CubeFace.spokenName: String get() = when (this) {
        CubeFace.U -> "up"
        CubeFace.R -> "right"
        CubeFace.F -> "front"
        CubeFace.D -> "down"
        CubeFace.L -> "left"
        CubeFace.B -> "back"
    }

    private fun writeToneWav(file: File, freq: Double, durationMs: Int) {
        val numSamples = sampleRate * durationMs / 1000
        val bytes = ByteArray(numSamples * 2)
        for (i in 0 until numSamples) {
            val t = i.toDouble() / sampleRate
            val envelope = when {
                i < numSamples / 10 -> i.toDouble() / (numSamples / 10)
                i > numSamples * 9 / 10 -> (numSamples - i).toDouble() / (numSamples / 10)
                else -> 1.0
            }
            val sample = (sin(2 * PI * freq * t) * Short.MAX_VALUE * 0.8 * envelope).toInt().toShort()
            bytes[i * 2] = (sample.toInt() and 0xFF).toByte()
            bytes[i * 2 + 1] = (sample.toInt() shr 8 and 0xFF).toByte()
        }
        val format = AudioFormat(sampleRate.toFloat(), 16, 1, true, false)
        val ais = AudioInputStream(ByteArrayInputStream(bytes), format, numSamples.toLong())
        AudioSystem.write(ais, AudioFileFormat.Type.WAVE, file)
    }
}

