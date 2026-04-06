package com.woutwerkman.tubedandcubed.cube

class GanEncrypter(macAddress: String, deviceName: String) {
    private val key: ByteArray
    private val iv: ByteArray

    init {
        val (baseKey, baseIv) = if (deviceName.startsWith("AiCube")) {
            GanProtocolConstants.KEY_1 to GanProtocolConstants.IV_1
        } else {
            GanProtocolConstants.KEY_0 to GanProtocolConstants.IV_0
        }

        // Parse MAC address and reverse for salt
        val salt = macAddress.split(":")
            .map { it.toInt(16).toByte() }
            .reversed()
            .toByteArray()

        // Apply salt to first 6 bytes of key and IV
        key = baseKey.copyOf()
        iv = baseIv.copyOf()
        for (i in 0 until minOf(6, salt.size)) {
            key[i] = (((baseKey[i].toInt() and 0xFF) + (salt[i].toInt() and 0xFF)) % 0xFF).toByte()
            iv[i] = (((baseIv[i].toInt() and 0xFF) + (salt[i].toInt() and 0xFF)) % 0xFF).toByte()
        }
    }

    fun decrypt(data: ByteArray): ByteArray {
        if (data.size < 16) return data
        val result = data.copyOf()

        // Decrypt last 16 bytes first (if message > 16 bytes)
        if (result.size > 16) {
            val lastStart = result.size - 16
            val chunk = result.sliceArray(lastStart until result.size)
            val decrypted = aesDecryptCbc(chunk, key, iv)
            decrypted.copyInto(result, lastStart)
        }

        // Then decrypt first 16 bytes
        val firstChunk = result.sliceArray(0 until 16)
        val decrypted = aesDecryptCbc(firstChunk, key, iv)
        decrypted.copyInto(result, 0)

        return result
    }

    fun encrypt(data: ByteArray): ByteArray {
        if (data.size < 16) return data
        val result = data.copyOf()

        // Encrypt first 16 bytes first
        val firstChunk = result.sliceArray(0 until 16)
        val encrypted = aesEncryptCbc(firstChunk, key, iv)
        encrypted.copyInto(result, 0)

        // Then encrypt last 16 bytes (if message > 16 bytes)
        if (result.size > 16) {
            val lastStart = result.size - 16
            val chunk = result.sliceArray(lastStart until result.size)
            val enc = aesEncryptCbc(chunk, key, iv)
            enc.copyInto(result, lastStart)
        }

        return result
    }
}
