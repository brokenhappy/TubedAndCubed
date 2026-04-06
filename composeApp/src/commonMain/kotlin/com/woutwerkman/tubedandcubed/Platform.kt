package com.woutwerkman.tubedandcubed

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform