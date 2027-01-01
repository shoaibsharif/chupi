package sh.shoaib.chupi

import android.text.InputType
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class RulesTest {
    @Test fun lightByDefault() {
        val cfg = Config()
        assertEquals("Light",cfg.theme)
        assertEquals(TINY,cfg.recognizer)
        assertEquals("Natural",cfg.current.name)
        assertNull(cfg.cloudBackup)
        assertEquals(7,cfg.days)
        assertFalse(cfg.dockLeft)
    }
    @Test fun roundTrip() {
        val cfg = Config(theme = "System",mode = "My style",dictionary = "মিতা",instructions = "Stay casual.",
            modes = listOf(Mode("My style","Fix typos",ELEVEN,CLAUDE)),keys = mapOf(CLAUDE to "secret"),
            dock = .62f,dockLeft = true)
        val decoded = Config.decode(cfg.encode())
        assertEquals(cfg, decoded)
        assertTrue(decoded.dockLeft)
        assertEquals(.62f, decoded.dock, .001f)
        assertFalse(Config.decode("{}").dockLeft)
        assertEquals(ELEVEN, decoded.recognizer)
        assertEquals(CLAUDE, decoded.cleaner)
        assertFalse(decoded.toString().contains("secret"))
        val d = Dictation("আচ্ছা","আচ্ছা।","Natural",3,TINY,SMALL,"bn")
        assertEquals(d,Dictation.decode(d.encode()))
    }
    @Test fun privateByDefaultAndOfflineWins() {
        val cfg = Config(keys = mapOf(OPEN to "dummy"))
        assertNull(cfg.cloudBackup)
        assertNull(cfg.copy(fallback = CLAUDE).cloudBackup)
        val enabled = cfg.copy(fallback = OPEN)
        assertEquals(OPEN,enabled.cloudBackup)
        assertNull(enabled.copy(mode = "Verbatim").cloudBackup)
        assertNull(enabled.copy(offline = true).cloudBackup)
        assertFalse(enabled.copy(offline = true).allowed(OPEN))
        assertFalse(enabled.allowed(ELEVEN))
        assertTrue(enabled.copy(offline = true).allowed(TINY))
    }
    @Test fun adaptiveLimit() {
        assertEquals(listOf(2000L,4000L,8000L,8000L,15500L),listOf(14,15,60,300,600).map(::cleanupBudget))
    }
    @Test fun preserveBengaliAndPunctuation() {
        val text = parseSpeech("bn\n[{\"text\":\"আচ্ছা\"},{\"text\":\"।\",\"join\":true}]\n[{\"text\":\"Tomorrow\"}]\n".toByteArray())
        assertEquals("আচ্ছা। Tomorrow",text.text)
        assertEquals("bn",text.language)
        val raw = "আজ আমি আসব। Tomorrow I will call you. ".repeat(80).trim()
        assertEquals(raw,chunks(raw,80).joinToString(" "))
    }
    @Test fun noPasswords() {
        assertTrue(eligible(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE))
        assertFalse(eligible(InputType.TYPE_NULL))
        for (v in listOf(0x80,0x90,0xe0)) assertFalse(eligible(InputType.TYPE_CLASS_TEXT or v))
        assertFalse(eligible(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
    }
    @Test fun validWaveEncoding() {
        val data = wav(shortArrayOf(-42,70))
        assertEquals("RIFF",data.decodeToString(0,4))
        val bytes = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(16000,bytes.getInt(24))
        assertEquals(4,bytes.getInt(40))
        assertEquals(-42,bytes.getShort(44).toInt())
    }

    @Test fun personalDictionaryRestoresBanglaName() {
        val cfg = Config.decode(Config(dictionary = "শোয়াইব").encode())
        val cleanup = CleanupText(cfg, "সোয়াইব")
        assertEquals("শোয়াইব।", cleanup.checked("সোয়াইব।"))
        assertEquals("শোয়াইব।", cleanup.checked("শোয়াইব।"))
        assertEquals("শোয়াইব।", CleanupText(cfg, "শোয়াইব").checked("সোয়াইব।"))
        assertEquals("শোয়াইব", cleanup.transcript)
    }

    @Test fun personalDictionaryMatchesWholeWordsAndKeepsSavedUnicode() {
        val cfg = Config(dictionary = "  শোয়াইব \r\n\nশো\u09AF\u09BCাইব\nChupi")
        val cleanup = CleanupText(cfg, "সো\u09AF\u09BCাইব chupi সোয়াইবের সোয়াইব")
        assertEquals("“শোয়াইব,” Chupi সোয়াইবের শোয়াইব!", cleanup.checked("“সোয়াইব,” chupi সোয়াইবের সোয়াইব!"))
        val bangla = cfg.copy(mode = "Bangla")
        assertEquals("আমি শোয়াইব।", CleanupText(bangla, "I am Shoaib").checked("আমি সোয়াইব।"))
    }

    @Test fun personalDictionaryPreservesNaturalGuardAndRawModes() {
        val cfg = Config(dictionary = "শোয়াইব\nমিতা")
        val raw = "সোয়াইব আজ ৫ টায়"
        val cleanup = CleanupText(cfg, raw)
        assertNull(cleanup.checked("মিতা আজ ৫ টায়।"))
        assertNull(cleanup.checked("শোয়াইব আজ ৬ টায়।"))
        assertNull(cleanup.checked("শোয়াইব ৫ টায়।"))
        assertTrue(cleanup.changedContent)
        assertEquals("শোয়াইব আজ ৫ টায়", cleanup.transcript)
        assertEquals(raw, CleanupText(cfg.copy(mode = "Verbatim"), raw).transcript)
        assertEquals(raw, CleanupText(cfg.copy(text = RAW), raw).transcript)
    }

    @Test fun personalDictionarySkipsMissingAndAmbiguousMatches() {
        for (dictionary in listOf("", "মিতা", "শোয়াইব\nসোয়াইব")) {
            val cleanup = CleanupText(Config(dictionary = dictionary), "সোয়াইব")
            assertEquals("সোয়াইব।", cleanup.checked("সোয়াইব।"))
            assertNull(cleanup.checked("শোয়াইব।"))
        }
    }

    @Test fun personalDictionaryLeavesShortBanglaWordsAlone() {
        val cfg = Config(dictionary = "আশা\nসোনা\nবিষ")
        val raw = "বিশ মিনিটে আসা আর শোনা"
        assertEquals(raw, CleanupText(cfg, raw).transcript)
    }

    @Test fun naturalPreservesMeaningfulWords() {
        val raw = "আমি আজ বিকেলে বাজারে যাব তুমি কি আমার সঙ্গে যাবে কাল আমরা সবাই মিলে ঢাকা যাবো।"
        assertFalse(faithfulTranscript(raw,"আমি আজ বাজারে যাব কাল আমার সঙ্গে যাবে কাল আমরা ঢাকা যাবো।"))
        assertTrue(faithfulTranscript(raw,"আমি আজ বিকেলে বাজারে যাব। তুমি কি আমার সঙ্গে যাবে? কাল আমরা সবাই মিলে ঢাকা যাবো।"))
        assertTrue(faithfulTranscript("um we we should meet at 5","We should meet at 5."))
        assertFalse(faithfulTranscript("Meet at 5","Meet at 6."))
        assertFalse(faithfulTranscript("pay 5.20","Pay 5 20."))
        assertFalse(faithfulTranscript("Meet Hasan","Meet Hassan"))
        assertFalse(faithfulTranscript("আমি tomorrow আসব","আমি আসব"))
        assertFalse(faithfulTranscript("send the message","Sure, send the message."))
    }

    @Test fun dockSnapPrefersNearestEdgeAndRespectsFlingVelocity() {
        // Slow drags snap purely by which half of the screen the puck is on.
        assertTrue(snapToLeft(centerX = 320f, velocityX = 0f, safeWidth = 1080f))
        assertFalse(snapToLeft(centerX = 760f, velocityX = 0f, safeWidth = 1080f))
        assertFalse(snapToLeft(centerX = 540f, velocityX = 0f, safeWidth = 1080f))
        // A brisk leftward flick from past center crosses over to the left edge.
        assertTrue(snapToLeft(centerX = 650f, velocityX = -1500f, safeWidth = 1080f))
        // A brisk rightward flick from left of center crosses over to the right edge.
        assertFalse(snapToLeft(centerX = 430f, velocityX = 1500f, safeWidth = 1080f))
    }

    @Test fun springSettlesAtTargetWithoutCrossingEdge() {
        // Moving from center-left (400px) to left edge (54px) with strong leftward flick.
        assertEquals(400f, springStep(400f, 54f, -3500f, 0f), 0.01f)
        var prev = 400f
        for (ms in 10..420 step 10) {
            val pos = springStep(400f, 54f, -3500f, ms / 1000f)
            assertTrue("Should not cross past left target at ${ms}ms: $pos", pos >= 53.9f)
            assertTrue("Should move smoothly toward target at ${ms}ms: $pos vs $prev", pos <= prev + 0.01f)
            prev = pos
        }
        assertEquals(54f, springStep(400f, 54f, -3500f, 0.42f), 1.5f)
        // Moving from left half (400px) to right edge (1026px) with zero velocity.
        assertEquals(1026f, springStep(400f, 1026f, 0f, 0.42f), 1.5f)
    }
}
