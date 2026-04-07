package com.woutwerkman.tubedandcubed

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContentPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.woutwerkman.tubedandcubed.audioguide.PracticeController
import com.woutwerkman.tubedandcubed.audioguide.PracticeScreen
import com.woutwerkman.tubedandcubed.audioguide.SolveRecord
import com.woutwerkman.tubedandcubed.audioguide.SolveRepository
import com.woutwerkman.tubedandcubed.audioguide.StatsScreen
import com.woutwerkman.tubedandcubed.audioguide.createAudioPlayer
import com.woutwerkman.tubedandcubed.audioguide.solveRecords
import com.woutwerkman.tubedandcubed.cube.ConnectionState
import com.woutwerkman.tubedandcubed.cube.Cube3DView
import com.woutwerkman.tubedandcubed.cube.CubeMove
import com.woutwerkman.tubedandcubed.cube.CubeState
import com.woutwerkman.tubedandcubed.cube.DiscoveredCube
import com.woutwerkman.tubedandcubed.cube.GanCubeManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch

val FACE_COLORS = arrayOf(
    Color.White,                  // U = 0
    Color(0xFFB71234),            // R = 1 (Red)
    Color(0xFF009B48),            // F = 2 (Green)
    Color(0xFFFFD500),            // D = 3 (Yellow)
    Color(0xFFFF5800),            // L = 4 (Orange)
    Color(0xFF0046AD),            // B = 5 (Blue)
)

@Composable
fun App() {
    MaterialTheme {
        val scope = rememberCoroutineScope()
        val manager = remember { GanCubeManager(scope) }
        val connectionState by manager.connectionState.collectAsState()
        val cubeState by manager.cubeState.collectAsState()
        val moves by manager.moves.collectAsState()
        val battery by manager.battery.collectAsState()
        val hardware by manager.hardware.collectAsState()
        val gyro by manager.gyro.collectAsState()

        Column(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.background)
                .safeContentPadding()
                .fillMaxSize()
                .padding(16.dp),
        ) {
            Text(
                text = "TubedAndCubed",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(16.dp))

            when (val state = connectionState) {
                is ConnectionState.Idle, is ConnectionState.Scanning -> {
                    ScanScreen(
                        isScanning = state is ConnectionState.Scanning,
                        manager = manager,
                        scope = scope,
                    )
                }
                is ConnectionState.Connecting -> {
                    Text("Connecting to ${state.name}...", style = MaterialTheme.typography.bodyLarge)
                }
                is ConnectionState.Connected -> {
                    ConnectedScreen(
                        deviceName = state.name,
                        cubeState = cubeState,
                        moves = moves,
                        battery = battery,
                        hardwareName = hardware?.name,
                        gyro = gyro,
                        manager = manager,
                        scope = scope,
                        onDisconnect = { manager.disconnect() },
                    )
                }
                is ConnectionState.Error -> {
                    Text("Error: ${state.message}", color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { manager.disconnect() }) {
                        Text("Back")
                    }
                }
            }
        }
    }
}

@Composable
private fun ScanScreen(
    isScanning: Boolean,
    manager: GanCubeManager,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    val devices = remember { mutableStateListOf<DiscoveredCube>() }
    var scanJob by remember { mutableStateOf<Job?>(null) }

    Column {
        Button(
            onClick = {
                if (isScanning) {
                    scanJob?.cancel()
                    scanJob = null
                } else {
                    devices.clear()
                    scanJob = scope.launch {
                        try {
                            manager.scan().collect { device ->
                                if (devices.none { it.identifier == device.identifier }) {
                                    devices.add(device)
                                }
                            }
                        } catch (_: Exception) {
                            manager.onScanFailed("Bluetooth is not available. Please enable Bluetooth and try again.")
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (isScanning) "Stop Scanning" else "Scan for GAN Cubes")
        }

        Spacer(Modifier.height(16.dp))

        if (devices.isEmpty() && isScanning) {
            Text(
                "Searching for GAN cubes nearby...",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        LazyColumn {
            items(devices, key = { it.identifier }) { device ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clickable {
                            val job = scanJob
                            scanJob = null
                            scope.launch {
                                job?.cancelAndJoin()
                                manager.connect(device)
                            }
                        },
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(device.name, fontWeight = FontWeight.Medium)
                        Text(
                            device.identifier,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConnectedScreen(
    deviceName: String,
    cubeState: CubeState,
    moves: List<CubeMove>,
    battery: Int,
    hardwareName: String?,
    gyro: FloatArray?,
    manager: GanCubeManager,
    scope: kotlinx.coroutines.CoroutineScope,
    onDisconnect: () -> Unit,
) {
    var practiceMode by remember { mutableStateOf(false) }
    var showStats by remember { mutableStateOf(false) }
    val audioPlayer = createAudioPlayer()
    val practiceController = remember(audioPlayer) {
        PracticeController(audioPlayer, scope)
    }
    val solveRecords = remember { mutableStateListOf<SolveRecord>().also { it.addAll(SolveRepository.loadAll()) } }

    // Collect solve records from the practice controller
    androidx.compose.runtime.LaunchedEffect(practiceController) {
        solveRecords(practiceController.transitions).collect { record ->
            solveRecords.add(record)
            SolveRepository.save(solveRecords.toList())
        }
    }

    // Wire moves from GanCubeManager to PracticeController via SharedFlow
    androidx.compose.runtime.LaunchedEffect(practiceMode) {
        if (practiceMode) {
            manager.moveEvents.collect { move ->
                practiceController.onMoveReceived(move, move.timestampMs)
            }
        }
    }

    if (showStats) {
        StatsScreen(
            records = solveRecords.toList(),
            onBack = { showStats = false },
        )
        return
    }

    if (practiceMode) {
        PracticeScreen(
            controller = practiceController,
            onBack = { practiceMode = false },
        )
        return
    }

    val scrollState = rememberScrollState()
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(scrollState),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(deviceName, fontWeight = FontWeight.Medium)
                if (hardwareName != null) {
                    Text(hardwareName, style = MaterialTheme.typography.bodySmall)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (battery >= 0) {
                    Text(
                        "$battery%",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (battery > 20) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                OutlinedButton(
                    onClick = onDisconnect,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                ) {
                    Text("Disconnect")
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    practiceMode = true
                    practiceController.startNewRound()
                },
                modifier = Modifier.weight(1f),
            ) {
                Text("Practice")
            }
            OutlinedButton(
                onClick = { showStats = true },
                modifier = Modifier.weight(1f),
            ) {
                Text("Stats (${solveRecords.size})")
            }
        }

        Spacer(Modifier.height(16.dp))

        // 3D Cube visualization
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF2A2A2A))
                .padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Cube3DView(
                cubeState = cubeState,
                gyroQuaternion = gyro,
            )
        }

        Spacer(Modifier.height(16.dp))

        // 2D net (small, for reference)
        CubeNetView(cubeState)

        Spacer(Modifier.height(16.dp))

        // Move log
        Text(
            "Moves (${moves.size})",
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))

        if (moves.isEmpty()) {
            Text(
                "Make a move on your cube...",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // Show last 50 moves
                for (move in moves.takeLast(50)) {
                    MoveChip(move)
                }
            }
        }
    }
        val maxScroll = scrollState.maxValue.toFloat()
        if (maxScroll > 0f) {
            val fraction = scrollState.value / maxScroll
            Canvas(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(6.dp)
                    .padding(vertical = 4.dp),
            ) {
                val trackHeight = size.height
                val thumbHeight = (trackHeight * trackHeight / (trackHeight + maxScroll)).coerceAtLeast(24.dp.toPx())
                val thumbOffset = fraction * (trackHeight - thumbHeight)
                drawRoundRect(
                    color = Color.Gray.copy(alpha = 0.4f),
                    topLeft = Offset(0f, thumbOffset),
                    size = Size(size.width, thumbHeight),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.width / 2f),
                )
            }
        }
    }
}

@Composable
private fun MoveChip(move: CubeMove) {
    val faceColor = when (move.face) {
        com.woutwerkman.tubedandcubed.cube.CubeFace.U -> Color.White
        com.woutwerkman.tubedandcubed.cube.CubeFace.R -> Color(0xFFB71234)
        com.woutwerkman.tubedandcubed.cube.CubeFace.F -> Color(0xFF009B48)
        com.woutwerkman.tubedandcubed.cube.CubeFace.D -> Color(0xFFFFD500)
        com.woutwerkman.tubedandcubed.cube.CubeFace.L -> Color(0xFFFF5800)
        com.woutwerkman.tubedandcubed.cube.CubeFace.B -> Color(0xFF0046AD)
    }
    val textColor = when (move.face) {
        com.woutwerkman.tubedandcubed.cube.CubeFace.U,
        com.woutwerkman.tubedandcubed.cube.CubeFace.D -> Color.Black
        else -> Color.White
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(faceColor)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            move.toString(),
            color = textColor,
            fontSize = 14.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun CubeNetView(cubeState: CubeState) {
    val facelets = cubeState.toFacelets()
    val cellSize = 28f
    val gap = 2f
    val faceSize = cellSize * 3 + gap * 2
    val totalWidth = faceSize * 4 + gap * 3
    val totalHeight = faceSize * 3 + gap * 2

    // Layout: cross pattern
    //         [U]
    //   [L]   [F]   [R]   [B]
    //         [D]
    val facePositions = arrayOf(
        1 to 0, // U at column 1, row 0
        2 to 1, // R at column 2, row 1
        1 to 1, // F at column 1, row 1
        1 to 2, // D at column 1, row 2
        0 to 1, // L at column 0, row 1
        3 to 1, // B at column 3, row 1
    )

    Canvas(
        modifier = Modifier.size(
            width = (totalWidth).dp,
            height = (totalHeight).dp,
        )
    ) {
        val scale = size.width / totalWidth
        val scaledCell = cellSize * scale
        val scaledGap = gap * scale
        val scaledFace = faceSize * scale

        for (face in 0..5) {
            val (col, row) = facePositions[face]
            val faceX = col * (scaledFace + scaledGap)
            val faceY = row * (scaledFace + scaledGap)

            for (cellRow in 0..2) {
                for (cellCol in 0..2) {
                    val faceletIndex = face * 9 + cellRow * 3 + cellCol
                    val colorIndex = facelets[faceletIndex]
                    val color = FACE_COLORS[colorIndex]

                    val x = faceX + cellCol * (scaledCell + scaledGap)
                    val y = faceY + cellRow * (scaledCell + scaledGap)

                    drawRect(
                        color = Color(0xFF333333),
                        topLeft = Offset(x - scaledGap / 2, y - scaledGap / 2),
                        size = Size(scaledCell + scaledGap, scaledCell + scaledGap),
                    )
                    drawRect(
                        color = color,
                        topLeft = Offset(x, y),
                        size = Size(scaledCell, scaledCell),
                    )
                }
            }
        }
    }
}
