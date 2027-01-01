package sh.shoaib.chupi

data class CloudModel(
    val provider: String,
    val id: String,
    val name: String,
    val legacy: Boolean = false
) {
    val label get() = "$provider · $name"
}

// A selection is a model ID. Older settings and history stored only a provider.
// Resolve those through the original defaults, regardless of catalog ordering.
class CloudCatalog(private val previous: Map<String, String>, val models: List<CloudModel>) {
    private val byId = models.associateBy { it.id }
    operator fun get(selection: String) = byId[previous[selection] ?: selection]
    operator fun contains(selection: String) = this[selection] != null
    fun label(selection: String) = this[selection]?.label ?: selection
    fun available(config: Config) = models.filter { config.allowed(it.provider) }.groupBy { it.provider }
}

val speechCloud = CloudCatalog(
    mapOf(OPEN to "gpt-4o-mini-transcribe", ELEVEN to "scribe_v2"),
    listOf(
        CloudModel(OPEN, "gpt-transcribe", "GPT Transcribe"),
        CloudModel(OPEN, "gpt-4o-mini-transcribe", "GPT-4o mini Transcribe", legacy = true),
        CloudModel(OPEN, "gpt-4o-transcribe", "GPT-4o Transcribe", legacy = true),
        CloudModel(OPEN, "whisper-1", "Whisper 1", legacy = true),
        CloudModel(ELEVEN, "scribe_v3", "Scribe v3"),
        CloudModel(ELEVEN, "scribe_v2", "Scribe v2"),
        CloudModel(ELEVEN, "scribe_v1", "Scribe v1", legacy = true)
    )
)

val textCloud = CloudCatalog(
    mapOf(OPEN to "gpt-4.1-mini", CLAUDE to "claude-haiku-4-5"),
    listOf(
        CloudModel(OPEN, "gpt-6-luna", "GPT-6 Luna"),
        CloudModel(OPEN, "gpt-5.4-mini", "GPT-5.4 mini"),
        CloudModel(OPEN, "gpt-6.1-terra", "GPT-6.1 Terra"),
        CloudModel(OPEN, "gpt-4.1-mini", "GPT-4.1 mini", legacy = true),
        CloudModel(OPEN, "gpt-4o-mini", "GPT-4o mini", legacy = true),
        CloudModel(OPEN, "gpt-4.1", "GPT-4.1", legacy = true),
        CloudModel(CLAUDE, "claude-haiku-5-5", "Claude Haiku 5.5"),
        CloudModel(CLAUDE, "claude-sonnet-5-6", "Claude Sonnet 5.6"),
        CloudModel(CLAUDE, "claude-opus-5-6", "Claude Opus 5.6"),
        CloudModel(CLAUDE, "claude-haiku-4-5", "Claude Haiku 4.5"),
        CloudModel(CLAUDE, "claude-sonnet-4-6", "Claude Sonnet 4.6")
    )
)
