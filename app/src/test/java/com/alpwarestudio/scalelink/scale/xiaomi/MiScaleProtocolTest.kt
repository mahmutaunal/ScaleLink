package com.alpwarestudio.scalelink.scale.xiaomi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MiScaleProtocolTest {
    @Test
    fun `stable history frame parses kilograms`() {
        // status=stable, raw weight=16480 -> 82.40 kg, date=2026-09-12 08:30
        val frame = byteArrayOf(
            0x20, 0x60, 0x40, 0xEA.toByte(), 0x07, 0x09, 0x0C, 0x08, 0x1E, 0x00,
        )
        val result = MiScaleProtocol.parseHistory10(frame)
        requireNotNull(result)
        assertEquals(82.40, result.kilograms, 0.001)
    }

    @Test
    fun `unstable history frame is ignored`() {
        val frame = ByteArray(10)
        assertNull(MiScaleProtocol.parseHistory10(frame))
    }
}
