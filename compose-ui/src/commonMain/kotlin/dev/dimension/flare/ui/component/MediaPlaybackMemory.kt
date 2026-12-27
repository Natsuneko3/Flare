package dev.dimension.flare.ui.component

/** Bounded by resource identity (including the account), never by a bare account URL. */
internal class MediaPlaybackMemory(
    private val capacity: Int = 256,
) {
    private data class Progress(
        val generation: Int,
        var seconds: Double = 0.0,
    )

    private var sequence = 0
    private val entries = linkedMapOf<String, Progress>()

    private fun record(uri: String): Progress {
        val progress = entries.remove(uri) ?: Progress(++sequence)
        entries[uri] = progress
        if (entries.size > capacity) entries.remove(entries.keys.first())
        return progress
    }

    fun generation(uri: String): Int = record(uri).generation

    fun reset(uri: String) {
        entries.remove(uri)
    }

    fun position(uri: String): Double = entries[uri]?.seconds ?: 0.0

    fun save(
        uri: String,
        seconds: Double,
    ) {
        if (seconds.isFinite() && seconds >= 0) record(uri).seconds = seconds
    }

    companion object {
        val shared = MediaPlaybackMemory()
    }
}

internal class TimelineMediaSelections {
    private data class Collection(
        val urls: List<String>,
        val select: (Int) -> Unit,
    )

    private val collections = mutableMapOf<Any, Collection>()
    private val selections = linkedMapOf<List<String>, Int>()

    fun register(
        id: Any,
        urls: List<String>,
        select: (Int) -> Unit,
    ) {
        collections[id] = Collection(urls.toList(), select)
        selections.remove(urls)?.let(select)
    }

    fun remove(id: Any) {
        collections.remove(id)
    }

    fun returned(
        urls: List<String>,
        selectedIndex: Int,
    ) {
        if (selectedIndex !in urls.indices) return
        val matching = collections.values.toList().filter { it.urls == urls }
        if (matching.isEmpty()) selections[urls.toList()] = selectedIndex else selections.remove(urls)
        if (selections.size > 64) selections.remove(selections.keys.first())
        matching.forEach { it.select(selectedIndex) }
    }
}
