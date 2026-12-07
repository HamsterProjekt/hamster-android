package io.github.hamsterprojekt.hamster.format

import java.time.DateTimeException
import java.time.LocalDate
import java.time.YearMonth
import java.util.regex.Pattern

/**
 * Content of a month file (`2026-11.md`): one section per Hamster day, one
 * list item per fact. Lines that are not facts are kept where they are, so
 * files edited by hand survive a round trip through the phone.
 *
 * Port of `parse_month`, `format_month`, `parse_item` and `format_item` in
 * hamster/storage/markdown.py.
 */
class MonthFile(val month: YearMonth) {

    /** A day section. Items are [Fact]s or verbatim lines ([String]). */
    class Day(val date: LocalDate, val heading: String = "## " + date.format(TimeRange.DATE_FMT)) {
        val items: MutableList<Any> = mutableListOf()
        val facts: List<Fact> get() = items.filterIsInstance<Fact>()
    }

    /** Lines before the first day. */
    val preamble: MutableList<String> = mutableListOf()
    val days: MutableList<Day> = mutableListOf()

    val title: String get() = "# %04d-%02d".format(month.year, month.monthValue)
    val facts: List<Fact> get() = days.flatMap { it.facts }

    fun dayOrNull(date: LocalDate): Day? = days.firstOrNull { it.date == date }

    /** The section of [date], created in date order if missing. */
    fun day(date: LocalDate): Day = dayOrNull(date) ?: Day(date).also { day ->
        days.add(days.count { it.date <= date }, day)
    }

    /** Insert [fact] in its day, before the first fact that starts later. */
    fun insert(fact: Fact, calendar: HamsterCalendar) {
        val day = day(requireNotNull(fact.day(calendar)) { "a stored fact needs a start" })
        val position = day.items.indexOfFirst { it is Fact && it.start!! > fact.start!! }
        if (position < 0) day.items.add(fact) else day.items.add(position, fact)
    }

    /** Remove the item that is [fact] (by identity, as equal facts may be repeated). */
    fun remove(fact: Fact): Boolean {
        for (day in days) {
            val index = day.items.indexOfFirst { it === fact }
            if (index >= 0) {
                day.items.removeAt(index)
                return true
            }
        }
        return false
    }

    /** Replace the item that is [old] by [new], in place. */
    fun replace(old: Fact, new: Fact): Boolean {
        for (day in days) {
            val index = day.items.indexOfFirst { it === old }
            if (index >= 0) {
                day.items[index] = new
                return true
            }
        }
        return false
    }

    /** File content, or null if there is nothing worth a file. */
    fun format(calendar: HamsterCalendar): String? {
        val kept = days.filter { it.items.isNotEmpty() }
        if (kept.isEmpty() && (preamble.isEmpty() || preamble == listOf(title))) return null
        val lines = mutableListOf<String>()
        lines += preamble.ifEmpty { listOf(title) }
        for (day in kept) {
            lines += listOf("", day.heading, "")
            for (item in day.items) {
                if (item is Fact) lines += formatItem(item, day.date, calendar) else lines += item as String
            }
        }
        return lines.joinToString("\n") + "\n"
    }

    companion object {
        const val INDENT = "  "
        private val DAY_HEADING = Pattern.compile("^##\\s+(\\d{4})-(\\d{2})-(\\d{2})(?!\\d)")
        val FILE_NAME = Regex("""^(\d{4})-(\d{2})\.md$""")

        fun fileName(month: YearMonth) = "%04d-%02d.md".format(month.year, month.monthValue)

        fun monthOf(fileName: String): YearMonth? =
            FILE_NAME.matchEntire(fileName)?.let { YearMonth.of(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }

        private fun isIndented(line: String) =
            line.isNotEmpty() && (line[0] == ' ' || line[0] == '\t') && line.isNotBlank()

        private fun dedent(line: String) = when {
            line.startsWith(INDENT) -> line.substring(INDENT.length)
            line.startsWith("\t") -> line.substring(1)
            else -> line.trimStart()
        }

        /** Read a fact from a list item (the "- " line and its continuation lines), or null. */
        fun parseItem(lines: List<String>, day: LocalDate, calendar: HamsterCalendar): Fact? {
            val head = lines[0].substring(2).trim()
            // A fact starts with its start time; this also keeps relative times out.
            if (head.isEmpty() || !head[0].isDigit()) return null
            val fact = try {
                Fact.parse(head, calendar, day)
            } catch (e: RuntimeException) {
                return null
            }
            if (fact.start == null || fact.activity.isEmpty()) return null
            val extra = lines.drop(1).joinToString("\n") { dedent(it) }.trim()
            if (extra.isEmpty()) return fact
            val description = if (fact.description.isNotEmpty()) "${fact.description}\n$extra" else extra
            return fact.copy(description = description)
        }

        /** Thrown when a fact cannot be written so that it reads back identical. */
        class UnwritableFact(fact: Fact) : IllegalArgumentException(
            "This activity cannot be stored in a Markdown file: '${fact.serializedName()}'. " +
                "Activities, categories and tags must not contain commas, and tags must not contain '#'.",
        )

        /** Write a fact as the lines of a list item. */
        fun formatItem(fact: Fact, day: LocalDate, calendar: HamsterCalendar): List<String> {
            val description = fact.description
            val candidates = mutableListOf<Pair<Fact, List<String>>>()
            if ('\n' !in description) candidates += fact to emptyList()
            candidates += fact.copy(description = "") to (if (description.isNotEmpty()) description.split("\n") else emptyList())

            for ((inline, extra) in candidates) {
                val heads = listOf(
                    inline.serialized(calendar, day),
                    // with the missing end spelled out ("09:00 - -- 5 km run")
                    inline.range.format(calendar, day, explicitNone = true) + " " + inline.serializedName(),
                )
                for (head in heads) {
                    val lines = listOf("- $head") + extra.map { (INDENT + it).trimEnd() }
                    if ('\n' !in head && parseItem(lines, day, calendar) == fact) return lines
                }
            }
            throw UnwritableFact(fact)
        }

        /** Check that [fact] can be stored; throws [UnwritableFact] otherwise. */
        fun check(fact: Fact, calendar: HamsterCalendar) {
            formatItem(fact, requireNotNull(fact.day(calendar)) { "the fact needs a start" }, calendar)
        }

        private fun stripBlank(lines: MutableList<*>) {
            while (lines.isNotEmpty() && lines.first() == "") lines.removeAt(0)
            while (lines.isNotEmpty() && lines.last() == "") lines.removeAt(lines.size - 1)
        }

        fun parse(text: String, month: YearMonth, calendar: HamsterCalendar): MonthFile {
            val file = MonthFile(month)
            val lines = text.split("\n").map { it.trimEnd() }
            var current: Day? = null
            var i = 0
            while (i < lines.size) {
                val line = lines[i]
                val heading = DAY_HEADING.matcher(line)
                if (heading.find()) {
                    val date = try {
                        LocalDate.of(heading.group(1).toInt(), heading.group(2).toInt(), heading.group(3).toInt())
                    } catch (e: DateTimeException) {
                        null
                    }
                    if (date != null) {
                        current = Day(date, heading = line).also { file.days += it }
                        i++
                        continue
                    }
                }
                if (current == null) {
                    file.preamble += line
                    i++
                    continue
                }
                if (line.startsWith("- ") || line.startsWith("* ")) {
                    // continuation lines; a blank line belongs to the item only if what follows is indented
                    var j = i + 1
                    while (j < lines.size) {
                        if (isIndented(lines[j])) {
                            j++
                            continue
                        }
                        var k = j
                        while (k < lines.size && lines[k] == "") k++
                        if (k > j && k < lines.size && isIndented(lines[k])) {
                            j = k
                            continue
                        }
                        break
                    }
                    val item = lines.subList(i, j)
                    val fact = parseItem(item, current.date, calendar)
                    if (fact != null) current.items += fact else current.items.addAll(item)
                    i = j
                    continue
                }
                current.items += line
                i++
            }
            stripBlank(file.preamble)
            file.days.forEach { stripBlank(it.items) }
            return file
        }
    }
}
