package com.woutwerkman.tubedandcubed.cube

import com.juul.kable.Advertisement
import com.juul.kable.Peripheral
import com.juul.kable.Scanner
import com.juul.kable.characteristicOf
import com.juul.kable.logs.Logging
import kotlin.uuid.ExperimentalUuidApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DiscoveredCube(
    val name: String,
    val identifier: String,
    val advertisement: Advertisement,
)

sealed class ConnectionState {
    data object Idle : ConnectionState()
    data object Scanning : ConnectionState()
    data class Connecting(val name: String) : ConnectionState()
    data class Connected(val name: String) : ConnectionState()
    data class Error(val message: String) : ConnectionState()
}

@OptIn(ExperimentalUuidApi::class)
class GanCubeManager(private val scope: CoroutineScope) {
    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _cubeState = MutableStateFlow(CubeState.SOLVED)
    val cubeState: StateFlow<CubeState> = _cubeState.asStateFlow()

    private val _moves = MutableStateFlow<List<CubeMove>>(emptyList())
    val moves: StateFlow<List<CubeMove>> = _moves.asStateFlow()

    private val _battery = MutableStateFlow(-1)
    val battery: StateFlow<Int> = _battery.asStateFlow()

    private val _hardware = MutableStateFlow<CubeHardwareInfo?>(null)
    val hardware: StateFlow<CubeHardwareInfo?> = _hardware.asStateFlow()

    private var peripheral: Peripheral? = null
    private var encrypter: GanEncrypter? = null
    private var generation: GanGeneration? = null
    private var lastMoveSerial = -1
    private var connectionJob: Job? = null
    private var faceletsReceived = false

    fun scan(): Flow<DiscoveredCube> {
        _connectionState.value = ConnectionState.Scanning
        val scanner = Scanner {
            logging {
                level = Logging.Level.Warnings
            }
        }
        return scanner.advertisements
            .filter { ad ->
                val name = ad.name ?: return@filter false
                GanProtocolConstants.DEVICE_NAME_PREFIXES.any { name.startsWith(it) }
            }
            .map { ad ->
                DiscoveredCube(
                    name = ad.name ?: "Unknown GAN Cube",
                    identifier = ad.identifier.toString(),
                    advertisement = ad,
                )
            }
    }

    fun connect(device: DiscoveredCube) {
        connectionJob?.cancel()
        connectionJob = scope.launch {
            try {
                _connectionState.value = ConnectionState.Connecting(device.name)
                lastMoveSerial = -1
                faceletsReceived = false
                _moves.value = emptyList()

                val p = Peripheral(device.advertisement) {
                    logging {
                        level = Logging.Level.Warnings
                    }
                }
                peripheral = p
                p.connect()

                // Detect generation from discovered services
                val services = p.services.value ?: error("No services discovered")
                val gen = GanGeneration.entries.firstOrNull { gen ->
                    services.any { svc -> svc.serviceUuid == gen.serviceUuid }
                } ?: error("No GAN service found")
                generation = gen

                // Extract MAC address for encryption
                val mac = extractMac(device)
                encrypter = GanEncrypter(mac, device.name)

                val stateChar = characteristicOf(
                    service = gen.serviceUuid,
                    characteristic = gen.stateCharUuid,
                )
                val cmdChar = characteristicOf(
                    service = gen.serviceUuid,
                    characteristic = gen.commandCharUuid,
                )

                _connectionState.value = ConnectionState.Connected(device.name)

                // Request initial state
                sendCommand(p, GanCommands.requestFacelets(gen))
                sendCommand(p, GanCommands.requestBattery(gen))
                sendCommand(p, GanCommands.requestHardware(gen))

                // Observe notifications
                p.observe(stateChar).collect { data ->
                    val decrypted = encrypter!!.decrypt(data)
                    handleMessage(decrypted, p)
                }
            } catch (e: Exception) {
                _connectionState.value = ConnectionState.Error(e.message ?: "Connection failed")
            }
        }
    }

    fun onScanFailed(message: String) {
        _connectionState.value = ConnectionState.Error(message)
    }

    fun disconnect() {
        connectionJob?.cancel()
        connectionJob = null
        scope.launch {
            try {
                peripheral?.disconnect()
            } catch (_: Exception) {}
            peripheral = null
            encrypter = null
            generation = null
            _connectionState.value = ConnectionState.Idle
        }
    }

    private fun extractMac(device: DiscoveredCube): String {
        val ad = device.advertisement

        // Try identifier first (MAC on Android)
        val id = ad.identifier.toString()
        if (id.matches(Regex("[0-9A-Fa-f]{2}(:[0-9A-Fa-f]{2}){5}"))) {
            return id.uppercase()
        }

        // Try manufacturer data - GAN cubes use company IDs (i << 8) | 0x01 for i in 0..255
        for (i in 0..255) {
            val cic = (i shl 8) or 0x01
            val data = ad.manufacturerData(cic)
            if (data != null && data.size >= 6) {
                // Last 6 bytes of manufacturer data are MAC in reverse
                val macBytes = data.sliceArray(data.size - 6 until data.size).reversedArray()
                return macBytes.joinToString(":") { (it.toInt() and 0xFF).toString(16).padStart(2, '0').uppercase() }
            }
        }

        // Check the manufacturerData property directly
        val mfgData = ad.manufacturerData
        if (mfgData != null) {
            val data = mfgData.data
            if (data.size >= 6) {
                val macBytes = data.sliceArray(data.size - 6 until data.size).reversedArray()
                return macBytes.joinToString(":") { (it.toInt() and 0xFF).toString(16).padStart(2, '0').uppercase() }
            }
        }

        // Fallback: use a zero MAC (encryption will still work but may produce wrong results)
        return "00:00:00:00:00:00"
    }

    private suspend fun sendCommand(peripheral: Peripheral, command: ByteArray) {
        val gen = generation ?: return
        val enc = encrypter ?: return
        val cmdChar = characteristicOf(
            service = gen.serviceUuid,
            characteristic = gen.commandCharUuid,
        )
        peripheral.write(cmdChar, enc.encrypt(command))
    }

    private fun handleMessage(data: ByteArray, peripheral: Peripheral) {
        val gen = generation ?: return
        val message = GanMessageParser.parse(data, gen, lastMoveSerial)

        when (message) {
            is GanMessage.Facelets -> {
                _cubeState.value = message.state
                lastMoveSerial = message.serial
                faceletsReceived = true
            }
            is GanMessage.Moves -> {
                if (faceletsReceived && message.moves.isNotEmpty()) {
                    _moves.update { current ->
                        (current + message.moves).takeLast(100)
                    }
                    // Apply moves to cube state
                    for (move in message.moves) {
                        _cubeState.update { state -> applyMove(state, move) }
                    }
                }
                lastMoveSerial = message.serial
            }
            is GanMessage.Battery -> {
                _battery.value = message.level
            }
            is GanMessage.Hardware -> {
                _hardware.value = message.info
            }
            is GanMessage.Disconnect -> {
                disconnect()
            }
            is GanMessage.Gyro, is GanMessage.Unknown -> { /* ignore */ }
        }
    }

    private fun applyMove(state: CubeState, move: CubeMove): CubeState {
        // Apply the move to the cube state using standard cube permutation
        val cp = state.cp.copyOf()
        val co = state.co.copyOf()
        val ep = state.ep.copyOf()
        val eo = state.eo.copyOf()

        val moveDef = MOVE_DEFINITIONS[move.face] ?: return state
        val times = if (move.direction == MoveDirection.CW) 1 else 3

        repeat(times) {
            applyPermutation(cp, co, moveDef.cornerPerm, moveDef.cornerOrient, 3)
            applyPermutation(ep, eo, moveDef.edgePerm, moveDef.edgeOrient, 2)
        }

        return CubeState(cp, co, ep, eo)
    }

    private fun applyPermutation(
        perm: IntArray, orient: IntArray,
        cycle: IntArray, orientDelta: IntArray,
        orientMod: Int,
    ) {
        val lastPerm = perm[cycle.last()]
        val lastOrient = orient[cycle.last()]
        for (i in cycle.size - 1 downTo 1) {
            perm[cycle[i]] = perm[cycle[i - 1]]
            orient[cycle[i]] = (orient[cycle[i - 1]] + orientDelta[i]) % orientMod
        }
        perm[cycle[0]] = lastPerm
        orient[cycle[0]] = (lastOrient + orientDelta[0]) % orientMod
    }

    companion object {
        // Move definitions: corner and edge cycles for each face (CW quarter turn)
        private data class MoveDef(
            val cornerPerm: IntArray,  // 4-element cycle
            val cornerOrient: IntArray, // orientation deltas for the cycle
            val edgePerm: IntArray,     // 4-element cycle
            val edgeOrient: IntArray,   // orientation deltas for the cycle
        )

        // Corners: URF=0, UFL=1, ULB=2, UBR=3, DFR=4, DLF=5, DBL=6, DRB=7
        // Edges: UR=0, UF=1, UL=2, UB=3, DR=4, DF=5, DL=6, DB=7, FR=8, FL=9, BL=10, BR=11
        private val MOVE_DEFINITIONS = mapOf(
            CubeFace.U to MoveDef(
                cornerPerm = intArrayOf(0, 1, 2, 3),
                cornerOrient = intArrayOf(0, 0, 0, 0),
                edgePerm = intArrayOf(0, 1, 2, 3),
                edgeOrient = intArrayOf(0, 0, 0, 0),
            ),
            CubeFace.R to MoveDef(
                cornerPerm = intArrayOf(0, 3, 7, 4),
                cornerOrient = intArrayOf(1, 2, 1, 2),
                edgePerm = intArrayOf(0, 11, 4, 8),
                edgeOrient = intArrayOf(0, 0, 0, 0),
            ),
            CubeFace.F to MoveDef(
                cornerPerm = intArrayOf(0, 4, 5, 1),
                cornerOrient = intArrayOf(2, 1, 2, 1),
                edgePerm = intArrayOf(1, 8, 5, 9),
                edgeOrient = intArrayOf(1, 1, 1, 1),
            ),
            CubeFace.D to MoveDef(
                cornerPerm = intArrayOf(4, 7, 6, 5),
                cornerOrient = intArrayOf(0, 0, 0, 0),
                edgePerm = intArrayOf(4, 7, 6, 5),
                edgeOrient = intArrayOf(0, 0, 0, 0),
            ),
            CubeFace.L to MoveDef(
                cornerPerm = intArrayOf(1, 5, 6, 2),
                cornerOrient = intArrayOf(2, 1, 2, 1),
                edgePerm = intArrayOf(2, 9, 6, 10),
                edgeOrient = intArrayOf(0, 0, 0, 0),
            ),
            CubeFace.B to MoveDef(
                cornerPerm = intArrayOf(2, 6, 7, 3),
                cornerOrient = intArrayOf(2, 1, 2, 1),
                edgePerm = intArrayOf(3, 10, 7, 11),
                edgeOrient = intArrayOf(1, 1, 1, 1),
            ),
        )
    }
}
