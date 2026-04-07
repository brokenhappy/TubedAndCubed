package com.woutwerkman.tubedandcubed.audioguide

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import com.woutwerkman.tubedandcubed.cube.CubeFace
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

class AndroidAudioPlayer(context: Context) : AudioPlayer {
    private val ttsReady = CompletableDeferred<TextToSpeech>()

    init {
        lateinit var tts: TextToSpeech
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady.complete(tts)
            }
        }
    }

    private val sampleRate = 22050

    override suspend fun play(sound: PlayableSound) {
        when (sound) {
            is PlayableSound.AnnounceMove -> playMoveCue(sound.face, sound.type)
            is PlayableSound.Boop -> playTone(200.0, 150)
            is PlayableSound.ConfirmationBeep -> playTone(880.0, 200)
            is PlayableSound.Tick -> playTone(600.0, 80)
            is PlayableSound.SolveTime -> speak(formatSolveTime(sound.time))
            is PlayableSound.GivingUp -> speak("Giving up")
        }
    }

    private suspend fun playMoveCue(face: CubeFace, type: MoveType) {
        when (type) {
            MoveType.CW -> speak(face.spokenName)
            MoveType.CCW -> speak("pee ${face.spokenName}")
            MoveType.DOUBLE -> speak("${face.spokenName} ${face.spokenName}")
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

    private suspend fun speak(text: String) = withContext(Dispatchers.Main) {
        val tts = ttsReady.await()
        tts.language = Locale.US
        tts.setSpeechRate(1.5f)
        val done = CompletableDeferred<Unit>()
        tts.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { done.complete(Unit) }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { done.complete(Unit) }
        })
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "audioguide")
        done.await()
    }

    private suspend fun playTone(freq: Double, durationMs: Int) = withContext(Dispatchers.IO) {
        val numSamples = sampleRate * durationMs / 1000
        val samples = ShortArray(numSamples) { i ->
            val t = i.toDouble() / sampleRate
            val envelope = when {
                i < numSamples / 10 -> i.toDouble() / (numSamples / 10)
                i > numSamples * 9 / 10 -> (numSamples - i).toDouble() / (numSamples / 10)
                else -> 1.0
            }
            (sin(2 * PI * freq * t) * Short.MAX_VALUE * 0.8 * envelope).toInt().toShort()
        }

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(samples.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()

        track.write(samples, 0, samples.size)
        val done = CompletableDeferred<Unit>()
        track.setPlaybackPositionUpdateListener(object : AudioTrack.OnPlaybackPositionUpdateListener {
            override fun onMarkerReached(t: AudioTrack?) { done.complete(Unit) }
            override fun onPeriodicNotification(t: AudioTrack?) {}
        })
        track.setNotificationMarkerPosition(samples.size - 1)
        track.play()
        done.await()
        track.release()
    }
}

