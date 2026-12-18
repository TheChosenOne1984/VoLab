package de.volab.app.share

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.EncodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QrTransferTest {
    private fun pkg(words: Int, lists: Int = 1) = SharePackage(
        src = "de",
        tgt = "en",
        lang = "Englisch",
        lists = List(lists) { l -> ShareList("Unit ${l + 1}", List(words) { ShareWord("Wort $l-$it", "word $l-$it") }) },
    )

    @Test
    fun base45MatchesRfc9285() {
        assertEquals("BB8", Base45.encode("AB".toByteArray()))
        assertEquals("%69 VD92EX0", Base45.encode("Hello!!".toByteArray()))
        assertEquals("UJCLQE7W581", Base45.encode("base-45".toByteArray()))
        assertArrayEquals("ietf!".toByteArray(), Base45.decode("QED8WEX0"))
        assertNull(Base45.decode("GGW")) // > 0xFFFF
        assertNull(Base45.decode("ab"))
        val random = ByteArray(1001).also { Random(3).nextBytes(it) }
        assertArrayEquals(random, Base45.decode(Base45.encode(random)))
    }

    @Test
    fun smallPackageIsOneCode() {
        val p = pkg(20)
        val codes = QrTransfer.encode(p, Random(1))
        assertEquals(1, codes.size)
        assertTrue(codes[0].startsWith("VL1:"))
        val c = QrTransfer.Collector()
        assertEquals(QrTransfer.Collector.State.Done(p), c.add(codes[0]))
    }

    @Test
    fun bigPackageSplitsAndCollectsInAnyOrderWithRepeats() {
        val p = pkg(150, lists = 3)
        val codes = QrTransfer.encode(p, Random(2))
        assertTrue(codes.size > 1)
        val c = QrTransfer.Collector()
        val order = codes.reversed() + codes // a projector loops; repeats are fine
        var state: QrTransfer.Collector.State = QrTransfer.Collector.State.Empty
        for (code in order) {
            state = c.add(code)
            if (state is QrTransfer.Collector.State.Done) break
        }
        assertEquals(QrTransfer.Collector.State.Done(p), state)
    }

    @Test
    fun progressTellsWhatIsMissing() {
        val codes = QrTransfer.encode(pkg(150, lists = 3), Random(2))
        val c = QrTransfer.Collector()
        val s = c.add(codes[1]) as QrTransfer.Collector.State.Progress
        assertEquals(1, s.have)
        assertEquals(codes.size, s.total)
        assertTrue(1 in s.missing && 2 !in s.missing)
    }

    @Test
    fun otherTransferStartsOverAndForeignCodesAreIgnored() {
        val a = QrTransfer.encode(pkg(150, lists = 3), Random(4))
        val b = QrTransfer.encode(pkg(10), Random(5))
        val c = QrTransfer.Collector()
        c.add(a[0])
        c.add("https://example.com")
        c.add("VL1:XX:1:1:abc")
        assertEquals(1, (c.state as QrTransfer.Collector.State.Progress).have)
        assertTrue(c.add(b[0]) is QrTransfer.Collector.State.Done)
    }

    @Test
    fun damagedDataIsInvalid() {
        val code = QrTransfer.encode(pkg(30), Random(1))[0]
        val broken = code.dropLast(6) + "AAAAAA"
        assertEquals(QrTransfer.Collector.State.Invalid, QrTransfer.Collector().add(broken))
    }

    @Test
    fun zipBombIsRejected() {
        val huge = ByteArray(5_000_000) { ' '.code.toByte() }
        val deflater = Deflater(9).apply {
            setInput(huge)
            finish()
        }
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!deflater.finished()) out.write(buf, 0, deflater.deflate(buf))
        val data = Base45.encode(out.toByteArray())
        val parts = data.chunked(QrTransfer.CHUNK).let { ch -> ch.mapIndexed { i, s -> QrTransfer.Part("ABCD", i + 1, ch.size, s) } }
        assertTrue(parts.size <= QrTransfer.MAX_PARTS)
        assertNull(QrTransfer.decode(parts))
    }

    @Test(expected = QrTransfer.TooLargeException::class)
    fun tooManyWordsForQrCodes() {
        // Random words compress badly.
        val r = Random(9)
        val words =
            List(2_000) {
                ShareWord((1..30).map { 'a' + r.nextInt(26) }.joinToString(""), (1..30).map { 'a' + r.nextInt(26) }.joinToString(""))
            }
        QrTransfer.encode(SharePackage(src = "de", tgt = "en", lists = listOf(ShareList("x", words))))
    }

    @Test
    fun codesAreAlphanumericModerateSizeAndReadable() {
        val codes = QrTransfer.encode(pkg(150, lists = 3), Random(7))
        val hints = mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 2)
        for (code in codes) {
            val qr = Encoder.encode(code, ErrorCorrectionLevel.M, hints)
            assertEquals("ALPHANUMERIC", qr.mode.name)
            assertTrue("version ${qr.version.versionNumber}", qr.version.versionNumber <= 20)
            // Render and read back, like a camera would.
            val matrix = QRCodeWriter().encode(code, BarcodeFormat.QR_CODE, 0, 0, hints)
            val scale = 4
            val w = matrix.width * scale
            val pixels = IntArray(w * w) { i -> if (matrix.get((i % w) / scale, (i / w) / scale)) 0xFF000000.toInt() else -1 }
            val read = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(w, w, pixels))))
            assertEquals(code, read.text)
        }
    }

    @Test
    fun validatorCleansAndRejects() {
        val dirty = SharePackage(
            src = "de",
            tgt = "en",
            lists = listOf(
                ShareList(
                    " Unit\u00001 ",
                    listOf(ShareWord(" Hund‮", "dog", listOf("", "hound"), "Zeile 1\nZeile\u0007 2"), ShareWord("", "x")),
                ),
            ),
        )
        val clean = ShareValidator.validate(dirty)!!
        assertEquals("Unit 1", clean.lists[0].name)
        assertEquals(listOf(ShareWord("Hund", "dog", listOf("hound"), "Zeile 1\nZeile  2")), clean.lists[0].words)
        assertNull(ShareValidator.validate(dirty.copy(src = "<script>")))
        assertNull(ShareValidator.validate(dirty.copy(v = 2)))
        assertNull(ShareValidator.validate(pkg(1001, lists = 2)))
        assertNull(ShareValidator.validate(dirty.copy(lists = listOf(ShareList("leer", listOf(ShareWord(" ", " ")))))))
    }

    @Test
    fun importPlanSkipsDuplicatesFillsSameNamedListsAndTurnsAround() {
        val p = SharePackage(
            src = "de",
            tgt = "en",
            lists = listOf(
                ShareList("Unit 1", listOf(ShareWord("Hund", "dog", listOf("hound"), "Tier"), ShareWord("Katze", "cat"))),
                ShareList("Unit 2", listOf(ShareWord("Haus", "house"), ShareWord("hund", "DOG"))),
            ),
        )
        val plan = ShareImport.plan(p, swapped = false, existingWords = listOf("Katze" to "cat"), existingBatches = mapOf(7L to "unit 2 "))
        assertEquals(2, plan.duplicates)
        assertEquals(listOf("Unit 1", "Unit 2"), plan.lists.map { it.name })
        assertEquals(null, plan.lists[0].existingBatchId)
        assertEquals(7L, plan.lists[1].existingBatchId)
        assertEquals(listOf(ShareWord("Hund", "dog", listOf("hound"), "Tier")), plan.lists[0].words)

        val swapped = ShareImport.plan(p, swapped = true, existingWords = emptyList(), existingBatches = emptyMap(), withNotes = false)
        assertEquals(ShareWord("dog", "Hund"), swapped.lists[0].words[0])
        assertEquals(3, swapped.newWords)
    }
}
