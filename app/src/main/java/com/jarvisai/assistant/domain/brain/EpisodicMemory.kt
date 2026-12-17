package com.jarvisai.assistant.domain.brain

/** An episodic record: a timestamped notable event. */
data class Episode(
    val id: String,
    val description: String,
    val timestamp: Long,
    val tags: List<String> = emptyList()
)

interface EpisodicMemory {
    fun recordEpisode(episode: Episode): String
    fun listEpisodes(): List<Episode>
    fun deleteEpisode(id: String): Boolean
}

/** In-memory implementation used until the existing Room store is integrated. */
class InMemoryEpisodicMemory : EpisodicMemory {
    private val episodes = LinkedHashMap<String, Episode>()

    override fun recordEpisode(episode: Episode): String {
        val id = episode.id
        episodes[id] = episode
        return id
    }

    override fun listEpisodes(): List<Episode> = episodes.values.sortedBy { it.timestamp }

    override fun deleteEpisode(id: String): Boolean = episodes.remove(id) != null
}
