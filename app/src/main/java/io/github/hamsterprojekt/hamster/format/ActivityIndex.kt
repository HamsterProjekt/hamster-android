package io.github.hamsterprojekt.hamster.format

/**
 * `activities.md`: categories, activities and tags. Struck-through entries
 * (`~~name~~`) are kept but not offered for autocompletion.
 *
 * Port of `_load_index` and `_format_index` in hamster/storage/markdown.py.
 * Categories are identified by name, compared without case, as on the desktop.
 */
class ActivityIndex {
    data class Activity(val name: String, val category: String, val deleted: Boolean = false)
    data class Tag(val name: String, val autocomplete: Boolean = true)

    val categories: MutableList<String> = mutableListOf()
    val activities: MutableList<Activity> = mutableListOf()
    val tags: MutableList<Tag> = mutableListOf()

    /** The category as it is spelled in the index, "" for none, or null if unknown. */
    fun findCategory(name: String): String? {
        if (name.isEmpty()) return ""
        return categories.firstOrNull { it.equals(name, ignoreCase = true) }
    }

    /** The activity, preferably not deleted; any category if [category] is null. */
    fun findActivity(name: String, category: String? = null): Activity? =
        activities
            .filter { it.name.equals(name, ignoreCase = true) && (category == null || it.category.equals(category, ignoreCase = true)) }
            .sortedBy { it.deleted }
            .firstOrNull()

    fun findTag(name: String): Tag? = tags.firstOrNull { it.name == name }

    /**
     * Make sure the activity, its category and the tags of [fact] exist,
     * bringing back a deleted activity. Returns the fact with the names as
     * spelled in the index, and whether the index changed.
     */
    fun adopt(fact: Fact): Pair<Fact, Boolean> {
        var changed = false
        val category = findCategory(fact.category) ?: fact.category.also {
            categories += it
            changed = true
        }
        val existing = findActivity(fact.activity, category)
        val activity = when {
            existing == null -> Activity(fact.activity, category).also {
                activities += it
                changed = true
            }
            existing.deleted -> existing.copy(deleted = false).also {
                activities[activities.indexOf(existing)] = it
                changed = true
            }
            else -> existing
        }
        for (tag in fact.tags) {
            if (findTag(tag) == null) {
                tags += Tag(tag)
                changed = true
            }
        }
        return fact.copy(activity = activity.name, category = category) to changed
    }

    fun format(): String {
        fun entry(name: String, hidden: Boolean) = if (hidden) "- ~~$name~~" else "- $name"
        fun rows(category: String) = activities
            .filter { it.category == category }
            .sortedBy { it.name.lowercase() }
            .map { entry(it.name, it.deleted) }

        val lines = mutableListOf("# Activities")
        val unsorted = rows("")
        if (unsorted.isNotEmpty()) lines += listOf("") + unsorted
        for (category in categories.sortedBy { it.lowercase() }) {
            lines += listOf("", "## $category")
            val r = rows(category)
            if (r.isNotEmpty()) lines += listOf("") + r
        }
        lines += listOf("", "# Tags")
        val sortedTags = tags.sortedBy { it.name }
        if (sortedTags.isNotEmpty()) lines += listOf("") + sortedTags.map { entry(it.name, !it.autocomplete) }
        return lines.joinToString("\n") + "\n"
    }

    companion object {
        const val FILE_NAME = "activities.md"
        private val STRUCK = Regex("^~~(.+)~~$")

        fun parse(text: String): ActivityIndex {
            val index = ActivityIndex()
            var section: String? = null
            var category = ""
            for (raw in text.split("\n")) {
                val line = raw.trim()
                when {
                    line.startsWith("# ") -> {
                        section = line.substring(2).trim().lowercase()
                        category = ""
                    }
                    line.startsWith("## ") && section == "activities" -> {
                        val name = line.substring(3).trim()
                        category = index.findCategory(name) ?: name.also { index.categories += it }
                    }
                    line.startsWith("- ") || line.startsWith("* ") -> {
                        var name = line.substring(2).trim()
                        val struck = STRUCK.matchEntire(name)
                        if (struck != null) name = struck.groupValues[1].trim()
                        if (name.isEmpty()) continue
                        if (section == "activities" && index.activities.none { it.name.equals(name, true) && it.category == category }) {
                            index.activities += Activity(name, category, deleted = struck != null)
                        } else if (section == "tags" && index.findTag(name) == null) {
                            index.tags += Tag(name, autocomplete = struck == null)
                        }
                    }
                }
            }
            return index
        }
    }
}
