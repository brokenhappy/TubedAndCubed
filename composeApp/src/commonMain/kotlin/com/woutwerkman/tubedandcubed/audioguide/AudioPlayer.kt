package com.woutwerkman.tubedandcubed.audioguide

interface AudioPlayer {
    suspend fun play(sound: PlayableSound)
}
