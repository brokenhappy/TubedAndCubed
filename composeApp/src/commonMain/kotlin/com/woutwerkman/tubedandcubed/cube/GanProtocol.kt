package com.woutwerkman.tubedandcubed.cube

import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@OptIn(ExperimentalUuidApi::class)
enum class GanGeneration(
    val serviceUuid: Uuid,
    val commandCharUuid: Uuid,
    val stateCharUuid: Uuid,
) {
    Gen2(
        serviceUuid = Uuid.parse("6e400001-b5a3-f393-e0a9-e50e24dc4179"),
        commandCharUuid = Uuid.parse("28be4a4a-cd67-11e9-a32f-2a2ae2dbcce4"),
        stateCharUuid = Uuid.parse("28be4cb6-cd67-11e9-a32f-2a2ae2dbcce4"),
    ),
    Gen3(
        serviceUuid = Uuid.parse("8653000a-43e6-47b7-9cb0-5fc21d4ae340"),
        commandCharUuid = Uuid.parse("8653000c-43e6-47b7-9cb0-5fc21d4ae340"),
        stateCharUuid = Uuid.parse("8653000b-43e6-47b7-9cb0-5fc21d4ae340"),
    ),
    Gen4(
        serviceUuid = Uuid.parse("00000010-0000-fff7-fff6-fff5fff4fff0"),
        commandCharUuid = Uuid.parse("0000fff5-0000-1000-8000-00805f9b34fb"),
        stateCharUuid = Uuid.parse("0000fff6-0000-1000-8000-00805f9b34fb"),
    );
}

object GanProtocolConstants {
    val DEVICE_NAME_PREFIXES = listOf("GAN", "MG", "AiCube")

    // Encryption keys
    val KEY_0 = byteArrayOf(
        0x01, 0x02, 0x42, 0x28, 0x31, 0x91.toByte(), 0x16, 0x07,
        0x20, 0x05, 0x18, 0x54, 0x42, 0x11, 0x12, 0x53,
    )
    val IV_0 = byteArrayOf(
        0x11, 0x03, 0x32, 0x28, 0x21, 0x01, 0x76, 0x27,
        0x20, 0x95.toByte(), 0x78, 0x14, 0x32, 0x12, 0x02, 0x43,
    )

    // Key 1 for MoYu AI / AiCube devices
    val KEY_1 = byteArrayOf(
        0x05, 0x12, 0x02, 0x45, 0x02, 0x01, 0x29, 0x56,
        0x12, 0x78, 0x12, 0x76, 0x81.toByte(), 0x01, 0x08, 0x03,
    )
    val IV_1 = byteArrayOf(
        0x01, 0x44, 0x28, 0x06, 0x86.toByte(), 0x21, 0x22, 0x28,
        0x51, 0x05, 0x08, 0x31, 0x82.toByte(), 0x02, 0x21, 0x06,
    )

    // Gen2 face mapping: index = face code, value = CubeFace ordinal
    val GEN2_FACES = arrayOf(CubeFace.U, CubeFace.R, CubeFace.F, CubeFace.D, CubeFace.L, CubeFace.B)

    // Gen3/Gen4 live move face codes -> face index
    val GEN3_LIVE_FACE_CODES = intArrayOf(2, 32, 8, 1, 16, 4)

    // Gen3/Gen4 move history face codes -> face index
    val GEN3_HISTORY_FACE_CODES = intArrayOf(1, 5, 3, 0, 4, 2)
}

object GanCommands {
    // Gen2 commands (20 bytes)
    fun gen2RequestFacelets(): ByteArray = ByteArray(20).apply { this[0] = 0x04 }
    fun gen2RequestHardware(): ByteArray = ByteArray(20).apply { this[0] = 0x05 }
    fun gen2RequestBattery(): ByteArray = ByteArray(20).apply { this[0] = 0x09 }

    // Gen3 commands (16 bytes)
    fun gen3RequestFacelets(): ByteArray = ByteArray(16).apply { this[0] = 0x68; this[1] = 0x01 }
    fun gen3RequestHardware(): ByteArray = ByteArray(16).apply { this[0] = 0x68; this[1] = 0x04 }
    fun gen3RequestBattery(): ByteArray = ByteArray(16).apply { this[0] = 0x68; this[1] = 0x07 }

    // Gen4 commands (20 bytes)
    fun gen4RequestFacelets(): ByteArray = ByteArray(20).apply {
        this[0] = 0xDD.toByte(); this[1] = 0x04; this[2] = 0x00; this[3] = 0xED.toByte()
    }
    fun gen4RequestHardware(): ByteArray = ByteArray(20).apply {
        this[0] = 0xDF.toByte(); this[1] = 0x03
    }
    fun gen4RequestBattery(): ByteArray = ByteArray(20).apply {
        this[0] = 0xDD.toByte(); this[1] = 0x04; this[2] = 0x00; this[3] = 0xEF.toByte()
    }

    fun requestFacelets(gen: GanGeneration): ByteArray = when (gen) {
        GanGeneration.Gen2 -> gen2RequestFacelets()
        GanGeneration.Gen3 -> gen3RequestFacelets()
        GanGeneration.Gen4 -> gen4RequestFacelets()
    }

    fun requestBattery(gen: GanGeneration): ByteArray = when (gen) {
        GanGeneration.Gen2 -> gen2RequestBattery()
        GanGeneration.Gen3 -> gen3RequestBattery()
        GanGeneration.Gen4 -> gen4RequestBattery()
    }

    fun requestHardware(gen: GanGeneration): ByteArray = when (gen) {
        GanGeneration.Gen2 -> gen2RequestHardware()
        GanGeneration.Gen3 -> gen3RequestHardware()
        GanGeneration.Gen4 -> gen4RequestHardware()
    }
}

sealed class GanMessage {
    data class Moves(val moves: List<CubeMove>, val serial: Int) : GanMessage()
    data class Facelets(val state: CubeState, val serial: Int) : GanMessage()
    data class Battery(val level: Int) : GanMessage()
    data class Hardware(val info: CubeHardwareInfo) : GanMessage()
    data class Gyro(val qw: Float, val qx: Float, val qy: Float, val qz: Float) : GanMessage()
    data object Disconnect : GanMessage()
    data object Unknown : GanMessage()
}

object GanMessageParser {
    fun parse(data: ByteArray, generation: GanGeneration, lastSerial: Int): GanMessage {
        return when (generation) {
            GanGeneration.Gen2 -> parseGen2(data, lastSerial)
            GanGeneration.Gen3 -> parseGen3(data)
            GanGeneration.Gen4 -> parseGen4(data)
        }
    }

    // --- Gen2 ---
    private fun parseGen2(data: ByteArray, lastSerial: Int): GanMessage {
        val reader = BitReader(data)
        val eventType = reader.read(4)
        return when (eventType) {
            0x01 -> parseGen2Gyro(data)
            0x02 -> parseGen2Moves(data, lastSerial)
            0x04 -> parseGen2Facelets(data)
            0x05 -> parseGen2Hardware(data)
            0x09 -> parseGen2Battery(data)
            0x0D -> GanMessage.Disconnect
            else -> GanMessage.Unknown
        }
    }

    private fun parseGen2Moves(data: ByteArray, lastSerial: Int): GanMessage.Moves {
        val reader = BitReader(data)
        reader.skip(4) // event type
        val serial = reader.read(8)

        val diff = if (lastSerial < 0) 0
        else ((serial - lastSerial + 256) % 256).coerceAtMost(7)

        val moves = mutableListOf<CubeMove>()
        for (i in 0 until diff) {
            reader.seek(12 + 5 * i)
            val faceCode = reader.read(4)
            val dirBit = reader.read(1)
            val face = GanProtocolConstants.GEN2_FACES.getOrNull(faceCode) ?: continue
            val direction = if (dirBit == 0) MoveDirection.CW else MoveDirection.CCW

            // Read timestamp
            val tsReader = BitReader(data)
            tsReader.seek(47 + 16 * i)
            val elapsed = tsReader.read(16).toLong()

            moves.add(CubeMove(face, direction, elapsed))
        }

        return GanMessage.Moves(moves.reversed(), serial)
    }

    private fun parseGen2Facelets(data: ByteArray): GanMessage.Facelets {
        val reader = BitReader(data)
        reader.skip(4) // event type
        val serial = reader.read(8)

        // Corner Permutation: 7 x 3 bits
        val cp = IntArray(8)
        for (i in 0..6) cp[i] = reader.read(3)
        cp[7] = 28 - cp.take(7).sum()

        // Corner Orientation: 7 x 2 bits
        val co = IntArray(8)
        for (i in 0..6) co[i] = reader.read(2)
        co[7] = (3 - (co.take(7).sum() % 3)) % 3

        // Edge Permutation: 11 x 4 bits
        val ep = IntArray(12)
        for (i in 0..10) ep[i] = reader.read(4)
        ep[11] = 66 - ep.take(11).sum()

        // Edge Orientation: 11 x 1 bit
        val eo = IntArray(12)
        for (i in 0..10) eo[i] = reader.read(1)
        eo[11] = (2 - (eo.take(11).sum() % 2)) % 2

        return GanMessage.Facelets(CubeState(cp, co, ep, eo), serial)
    }

    private fun parseGen2Hardware(data: ByteArray): GanMessage.Hardware {
        val reader = BitReader(data)
        reader.skip(8) // event type (padded to 8)
        val hwMajor = reader.read(8)
        val hwMinor = reader.read(8)
        val swMajor = reader.read(8)
        val swMinor = reader.read(8)
        val nameBytes = ByteArray(8) { reader.read(8).toByte() }
        val name = nameBytes.decodeToString().trimEnd('\u0000')
        val gyro = reader.read(1) == 1

        return GanMessage.Hardware(CubeHardwareInfo(name, hwMajor, hwMinor, swMajor, swMinor, gyro))
    }

    private fun parseGen2Gyro(data: ByteArray): GanMessage.Gyro {
        val reader = BitReader(data)
        reader.skip(4) // event type
        val qw = readSignedMagnitude16(reader)
        val qx = readSignedMagnitude16(reader)
        val qy = readSignedMagnitude16(reader)
        val qz = readSignedMagnitude16(reader)
        return GanMessage.Gyro(qw, qx, qy, qz)
    }

    private fun readSignedMagnitude16(reader: BitReader): Float {
        val raw = reader.read(16)
        val sign = if (raw and 0x8000 != 0) -1f else 1f
        return sign * (raw and 0x7FFF).toFloat() / 0x7FFF.toFloat()
    }

    private fun parseGen2Battery(data: ByteArray): GanMessage.Battery {
        val reader = BitReader(data)
        reader.skip(8) // event type
        val level = reader.read(8)
        return GanMessage.Battery(level)
    }

    // --- Gen3 ---
    private fun parseGen3(data: ByteArray): GanMessage {
        val reader = BitReader(data)
        val magic = reader.read(8)
        if (magic != 0x55) return GanMessage.Unknown
        val eventType = reader.read(8)
        val dataLength = reader.read(8)

        return when (eventType) {
            0x01 -> parseGen3Move(data)
            0x02 -> parseGen3Facelets(data)
            0x07 -> parseGen3Hardware(data)
            0x10 -> parseGen3Battery(data)
            0x11 -> GanMessage.Disconnect
            else -> GanMessage.Unknown
        }
    }

    private fun parseGen3Move(data: ByteArray): GanMessage.Moves {
        val reader = BitReader(data)
        reader.seek(24)
        val timestamp = reader.readLittleEndian32()
        val serial = reader.readLittleEndian16()
        val direction = reader.read(2)
        val faceCode = reader.read(6)

        val faceIndex = GanProtocolConstants.GEN3_LIVE_FACE_CODES.indexOf(faceCode)
        if (faceIndex < 0) return GanMessage.Moves(emptyList(), serial)

        val face = CubeFace.entries[faceIndex]
        val dir = if (direction == 1) MoveDirection.CW else MoveDirection.CCW
        val move = CubeMove(face, dir, timestamp)

        return GanMessage.Moves(listOf(move), serial)
    }

    private fun parseGen3Facelets(data: ByteArray): GanMessage.Facelets {
        val reader = BitReader(data)
        reader.seek(24)
        val serial = reader.readLittleEndian16()

        val cp = IntArray(8)
        for (i in 0..6) cp[i] = reader.read(3)
        cp[7] = 28 - cp.take(7).sum()

        val co = IntArray(8)
        for (i in 0..6) co[i] = reader.read(2)
        co[7] = (3 - (co.take(7).sum() % 3)) % 3

        reader.seek(77) // Edge perm starts at bit 77 for Gen3
        val ep = IntArray(12)
        for (i in 0..10) ep[i] = reader.read(4)
        ep[11] = 66 - ep.take(11).sum()

        val eo = IntArray(12)
        for (i in 0..10) eo[i] = reader.read(1)
        eo[11] = (2 - (eo.take(11).sum() % 2)) % 2

        return GanMessage.Facelets(CubeState(cp, co, ep, eo), serial)
    }

    private fun parseGen3Hardware(data: ByteArray): GanMessage.Hardware {
        val reader = BitReader(data)
        reader.seek(32)
        val nameBytes = ByteArray(5) { reader.read(8).toByte() }
        val name = nameBytes.decodeToString().trimEnd('\u0000')
        val swMajor = reader.read(4)
        val swMinor = reader.read(4)
        val hwMajor = reader.read(4)
        val hwMinor = reader.read(4)
        return GanMessage.Hardware(CubeHardwareInfo(name, hwMajor, hwMinor, swMajor, swMinor, gyroSupported = false))
    }

    private fun parseGen3Battery(data: ByteArray): GanMessage.Battery {
        val reader = BitReader(data)
        reader.seek(24)
        return GanMessage.Battery(reader.read(8))
    }

    // --- Gen4 ---
    private fun parseGen4(data: ByteArray): GanMessage {
        val reader = BitReader(data)
        val eventType = reader.read(8)
        val dataLength = reader.read(8)

        return when (eventType) {
            0x01 -> parseGen4Move(data)
            0xED -> parseGen4Facelets(data)
            0xEF -> parseGen4Battery(data, dataLength)
            0xEC -> parseGen4Gyro(data)
            0xEA -> GanMessage.Disconnect
            // Hardware sub-events 0xFA-0xFE are handled separately
            in 0xFA..0xFE -> GanMessage.Unknown // TODO: aggregate hardware sub-events
            else -> GanMessage.Unknown
        }
    }

    private fun parseGen4Move(data: ByteArray): GanMessage.Moves {
        val reader = BitReader(data)
        reader.seek(16)
        val timestamp = reader.readLittleEndian32()
        val serial = reader.readLittleEndian16()
        val direction = reader.read(2)
        val faceCode = reader.read(6)

        val faceIndex = GanProtocolConstants.GEN3_LIVE_FACE_CODES.indexOf(faceCode)
        if (faceIndex < 0) return GanMessage.Moves(emptyList(), serial)

        val face = CubeFace.entries[faceIndex]
        val dir = if (direction == 1) MoveDirection.CW else MoveDirection.CCW
        return GanMessage.Moves(listOf(CubeMove(face, dir, timestamp)), serial)
    }

    private fun parseGen4Facelets(data: ByteArray): GanMessage.Facelets {
        val reader = BitReader(data)
        reader.seek(16)
        val serial = reader.readLittleEndian16()

        val cp = IntArray(8)
        for (i in 0..6) cp[i] = reader.read(3)
        cp[7] = 28 - cp.take(7).sum()

        val co = IntArray(8)
        for (i in 0..6) co[i] = reader.read(2)
        co[7] = (3 - (co.take(7).sum() % 3)) % 3

        reader.seek(69) // Edge perm starts at bit 69 for Gen4
        val ep = IntArray(12)
        for (i in 0..10) ep[i] = reader.read(4)
        ep[11] = 66 - ep.take(11).sum()

        val eo = IntArray(12)
        for (i in 0..10) eo[i] = reader.read(1)
        eo[11] = (2 - (eo.take(11).sum() % 2)) % 2

        return GanMessage.Facelets(CubeState(cp, co, ep, eo), serial)
    }

    private fun parseGen4Gyro(data: ByteArray): GanMessage.Gyro {
        val reader = BitReader(data)
        reader.seek(16)
        val qw = readSignedMagnitude16(reader)
        val qx = readSignedMagnitude16(reader)
        val qy = readSignedMagnitude16(reader)
        val qz = readSignedMagnitude16(reader)
        return GanMessage.Gyro(qw, qx, qy, qz)
    }

    private fun parseGen4Battery(data: ByteArray, dataLength: Int): GanMessage.Battery {
        val reader = BitReader(data)
        reader.seek(8 + dataLength * 8)
        return GanMessage.Battery(reader.read(8))
    }
}
