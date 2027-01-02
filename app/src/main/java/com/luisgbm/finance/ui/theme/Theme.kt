package com.luisgbm.finance.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Cards are in the surface color, which sets them slightly apart from the background.

private val LightColors = lightColorScheme(
    primary = Color(0xFF3F51B5),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDEE0FF),
    onPrimaryContainer = Color(0xFF00105C),
    secondary = Color(0xFFC51162),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDEE0FF),
    onSecondaryContainer = Color(0xFF00105C),
    error = Color(0xFFBA1A1A),
    background = Color.White,
    surface = Color(0xFFF3F3FA),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFBAC3FF),
    onPrimary = Color(0xFF08218A),
    primaryContainer = Color(0xFF293CA0),
    onPrimaryContainer = Color(0xFFDEE0FF),
    secondary = Color(0xFFFFB1C8),
    onSecondary = Color(0xFF650033),
    secondaryContainer = Color(0xFF293CA0),
    onSecondaryContainer = Color(0xFFDEE0FF),
    background = Color(0xFF191919),
    surface = Color(0xFF272729),
)

/** Colors with a financial or chart meaning, which Material's color scheme has no slots for. */
@Immutable
data class FinanceColors(
    val appBar: Color,
    val onAppBar: Color,
    val appBarIndicator: Color,
    val incomeText: Color,
    val expenseText: Color,
    val incomeMark: Color,
    val expenseMark: Color,
    val grid: Color,
    /** Fixed order: neighbouring hues were validated as distinguishable with color blindness. */
    val series: List<Color>,
    val otherSeries: Color,
) {
    fun amount(value: Long): Color = if (value >= 0) incomeText else expenseText
}

private val LightFinanceColors = FinanceColors(
    appBar = Color(0xFF3F51B5),
    onAppBar = Color.White,
    appBarIndicator = Color(0xFFFF80AB),
    incomeText = Color(0xFF006C10),
    expenseText = Color(0xFFC62828),
    incomeMark = Color(0xFF008A17),
    expenseMark = Color(0xFFEC4647),
    grid = Color(0xFFE7E7E7),
    series = listOf(
        Color(0xFF257DE0), Color(0xFFF47230), Color(0xFF00B894), Color(0xFFF2A600),
        Color(0xFFEE7FAC), Color(0xFF008A17), Color(0xFF6A4CE2),
    ),
    otherSeries = Color(0xFF8A8A8A),
)

private val DarkFinanceColors = FinanceColors(
    appBar = Color(0xFF293CA0),
    onAppBar = Color.White,
    appBarIndicator = Color(0xFFFF80AB),
    incomeText = Color(0xFF6FD67F),
    expenseText = Color(0xFFFF8A80),
    incomeMark = Color(0xFF35B957),
    expenseMark = Color(0xFFC93A3F),
    grid = Color(0xFF303030),
    series = listOf(
        Color(0xFF338CED), Color(0xFFE76624), Color(0xFF00A888), Color(0xFFD28E05),
        Color(0xFFE24D8B), Color(0xFF0AAC23), Color(0xFF9887EF),
    ),
    otherSeries = Color(0xFF8A8A8A),
)

val LocalFinanceColors = staticCompositionLocalOf { LightFinanceColors }

@Composable
fun FinanceTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalFinanceColors provides if (darkTheme) DarkFinanceColors else LightFinanceColors) {
        MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, content = content)
    }
}
