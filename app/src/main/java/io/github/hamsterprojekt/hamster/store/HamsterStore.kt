package io.github.hamsterprojekt.hamster.store

import io.github.hamsterprojekt.hamster.format.ActivityIndex
import io.github.hamsterprojekt.hamster.format.Fact
import io.github.hamsterprojekt.hamster.format.HamsterCalendar
import io.github.hamsterprojekt.hamster.format.MonthFile
import io.github.hamsterprojekt.hamster.storage.LocalFolder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

/**
 * The facts and activities of a folder of Markdown files, with the rules of
 * the desktop Hamster service for starting, stopping and fitting facts
 * together. Port of the fact handling in hamster/storage/markdown.py
 * (`__add_fact`, `__squeeze_in`, `__solve_overlaps`, `__touch_fact`).
 *
 * Facts are values; a fact on screen is identified by the instance read
 * from the file, or else by an equal one.
 *
 * Files are read again when their content changed under the app (a sync, or
 * a folder kept in sync by another program).
 */
class HamsterStore(
    private val folder: LocalFolder,
    val calendar: HamsterCalendar,
    private val clock: () -> LocalDateTime = { LocalDateTime.now().withSecond(0).withNano(0) },
) {
    /** Held while the files are read or written, also by the sync. */
    val lock = Mutex()

    private val months = mutableMapOf<YearMonth, MonthFile>()
    private val monthText = mutableMapOf<YearMonth, String?>()
    private val dirty = mutableSetOf<YearMonth>()
    private var index = ActivityIndex()
    private var indexText: String? = null
    private var indexLoaded = false
    private var indexDirty = false

    private val _version = MutableStateFlow(0L)

    /** Increases whenever the facts or the activities changed. */
    val version: StateFlow<Long> = _version.asStateFlow()

    // --- reading ---

    suspend fun facts(day: LocalDate): List<Fact> = lock.withLock {
        refresh()
        query(calendar.startOf(day), calendar.endOf(day))
    }

    /** Facts from the start of [first] to the end of [last]. */
    suspend fun facts(first: LocalDate, last: LocalDate): List<Fact> = lock.withLock {
        refresh()
        query(calendar.startOf(first), calendar.endOf(last))
    }

    suspend fun ongoing(): Fact? = lock.withLock {
        refresh()
        val now = clock()
        query(now.minusDays(1), now).lastOrNull { it.end == null }
    }

    /** Suggestions for the entry field: "activity@category", most recently used first. */
    suspend fun activitySuggestions(): List<String> = lock.withLock {
        refresh()
        val lastUsed = mutableMapOf<String, LocalDateTime>()
        val now = clock()
        for (fact in query(now.minusDays(62), now)) {
            val key = suggestion(fact.activity, fact.category).lowercase()
            if (lastUsed[key]?.let { it < fact.start!! } != false) lastUsed[key] = fact.start!!
        }
        index.activities.filter { !it.deleted }
            .map { suggestion(it.name, it.category) }
            .sortedWith(compareByDescending<String> { lastUsed[it.lowercase()] }.thenBy { it.lowercase() })
    }

    suspend fun tagSuggestions(): List<String> = lock.withLock {
        refresh()
        index.tags.filter { it.autocomplete }.map { it.name }.sorted()
    }

    private fun suggestion(activity: String, category: String) =
        if (category.isEmpty()) activity else "$activity@$category"

    // --- changing ---

    /** Problems the desktop would refuse the fact for, or null. */
    fun problem(fact: Fact): String? {
        if (fact.start == null) return "Missing start time"
        if (fact.end != null && fact.end < fact.start) {
            return "Duration would be negative. Working late? Move the end to the next day " +
                "(the day starts at ${calendar.dayStart})."
        }
        if (fact.activity.isEmpty()) return "Missing activity"
        return try {
            MonthFile.check(fact, calendar)
            null
        } catch (e: MonthFile.Companion.UnwritableFact) {
            e.message
        }
    }

    /**
     * Add a fact, stopping the ongoing one and making room as the desktop
     * does. Returns false if nothing needed to be done (the same activity is
     * already ongoing).
     */
    suspend fun add(fact: Fact): Boolean = mutate {
        requireValid(fact)
        addInternal(fact)
    }

    /** Replace [old] by [new] (remove, then add with the usual rules). */
    suspend fun update(old: Fact, new: Fact): Boolean = mutate {
        requireValid(new)
        find(old)?.let(::delete)
        addInternal(new)
    }

    suspend fun remove(fact: Fact) = mutate {
        find(fact)?.let(::delete)
        true
    }

    /** Stop the ongoing fact at [end]. Under a minute, it is dropped. */
    suspend fun stop(end: LocalDateTime = clock()) = mutate {
        val now = clock()
        val last = query(calendar.startOf(calendar.dayOf(now)), calendar.endOf(calendar.dayOf(now))).lastOrNull()
        if (last != null && last.end == null) {
            touch(last, end)
            true
        } else {
            false
        }
    }

    /** Start [fact] again, now. */
    suspend fun resume(fact: Fact) = add(fact.copy(start = clock(), end = null))

    private fun requireValid(fact: Fact) {
        problem(fact)?.let { throw IllegalArgumentException(it) }
    }

    private suspend fun <T> mutate(block: () -> T): T = lock.withLock {
        refresh()
        try {
            val result = block()
            commit()
            result
        } catch (e: Exception) {
            // back to what is on disk
            forget()
            throw e
        }
    }

    // --- port of the desktop rules ---

    private fun sameActivity(a: Fact, b: Fact) =
        a.activity.equals(b.activity, ignoreCase = true) && a.category.equals(b.category, ignoreCase = true)

    private fun addInternal(input: Fact): Boolean {
        val (fact, indexChanged) = loadedIndex().adopt(input)
        if (indexChanged) indexDirty = true
        MonthFile.check(fact, calendar)
        val start = fact.start!!
        val now = clock()

        // working on the current day: look at the ongoing fact
        if (Duration.between(start, now).abs() <= Duration.ofDays(1)) {
            val today = calendar.dayOf(now)
            val facts = query(calendar.startOf(today), calendar.endOf(today))
            val previous = facts.lastOrNull()?.takeIf { it.end == null }
            if (previous != null && previous.start!! <= start) {
                if (sameActivity(previous, fact) && previous.tags.toSet() == fact.tags.toSet() &&
                    previous.description == fact.description
                ) {
                    return false // already ongoing
                }
                val sincePrevious = Duration.between(previous.start, start)
                // The desktop compares timedelta.seconds, which drops whole days;
                // this compares the real duration.
                if (previous.description.isEmpty() && sincePrevious <= Duration.ofSeconds(60)) {
                    // too short to count
                    delete(previous)
                    val before = facts.getOrNull(facts.size - 2)
                    if (before?.end != null && !Duration.between(before.end, start).isNegative &&
                        Duration.between(before.end, start) <= Duration.ofSeconds(60) &&
                        sameActivity(before, fact) && before.tags.toSet() == fact.tags.toSet()
                    ) {
                        // glue to the one before
                        replace(before, before.copy(end = null))
                        return true
                    }
                } else {
                    replace(previous, previous.copy(end = start))
                }
            }
        }

        var toInsert = fact
        if (fact.end == null) {
            toInsert = fact.copy(end = squeezeIn(start))
        } else {
            solveOverlaps(start, fact.end)
        }
        insert(toInsert)
        return true
    }

    /** Make room for a fact starting at [start] and without end; return its end, if any. */
    private fun squeezeIn(start: LocalDateTime): LocalDateTime? {
        val halfDay = Duration.ofHours(12)
        for (fact in query(start, start.plus(halfDay))) {
            val inTheMiddle = if (fact.end != null) {
                fact.start!! < start && start < fact.end
            } else {
                start.minus(halfDay) < fact.start && fact.start!! < start
            }
            if (inTheMiddle) {
                replace(fact, fact.copy(end = start))
                return null
            } else if (start < fact.start && fact.start!! < start.plus(halfDay)) {
                return fact.start
            }
        }
        return null
    }

    /** Shift or split the facts in the way of a new fact from [start] to [end]. */
    private fun solveOverlaps(start: LocalDateTime, end: LocalDateTime) {
        val conflicts = query(start, end).filter { fact ->
            (fact.end != null && start < fact.end && fact.end < end) ||
                (start < fact.start && fact.start!! < end) ||
                (fact.end != null && fact.start!! < start && fact.end > end)
        }
        for (fact in conflicts) {
            val factEnd = fact.end ?: clock()
            val factStart = fact.start!!
            when {
                // better overlapping entries than lost data
                start < factStart && end > factEnd -> Unit
                factStart < start && start < factEnd && factStart < end && end < factEnd -> {
                    // split around the new fact
                    replace(fact, fact.copy(end = start))
                    addInternal(fact.copy(start = end, end = factEnd))
                }
                start < factStart && factStart < end -> replace(fact, fact.copy(start = end))
                start < factEnd && factEnd < end -> replace(fact, fact.copy(end = start))
            }
        }
    }

    private fun touch(fact: Fact, end: LocalDateTime) {
        if (Duration.between(fact.start, end) < Duration.ofMinutes(1)) delete(fact) else replace(fact, fact.copy(end = end))
    }

    // --- facts in the month files ---

    private fun monthOf(day: LocalDate) = YearMonth.from(day)

    /** Facts not finished before [start] and not begun after [end], by start time. */
    private fun query(start: LocalDateTime?, end: LocalDateTime?): List<Fact> {
        var keys = monthKeys()
        if (start != null) {
            // one month of margin, for the facts begun before
            val first = monthOf(calendar.dayOf(start).minusDays(31))
            keys = keys.filter { it >= first }
        }
        if (end != null) {
            val last = monthOf(calendar.dayOf(end))
            keys = keys.filter { it <= last }
        }
        return keys.flatMap { month(it).facts }
            .filter { (start == null || it.end == null || it.end >= start) && (end == null || it.start!! <= end) }
            .sortedBy { it.start }
    }

    private fun monthKeys(): List<YearMonth> =
        (folder.list().mapNotNull(MonthFile::monthOf) + months.keys).distinct().sorted()

    private fun month(key: YearMonth): MonthFile = months.getOrPut(key) {
        val text = folder.read(MonthFile.fileName(key))
        monthText[key] = text
        MonthFile.parse(text ?: "", key, calendar).also { file ->
            // as the desktop: what the facts use is added to activities.md
            for (fact in file.facts) if (loadedIndex().adopt(fact).second) indexDirty = true
        }
    }

    private fun loadedIndex(): ActivityIndex {
        if (!indexLoaded) {
            indexText = folder.read(ActivityIndex.FILE_NAME)
            index = ActivityIndex.parse(indexText ?: "")
            indexLoaded = true
        }
        return index
    }

    /** The stored instance of [fact]: the same object, or else an equal one. */
    private fun find(fact: Fact): Fact? {
        val day = fact.day(calendar) ?: return null
        val facts = month(monthOf(day)).facts
        return facts.firstOrNull { it === fact } ?: facts.firstOrNull { it == fact }
    }

    private fun insert(fact: Fact) {
        val key = monthOf(fact.day(calendar)!!)
        month(key).insert(fact, calendar)
        dirty += key
        val (_, changed) = loadedIndex().adopt(fact)
        if (changed) indexDirty = true
    }

    private fun delete(fact: Fact) {
        val key = monthOf(fact.day(calendar)!!)
        if (month(key).remove(fact)) dirty += key
    }

    private fun replace(old: Fact, new: Fact) {
        val key = monthOf(old.day(calendar)!!)
        if (old.day(calendar) == new.day(calendar)) {
            if (month(key).replace(old, new)) dirty += key
        } else {
            // goes to another section, possibly another file
            delete(old)
            insert(new)
        }
    }

    private fun commit() {
        if (dirty.isEmpty() && !indexDirty) return
        for (key in dirty) {
            val text = months.getValue(key).format(calendar)
            folder.write(MonthFile.fileName(key), text)
            monthText[key] = text
        }
        dirty.clear()
        if (indexDirty) {
            val text = index.format()
            folder.write(ActivityIndex.FILE_NAME, text)
            indexText = text
            indexDirty = false
        }
        _version.value++
    }

    private fun forget() {
        months.clear()
        monthText.clear()
        dirty.clear()
        indexLoaded = false
        indexDirty = false
    }

    /** Read again the files that changed under the app. */
    private fun refresh() {
        var changed = false
        for (key in months.keys.toList()) {
            if (folder.read(MonthFile.fileName(key)) != monthText[key]) {
                months.remove(key)
                monthText.remove(key)
                changed = true
            }
        }
        if (indexLoaded && folder.read(ActivityIndex.FILE_NAME) != indexText) {
            indexLoaded = false
            changed = true
        }
        loadedIndex()
        if (changed) _version.value++
    }

    /** Tell the store that files changed (after a sync), and notify the screens. */
    suspend fun reload() = lock.withLock { refresh() }

    /** For the sync, which holds [lock]: whether the store has unwritten changes (never, between calls). */
    internal fun hasPendingChanges() = dirty.isNotEmpty() || indexDirty
}
