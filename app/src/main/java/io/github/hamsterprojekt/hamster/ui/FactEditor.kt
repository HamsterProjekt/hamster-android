package io.github.hamsterprojekt.hamster.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.hamsterprojekt.hamster.format.Fact
import io.github.hamsterprojekt.hamster.format.HamsterCalendar
import io.github.hamsterprojekt.hamster.format.TimeRange
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeParseException

// digits and "." ("9.15" reads as 09:15, as on the desktop)
private val TIME_KEYBOARD = KeyboardOptions(keyboardType = KeyboardType.Decimal)

/** A fact to edit ([fact] null: a new one) on [day]. */
data class EditTarget(val fact: Fact?, val day: LocalDate)

/**
 * Edit a fact: name in the Hamster syntax, description, tags, and times.
 * An empty end keeps the fact ongoing. Times before the day start belong to
 * the next civil date, as on the desktop.
 */
@Composable
fun FactEditor(
    target: EditTarget,
    state: TrackerState,
    onDismiss: () -> Unit,
    onSave: (old: Fact?, new: Fact) -> Unit,
    onDelete: (Fact) -> Unit,
) {
    val calendar = HamsterCalendar(state.settings.dayStart)
    val fact = target.fact
    val day = fact?.day(calendar) ?: target.day
    var name by rememberSaveable { mutableStateOf(fact?.title() ?: "") }
    var description by rememberSaveable { mutableStateOf(fact?.description ?: "") }
    var tags by rememberSaveable { mutableStateOf(fact?.tags?.joinToString(" ") { "#$it" } ?: "") }
    var date by rememberSaveable { mutableStateOf(day.format(TimeRange.DATE_FMT)) }
    var start by rememberSaveable { mutableStateOf(fact?.start?.format(TimeRange.TIME_FMT) ?: "") }
    var end by rememberSaveable { mutableStateOf(fact?.end?.format(TimeRange.TIME_FMT) ?: "") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    fun build(): Fact? {
        val dayValue = try {
            LocalDate.parse(date.trim(), TimeRange.DATE_FMT)
        } catch (e: DateTimeParseException) {
            error = "Date: use YYYY-MM-DD"
            return null
        }
        val startTime = TimeRange.parseTime(start) ?: run {
            error = "Start: use HH:MM"
            return null
        }
        val endTime = if (end.isBlank()) null else TimeRange.parseTime(end) ?: run {
            error = "End: use HH:MM, or leave empty while it goes on"
            return null
        }
        // the name in the Hamster syntax, behind fixed times so that a leading number stays in the name
        val parsed = Fact.parse("00:00 - 00:01 ${name.trim()}", calendar, dayValue, LocalDateTime.now())
        val tagList = Regex("""#?([^\s#,]+)""").findAll(tags).map { it.groupValues[1] }.toList()
        return Fact.of(
            activity = parsed.activity,
            category = parsed.category,
            description = listOf(parsed.description, description.trim()).filter { it.isNotEmpty() }.joinToString("\n"),
            tags = (parsed.tags + tagList).distinct(),
            start = calendar.at(dayValue, startTime),
            end = endTime?.let { calendar.at(dayValue, it) },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (fact == null) "Add activity" else "Edit activity") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("activity@category") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(date, { date = it }, label = { Text("Day") }, singleLine = true, modifier = Modifier.weight(1.4f))
                    OutlinedTextField(start, { start = it }, label = { Text("Start") }, singleLine = true, keyboardOptions = TIME_KEYBOARD, modifier = Modifier.weight(1f))
                    OutlinedTextField(end, { end = it }, label = { Text("End") }, singleLine = true, keyboardOptions = TIME_KEYBOARD, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(tags, { tags = it }, label = { Text("Tags") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(description, { description = it }, label = { Text("Description") }, minLines = 2, modifier = Modifier.fillMaxWidth())
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                error = null
                build()?.let { onSave(fact, it) }
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (fact != null) {
                    TextButton(onClick = { onDelete(fact) }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
