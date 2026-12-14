package com.v2ray.ang.ui.mobile.main

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader

internal object ShieldQrDecoder {
    fun decodePixels(width: Int, height: Int, pixels: IntArray): String? {
        if (width <= 0 || height <= 0 || width.toLong() * height != pixels.size.toLong()) return null
        val source = RGBLuminanceSource(width, height, pixels)
        val hints = mapOf(DecodeHintType.TRY_HARDER to true, DecodeHintType.CHARACTER_SET to "UTF-8",
            DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE))
        for (candidate in listOf(source, source.invert())) {
            val text = runCatching { QRCodeReader().decode(BinaryBitmap(HybridBinarizer(candidate)), hints).text }
                .getOrNull()
            if (!text.isNullOrBlank()) return text
        }
        return null
    }
}
