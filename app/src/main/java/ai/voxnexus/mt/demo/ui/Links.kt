package ai.voxnexus.mt.demo.ui

/**
 * Web pages the app links to, written without the scheme as they are shown; VoxLinkText opens them over https in
 * the browser. The app itself has no network access.
 */
object Links {
    /** Hugging Face repository with VoxNexus-MT-0.6B-Q4_0.gguf (sign-in and license acceptance needed to download). */
    const val MODEL = "huggingface.co/voxnexusai/VoxNexus-MT-0.6B-GGUF"
    const val MODEL_LICENSE = "$MODEL/blob/main/LICENSE"
    const val GEMMA_TERMS = "gemma.ai/resources/terms"
    const val GEMMA_POLICY = "gemma.ai/resources/prohibited-use"

    /** The open-source speech models (sign-in and license acceptance needed to download), by language. */
    val ASR_MODELS = mapOf(
        "zh" to "huggingface.co/voxnexusai/VoxNexus-ASR-zh-28M-v1",
        "en" to "huggingface.co/voxnexusai/VoxNexus-ASR-en-24M-v1",
    )
    const val ASR_LICENSE = "huggingface.co/voxnexusai/VoxNexus-ASR-zh-28M-v1/blob/main/LICENSE"

    /** The file to download from [ASR_MODELS] for a language. */
    fun asrZip(language: String) = "VoxNexus-ASR-$language-mnn.zip"

    /** Where to apply for the VoxHub SDK, which covers speech in the other languages. */
    const val VOXHUB_EMAIL = "partner@voxnexus.ai"
    const val VOXHUB_SUBJECT = "VoxHub SDK"
}
