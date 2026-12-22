package cc.huhm.splinklez.newspaper

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

data class QrBits(val size: Int, val dark: BooleanArray) {
    fun at(x: Int, y: Int): Boolean = dark[y * size + x]
}

/** Real QR modules via ZXing, later drawn as crisp charcoal squares. */
object NewspaperQr {
    fun encode(text: String, size: Int = 0): QrBits {
        val hints = mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
        )
        val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
        val n = matrix.width
        val bits = BooleanArray(n * n)
        for (y in 0 until n) for (x in 0 until n) bits[y * n + x] = matrix.get(x, y)
        return QrBits(n, bits)
    }
}
