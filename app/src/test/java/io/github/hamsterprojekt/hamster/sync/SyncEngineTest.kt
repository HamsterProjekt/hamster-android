package io.github.hamsterprojekt.hamster.sync

import io.github.hamsterprojekt.hamster.format.Fact
import io.github.hamsterprojekt.hamster.format.HamsterCalendar
import io.github.hamsterprojekt.hamster.storage.Provider
import io.github.hamsterprojekt.hamster.storage.RemoteEntry
import io.github.hamsterprojekt.hamster.storage.RemoteFile
import io.github.hamsterprojekt.hamster.storage.RemoteFolder
import io.github.hamsterprojekt.hamster.storage.WriteResult
import io.github.hamsterprojekt.hamster.store.HamsterStore
import io.github.hamsterprojekt.hamster.store.MemoryFolder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class FakeRemote : RemoteFolder {
    override val provider = Provider.DROPBOX
    val files = mutableMapOf<String, RemoteFile>()
    private var counter = 0

    fun put(name: String, text: String) {
        files[name] = RemoteFile(text, "r${++counter}")
    }

    override suspend fun list() = files.map { (name, file) -> RemoteEntry(name, file.revision) }
    override suspend fun download(name: String) = files[name]
    override suspend fun upload(name: String, text: String, expectedRevision: String?): WriteResult {
        if (files[name]?.revision != expectedRevision) return WriteResult.Conflict
        put(name, text)
        return WriteResult.Written(files.getValue(name).revision)
    }
    override suspend fun delete(name: String, expectedRevision: String): WriteResult {
        if (files[name]?.revision != expectedRevision) return WriteResult.Conflict
        files.remove(name)
        return WriteResult.Written("")
    }
}

class MemoryBase : SyncEngine.BaseStore {
    val bases = mutableMapOf<String, SyncEngine.Base>()
    override fun get(name: String) = bases[name]
    override fun put(name: String, base: SyncEngine.Base?) {
        if (base == null) bases.remove(name) else bases[name] = base
    }
    override fun names() = bases.keys.toSet()
}

class SyncEngineTest {
    private val calendar = HamsterCalendar()
    private val now = LocalDateTime.of(2026, 11, 11, 12, 0)
    private val day = LocalDate.of(2026, 11, 11)
    private val local = MemoryFolder()
    private val remote = FakeRemote()
    private val store = HamsterStore(local, calendar) { now }
    private val engine = SyncEngine(store, local, remote, MemoryBase(), calendar)

    private fun fact(text: String) = Fact.parse(text, calendar, day, now)

    @Test
    fun copiesBothWays() = runBlocking {
        remote.put("2026-10.md", "# 2026-10\n\n## 2026-10-01\n\n- 09:00 - 10:00 desktop\n")
        store.add(fact("09:00 - 10:00 phone"))
        engine.sync()
        assertEquals(remote.files["2026-10.md"]!!.text, local.files["2026-10.md"])
        assertEquals(local.files["2026-11.md"], remote.files["2026-11.md"]!!.text)
        assertEquals("desktop", store.facts(LocalDate.of(2026, 10, 1)).single().activity)
    }

    @Test
    fun mergesFactsAddedOnBothSides() = runBlocking {
        store.add(fact("08:00 - 09:00 first"))
        engine.sync()
        // the desktop adds one, the phone another
        remote.put("2026-11.md", remote.files["2026-11.md"]!!.text + "- 09:00 - 10:00 desktop\n")
        store.add(fact("10:00 - 11:00 phone"))
        engine.sync()
        val expected = "# 2026-11\n\n## 2026-11-11\n\n- 08:00 - 09:00 first\n- 09:00 - 10:00 desktop\n- 10:00 - 11:00 phone\n"
        assertEquals(expected, local.files["2026-11.md"])
        assertEquals(expected, remote.files["2026-11.md"]!!.text)
    }

    @Test
    fun aDeletionOnThePhoneIsKept() = runBlocking {
        store.add(fact("08:00 - 09:00 first"))
        store.add(fact("09:00 - 10:00 second"))
        engine.sync()
        remote.put("2026-11.md", remote.files["2026-11.md"]!!.text + "- 10:00 - 11:00 desktop\n")
        store.remove(store.facts(day).first())
        engine.sync()
        assertEquals(listOf("second", "desktop"), store.facts(day).map { it.activity })
        assertEquals(local.files["2026-11.md"], remote.files["2026-11.md"]!!.text)
    }

    @Test
    fun aFactStoppedOnOneSideStaysStopped() = runBlocking {
        store.add(fact("11:00 meeting"))
        engine.sync()
        // stopped on the desktop at 11:30; meanwhile the phone adds an unrelated fact
        remote.put("2026-11.md", "# 2026-11\n\n## 2026-11-11\n\n- 11:00 - 11:30 meeting\n")
        store.add(fact("08:00 - 09:00 early"))
        engine.sync()
        assertEquals(
            "# 2026-11\n\n## 2026-11-11\n\n- 08:00 - 09:00 early\n- 11:00 - 11:30 meeting\n",
            remote.files["2026-11.md"]!!.text,
        )
    }

    @Test
    fun activitiesAreMerged() {
        val base = "# Activities\n\n## work\n\n- coding\n\n# Tags\n"
        val local = "# Activities\n\n## work\n\n- coding\n- email\n\n# Tags\n\n- phone\n"
        val remote = "# Activities\n\n## home\n\n- cooking\n\n## work\n\n- ~~coding~~\n\n# Tags\n"
        assertEquals(
            "# Activities\n\n## home\n\n- cooking\n\n## work\n\n- ~~coding~~\n- email\n\n# Tags\n\n- phone\n",
            Merge.index(base, local, remote),
        )
    }
}
