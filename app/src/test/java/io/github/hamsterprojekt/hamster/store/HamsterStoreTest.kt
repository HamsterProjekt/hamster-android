package io.github.hamsterprojekt.hamster.store

import io.github.hamsterprojekt.hamster.format.Fact
import io.github.hamsterprojekt.hamster.format.HamsterCalendar
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/** The rules of the desktop service, as in hamster/tests/test_markdown_storage.py. */
class HamsterStoreTest {
    private val calendar = HamsterCalendar()
    private var now = LocalDateTime.of(2026, 11, 11, 12, 0)
    private val folder = MemoryFolder()
    private val store = HamsterStore(folder, calendar) { now }
    private val day = LocalDate.of(2026, 11, 11)

    private fun at(h: Int, m: Int = 0) = LocalDateTime.of(2026, 11, 11, h, m)
    private fun fact(text: String) = Fact.parse(text, calendar, day, now)

    @Test
    fun writesTheDesktopFormat() = runBlocking {
        store.add(fact("09:00 - 10:30 coding@work, login bug, #backend #billable"))
        store.add(fact("10:30 - 11:00 email@work"))
        store.add(fact("11:00 meeting@work"))
        assertEquals(
            """
            # 2026-11

            ## 2026-11-11

            - 09:00 - 10:30 coding@work, login bug, #backend #billable
            - 10:30 - 11:00 email@work
            - 11:00 meeting@work

            """.trimIndent(),
            folder.files["2026-11.md"],
        )
        assertEquals(
            "# Activities\n\n## work\n\n- coding\n- email\n- meeting\n\n# Tags\n\n- backend\n- billable\n",
            folder.files["activities.md"],
        )
    }

    @Test
    fun startingStopsTheOngoingFact() = runBlocking {
        store.add(fact("10:00 coding@work"))
        store.add(fact("11:00 email@work"))
        val facts = store.facts(day)
        assertEquals(at(11), facts[0].end)
        assertNull(facts[1].end)
        assertEquals("email", store.ongoing()!!.activity)
    }

    @Test
    fun sameActivityIsNotRestarted() = runBlocking {
        store.add(fact("10:00 coding@work"))
        assertFalse(store.add(fact("11:00 coding@work")))
        assertEquals(1, store.facts(day).size)
    }

    @Test
    fun aFactUnderAMinuteIsDropped() = runBlocking {
        store.add(fact("11:59 coding@work"))
        store.stop(LocalDateTime.of(2026, 11, 11, 11, 59, 30))
        assertEquals(emptyList<Fact>(), store.facts(day))
        assertNull(folder.files["2026-11.md"])
    }

    @Test
    fun aFactInsideAnotherSplitsIt() = runBlocking {
        store.add(fact("09:00 - 12:00 coding@work"))
        store.add(fact("10:00 - 10:30 meeting@work"))
        val facts = store.facts(day).map { "${it.start!!.toLocalTime()}-${it.end!!.toLocalTime()} ${it.activity}" }
        assertEquals(listOf("09:00-10:00 coding", "10:00-10:30 meeting", "10:30-12:00 coding"), facts)
    }

    @Test
    fun overlapsAreTrimmed() = runBlocking {
        store.add(fact("09:00 - 10:00 a"))
        store.add(fact("10:30 - 11:30 b"))
        store.add(fact("09:30 - 11:00 c"))
        val facts = store.facts(day).map { "${it.start!!.toLocalTime()}-${it.end!!.toLocalTime()} ${it.activity}" }
        assertEquals(listOf("09:00-09:30 a", "09:30-11:00 c", "11:00-11:30 b"), facts)
    }

    @Test
    fun startingBeforeALaterFactEndsAtIt() = runBlocking {
        now = at(20)
        store.add(fact("14:00 - 15:00 later"))
        store.add(fact("13:00 earlier"))
        assertEquals(at(14), store.facts(day).first().end)
    }

    @Test
    fun linesThatAreNotFactsAreKept() = runBlocking {
        folder.files["2026-11.md"] = "# 2026-11\n\nMy notes.\n\n## 2026-11-11\n\nA remark.\n- 09:00 - 10:00 coding\n"
        store.add(fact("10:00 - 11:00 email"))
        assertEquals(
            "# 2026-11\n\nMy notes.\n\n## 2026-11-11\n\nA remark.\n- 09:00 - 10:00 coding\n- 10:00 - 11:00 email\n",
            folder.files["2026-11.md"],
        )
    }

    @Test
    fun changesByAnotherProgramAreRead() = runBlocking {
        store.add(fact("09:00 - 10:00 coding"))
        folder.files["2026-11.md"] = "# 2026-11\n\n## 2026-11-11\n\n- 09:00 - 10:00 synced@elsewhere\n"
        assertEquals("synced", store.facts(day).single().activity)
    }

    @Test
    fun afterMidnightBelongsToTheDayBefore() = runBlocking {
        now = LocalDateTime.of(2026, 11, 12, 1, 0)
        store.add(Fact.parse("00:30 late", calendar, day, now))
        assertEquals(LocalDateTime.of(2026, 11, 12, 0, 30), store.facts(day).single().start)
        assertEquals("# 2026-11\n\n## 2026-11-11\n\n- 00:30 late\n", folder.files["2026-11.md"])
    }

    @Test
    fun updateMovesTheFact() = runBlocking {
        store.add(fact("09:00 - 10:00 coding"))
        val old = store.facts(day).single()
        store.update(old, old.copy(start = LocalDateTime.of(2026, 12, 1, 9, 0), end = LocalDateTime.of(2026, 12, 1, 10, 0)))
        assertNull(folder.files["2026-11.md"])
        assertEquals("# 2026-12\n\n## 2026-12-01\n\n- 09:00 - 10:00 coding\n", folder.files["2026-12.md"])
    }

    @Test
    fun unwritableFactsAreRefused() {
        val problem = store.problem(Fact("bad, name", start = at(9)))
        assert(problem != null && "commas" in problem)
    }

    @Test
    fun activitiesOfFactsReadAreIndexed() = runBlocking {
        folder.files["2026-11.md"] = "# 2026-11\n\n## 2026-11-11\n\n- 08:00 - 08:45 email@work, #inbox\n"
        store.add(fact("09:00 - 10:00 review@work"))
        assertEquals("# Activities\n\n## work\n\n- email\n- review\n\n# Tags\n\n- inbox\n", folder.files["activities.md"])
        assertEquals(listOf("review@work", "email@work"), store.activitySuggestions())
    }
}
