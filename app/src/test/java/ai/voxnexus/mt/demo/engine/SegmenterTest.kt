package ai.voxnexus.mt.demo.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmenterTest {
    @Test
    fun splitsSentences() {
        assertEquals(listOf("Hello there.", "How are you?"), Segmenter.sentences("Hello there. How are you?", "en"))
    }

    @Test
    fun splitsChineseSentences() {
        assertEquals(listOf("\u4f60\u597d\u3002", "\u518d\u89c1\u3002"), Segmenter.sentences("\u4f60\u597d\u3002\u518d\u89c1\u3002", "zh-Hans"))
    }

    @Test
    fun keepsTextWithoutSentenceEnd() {
        assertEquals(listOf("no full stop"), Segmenter.sentences("no full stop", "en"))
    }

    @Test
    fun chunksAtSpaces() {
        val chunks = Segmenter.chunks("aaaa bbbb cccc dddd", 10)
        assertEquals(listOf("aaaa bbbb", "cccc dddd"), chunks)
    }

    @Test
    fun chunksTextWithoutSpacesAtTheLimit() {
        val chunks = Segmenter.chunks("a".repeat(25), 10)
        assertEquals(listOf(10, 10, 5), chunks.map { it.length })
        assertTrue(chunks.all { it.length <= 10 })
    }

    @Test
    fun joinsWithoutSpacesOnlyForScriptsWithoutThem() {
        assertEquals("", Segmenter.joiner("zh-Hant"))
        assertEquals("", Segmenter.joiner("ja"))
        assertEquals(" ", Segmenter.joiner("ko"))
        assertEquals(" ", Segmenter.joiner("en"))
    }
}
