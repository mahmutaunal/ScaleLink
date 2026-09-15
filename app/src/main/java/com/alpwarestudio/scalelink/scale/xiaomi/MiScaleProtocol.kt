package com.alpwarestudio.scalelink.scale.xiaomi

import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Pure Kotlin parser for known Xiaomi Mi Scale frames.
 * Protocol facts are documented publicly by multiple open-source scale projects; this code is an original implementation.
 */
object MiScaleProtocol {
    data class ParsedWeight(val kilograms: Double, val instant: Instant)

    fun parseLive13(data: ByteArray, now: Instant = Instant.now()): ParsedWeight? {
        if (data.size != 13) return null
        val flags0 = data[0].toInt() and 0xFF
        val flags1 = data[1].toInt() and 0xFF
        val stable = flags1 and 0x20 != 0
        val removed = flags1 and 0x80 != 0
        if (!stable || removed) return null

        val pounds = flags0 and 0x01 != 0
        val catty = flags1 and 0x40 != 0
        val raw = ((data[12].toInt() and 0xFF) shl 8) or (data[11].toInt() and 0xFF)
        val nativeValue = if (pounds || catty) raw / 100.0 else raw / 200.0
        val kilograms = when {
            pounds -> nativeValue * 0.45359237
            catty -> nativeValue * 0.5
            else -> nativeValue
        }
        val timestamp = parseDate(data, now) ?: now
        return ParsedWeight(kilograms, timestamp)
    }

    fun parseHistory10(data: ByteArray, now: Instant = Instant.now()): ParsedWeight? {
        if (data.size != 10) return null
        val flags = data[0].toInt() and 0xFF
        if (flags and 0x20 == 0 || flags and 0x80 != 0) return null
        val pounds = flags and 0x01 != 0
        val catty = flags and 0x10 != 0
        val raw = ((data[2].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
        val nativeValue = if (pounds || catty) raw / 100.0 else raw / 200.0
        val kilograms = when {
            pounds -> nativeValue * 0.45359237
            catty -> nativeValue * 0.5
            else -> nativeValue
        }
        val timestamp = runCatching {
            val year = ((data[4].toInt() and 0xFF) shl 8) or (data[3].toInt() and 0xFF)
            LocalDateTime.of(year, data[5].u(), data[6].u(), data[7].u(), data[8].u()).atZone(ZoneId.systemDefault()).toInstant()
        }.getOrNull() ?: now
        return ParsedWeight(kilograms, timestamp)
    }

    private fun parseDate(data: ByteArray, fallback: Instant): Instant? = try {
        val year = ((data[3].toInt() and 0xFF) shl 8) or (data[2].toInt() and 0xFF)
        LocalDateTime.of(year, data[4].u(), data[5].u(), data[6].u(), data[7].u()).atZone(ZoneId.systemDefault()).toInstant()
    } catch (_: DateTimeException) { fallback }

    private fun Byte.u(): Int = toInt() and 0xFF
}
