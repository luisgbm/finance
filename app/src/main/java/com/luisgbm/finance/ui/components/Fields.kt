package com.luisgbm.finance.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Exposure
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DATE_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.US)
private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.US)

private val HEADING_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

fun LocalDateTime.display(): String = format(DATE_TIME_FORMAT)
fun LocalDate.display(): String = format(DATE_FORMAT)

/** For example `Jan 3, 2027`. */
fun LocalDate.displayAsHeading(): String = format(HEADING_FORMAT)

@Composable
fun FormTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    enabled: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    hint: String? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        isError = error != null,
        supportingText = (error ?: hint)?.let { { Text(it) } },
        enabled = enabled,
        singleLine = true,
        trailingIcon = trailing,
        keyboardOptions = keyboardOptions,
        modifier = modifier.fillMaxWidth(),
    )
}

/** An amount that may be negative. Many number keyboards have no minus key, so a button changes the sign. */
@Composable
fun SignedMoneyField(label: String, value: String, onValueChange: (String) -> Unit, error: String? = null) {
    // Tracks the cursor too, so that it keeps its place among the digits when the sign changes.
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val current = if (field.text == value) field else TextFieldValue(value, TextRange(value.length))
    fun change(new: TextFieldValue) {
        field = new
        if (new.text != value) onValueChange(new.text)
    }
    OutlinedTextField(
        value = current,
        onValueChange = ::change,
        label = { Text(label) },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = MoneyKeyboard,
        trailingIcon = {
            IconButton(
                onClick = {
                    val text = if (value.startsWith("-")) value.drop(1) else "-$value"
                    val cursor = current.selection.end + text.length - value.length
                    change(TextFieldValue(text, TextRange(cursor.coerceAtLeast(0))))
                },
            ) { Icon(Icons.Filled.Exposure, contentDescription = "Change sign") }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

val MoneyKeyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal)
val IntegerKeyboard = KeyboardOptions(keyboardType = KeyboardType.Number)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> DropdownField(
    label: String,
    options: List<T>,
    selected: T?,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    enabled: Boolean = true,
    hint: String? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it && enabled },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = selected?.let(optionLabel).orEmpty(),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            isError = error != null,
            supportingText = (error ?: hint)?.let { { Text(it) } },
            enabled = enabled,
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled)
                .fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (options.isEmpty()) {
                DropdownMenuItem(text = { Text("Nothing to select") }, onClick = {}, enabled = false)
            }
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

/** A read-only text field that acts as a button. */
@Composable
private fun PickerField(label: String, value: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interactions = remember { MutableInteractionSource() }
    val currentOnClick by rememberUpdatedState(onClick)
    LaunchedEffect(interactions) {
        interactions.interactions.collect { if (it is PressInteraction.Release) currentOnClick() }
    }
    OutlinedTextField(
        value = value,
        onValueChange = {},
        readOnly = true,
        label = { Text(label) },
        singleLine = true,
        trailingIcon = { Icon(Icons.Filled.DateRange, contentDescription = null) },
        interactionSource = interactions,
        // Accessibility services don't press the field, they ask for its click action.
        modifier = modifier.fillMaxWidth().semantics {
            onClick {
                currentOnClick()
                true
            }
        },
    )
}

@Composable
fun DateField(
    label: String,
    value: LocalDate?,
    onChange: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    isSelectable: (LocalDate) -> Boolean = { true },
) {
    var open by rememberSaveable { mutableStateOf(false) }
    PickerField(label, value?.display().orEmpty(), onClick = { open = true }, modifier)
    if (open) {
        DateDialog(value, isSelectable, confirmLabel = "OK", onDismiss = { open = false }) {
            open = false
            onChange(it)
        }
    }
}

private enum class PickerStep { DATE, TIME }

/** Picks a date and then a time. */
@Composable
fun DateTimeField(
    label: String,
    value: LocalDateTime,
    onChange: (LocalDateTime) -> Unit,
    modifier: Modifier = Modifier,
) {
    var step by rememberSaveable { mutableStateOf<PickerStep?>(null) }
    var pickedDate by rememberSaveable { mutableStateOf(value.toLocalDate()) }
    PickerField(label, value.display(), onClick = { step = PickerStep.DATE }, modifier)
    when (step) {
        PickerStep.DATE -> DateDialog(
            initial = value.toLocalDate(),
            isSelectable = { true },
            confirmLabel = "Next",
            onDismiss = { step = null },
        ) {
            pickedDate = it
            step = PickerStep.TIME
        }
        PickerStep.TIME -> TimeDialog(value.toLocalTime(), onDismiss = { step = null }) {
            step = null
            onChange(pickedDate.atTime(it))
        }
        null -> Unit
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateDialog(
    initial: LocalDate?,
    isSelectable: (LocalDate) -> Boolean,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit,
) {
    // The picker works in UTC midnights, so convert with UTC in both directions.
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial?.atStartOfDay()?.toInstant(ZoneOffset.UTC)?.toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = isSelectable(utcTimeMillis.toUtcDate())
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { state.selectedDateMillis?.let { onConfirm(it.toUtcDate()) } },
                enabled = state.selectedDateMillis != null,
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) {
        DatePicker(state)
    }
}

private fun Long.toUtcDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(initial: LocalTime, onDismiss: () -> Unit, onConfirm: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { TimePicker(state) },
        confirmButton = {
            TextButton(onClick = { onConfirm(LocalTime.of(state.hour, state.minute)) }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
