package ai.voxnexus.mt.demo.engine

import java.text.BreakIterator
import java.util.Locale

/**
 * Splits text that is too long for one engine call. The model reads at most 512 tokens per call and was
 * trained on single sentences or lines, so a long line is cut into sentences, and a sentence that is
 * still too long into pieces of at most [maxChars] characters, preferably at spaces.
 */
object Segmenter {
    const val DEFAULT_MAX_CHARS = 200

    fun sentences(text: String, language: String): List<String> {
        val it = BreakIterator.getSentenceInstance(Locale.forLanguageTag(language))
        it.setText(text)
        val out = mutableListOf<String>()
        var start = it.first()
        var end = it.next()
        while (end != BreakIterator.DONE) {
            text.substring(start, end).trim().takeIf { it.isNotEmpty() }?.let { out += it }
            start = end
            end = it.next()
        }
        return out.ifEmpty { listOf(text.trim()) }
    }

    fun chunks(text: String, maxChars: Int = DEFAULT_MAX_CHARS): List<String> {
        require(maxChars > 0)
        val out = mutableListOf<String>()
        var rest = text.trim()
        while (rest.length > maxChars) {
            val cut = rest.lastIndexOf(' ', maxChars).takeIf { it > maxChars / 2 } ?: maxChars
            out += rest.substring(0, cut).trim()
            rest = rest.substring(cut).trim()
        }
        if (rest.isNotEmpty()) out += rest
        return out
    }

    /** How translated pieces are joined: scripts written without spaces between sentences get none. */
    fun joiner(target: String): String =
        if (Locale.forLanguageTag(target).language in NO_SPACE_LANGUAGES) "" else " "

    private val NO_SPACE_LANGUAGES = setOf("zh", "ja", "th", "lo", "km", "my")
}
