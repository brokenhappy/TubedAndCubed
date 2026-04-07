package com.woutwerkman.tubedandcubed.audioguide

import kotlin.time.Duration

internal fun formatSolveTime(duration: Duration): String {
    val totalMs = duration.inWholeMilliseconds
    val totalSeconds = totalMs / 1000.0
    val minutes = (totalSeconds / 60).toInt()
    val seconds = totalSeconds - minutes * 60
    val roundedTenth = ((seconds * 10 + 0.5).toInt()) / 10.0
    val secWhole = roundedTenth.toInt()
    val secTenth = ((roundedTenth * 10).toInt() % 10)

    return buildString {
        if (minutes > 0) {
            append(spokenNumber(minutes))
            append(if (minutes == 1) " minute " else " minutes ")
        }
        append(spokenNumber(secWhole))
        append(" point ")
        append(spokenNumber(secTenth))
        append(if (totalSeconds == 1.0) " second" else " seconds")
    }
}

private fun spokenNumber(n: Int): String = when (n) {
    0 -> "zero"; 1 -> "one"; 2 -> "two"; 3 -> "three"; 4 -> "four"
    5 -> "five"; 6 -> "six"; 7 -> "seven"; 8 -> "eight"; 9 -> "nine"
    10 -> "ten"; 11 -> "eleven"; 12 -> "twelve"; 13 -> "thirteen"
    14 -> "fourteen"; 15 -> "fifteen"; 16 -> "sixteen"; 17 -> "seventeen"
    18 -> "eighteen"; 19 -> "nineteen"; 20 -> "twenty"
    in 21..29 -> "twenty ${spokenNumber(n - 20)}"
    30 -> "thirty"; in 31..39 -> "thirty ${spokenNumber(n - 30)}"
    40 -> "forty"; in 41..49 -> "forty ${spokenNumber(n - 40)}"
    50 -> "fifty"; in 51..59 -> "fifty ${spokenNumber(n - 50)}"
    else -> n.toString()
}
