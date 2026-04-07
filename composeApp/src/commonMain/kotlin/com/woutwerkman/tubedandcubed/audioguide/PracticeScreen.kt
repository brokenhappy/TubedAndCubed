package com.woutwerkman.tubedandcubed.audioguide

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PracticeScreen(
    controller: PracticeController,
    onBack: () -> Unit,
) {
    val phase by controller.phase.collectAsState()

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Practice Mode",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Button(onClick = onBack) { Text("Back") }
        }

        Spacer(Modifier.height(16.dp))

        when (val p = phase) {
            null -> {
                Text("Starting...", style = MaterialTheme.typography.bodyLarge)
            }
            is Phase.Scrambling -> {
                PhaseLabel("SCRAMBLE", Color(0xFF2196F3))
                Spacer(Modifier.height(12.dp))
                ScrambleDisplay(p)
            }
            is Phase.Inspection -> {
                PhaseLabel("INSPECTION", Color(0xFFFF9800))
                Spacer(Modifier.height(12.dp))
                Text(
                    "Look at the cube...",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            is Phase.Solving -> {
                PhaseLabel("SOLVING", Color(0xFF4CAF50))
                Spacer(Modifier.height(12.dp))
                Text(
                    "${p.moves.size} moves",
                    style = MaterialTheme.typography.headlineLarge,
                    fontFamily = FontFamily.Monospace,
                )
            }
            is Phase.Done -> {
                PhaseLabel("DONE", Color(0xFF9C27B0))
                Spacer(Modifier.height(12.dp))
                Text(
                    "Move a face back and forth twice to start a new round",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PhaseLabel(text: String, color: Color) {
    Text(
        text,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        color = Color.White,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScrambleDisplay(scrambling: Phase.Scrambling) {
    val moves = scrambling.scrambleMoves
    var qtIdx = 0
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        var correctionInserted = false
        for (sm in moves) {
            val qtCount = if (sm.type == MoveType.DOUBLE) 2 else 1
            val isCurrent = scrambling.turnIndex in qtIdx until (qtIdx + qtCount)
            val isDone = scrambling.turnIndex > qtIdx + qtCount - 1
            qtIdx += qtCount

            // Insert red correction chips right after the last done/current move
            if (!correctionInserted && !isDone && scrambling.pendingCorrections.isNotEmpty()) {
                correctionInserted = true
                for (correction in scrambling.pendingCorrections) {
                    ScrambleChip(
                        text = correction.toString(),
                        background = Color(0xFFFF5252),
                        textColor = Color.White,
                        bold = true,
                    )
                }
            }

            ScrambleChip(
                text = sm.toString(),
                background = when {
                    isCurrent -> Color(0xFF2196F3)
                    isDone -> Color(0xFF4CAF50).copy(alpha = 0.5f)
                    else -> Color.Gray.copy(alpha = 0.3f)
                },
                textColor = if (isCurrent || isDone) Color.White else Color.Gray,
                bold = isCurrent,
            )
        }
    }
}

@Composable
private fun ScrambleChip(
    text: String,
    background: Color,
    textColor: Color,
    bold: Boolean,
) {
    Text(
        text,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(background)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        color = textColor,
        fontFamily = FontFamily.Monospace,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        fontSize = 16.sp,
    )
}
