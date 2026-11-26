package ai.voxnexus.mt.demo.ui

import ai.voxnexus.mt.demo.engine.Translation
import java.util.Locale

/** Localized templates of the stats line (string resources), so the formatting can be tested on the JVM. */
data class StatsStrings(
    val stopped: String,
    val truncated: String,
    /** one %d: milliseconds */
    val encode: String,
    /** one %d: milliseconds */
    val firstToken: String,
    /** one %s: tokens per second */
    val speed: String,
    /** one %s: seconds */
    val total: String,
    val separator: String,
)

object Stats {
    /** "encode 26 ms . first token 32 ms . 185 tok/s . 0.12 s"; a stopped translation only shows its time. */
    fun format(r: Translation, s: StatsStrings): String {
        val total = s.total.format(String.format(Locale.ROOT, "%.2f", r.wallMs / 1000))
        if (r.cancelled) return listOf(s.stopped, total).joinToString(s.separator)
        val parts = mutableListOf<String>()
        if (r.truncated) parts += s.truncated
        parts += s.encode.format(r.encodeMs.toInt())
        parts += s.firstToken.format(r.firstTokenMs.toInt())
        parts += s.speed.format(String.format(Locale.ROOT, "%.0f", r.tokensPerSecond))
        parts += total
        return parts.joinToString(s.separator)
    }
}
