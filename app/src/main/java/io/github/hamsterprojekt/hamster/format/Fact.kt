package io.github.hamsterprojekt.hamster.format

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.regex.Pattern

/**
 * One stretch of activity. Port of `Fact` in hamster/lib/fact.py and of
 * `parse_fact` in hamster/lib/parsing.py.
 *
 * Equality is that of the desktop: activity, category, description, start,
 * end and tags (in order).
 */
data class Fact(
    val activity: String,
    val category: String = "",
    val description: String = "",
    val tags: List<String> = emptyList(),
    val start: LocalDateTime? = null,
    val end: LocalDateTime? = null,
) {
    val range: TimeRange get() = TimeRange(start, end)
    val isOngoing: Boolean get() = start != null && end == null

    fun duration(now: LocalDateTime = LocalDateTime.now()): Duration =
        if (start == null) Duration.ZERO else Duration.between(start, end ?: now)

    /** Hamster day of the fact (the day of its start). */
    fun day(calendar: HamsterCalendar): LocalDate? = start?.let(calendar::dayOf)

    /** "activity@category, description, #tag1 #tag2", without the times. */
    fun serializedName(): String {
        val sb = StringBuilder(activity)
        if (category.isNotEmpty()) sb.append('@').append(category)
        if (description.isNotEmpty()) sb.append(", ").append(description)
        if (tags.isNotEmpty()) {
            val seen = tagsInDescription(description)
            val remaining = tags.filter { it !in seen }
            if (remaining.isNotEmpty()) sb.append(", ").append(remaining.joinToString(" ") { "#$it" })
        }
        return sb.toString()
    }

    /** The whole fact on one line, times first, as the desktop writes it. */
    fun serialized(calendar: HamsterCalendar, defaultDay: LocalDate?): String {
        val name = serializedName()
        // An activity that could be read as a time needs the missing end spelled out.
        val needExplicit = !parse(activity, calendar, defaultDay ?: calendar.dayOf(LocalDateTime.now())).range.isEmpty
        val times = range.format(calendar, defaultDay, explicitNone = needExplicit)
        val space = if (name.isNotEmpty() && times.isNotEmpty()) " " else ""
        return times + space + name
    }

    companion object {
        /** Build a fact with the desktop's normalisation (names and description trimmed). */
        fun of(
            activity: String,
            category: String = "",
            description: String = "",
            tags: List<String> = emptyList(),
            start: LocalDateTime? = null,
            end: LocalDateTime? = null,
        ) = Fact(activity.trim(), category.trim(), description.trim(), tags, start, end)

        private val TAG = Pattern.compile("#(?<tag>[^#,]+)")
        private val TAG_IN_DESCRIPTION = Pattern.compile("#(?<tag>[a-zA-Z]\\S+)")
        private val TAGS_SEPARATOR = Pattern.compile(",{1,2}\\s*(?=#)")
        private val DESCRIPTION_SEPARATOR = Pattern.compile(",+\\s*")

        fun tagsInDescription(description: String): List<String> {
            val m = TAG_IN_DESCRIPTION.matcher(description)
            val found = mutableListOf<String>()
            while (m.find()) found += m.group("tag")
            return found
        }

        private fun splitOnce(pattern: Pattern, text: String): Pair<String, String?> {
            val m = pattern.matcher(text)
            return if (m.find()) text.substring(0, m.start()) to text.substring(m.end()) else text to null
        }

        /**
         * Read a fact in the Hamster syntax:
         * `start [- end] activity[@category][, description][, #tag #tag]`.
         * Times without a date belong to [defaultDay].
         */
        fun parse(
            input: String,
            calendar: HamsterCalendar,
            defaultDay: LocalDate,
            ref: LocalDateTime = LocalDateTime.now(),
        ): Fact {
            val text = input.trim()
            if (text.isEmpty()) return Fact("")
            val (range, afterRange) = TimeRange.parseHead(text, calendar, defaultDay, ref)

            val (beforeTags, tagsPart) = splitOnce(TAGS_SEPARATOR, afterRange)
            val tags = mutableListOf<String>()
            if (!tagsPart.isNullOrEmpty()) {
                val m = TAG.matcher(tagsPart)
                while (m.find()) tags += m.group("tag").trim()
            }

            val (head, descriptionPart) = splitOnce(DESCRIPTION_SEPARATOR, beforeTags)
            val description = descriptionPart ?: ""
            val allTags = tagsInDescription(description) + tags

            val name = head.trim()
            val at = name.lastIndexOf('@')
            val activity = if (at >= 0) name.substring(0, at) else name
            val category = if (at >= 0) name.substring(at + 1) else ""
            return of(activity, category, description, allTags, range.start, range.end)
        }
    }
}
