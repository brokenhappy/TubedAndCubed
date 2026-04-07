package com.woutwerkman.tubedandcubed.audioguide

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun createAudioPlayer(): AudioPlayer {
    val context = LocalContext.current
    return remember { AndroidAudioPlayer(context) }
}
