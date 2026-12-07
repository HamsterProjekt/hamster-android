package io.github.hamsterprojekt.hamster.sync

import io.github.hamsterprojekt.hamster.format.ActivityIndex
import io.github.hamsterprojekt.hamster.format.Fact
import io.github.hamsterprojekt.hamster.format.HamsterCalendar
import io.github.hamsterprojekt.hamster.format.MonthFile

/**
 * Three-way merge of a file changed both on the phone and elsewhere.
 *
 * Facts are list items, so the merge works on facts rather than lines: the
 * result is the remote file, without the facts the phone deleted since the
 * last sync, plus the facts the phone added. Lines that are not facts come
 * from the remote file. A fact stopped on one side and still ongoing on the
 * other keeps the stopped version.
 */
object Merge {

    fun file(name: String, base: String?, local: String?, remote: String?, calendar: HamsterCalendar): String? {
        if (local == remote) return local
        if (name == ActivityIndex.FILE_NAME) return index(base ?: "", local ?: "", remote ?: "")
        val month = MonthFile.monthOf(name) ?: return remote ?: local
        val b = MonthFile.parse(base ?: "", month, calendar)
        val l = MonthFile.parse(local ?: "", month, calendar)
        val r = MonthFile.parse(remote ?: "", month, calendar)
        return month(b, l, r, calendar).format(calendar)
    }

    /** Multiset difference: the facts of [a] that are not in [b] (counting repeats). */
    private fun minus(a: List<Fact>, b: List<Fact>): List<Fact> {
        val rest = b.toMutableList()
        return a.filter { !rest.remove(it) }
    }

    fun month(base: MonthFile, local: MonthFile, remote: MonthFile, calendar: HamsterCalendar): MonthFile {
        val added = minus(local.facts, base.facts)
        val removed = minus(base.facts, local.facts)
        val result = remote
        for (fact in removed) {
            // an equal fact of the remote file, if it is still there
            result.facts.firstOrNull { it == fact }?.let { stored ->
                result.days.forEach { day -> day.items.removeIf { it === stored } }
            }
        }
        for (fact in added) {
            if (fact in result.facts) continue
            // the same fact, stopped on one side only
            val twin = result.facts.firstOrNull { it.start == fact.start && sameName(it, fact) && (it.end == null) != (fact.end == null) }
            when {
                twin == null -> result.insert(fact, calendar)
                twin.end == null -> result.replace(twin, fact)
                else -> Unit // the remote one is stopped: keep it
            }
        }
        return result
    }

    private fun sameName(a: Fact, b: Fact) =
        a.activity.equals(b.activity, ignoreCase = true) && a.category.equals(b.category, ignoreCase = true)

    fun index(base: String, local: String, remote: String): String {
        val b = ActivityIndex.parse(base)
        val l = ActivityIndex.parse(local)
        val result = ActivityIndex.parse(remote)

        for (category in l.categories) {
            if (b.findCategory(category) == null && result.findCategory(category) == null) result.categories += category
        }
        for (category in b.categories) {
            if (l.findCategory(category) == null) {
                result.findCategory(category)?.let { name ->
                    if (result.activities.none { it.category == name }) result.categories.remove(name)
                }
            }
        }
        fun key(a: ActivityIndex.Activity) = a.name.lowercase() to a.category.lowercase()
        val baseActivities = b.activities.associateBy(::key)
        val localActivities = l.activities.associateBy(::key)
        for ((k, activity) in localActivities) {
            if (baseActivities[k] == activity) continue // unchanged on the phone
            val i = result.activities.indexOfFirst { key(it) == k }
            val category = result.findCategory(activity.category) ?: activity.category
            if (i >= 0) result.activities[i] = activity.copy(category = category) else result.activities += activity.copy(category = category)
        }
        for (k in baseActivities.keys - localActivities.keys) result.activities.removeIf { key(it) == k }

        val baseTags = b.tags.associateBy { it.name }
        val localTags = l.tags.associateBy { it.name }
        for ((name, tag) in localTags) {
            if (baseTags[name] == tag) continue
            val i = result.tags.indexOfFirst { it.name == name }
            if (i >= 0) result.tags[i] = tag else result.tags += tag
        }
        for (name in baseTags.keys - localTags.keys) result.tags.removeIf { it.name == name }
        return result.format()
    }
}
