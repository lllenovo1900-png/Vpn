package com.v2ray.ang.ui.mobile.main

import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ShieldQrTest {
    @Test fun decodesGeneratedQrAndInvertedQr() {
        val value = "https://example.invalid/sub?test=1"
        val size = 512
        val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, size, size)
        val pixels = IntArray(size * size) { i ->
            if (matrix.get(i % size, i / size)) 0xff000000.toInt() else 0xffffffff.toInt()
        }
        assertEquals(value, ShieldQrDecoder.decodePixels(size, size, pixels))
        assertEquals(value, ShieldQrDecoder.decodePixels(size, size, IntArray(pixels.size) { pixels[it] xor 0x00ffffff }))
    }

    @Test fun readsDenseSubscriptionQrAtOffset() {
        val value = "https://example.invalid/sub/" + (1..800).joinToString("") { ((it % 26) + 97).toChar().toString() }
        val size = 1000
        val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, size, size)
        val width = 1280
        val height = 1440
        val pixels = IntArray(width * height) { -1 }
        for (y in 0 until size) for (x in 0 until size) {
            if (matrix.get(x, y)) pixels[(y + 230) * width + x + 120] = 0xff000000.toInt()
        }
        assertEquals(value, ShieldQrDecoder.decodePixels(width, height, pixels))
    }

    @Test fun rejectsEmptyAndMalformedImage() {
        assertNull(ShieldQrDecoder.decodePixels(100, 100, IntArray(10000) { -1 }))
        assertNull(ShieldQrDecoder.decodePixels(100, 100, IntArray(2)))
    }
}
