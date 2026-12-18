package de.volab.app.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.File

/**
 * QR codes as pictures for the Android share sheet (e-mail, messenger, …). One code per picture: messengers shrink
 * pictures, several dense codes on one picture would get too small to read.
 */
object QrImages {
    private const val DIR = "qr_share"

    /** Pixels per QR module: a version-20 code becomes about 1000 px, which survives messenger compression. */
    private const val MODULE_PX = 10
    private const val CAPTION_PX = 120

    fun render(code: String, caption: String): Bitmap {
        val m = QRCodeWriter().encode(
            code,
            BarcodeFormat.QR_CODE,
            0,
            0,
            mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 4),
        )
        val side = m.width * MODULE_PX
        val bmp = Bitmap.createBitmap(side, side + CAPTION_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val black = Paint().apply { color = Color.BLACK }
        for (y in 0 until m.height) {
            for (x in 0 until m.width) {
                if (m.get(x, y)) {
                    canvas.drawRect(
                        (x * MODULE_PX).toFloat(),
                        (y * MODULE_PX).toFloat(),
                        ((x + 1) * MODULE_PX).toFloat(),
                        ((y + 1) * MODULE_PX).toFloat(),
                        black,
                    )
                }
            }
        }
        val text = Paint().apply {
            color = Color.BLACK
            textSize = 44f
            isAntiAlias = true
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(caption, side / 2f, side + CAPTION_PX / 2f, text)
        return bmp
    }

    /** Writes the pictures to the app's cache (old ones are removed first) and returns the files. */
    fun write(context: Context, codes: List<String>, caption: (index: Int, total: Int) -> String): List<File> {
        val dir = File(context.cacheDir, DIR)
        dir.deleteRecursively()
        dir.mkdirs()
        return codes.mapIndexed { i, code ->
            File(dir, "volab-${i + 1}-von-${codes.size}.png").also { f ->
                val bmp = render(code, caption(i + 1, codes.size))
                f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bmp.recycle()
            }
        }
    }

    fun clear(context: Context) {
        File(context.cacheDir, DIR).deleteRecursively()
    }

    /** The share sheet for the pictures; the user picks the app. */
    fun shareIntent(context: Context, files: List<File>, subject: String, text: String, chooserTitle: String): Intent {
        val uris = files.map { FileProvider.getUriForFile(context, "${context.packageName}.share", it) }
        val send = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.single())
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Uri>(uris))
        }
        send.type = "image/png"
        send.putExtra(Intent.EXTRA_SUBJECT, subject)
        send.putExtra(Intent.EXTRA_TEXT, text)
        send.clipData = ClipData.newRawUri(null, uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, chooserTitle)
    }
}
