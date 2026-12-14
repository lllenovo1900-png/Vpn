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

    @Test fun rejectsEmptyAndMalformedImage() {
        assertNull(ShieldQrDecoder.decodePixels(100, 100, IntArray(10000) { -1 }))
        assertNull(ShieldQrDecoder.decodePixels(100, 100, IntArray(2)))
    }
}
