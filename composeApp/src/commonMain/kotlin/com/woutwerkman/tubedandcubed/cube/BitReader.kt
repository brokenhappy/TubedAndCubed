package com.woutwerkman.tubedandcubed.cube

class BitReader(private val data: ByteArray) {
    private var bitPos = 0

    fun read(bits: Int): Int {
        var value = 0
        repeat(bits) { i ->
            val byteIndex = (bitPos + i) / 8
            val bitIndex = 7 - ((bitPos + i) % 8)
            if (byteIndex < data.size) {
                value = (value shl 1) or ((data[byteIndex].toInt() ushr bitIndex) and 1)
            } else {
                value = value shl 1
            }
        }
        bitPos += bits
        return value
    }

    fun readLittleEndian16(): Int {
        val b0 = read(8)
        val b1 = read(8)
        return b0 or (b1 shl 8)
    }

    fun readLittleEndian32(): Long {
        val b0 = read(8).toLong()
        val b1 = read(8).toLong()
        val b2 = read(8).toLong()
        val b3 = read(8).toLong()
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    fun skip(bits: Int) {
        bitPos += bits
    }

    fun seek(position: Int) {
        bitPos = position
    }

    val position get() = bitPos
}
