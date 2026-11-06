package com.thecorner.core.barcode

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.thecorner.domain.model.ocr.ScannedCodeFormat
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Generates QR code and barcode images, offline.
 *
 * Concrete goal: the phone screen has to be read by a scanner at a till. Three
 * consequences for the implementation:
 *
 * - **pure black on pure white**, no anti-aliasing: a laser reader copes badly
 *   with grey pixels at the transitions;
 * - **white margin preserved** around the code (the "quiet zone"): without it
 *   many readers refuse to decode;
 * - **high error correction** for QR codes, so they stay readable despite
 *   reflections on the screen.
 *
 * If encoding fails in the requested format — an EAN-13 requires exactly 13
 * digits with a valid check digit — we fall back to Code 128, which accepts any
 * alphanumeric string and which every till reader can read.
 */
@Singleton
class CodeImageGenerator @Inject constructor() {

    fun generate(
        content: String,
        format: ScannedCodeFormat,
        widthPx: Int,
        heightPx: Int,
    ): Bitmap? {
        if (content.isBlank() || widthPx <= 0 || heightPx <= 0) return null

        val primary = format.toZxing()
        return encode(content, primary, widthPx, heightPx)
            ?: if (!format.isTwoDimensional && primary != BarcodeFormat.CODE_128) {
                encode(content, BarcodeFormat.CODE_128, widthPx, heightPx)
            } else {
                null
            }
    }

    /**
     * Guesses the symbology from the content, for cards created before the
     * format was recorded, or entered by hand.
     */
    fun inferFormat(content: String): ScannedCodeFormat {
        val digitsOnly = content.all(Char::isDigit)
        return when {
            !digitsOnly -> ScannedCodeFormat.CODE_128
            content.length == 13 -> ScannedCodeFormat.EAN_13
            content.length == 12 -> ScannedCodeFormat.UPC_A
            content.length == 8 -> ScannedCodeFormat.EAN_8
            else -> ScannedCodeFormat.CODE_128
        }
    }

    private fun encode(
        content: String,
        format: BarcodeFormat,
        widthPx: Int,
        heightPx: Int,
    ): Bitmap? = runCatching {
        val hints = buildMap<EncodeHintType, Any> {
            put(EncodeHintType.CHARACTER_SET, "UTF-8")
            if (format == BarcodeFormat.QR_CODE) {
                put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.H)
                put(EncodeHintType.MARGIN, QR_MARGIN_MODULES)
            } else {
                put(EncodeHintType.MARGIN, LINEAR_MARGIN_MODULES)
            }
        }
        MultiFormatWriter()
            .encode(content, format, widthPx, heightPx, hints)
            .toBitmap()
    }.getOrNull()

    private fun BitMatrix.toBitmap(): Bitmap {
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val offset = y * width
            for (x in 0 until width) {
                pixels[offset + x] = if (this[x, y]) Color.BLACK else Color.WHITE
            }
        }
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }

    private fun ScannedCodeFormat.toZxing(): BarcodeFormat = when (this) {
        ScannedCodeFormat.QR_CODE -> BarcodeFormat.QR_CODE
        ScannedCodeFormat.EAN_13 -> BarcodeFormat.EAN_13
        ScannedCodeFormat.EAN_8 -> BarcodeFormat.EAN_8
        ScannedCodeFormat.CODE_128 -> BarcodeFormat.CODE_128
        ScannedCodeFormat.CODE_39 -> BarcodeFormat.CODE_39
        ScannedCodeFormat.UPC_A -> BarcodeFormat.UPC_A
        ScannedCodeFormat.UPC_E -> BarcodeFormat.UPC_E
        ScannedCodeFormat.ITF -> BarcodeFormat.ITF
        ScannedCodeFormat.DATA_MATRIX -> BarcodeFormat.DATA_MATRIX
        ScannedCodeFormat.PDF417 -> BarcodeFormat.PDF_417
        ScannedCodeFormat.AZTEC -> BarcodeFormat.AZTEC
        ScannedCodeFormat.OTHER -> BarcodeFormat.CODE_128
    }

    private companion object {
        /** Quiet zone: 4 modules for a QR code, 10 for a linear one. */
        const val QR_MARGIN_MODULES = 4
        const val LINEAR_MARGIN_MODULES = 10
    }
}
