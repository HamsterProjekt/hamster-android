package io.github.hamsterprojekt.hamster.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.hamsterprojekt.hamster.HamsterApp
import io.github.hamsterprojekt.hamster.Session
import io.github.hamsterprojekt.hamster.SettingsState
import io.github.hamsterprojekt.hamster.SyncScheduler
import io.github.hamsterprojekt.hamster.format.Fact
import io.github.hamsterprojekt.hamster.storage.Provider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

data class CategoryTotal(val category: String, val duration: Duration)

data class TrackerState(
    val day: LocalDate = LocalDate.now(),
    val today: LocalDate = LocalDate.now(),
    val facts: List<Fact> = emptyList(),
    val ongoing: Fact? = null,
    val totals: List<CategoryTotal> = emptyList(),
    val total: Duration = Duration.ZERO,
    val activities: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val now: LocalDateTime = LocalDateTime.now(),
    val settings: SettingsState = SettingsState(),
    val message: String? = null,
    val loading: Boolean = true,
)

class TrackerViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as HamsterApp).container
    private val _state = MutableStateFlow(TrackerState())
    val state: StateFlow<TrackerState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            container.settings.state.collectLatest { settings ->
                _state.update { it.copy(settings = settings) }
                container.session()
            }
        }
        observeStore()
        viewModelScope.launch {
            // the clock of the elapsed times
            while (true) {
                delay(15_000)
                _state.update { it.copy(now = LocalDateTime.now()) }
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeStore() = viewModelScope.launch {
        container.session.filterNotNull()
            .flatMapLatest { session -> session.store.version.map { session } }
            .collectLatest { load(it) }
    }

    private suspend fun load(session: Session) {
        val store = session.store
        val calendar = store.calendar
        val now = LocalDateTime.now()
        val today = calendar.dayOf(now)
        val day = _state.value.day.takeIf { !_state.value.loading } ?: today
        try {
            val facts = store.facts(day)
            val dayStart = calendar.startOf(day)
            val dayEnd = calendar.endOf(day)
            // time within the day only
            fun within(fact: Fact): Duration {
                val start = maxOf(fact.start!!, dayStart)
                val end = minOf(fact.end ?: now, dayEnd)
                return if (end > start) Duration.between(start, end) else Duration.ZERO
            }
            val totals = facts.groupBy { it.category }
                .map { (category, list) -> CategoryTotal(category, list.fold(Duration.ZERO) { sum, f -> sum + within(f) }) }
                .sortedByDescending { it.duration }
            _state.update {
                it.copy(
                    day = day,
                    today = today,
                    facts = facts,
                    ongoing = store.ongoing(),
                    totals = totals,
                    total = totals.fold(Duration.ZERO) { sum, t -> sum + t.duration },
                    activities = store.activitySuggestions(),
                    tags = store.tagSuggestions(),
                    now = now,
                    loading = false,
                )
            }
        } catch (e: Exception) {
            _state.update { it.copy(message = "Cannot read the files: ${e.message}", loading = false) }
        }
    }

    private fun reload() = viewModelScope.launch { load(container.session()) }

    fun showDay(day: LocalDate) {
        _state.update { it.copy(day = day) }
        reload()
    }

    fun previousDay() = showDay(_state.value.day.minusDays(1))
    fun nextDay() = showDay(_state.value.day.plusDays(1))
    fun goToday() = showDay(_state.value.today)

    fun dismissMessage() = _state.update { it.copy(message = null) }

    private fun change(action: suspend (Session) -> Unit) = viewModelScope.launch {
        try {
            val session = container.session()
            action(session)
            if (session.settings.provider.isCloud) SyncScheduler.syncSoon(getApplication())
        } catch (e: IllegalArgumentException) {
            _state.update { it.copy(message = e.message) }
        } catch (e: Exception) {
            _state.update { it.copy(message = "Not saved: ${e.message}") }
        }
    }

    /** Start tracking what was typed, in the Hamster syntax ("coding@work, notes, #tag", "-10 email"...). */
    fun start(text: String, onDone: () -> Unit = {}) = change { session ->
        val calendar = session.store.calendar
        val now = LocalDateTime.now().withSecond(0).withNano(0)
        var fact = Fact.parse(text, calendar, calendar.dayOf(now), now)
        // no time given: now ("-10 email" is ten minutes ago, read by the parser)
        if (fact.start == null) fact = fact.copy(start = now)
        session.store.problem(fact)?.let { throw IllegalArgumentException(it) }
        session.store.add(fact)
        onDone()
    }

    fun stop() = change { it.store.stop() }

    fun resume(fact: Fact) = change { it.store.resume(fact) }

    fun delete(fact: Fact) = change { it.store.remove(fact) }

    fun save(old: Fact?, new: Fact, onDone: () -> Unit) = change { session ->
        session.store.problem(new)?.let { throw IllegalArgumentException(it) }
        if (old == null) session.store.add(new) else session.store.update(old, new)
        onDone()
    }

    // --- settings ---

    fun switchStorage(provider: Provider, folderUri: String? = null) = viewModelScope.launch {
        try {
            container.switchStorage(provider, folderUri)
        } catch (e: Exception) {
            _state.update { it.copy(message = "Cannot use ${provider.label}: ${e.message}") }
        }
    }

    fun setRemotePath(path: String) = viewModelScope.launch {
        container.switchStorage(_state.value.settings.provider, remotePath = path.trim().trim('/').ifEmpty { SettingsState.DEFAULT_REMOTE_PATH })
    }

    fun setDayStart(minutes: Int) = viewModelScope.launch { container.setDayStart(minutes) }

    fun syncNow() {
        container.settings.let { viewModelScope.launch { it.setSyncStatus("Syncing...") } }
        SyncScheduler.syncSoon(getApplication(), delaySeconds = 0)
    }

    fun refresh() = viewModelScope.launch {
        container.session().store.reload()
        if (_state.value.settings.provider.isCloud) SyncScheduler.syncSoon(getApplication(), delaySeconds = 0)
    }

    fun report(message: String) = _state.update { it.copy(message = message) }
}
