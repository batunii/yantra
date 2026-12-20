package ie.shoonya.yantra.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.layout.wrapContentWidth
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import ie.shoonya.yantra.R
import ie.shoonya.yantra.ui.theme.YantraType

/**
 * Capture from the home screen. Three shapes, one act — every one opens [QuickAddActivity]:
 *
 * - **a circle** (one cell): the add mark on the accent, nothing else fits;
 * - **a pill** (2 cells): the mark and "New task", solid accent, the app's add key;
 * - **a field** (3+ cells): a capsule on the floating surface reading "Add a task…" with the round
 *   accent key at its end, so it looks like what it does — a place to type.
 *
 * Everything is a capsule: the whole widget is a key (design-system C26).
 */
class QuickAddWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(DpSize(60.dp, 40.dp), DpSize(110.dp, 40.dp), DpSize(200.dp, 40.dp))
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            YantraWidgetTheme(context) { QuickAddContent() }
        }
    }
}

@Composable
private fun QuickAddContent() {
    val context = LocalContext.current
    val palette = LocalWidgetPalette.current
    val width = LocalSize.current.width
    val tap = actionStartActivity(WidgetIntents.intent(context, WidgetIntents.Target.QuickAdd(null, false, 0)))
    when {
        width >= 200.dp -> Row(
            modifier = GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .background(palette.ground())
                .cornerRadius(KEY_RADIUS)
                .clickable(tap)
                .padding(start = 18.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WText("Add a task…", WidgetType.row, WWeight.Medium, modifier = GlanceModifier.defaultWeight(), pick = { it.textDim })
            KeyBox(size = WidgetSpace.key, onClick = tap, solid = true) {
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_add),
                    contentDescription = "New task",
                    colorFilter = ColorFilter.tint(palette.onAccent),
                    modifier = GlanceModifier.size(18.dp),
                )
            }
        }
        else -> {
            // Named only when the mark stands alone; beside the word it would be read out twice.
            val iconOnly = width < 100.dp
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .appWidgetBackground()
                    .background(palette.accent)
                    .cornerRadius(KEY_RADIUS)
                    .clickable(tap),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_add),
                        contentDescription = if (iconOnly) "New task" else null,
                        colorFilter = ColorFilter.tint(palette.onAccent),
                        modifier = GlanceModifier.size(if (iconOnly) 22.dp else 17.dp),
                    )
                    if (!iconOnly) {
                        Spacer(GlanceModifier.width(8.dp))
                        WText("New task", WidgetType.row, WWeight.Bold, modifier = GlanceModifier.wrapContentWidth(), pick = { it.onAccent })
                    }
                }
            }
        }
    }
}

class QuickAddWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickAddWidget()
}
