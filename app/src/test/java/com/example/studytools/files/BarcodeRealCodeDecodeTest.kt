package com.example.studytools.files

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * يتحقق من مسار فك الترميز المستخدم فعليًا في الكاميرا على أكواد حقيقية مولّدة بمحرّك ZXing،
 * بما في ذلك إطار رأسي مُدار ٩٠ درجة كما يخرج من حساس الكاميرا.
 */
class BarcodeRealCodeDecodeTest {

    private fun matrix(payload: String, format: BarcodeFormat): BitMatrix {
        val hints = mapOf<EncodeHintType, Any>(
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.MARGIN to 4
        )
        val raw = MultiFormatWriter().encode(payload, format, 700, 400, hints)
        // الأكواد الخطية ترجع سطرًا واحدًا؛ نكرره عشان الإطار يشبه صورة كاميرا حقيقية.
        if (raw.height >= 40) return raw
        val tall = BitMatrix(raw.width, 80)
        for (y in 0 until tall.height) {
            for (x in 0 until raw.width) {
                if (raw.get(x, y % raw.height)) tall.set(x, y)
            }
        }
        return tall
    }

    private fun yPlane(m: BitMatrix, scale: Int = 4, quiet: Int = 24): Triple<ByteArray, Int, Int> {
        val w = (m.width + quiet * 2) * scale
        val h = (m.height + quiet * 2) * scale
        val bytes = ByteArray(w * h) { 255.toByte() }
        for (y in 0 until m.height) {
            for (x in 0 until m.width) {
                if (!m.get(x, y)) continue
                for (dy in 0 until scale) {
                    for (dx in 0 until scale) {
                        bytes[((y + quiet) * scale + dy) * w + (x + quiet) * scale + dx] = 0
                    }
                }
            }
        }
        return Triple(bytes, w, h)
    }

    private fun rotate90(bytes: ByteArray, w: Int, h: Int): Triple<ByteArray, Int, Int> {
        val out = ByteArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                out[x * h + (h - y - 1)] = bytes[y * w + x]
            }
        }
        return Triple(out, h, w)
    }

    @Test
    fun decodesRealCode128Frame() {
        val payload = "MUTAALLIM-702-TEST"
        val (bytes, w, h) = yPlane(matrix(payload, BarcodeFormat.CODE_128))
        val result = decodeBarcodeFromYPlane(bytes, w, h, createConfiguredMultiFormatReader())
        assertNotNull("Code 128 frame did not decode", result)
        assertEquals(payload, result!!.text)
    }

    @Test
    fun decodesRealQrFrame() {
        val payload = "https://mutaallim.app/c/9X2K7"
        val (bytes, w, h) = yPlane(matrix(payload, BarcodeFormat.QR_CODE))
        val result = decodeBarcodeFromYPlane(bytes, w, h, createConfiguredMultiFormatReader())
        assertNotNull("QR frame did not decode", result)
        assertEquals(payload, result!!.text)
    }

    @Test
    fun decodesRealCode128RotatedFrame() {
        val payload = "6234567890123"
        val (bytes, w, h) = yPlane(matrix(payload, BarcodeFormat.CODE_128))
        val (rotBytes, rotW, rotH) = rotate90(bytes, w, h)
        val result = decodeBarcodeFromYPlane(rotBytes, rotW, rotH, createConfiguredMultiFormatReader())
        assertNotNull("Rotated Code 128 frame did not decode", result)
        assertEquals(payload, result!!.text)
    }
}
