package de.volab.app.share

/** Pure planning of where received words go (unit tested); the database part is in the view model. */
object ShareImport {
    data class PlannedList(
        val name: String,
        /** Id of an existing list with the same name in the target language, or null for a new list. */
        val existingBatchId: Long?,
        val words: List<ShareWord>,
    )

    data class Plan(val lists: List<PlannedList>, val duplicates: Int) {
        val newWords: Int get() = lists.sumOf { it.words.size }
    }

    private fun key(s: String, t: String) = s.trim().lowercase() + "\u0000" + t.trim().lowercase()

    /**
     * [swapped]: the receiver's language has the opposite direction (texts are turned around, alternatives dropped
     * because they belong to the other side). Words the language already has are skipped; lists with the same name
     * as an existing list are filled up instead of creating a second one.
     */
    fun plan(
        pkg: SharePackage,
        swapped: Boolean,
        existingWords: List<Pair<String, String>>,
        existingBatches: Map<Long, String>,
        withNotes: Boolean = true,
    ): Plan {
        val seen = existingWords.map { (s, t) -> key(s, t) }.toMutableSet()
        var duplicates = 0
        val byName = existingBatches.entries.associate { (id, name) -> name.trim().lowercase() to id }
        val lists = pkg.lists.map { list ->
            val words = list.words
                .map { w -> if (swapped) ShareWord(w.t, w.s, n = w.n) else w }
                .map { if (withNotes) it else it.copy(n = "") }
                .filter { w -> seen.add(key(w.s, w.t)).also { if (!it) duplicates++ } }
            PlannedList(list.name, byName[list.name.trim().lowercase()], words)
        }.filter { it.words.isNotEmpty() }
        return Plan(lists, duplicates)
    }
}
