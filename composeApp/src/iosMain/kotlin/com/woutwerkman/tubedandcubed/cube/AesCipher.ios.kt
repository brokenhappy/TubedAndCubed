package com.woutwerkman.tubedandcubed.cube

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreCrypto.CCCrypt
import platform.CoreCrypto.kCCAlgorithmAES128
import platform.CoreCrypto.kCCDecrypt
import platform.CoreCrypto.kCCEncrypt
import platform.CoreCrypto.kCCOptionECBMode
import platform.CoreCrypto.kCCSuccess
import platform.posix.size_tVar

@OptIn(ExperimentalForeignApi::class)
actual fun aesEncryptCbc(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
    return ccCrypt(kCCEncrypt.toUInt(), data, key, iv)
}

@OptIn(ExperimentalForeignApi::class)
actual fun aesDecryptCbc(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
    return ccCrypt(kCCDecrypt.toUInt(), data, key, iv)
}

@OptIn(ExperimentalForeignApi::class)
private fun ccCrypt(operation: UInt, data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
    val output = ByteArray(data.size)
    memScoped {
        val dataOutMoved = alloc<size_tVar>()
        data.usePinned { pinnedData ->
            key.usePinned { pinnedKey ->
                iv.usePinned { pinnedIv ->
                    output.usePinned { pinnedOutput ->
                        val status = CCCrypt(
                            op = operation,
                            alg = kCCAlgorithmAES128.toUInt(),
                            options = 0u, // CBC mode, no padding
                            key = pinnedKey.addressOf(0),
                            keyLength = key.size.toULong(),
                            iv = pinnedIv.addressOf(0),
                            dataIn = pinnedData.addressOf(0),
                            dataInLength = data.size.toULong(),
                            dataOut = pinnedOutput.addressOf(0),
                            dataOutAvailable = output.size.toULong(),
                            dataOutMoved = dataOutMoved.ptr,
                        )
                        check(status == kCCSuccess) { "CCCrypt failed with status $status" }
                    }
                }
            }
        }
    }
    return output
}
