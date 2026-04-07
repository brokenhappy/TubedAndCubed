package com.woutwerkman.tubedandcubed.audioguide

import com.woutwerkman.tubedandcubed.cube.CubeMove
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.random.Random

class PracticeController(
    private val audioPlayer: AudioPlayer,
    private val scope: CoroutineScope,
) {
    private val _phase = MutableStateFlow<Phase?>(null)
    val phase: StateFlow<Phase?> = _phase.asStateFlow()

    private val _transitions = MutableSharedFlow<TransitionResult>(extraBufferCapacity = 64)
    val transitions = _transitions.asSharedFlow()

    private val audioQueue = Channel<PlayableSound>(Channel.UNLIMITED)
    private var scheduledJob: Job? = null

    init {
        scope.launch {
            for (sound in audioQueue) {
                audioPlayer.play(sound)
            }
        }
    }

    fun startNewRound() {
        val scramble = generateScramble()
        applyResult(newSession(scramble))
    }

    fun onMoveReceived(move: CubeMove, timeMs: Long) {
        val current = _phase.value ?: return
        val event = Event.MovePerformed(move, timeMs, Random.nextLong())
        applyResult(current.after(event))
    }

    private fun applyResult(result: TransitionResult) {
        _phase.value = result.nextPhase
        _transitions.tryEmit(result)

        // Cancel any pending scheduled event (ticks, chained sounds)
        scheduledJob?.cancel()
        scheduledJob = null

        // Queue audio (plays in order, never cancels current playback)
        result.audioToPlay?.let { audioQueue.trySend(it) }

        // Schedule next event based on wall-clock delay
        result.scheduledEvent?.let { scheduled ->
            scheduledJob = scope.launch {
                delay(scheduled.delay) // Wall-clock delay before firing scheduled event (e.g. inspection tick intervals)
                val current = _phase.value ?: return@launch
                applyResult(current.after(scheduled.event))
            }
        }
    }
}
