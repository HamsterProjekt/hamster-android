package io.github.hamsterprojekt.hamster.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import io.github.hamsterprojekt.hamster.format.Fact
import java.time.Duration
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val TIME = DateTimeFormatter.ofPattern("HH:mm")

fun Duration.hoursMinutes(): String {
    val minutes = toMinutes().coerceAtLeast(0)
    return if (minutes >= 60) "%dh %02dmin".format(minutes / 60, minutes % 60) else "${minutes}min"
}

fun Fact.title(): String = if (category.isEmpty()) activity else "$activity@$category"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackerScreen(
    state: TrackerState,
    viewModel: TrackerViewModel,
    onOpenSettings: () -> Unit,
) {
    var editing by remember { mutableStateOf<EditTarget?>(null) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.dismissMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(dayTitle(state.day, state.today)) },
                navigationIcon = {
                    IconButton(onClick = viewModel::previousDay) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous day")
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::nextDay, enabled = state.day < state.today) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next day")
                    }
                    if (state.day != state.today) TextButton(onClick = viewModel::goToday) { Text("Today") }
                    IconButton(onClick = { viewModel.refresh() }) { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, contentDescription = "Settings") }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { editing = EditTarget(null, state.day) }) {
                Icon(Icons.Default.Add, contentDescription = "Add an earlier activity")
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.day == state.today) {
                item { StartCard(state, viewModel) }
            }
            if (state.facts.isEmpty() && !state.loading) {
                item {
                    Text(
                        "Nothing tracked on this day.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(state.facts) { fact ->
                FactRow(
                    fact = fact,
                    state = state,
                    onEdit = { editing = EditTarget(fact, state.day) },
                    onResume = { viewModel.resume(fact) },
                )
            }
            if (state.totals.isNotEmpty()) item { TotalsCard(state) }
            if (state.settings.syncStatus.isNotEmpty()) {
                item {
                    Text(
                        state.settings.syncStatus,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    editing?.let { target ->
        FactEditor(
            target = target,
            state = state,
            onDismiss = { editing = null },
            onSave = { old, new -> viewModel.save(old, new) { editing = null } },
            onDelete = { fact ->
                viewModel.delete(fact)
                editing = null
            },
        )
    }
}

private fun dayTitle(day: LocalDate, today: LocalDate): String = when (day) {
    today -> "Today"
    today.minusDays(1) -> "Yesterday"
    else -> day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StartCard(state: TrackerState, viewModel: TrackerViewModel) {
    var text by rememberSaveable { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    val suggestions = remember(text, state.activities, state.tags) { suggestions(text, state.activities, state.tags) }
    val start = {
        if (text.isNotBlank()) {
            expanded = false
            viewModel.start(text) { text = "" }
        }
    }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            state.ongoing?.let { fact ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(fact.title(), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "since ${fact.start!!.format(TIME)} · ${fact.duration(state.now).hoursMinutes()}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    FilledTonalButton(onClick = viewModel::stop) { Text("Stop") }
                }
            } ?: Text("No activity", style = MaterialTheme.typography.titleMedium)

            Box {
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        expanded = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("activity@category, description, #tag") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { start() }),
                    trailingIcon = {
                        IconButton(onClick = start, enabled = text.isNotBlank()) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Start")
                        }
                    },
                )
                // not focusable, so that typing goes on while the suggestions show
                DropdownMenu(
                    expanded = expanded && suggestions.isNotEmpty(),
                    onDismissRequest = { expanded = false },
                    properties = PopupProperties(focusable = false),
                ) {
                    suggestions.forEach { suggestion ->
                        DropdownMenuItem(
                            text = { Text(suggestion) },
                            onClick = {
                                text = suggestion
                                expanded = false
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Completions of the word being typed: a tag after "#", otherwise an
 * activity for the part before the first comma (times typed first are kept).
 */
internal fun suggestions(text: String, activities: List<String>, tags: List<String>): List<String> {
    if (text.isBlank()) return activities.take(8)
    val hash = text.lastIndexOf('#')
    if (hash >= 0 && text.indexOf(' ', hash) < 0) {
        val prefix = text.substring(hash + 1)
        return tags.filter { it.startsWith(prefix, ignoreCase = true) && it != prefix }
            .take(8).map { text.substring(0, hash + 1) + it }
    }
    if (',' in text) return emptyList()
    // keep leading times ("9:00 - 10:00 ", "-10 ") and complete the rest
    val lead = Regex("""^((?:\S*\d\S*\s+)*)""").find(text)?.value ?: ""
    val typed = text.substring(lead.length)
    if (typed.isEmpty()) return emptyList()
    return activities.filter { it.contains(typed, ignoreCase = true) && !it.equals(typed, ignoreCase = true) }
        .take(8).map { lead + it }
}

@Composable
private fun FactRow(fact: Fact, state: TrackerState, onEdit: () -> Unit, onResume: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onEdit)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                fact.start!!.format(TIME) + "\n" + (fact.end?.format(TIME) ?: "…"),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(fact.title(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val details = listOfNotNull(
                    fact.description.takeIf { it.isNotEmpty() }?.lineSequence()?.first(),
                    fact.tags.takeIf { it.isNotEmpty() }?.joinToString(" ") { "#$it" },
                ).joinToString(" · ")
                if (details.isNotEmpty()) {
                    Text(details, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(
                fact.duration(state.now).hoursMinutes(),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (fact.end == null) FontWeight.Bold else null,
            )
            if (fact.end != null && state.day == state.today) {
                IconButton(onClick = onResume) { Icon(Icons.Default.PlayArrow, contentDescription = "Continue") }
            }
        }
    }
}

@Composable
private fun TotalsCard(state: TrackerState) {
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (total in state.totals) {
                Row {
                    Text(total.category.ifEmpty { "Unsorted" }, Modifier.weight(1f))
                    Text(total.duration.hoursMinutes())
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            Row {
                Text("Total", Modifier.weight(1f), fontWeight = FontWeight.Bold)
                Text(state.total.hoursMinutes(), fontWeight = FontWeight.Bold)
            }
        }
    }
}
