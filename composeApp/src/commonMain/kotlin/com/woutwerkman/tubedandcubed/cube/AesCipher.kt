package com.woutwerkman.tubedandcubed.cube

expect fun aesEncryptCbc(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray
expect fun aesDecryptCbc(data: ByteArray, key: ByteArray, iv: ByteArray): ByteArray
