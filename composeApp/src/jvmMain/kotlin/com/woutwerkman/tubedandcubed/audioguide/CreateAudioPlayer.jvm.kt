package com.woutwerkman.tubedandcubed.audioguide

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

@Composable
actual fun createAudioPlayer(): AudioPlayer = remember { JvmAudioPlayer() }
