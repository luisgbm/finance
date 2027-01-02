package com.luisgbm.finance.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.luisgbm.finance.ui.theme.LocalFinanceColors

private val ContentWidth = 600.dp

/** Between cards, and between them and the edges of the screen. */
val CardSpacing = 16.dp

/** Shown for a total that needs an exchange rate which has never been looked up. */
const val UNKNOWN_AMOUNT = "—"

data class TabSpec(val label: String, val icon: ImageVector? = null)

/**
 * A screen with the app's colored top bar and, optionally, a small [overline] above
 * the title or [subtitle] below it, and tabs or [belowTitle] beneath the bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinanceScaffold(
    title: String,
    onBack: (() -> Unit)? = null,
    overline: String? = null,
    subtitle: @Composable (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    tabs: List<TabSpec> = emptyList(),
    selectedTab: Int = 0,
    onSelectTab: (Int) -> Unit = {},
    belowTitle: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val colors = LocalFinanceColors.current
    Scaffold(
        // The app-level scaffold already keeps content clear of the bottom of the screen.
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            if (overline != null) Text(overline, style = MaterialTheme.typography.labelMedium)
                            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            subtitle?.invoke()
                        }
                    },
                    navigationIcon = {
                        if (onBack != null) {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        }
                    },
                    actions = actions,
                    windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = colors.appBar,
                        titleContentColor = colors.onAppBar,
                        navigationIconContentColor = colors.onAppBar,
                        actionIconContentColor = colors.onAppBar,
                    ),
                )
                belowTitle()
                if (tabs.isNotEmpty()) {
                    PrimaryTabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = colors.appBar,
                        contentColor = colors.onAppBar,
                        indicator = {
                            TabRowDefaults.SecondaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(selectedTab),
                                color = colors.appBarIndicator,
                            )
                        },
                    ) {
                        tabs.forEachIndexed { index, tab ->
                            Tab(
                                selected = index == selectedTab,
                                onClick = { onSelectTab(index) },
                                text = { Text(tab.label) },
                                icon = tab.icon?.let { { Icon(it, contentDescription = null) } },
                            )
                        }
                    }
                }
            }
        },
        content = content,
    )
}

/** An amount that stands out from the top bar. */
@Composable
fun AmountLabel(
    text: String,
    style: TextStyle = MaterialTheme.typography.labelLarge,
    padding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.background) { Text(text, style = style, maxLines = 1, modifier = Modifier.padding(padding)) }
}

/** Scrolling list content, centered at a readable width on large screens. */
@Composable
fun ScreenList(
    padding: PaddingValues,
    modifier: Modifier = Modifier,
    spacing: Dp = CardSpacing,
    state: LazyListState = rememberLazyListState(),
    extraPadding: Dp = 0.dp,
    content: LazyListScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = modifier.widthIn(max = ContentWidth).fillMaxSize(),
            state = state,
            contentPadding = PaddingValues(horizontal = CardSpacing, vertical = CardSpacing + extraPadding),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}

/** Makes the next layout start at the top when [shown] changes; otherwise what was added above could go unnoticed. */
@Composable
fun ScrollToTopOnChange(state: LazyListState, shown: Any) {
    // Not saved, so that coming back to a screen keeps its position.
    var last by remember { mutableStateOf(shown) }
    SideEffect {
        if (last != shown) {
            last = shown
            state.requestScrollToItem(0)
        }
    }
}

/** Scrolling form content that stays above the keyboard. */
@Composable
fun FormColumn(padding: PaddingValues, content: @Composable ColumnScope.() -> Unit) {
    Box(
        Modifier.fillMaxSize().padding(padding).imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = ContentWidth)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}

/** Heads a group of cards in a list. */
@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().semantics { heading() },
    )
}

@Composable
fun EmptyMessage(text: String) {
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun NavigationRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
) {
    OutlinedCard(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        ListItem(
            headlineContent = { Text(title) },
            supportingContent = subtitle?.let { { Text(it) } },
            leadingContent = icon?.let { { Icon(it, contentDescription = null) } },
            trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        )
    }
}

/** "**Label:** value" lines, as shown on ledger and schedule cards. */
@Composable
fun LabeledLines(lines: List<Pair<String, String>>) {
    Column {
        lines.forEach { (label, value) ->
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("$label: ") }
                    append(value)
                },
            )
        }
    }
}
