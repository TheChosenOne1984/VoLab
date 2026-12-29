package de.volab.app.duel.protocol

import de.volab.app.domain.game.Sticker
import de.volab.app.duel.game.DuelModeKind
import de.volab.app.duel.game.DuelOptions
import de.volab.app.duel.game.DuelResult
import de.volab.app.duel.game.DuelView
import de.volab.app.duel.game.DuelVocab
import de.volab.app.duel.game.Handicap
import de.volab.app.duel.game.PlayerStats
import de.volab.app.duel.game.QuestionView
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {
    private val vocab = listOf(DuelVocab("Hund", "dog"), DuelVocab("Katze", "cat", listOf("kitty")))
    private val setup = GameSetup(1, DuelOptions(mode = DuelModeKind.TUG), vocab, "de", "en")

    private val all: List<DuelMessage> = listOf(
        Hello(Protocol.VERSION, "1.0", "Pixel", 42),
        Hello(Protocol.VERSION, "1.0.5", "Pixel", 42, "STARS_100"),
        JoinRequest(),
        JoinRequest("token"),
        JoinAccepted("token"),
        JoinRejected(RejectReason.DECLINED),
        ClockPing(1, 1000),
        ClockPong(1, 1000, 2000),
        setup,
        Ready(1),
        ViewUpdate(1, DuelView(DuelModeKind.QUICK, 1, question = QuestionView(3, "Hund", "de", "en", listOf("dog", "cat"), 10, 20))),
        AnswerMsg(1, 3, "dog", 812),
        FlipMsg(1, 4),
        GameOver(1, DuelResult(DuelModeKind.QUICK, 0, listOf(PlayerStats(correct = 3), PlayerStats(missed = listOf(1))))),
        Heartbeat,
        Leave,
        ErrorMsg("setup"),
    )

    private fun frame(m: DuelMessage): ByteArray = ByteArrayOutputStream().also { FrameCodec.write(DataOutputStream(it), m) }.toByteArray()

    private fun read(bytes: ByteArray) = FrameCodec.read(DataInputStream(ByteArrayInputStream(bytes)))

    /** Older VoLab versions send no badge, newer ones may send stickers this version does not know. */
    @Test
    fun helloWithoutOrWithUnknownBadge_isRead() {
        val old = Protocol.json.decodeFromString<DuelMessage>(
            "{\"t\":\"hello\",\"proto\":1,\"appVersion\":\"1.0.3\",\"deviceName\":\"Tab\",\"avatarId\":3}",
        )
        assertEquals(Hello(1, "1.0.3", "Tab", 3), old)
        assertNull((old as Hello).badge)
        assertNull(Sticker.fromName("FUTURE_STICKER"))
        assertEquals(Sticker.STARS_100, Sticker.fromName("STARS_100"))
    }

    @Test
    fun everyMessageRoundTrips() {
        for (m in all) assertEquals(m, read(frame(m)))
    }

    @Test
    fun framesFollowEachOtherOnOneStream() {
        val bytes = all.map(::frame).reduce { a, b -> a + b }
        val input = DataInputStream(ByteArrayInputStream(bytes))
        for (m in all) assertEquals(m, FrameCodec.read(input))
    }

    @Test
    fun typeTagIsShortAndStable() {
        val json = FrameCodec.encode(Ready(7)).toString(Charsets.UTF_8)
        assertEquals("""{"t":"ready","gameId":7}""", json)
    }

    @Test
    fun unknownFieldsFromNewerAppsAreIgnored() {
        val m = FrameCodec.decode("""{"t":"ready","gameId":7,"future":true}""".toByteArray())
        assertEquals(Ready(7), m)
    }

    @Test(expected = ProtocolException::class)
    fun malformedJsonIsRejected() {
        FrameCodec.decode("{not json".toByteArray())
    }

    @Test(expected = ProtocolException::class)
    fun unknownTypeIsRejected() {
        FrameCodec.decode("""{"t":"chat","text":"hi"}""".toByteArray())
    }

    @Test(expected = ProtocolException::class)
    fun oversizedFrameIsRejectedBeforeReading() {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).writeInt(Protocol.MAX_FRAME_BYTES + 1)
        read(out.toByteArray())
    }

    @Test(expected = ProtocolException::class)
    fun negativeFrameSizeIsRejected() {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).writeInt(-5)
        read(out.toByteArray())
    }

    @Test(expected = EOFException::class)
    fun truncatedFrameIsAnEof() {
        read(frame(setup).dropLast(3).toByteArray())
    }

    @Test(expected = ProtocolException::class)
    fun tooLargeMessageIsNotSent() {
        val huge = GameSetup(1, DuelOptions(), List(Protocol.MAX_VOCAB * 3) { DuelVocab("x".repeat(200), "y".repeat(200)) }, "de", "en")
        FrameCodec.write(DataOutputStream(ByteArrayOutputStream()), huge)
    }

    @Test
    fun maxGameFitsInOneFrame() {
        val max = GameSetup(1, DuelOptions(), List(Protocol.MAX_VOCAB) { DuelVocab("Wort $it lang", "word $it long") }, "de", "en")
        assertEquals(max, read(frame(max)))
    }

    // --- Validation of what the other device sends ---

    @Test
    fun validSetupPasses() {
        assertEquals(setup, SetupValidator.validate(setup))
    }

    @Test
    fun tooManyWordsAreRejected() {
        assertNull(SetupValidator.validate(setup.copy(vocab = List(Protocol.MAX_VOCAB + 1) { DuelVocab("a$it", "b$it") })))
    }

    @Test
    fun tooFewOrEmptyWordsAreRejected() {
        assertNull(SetupValidator.validate(setup.copy(vocab = vocab.take(1))))
        assertNull(SetupValidator.validate(setup.copy(vocab = vocab + DuelVocab(" ", "x"))))
    }

    @Test
    fun badLocalesAndNumbersAreRejected() {
        assertNull(SetupValidator.validate(setup.copy(sourceLocale = "../etc")))
        assertNull(SetupValidator.validate(setup.copy(options = DuelOptions(secondsPerQuestion = 0))))
        assertNull(SetupValidator.validate(setup.copy(options = DuelOptions(rounds = 100_000))))
        assertNull(SetupValidator.validate(setup.copy(options = DuelOptions(handicaps = List(3) { Handicap() }))))
        assertNotNull(SetupValidator.validate(setup.copy(sourceLocale = "pt-BR")))
    }

    @Test
    fun textsAreCleanedAndShortened() {
        val dirty = setup.copy(vocab = listOf(DuelVocab("  Hu\u0000nd‮ ", "d".repeat(500), listOf("", "ok")), DuelVocab("a", "b")))
        val clean = SetupValidator.validate(dirty)!!
        assertEquals("Hu nd", clean.vocab[0].source)
        assertEquals(Protocol.MAX_TEXT, clean.vocab[0].target.length)
        assertEquals(listOf("ok"), clean.vocab[0].alternatives)
    }

    @Test
    fun missingHandicapsAreFilledIn() {
        val clean = SetupValidator.validate(setup.copy(options = DuelOptions(handicaps = emptyList())))!!
        assertEquals(2, clean.options.handicaps.size)
    }

    @Test
    fun deviceNamesAreCleaned() {
        assertEquals("Pixel 10", SetupValidator.deviceName("  Pixel 10\n"))
        assertEquals(Protocol.MAX_DEVICE_NAME, SetupValidator.deviceName("x".repeat(100)).length)
        assertEquals("?", SetupValidator.deviceName("\u0007"))
        assertTrue(SetupValidator.deviceName("Tab\tA7").none { it.isISOControl() })
    }

    @Test
    fun resultFromTheHostIsCheckedBeforeShowing() {
        val ok = DuelResult(DuelModeKind.QUICK, 1, listOf(PlayerStats(correct = 2, missed = listOf(0, 7, -1)), PlayerStats(score = 3)))
        val clean = SetupValidator.validResult(ok, vocabSize = 2)!!
        assertEquals(listOf(0), clean.players[0].missed)
        assertNull(SetupValidator.validResult(ok.copy(players = emptyList()), 2))
        assertNull(SetupValidator.validResult(ok.copy(players = ok.players + PlayerStats()), 2))
        assertNull(SetupValidator.validResult(ok.copy(winner = 5), 2))
    }

    @Test
    fun viewFromTheHostIsKeptInBounds() {
        val v = DuelView(
            DuelModeKind.TUG,
            me = 1,
            scores = listOf(1),
            rope = 99,
            ropeSteps = 0,
            question = QuestionView(1, "Hund\u0000", "de", "en", choices = List(20) { "c$it" }, startAt = 0),
        )
        val clean = SetupValidator.validView(v)!!
        assertEquals(listOf(1, 0), clean.scores)
        assertEquals(1, clean.ropeSteps)
        assertEquals(1, clean.rope)
        assertEquals("Hund", clean.question!!.prompt)
        assertEquals(6, clean.question!!.choices!!.size)
        assertNull(SetupValidator.validView(v.copy(me = 3)))
    }

    @Test
    fun peerFramesHaveASmallerLimit() {
        val bytes = ByteArrayOutputStream().also { DataOutputStream(it).writeInt(Protocol.MAX_PEER_FRAME_BYTES + 1) }.toByteArray()
        val e = runCatching {
            FrameCodec.read(DataInputStream(ByteArrayInputStream(bytes)), Protocol.MAX_PEER_FRAME_BYTES)
        }.exceptionOrNull()
        assertTrue(e is ProtocolException)
    }
}
