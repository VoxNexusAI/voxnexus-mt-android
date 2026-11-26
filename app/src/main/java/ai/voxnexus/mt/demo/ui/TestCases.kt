package ai.voxnexus.mt.demo.ui

/**
 * One case of a debug test file (see tools/cloud/cases.tsv):
 * `id <TAB> source <TAB> target <TAB> text [<TAB> cancel_after_ms]`, with `\n` for a line break in the text.
 */
data class TestCase(
    val id: String,
    val source: String,
    val target: String,
    val text: String,
    val cancelAfterMs: Long? = null,
)

object TestCases {
    /** Parses the lines of a test file; blank lines, `#` comments and lines with fewer than 4 fields are skipped. */
    fun parse(lines: List<String>): List<TestCase> = lines.mapNotNull { line ->
        if (line.isBlank() || line.startsWith("#")) return@mapNotNull null
        val f = line.split('\t')
        if (f.size < 4) return@mapNotNull null
        TestCase(
            id = f[0],
            source = f[1],
            target = f[2],
            text = f[3].replace("\\n", "\n"),
            cancelAfterMs = f.getOrNull(4)?.trim()?.toLongOrNull(),
        )
    }
}
