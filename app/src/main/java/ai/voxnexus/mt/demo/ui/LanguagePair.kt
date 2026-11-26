package ai.voxnexus.mt.demo.ui

/** The source and target language of a translation, with the rules of the language card. */
data class LanguagePair(val source: String, val target: String) {
    enum class Side { SOURCE, TARGET }

    fun swapped() = LanguagePair(target, source)

    /** Picks [code] for one side; picking the language of the other side swaps the pair. */
    fun pick(side: Side, code: String): LanguagePair = when (side) {
        Side.SOURCE -> if (code == target) LanguagePair(code, source) else copy(source = code)
        Side.TARGET -> if (code == source) LanguagePair(target, code) else copy(target = code)
    }

    /** This pair if the model supports it, else the default pair, else the first two languages. */
    fun supportedBy(languages: List<String>): LanguagePair {
        if (source in languages && target in languages && source != target) return this
        if (DEFAULT.source in languages && DEFAULT.target in languages) return DEFAULT
        return when (languages.size) {
            0 -> this
            1 -> LanguagePair(languages[0], languages[0])
            else -> LanguagePair(languages[0], languages[1])
        }
    }

    companion object {
        val DEFAULT = LanguagePair("zh-Hans", "en")
    }
}
