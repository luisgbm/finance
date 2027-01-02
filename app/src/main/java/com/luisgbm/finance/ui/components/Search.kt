package com.luisgbm.finance.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.luisgbm.finance.domain.EntryFilter
import com.luisgbm.finance.domain.TypeFilter
import com.luisgbm.finance.ui.theme.LocalFinanceColors

/** Goes below a screen's title. While it has the focus and no text, the screen should show [SearchHelp]. */
@Composable
fun EntrySearchBar(filter: EntryFilter, onChange: (EntryFilter) -> Unit, onFocusChange: (Boolean) -> Unit) {
    val focusManager = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val searching = focused || filter.query.isNotEmpty()
    fun cancel() {
        focusManager.clearFocus()
        onChange(filter.copy(query = ""))
    }
    BackHandler(enabled = searching, onBack = ::cancel)

    Box(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(start = 16.dp, end = 16.dp, top = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        TextField(
            value = filter.query,
            onValueChange = { onChange(filter.copy(query = it)) },
            placeholder = { Text("Search") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (searching) TextButton(onClick = ::cancel) { Text("Cancel") }
                    TypeFilterButton(filter.type, onSelect = { onChange(filter.copy(type = it)) })
                }
            },
            singleLine = true,
            shape = CircleShape,
            colors = TextFieldDefaults.colors(
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .onFocusChanged {
                    focused = it.isFocused
                    onFocusChange(it.isFocused)
                },
        )
    }
}

/** Names the chosen type, so that it's clear why entries are missing. */
@Composable
private fun TypeFilterButton(selected: TypeFilter, onSelect: (TypeFilter) -> Unit) {
    val colors = LocalFinanceColors.current
    var open by remember { mutableStateOf(false) }
    Box {
        Surface(onClick = { open = true }, shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.FilterAlt, contentDescription = "Filter by type")
                if (selected != TypeFilter.ALL) {
                    Text(
                        selected.label,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            TypeFilter.entries.forEach { type ->
                DropdownMenuItem(
                    text = {
                        Text(
                            type.label,
                            color = when (type) {
                                TypeFilter.EXPENSES -> colors.expenseText
                                TypeFilter.INCOME -> colors.incomeText
                                TypeFilter.TRANSFERS, TypeFilter.ALL -> Color.Unspecified
                            },
                        )
                    },
                    trailingIcon = if (type == selected) {
                        { Icon(Icons.Filled.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    onClick = {
                        open = false
                        onSelect(type)
                    },
                    modifier = Modifier.semantics { this.selected = type == selected },
                )
            }
        }
    }
}

@Composable
fun SearchHelp(modifier: Modifier = Modifier) {
    Text(
        """
        Type to search descriptions, categories and accounts.

        You can also search by amount:
        > 5   more than 5
        < 100   less than 100
        = 500   exactly 500
        ~ 1000   about 1000, within 10%
        """.trimIndent(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().padding(24.dp),
    )
}
