package io.github.hamsterprojekt.hamster.format

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

/**
 * The Kotlin port against what the desktop Python code reads and writes
 * (app/src/test/resources/golden.json, from tools/generate_golden.py).
 */
class FormatParityTest {
    private val golden: JsonObject = Json.parseToJsonElement(
        javaClass.classLoader!!.getResource("golden.json")!!.readText(),
    ).jsonObject
    private val calendar = HamsterCalendar()
    private val day = LocalDate.parse(golden.str("day"))
    private val ref = LocalDateTime.parse(golden.str("ref"))

    private fun JsonObject.str(key: String) = getValue(key).jsonPrimitive.content
    private fun JsonElement.strOrNull() = if (this is JsonNull) null else jsonPrimitive.content

    private fun factOf(json: JsonElement): Fact? {
        if (json is JsonNull) return null
        val o = json.jsonObject
        return Fact(
            activity = o.str("activity"),
            category = o.str("category"),
            description = o.str("description"),
            tags = o.getValue("tags").jsonArray.map { it.jsonPrimitive.content },
            start = o.getValue("start").strOrNull()?.let(LocalDateTime::parse),
            end = o.getValue("end").strOrNull()?.let(LocalDateTime::parse),
        )
    }

    @Test
    fun parsesFactsLikeTheDesktop() {
        for (case in golden.getValue("parsed").jsonArray.map { it.jsonObject }) {
            val input = case.str("input")
            // relative times are read from the clock on the desktop: no value to compare
            if (case.getValue("checkFact").jsonPrimitive.boolean) {
                assertEquals("Fact.parse('$input')", factOf(case.getValue("fact")), Fact.parse(input, calendar, day, ref))
            }
            if (case.getValue("checkItem").jsonPrimitive.boolean) {
                assertEquals("parse_item('$input')", factOf(case.getValue("item")), MonthFile.parseItem(listOf("- $input"), day, calendar))
            }
        }
    }

    @Test
    fun writesFactsLikeTheDesktop() {
        for (case in golden.getValue("formatted").jsonArray.map { it.jsonObject }) {
            val fact = factOf(case.getValue("fact"))!!
            val factDay = LocalDate.parse(case.str("day"))
            val expected = case.getValue("lines").let { if (it is JsonNull) null else it.jsonArray.map { l -> l.jsonPrimitive.content } }
            val actual = try {
                MonthFile.formatItem(fact, factDay, calendar)
            } catch (e: MonthFile.Companion.UnwritableFact) {
                null
            }
            assertEquals("format_item($fact)", expected, actual)
        }
    }

    @Test
    fun readsAndWritesMonthsLikeTheDesktop() {
        for (case in golden.getValue("months").jsonArray.map { it.jsonObject }) {
            val month = MonthFile.parse(case.str("input"), YearMonth.of(2026, 11), calendar)
            val expectedFacts = case.getValue("facts").jsonArray.map { factOf(it) }
            assertEquals(expectedFacts, month.facts)
            assertEquals(case.getValue("output").strOrNull(), month.format(calendar))
        }
    }

    @Test
    fun readsAndWritesActivitiesLikeTheDesktop() {
        for (case in golden.getValue("indexes").jsonArray.map { it.jsonObject }) {
            assertEquals(case.str("output"), ActivityIndex.parse(case.str("input")).format())
        }
    }

    @Test
    fun emptyMonthHasNoFile() {
        assertNull(MonthFile(YearMonth.of(2026, 11)).format(calendar))
    }
}
