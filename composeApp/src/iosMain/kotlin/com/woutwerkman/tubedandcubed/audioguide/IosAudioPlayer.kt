@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.woutwerkman.tubedandcubed.audioguide

import com.woutwerkman.tubedandcubed.cube.CubeFace
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.AVFAudio.AVAudioSession
import platform.AVFAudio.AVAudioSessionCategoryPlayback
import platform.AVFAudio.AVSpeechSynthesisVoice
import platform.AVFAudio.AVSpeechSynthesizer
import platform.AVFAudio.AVSpeechSynthesizerDelegateProtocol
import platform.AVFAudio.AVSpeechUtterance
import platform.AVFAudio.AVSpeechUtteranceDefaultSpeechRate
import platform.darwin.NSObject
import kotlin.coroutines.resume

class IosAudioPlayer : AudioPlayer {

    private val synthesizer = AVSpeechSynthesizer()
    // Hold strong reference to delegate to prevent GC before callback fires
    private var currentDelegate: NSObject? = null

    init {
        val session = AVAudioSession.sharedInstance()
        session.setCategory(AVAudioSessionCategoryPlayback, null)
    }

    override suspend fun play(sound: PlayableSound) {
        when (sound) {
            is PlayableSound.AnnounceMove -> playMoveCue(sound.face, sound.type)
            is PlayableSound.Boop -> speak("boop", rate = 2.0f)
            is PlayableSound.ConfirmationBeep -> speak("beep", rate = 2.0f)
            is PlayableSound.Tick -> speak("tick", rate = 2.0f)
            is PlayableSound.SolveTime -> speak(formatSolveTime(sound.time))
            is PlayableSound.GivingUp -> speak("Giving up")
        }
    }

    private suspend fun playMoveCue(face: CubeFace, type: MoveType) {
        when (type) {
            MoveType.CW -> speak(face.spokenName, rate = 1.5f)
            MoveType.CCW -> speak("pee ${face.spokenName}", rate = 1.5f)
            MoveType.DOUBLE -> speak("${face.spokenName} ${face.spokenName}", rate = 1.5f)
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

    private suspend fun speak(text: String, rate: Float = 1.0f) = suspendCancellableCoroutine { cont ->
        val utterance = AVSpeechUtterance.speechUtteranceWithString(text).apply {
            this.rate = rate * AVSpeechUtteranceDefaultSpeechRate
            voice = AVSpeechSynthesisVoice.voiceWithLanguage("en-US")
        }

        val delegate = SpeechDelegate(cont)
        currentDelegate = delegate
        synthesizer.delegate = delegate
        synthesizer.speakUtterance(utterance)
    }

    private class SpeechDelegate(
        private val cont: CancellableContinuation<Unit>,
    ) : NSObject(), AVSpeechSynthesizerDelegateProtocol {

        @ObjCSignatureOverride
        override fun speechSynthesizer(
            synthesizer: AVSpeechSynthesizer,
            didFinishSpeechUtterance: AVSpeechUtterance,
        ) {
            if (cont.isActive) cont.resume(Unit)
        }

        @ObjCSignatureOverride
        override fun speechSynthesizer(
            synthesizer: AVSpeechSynthesizer,
            didCancelSpeechUtterance: AVSpeechUtterance,
        ) {
            if (cont.isActive) cont.resume(Unit)
        }
    }
}
