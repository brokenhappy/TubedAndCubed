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
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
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

    private val _moveEvents = MutableSharedFlow<CubeMove>(extraBufferCapacity = 64)
    val moveEvents: SharedFlow<CubeMove> = _moveEvents.asSharedFlow()

    private val _battery = MutableStateFlow(-1)
    val battery: StateFlow<Int> = _battery.asStateFlow()

    private val _hardware = MutableStateFlow<CubeHardwareInfo?>(null)
    val hardware: StateFlow<CubeHardwareInfo?> = _hardware.asStateFlow()

    private val _gyro = MutableStateFlow<FloatArray?>(null)
    val gyro: StateFlow<FloatArray?> = _gyro.asStateFlow()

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
            } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                throw e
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
                    for (move in message.moves) {
                        _moveEvents.tryEmit(move)
                    }
                    _moves.update { current ->
                        (current + message.moves).takeLast(100)
                    }
                    // Apply moves locally for instant visual feedback
                    _cubeState.update { state ->
                        message.moves.fold(state) { s, m -> s.applyMove(m) }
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
            is GanMessage.Gyro -> {
                _gyro.value = floatArrayOf(message.qw, message.qx, message.qy, message.qz)
            }
            is GanMessage.Unknown -> { /* ignore */ }
        }
    }

}
