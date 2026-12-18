package com.whyuspendmf.app.ui

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.whyuspendmf.app.core.Palette
import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.whyuspendmf.app.data.MonthFlow
import java.text.NumberFormat
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

val Positive = Color(0xFF2E7D32)
val Negative = Color(0xFFC62828)

// Bottom bar: dark purple in both themes.
val NavPurpleTop = Color(0xFF3A2266)
val NavPurpleBottom = Color(0xFF22123F)
val NavPurpleIndicator = Color(0xFF6B4FB8)
val NavLavender = Color(0xFFC8BBEA)

@Composable
fun WhyUSpendTheme(mode: String = "system", content: @Composable () -> Unit) {
    val dark = when (mode) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }
    val ctx = LocalContext.current
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        // Status and navigation bar icons follow the app's theme, not the phone's.
        val window = generateSequence(view.context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()?.window
        if (window != null) WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = false   // the bottom bar is dark purple in both themes
        }
    }
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

// --- Formatting ---------------------------------------------------------------------------
private val usd: NumberFormat = NumberFormat.getCurrencyInstance(Locale.US)
private val usd0: NumberFormat = NumberFormat.getCurrencyInstance(Locale.US).apply { maximumFractionDigits = 0 }
private val dayFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
private val monthFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)
private val monShort: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM", Locale.US)

fun money(v: Double?): String = if (v == null || v.isNaN()) "—" else usd.format(v)
fun money0(v: Double?): String = if (v == null || v.isNaN()) "—" else usd0.format(v)
fun shortDate(iso: String?): String = iso?.let { runCatching { LocalDate.parse(it.take(10)).format(dayFmt) }.getOrDefault(it) } ?: ""
fun monthTitle(m: YearMonth): String = m.format(monthFmt)
fun monthShort(m: String): String = runCatching { YearMonth.parse(m).format(monShort) }.getOrDefault(m)
fun daysUntil(iso: String?): Long? = iso?.let { runCatching { ChronoUnit.DAYS.between(LocalDate.now(), LocalDate.parse(it.take(10))) }.getOrNull() }
fun maskOf(m: String?): String = if (m.isNullOrBlank()) "" else " ··$m"
fun ago(iso: String?): String {
    val t = iso?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return "never"
    val min = Duration.between(t, Instant.now()).toMinutes()
    return when {
        min < 1 -> "just now"
        min < 60 -> "$min min ago"
        min < 48 * 60 -> "${min / 60} h ago"
        else -> "${min / (24 * 60)} days ago"
    }
}

// --- Building blocks ----------------------------------------------------------------------
@Composable
fun SectionHeader(title: String, trailing: String = "", dot: Color? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (dot != null) { ColorDot(dot, 12.dp); Box(Modifier.width(8.dp)) }
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (trailing.isNotEmpty()) Text(trailing, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun Banner(text: String, warning: Boolean = false, onClick: (() -> Unit)? = null) {
    val colors = CardDefaults.cardColors(
        containerColor = if (warning) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer)
    val m = Modifier.fillMaxWidth()
    Card(if (onClick != null) m.clickable(onClick = onClick) else m, colors = colors) {
        Text(text, Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun Labeled(label: String, value: String, color: Color = Color.Unspecified) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, color = color)
    }
}

/** Spent vs budget bar; turns red past 100 %. */
@Composable
fun BudgetBar(spent: Double, budget: Double, color: Color? = null) {
    val frac = if (budget <= 0) (if (spent > 0) 1f else 0f) else (spent / budget).toFloat()
    LinearProgressIndicator(
        progress = { frac.coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(6.dp),
        color = if (frac > 1f) Negative else color ?: MaterialTheme.colorScheme.primary,
    )
}

@Composable
fun HBar(label: String, value: Double, max: Double, valueText: String = money0(value), color: Color? = null) {
    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (color != null) { ColorDot(color); Box(Modifier.width(8.dp)) }
            Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            Text(valueText, style = MaterialTheme.typography.bodyMedium)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))) {
            Box(Modifier.fillMaxWidth(if (max <= 0) 0f else (value / max).toFloat().coerceIn(0f, 1f)).fillMaxHeight()
                .background(color ?: MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp)))
        }
    }
}

// --- Colors for categories and accounts ---------------------------------------------------------------
fun argb(v: Long): Color = Color(v)

/** Color of a category by name: your choice, its built-in color, or one derived from the name. */
fun UiState.categoryColor(name: String?): Color =
    argb(categories.firstOrNull { it.name == name }?.color ?: Palette.category(name, null))

/** "Nickname", or "Institution · name" when you haven't set one. */
fun UiState.accountTitle(id: String, name: String, institution: String?): String {
    val nick = accounts.firstOrNull { it.id == id }?.nickname?.trim()?.takeIf { it.isNotEmpty() }
    return nick ?: listOfNotNull(institution?.takeIf { it.isNotBlank() }, name).joinToString(" · ")
}

/** Color of an account (cards included) by id. */
fun UiState.accountColor(id: String): Color = argb(accounts.firstOrNull { it.id == id }?.color ?: Palette.account(id, null))

@Composable
fun ColorDot(color: Color, size: Dp = 10.dp) {
    Box(Modifier.size(size).background(color, CircleShape))
}

/** Filled circle with the first letter of the name: tells cards and accounts apart at a glance. */
@Composable
fun AccountBadge(name: String, color: Color, size: Dp = 36.dp) {
    val letter = name.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "•"
    val dark = Palette.darkText(colorToArgb(color))
    Box(Modifier.size(size).background(color, CircleShape), contentAlignment = Alignment.Center) {
        Text(letter, color = if (dark) Color.Black else Color.White, fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.45f).sp)
    }
}

internal fun colorToArgb(c: Color): Long {
    fun ch(f: Float) = (f.coerceIn(0f, 1f) * 255f + 0.5f).toLong()
    return (0xFFL shl 24) or (ch(c.red) shl 16) or (ch(c.green) shl 8) or ch(c.blue)
}

/** Category name on a soft tint of its color, with a dot. */
@Composable
fun CategoryChip(name: String, color: Color, onClick: (() -> Unit)? = null) {
    val m = Modifier.background(color.copy(alpha = 0.16f), RoundedCornerShape(8.dp))
    Row((if (onClick != null) m.clickable(onClick = onClick) else m).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        ColorDot(color, 8.dp)
        Box(Modifier.width(6.dp))
        Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Grid of swatches plus "Automatic". onPick(null) = automatic. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPickerDialog(title: String, current: Long?, onDismiss: () -> Unit, onPick: (Long?) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (sw in Palette.SWATCHES) {
                    val selected = current == sw.argb
                    Box(
                        Modifier.size(40.dp)
                            .border(if (selected) 3.dp else 0.dp, if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                            .padding(if (selected) 5.dp else 0.dp)
                            .background(argb(sw.argb), CircleShape)
                            .clickable { onPick(sw.argb) }
                            .semantics { contentDescription = sw.name + if (selected) ", selected" else "" },
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(null) }) { Text("Automatic") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Simple line chart (net worth). */
@Composable
fun LineChart(values: List<Double>, modifier: Modifier = Modifier) {
    if (values.size < 2) return
    val color = MaterialTheme.colorScheme.primary
    val lo = values.min()
    val hi = values.max()
    val span = (hi - lo).takeIf { it > 0 } ?: 1.0
    Canvas(modifier.fillMaxWidth().height(120.dp)) {
        val stepX = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { i, v ->
            val p = Offset(i * stepX, size.height - ((v - lo) / span * size.height).toFloat())
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        drawPath(path, color, style = Stroke(width = 4f))
    }
}

/** Income (green) vs spending (red) per month. */
@Composable
fun CashFlowBars(flows: List<MonthFlow>) {
    val max = flows.maxOfOrNull { maxOf(it.income, it.spending) }?.takeIf { it > 0 } ?: 1.0
    Row(Modifier.fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
        for (f in flows) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.height(120.dp), verticalAlignment = Alignment.Bottom) {
                    Box(Modifier.width(7.dp).height((120 * f.income / max).coerceAtLeast(0.0).dp).background(Positive))
                    Box(Modifier.width(7.dp).height((120 * f.spending / max).coerceAtLeast(0.0).dp).background(Negative))
                }
                Text(monthShort(f.month).take(1), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
