package com.whyuspendmf.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.glance.color.ColorProvider
import com.whyuspendmf.app.core.Palette
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.whyuspendmf.app.MainActivity
import com.whyuspendmf.app.WhyUSpendApp
import com.whyuspendmf.app.data.WidgetData
import com.whyuspendmf.app.ui.money0
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale

/**
 * Home-screen widget: this month's spending, against your total monthly budget, and the top categories.
 * Reads the encrypted database on the phone; nothing leaves it. Amounts can be hidden in Settings.
 */
class SpendWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as WhyUSpendApp
        val loaded: Pair<WidgetData, Boolean>? = withContext(Dispatchers.IO) {
            runCatching { app.repo.widgetData() to (app.repo.setting("widget_amounts") != "off") }.getOrNull()
        }
        provideContent { GlanceTheme { SpendWidgetContent(loaded?.first, loaded?.second ?: true) } }
    }

    companion object {
        /** Redraw every placed widget (after a sync or an edit). */
        suspend fun refresh(context: Context) = SpendWidget().updateAll(context)
    }
}

class SpendWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SpendWidget()
}

@Composable
fun SpendWidgetContent(d: WidgetData?, showAmounts: Boolean) {
    val c = GlanceTheme.colors
    Column(
        GlanceModifier.fillMaxSize().cornerRadius(20.dp).background(c.widgetBackground).padding(14.dp)
            .clickable(actionStartActivity<MainActivity>()),
    ) {
        if (d == null) {
            Text("WhyUSpendMF", style = TextStyle(color = c.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Medium))
            Text("Open the app to load your spending", style = TextStyle(color = c.onSurfaceVariant, fontSize = 12.sp))
            return@Column
        }
        val monthName = d.month.month.getDisplayName(DateTextStyle.FULL, Locale.US)
        fun amt(v: Double) = if (showAmounts) money0(v) else "••••"
        Text("$monthName spending", style = TextStyle(color = c.onSurfaceVariant, fontSize = 12.sp))
        Text(amt(d.spent), style = TextStyle(color = c.onSurface, fontSize = 24.sp, fontWeight = FontWeight.Bold))
        if (d.budget > 0) {
            Spacer(GlanceModifier.height(4.dp))
            LinearProgressIndicator(
                progress = (d.spent / d.budget).toFloat().coerceIn(0f, 1f),
                modifier = GlanceModifier.fillMaxWidth().height(6.dp),
                color = if (d.spent > d.budget) c.error else c.primary,
                backgroundColor = c.secondaryContainer,
            )
            Text("of ${amt(d.budget)} budgeted", style = TextStyle(color = c.onSurfaceVariant, fontSize = 11.sp))
        }
        Spacer(GlanceModifier.height(8.dp))
        if (d.top.isEmpty()) Text("No spending yet this month", style = TextStyle(color = c.onSurfaceVariant, fontSize = 12.sp))
        for ((cat, v) in d.top) {
            Row(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp)) {
                val dot = Color(d.colors[cat] ?: Palette.category(cat, null))
                Text("● ", style = TextStyle(color = ColorProvider(day = dot, night = dot), fontSize = 13.sp))
                Text(cat, modifier = GlanceModifier.defaultWeight(), maxLines = 1, style = TextStyle(color = c.onSurface, fontSize = 13.sp))
                Text(amt(v), style = TextStyle(color = c.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium))
            }
        }
    }
}
