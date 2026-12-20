package ie.shoonya.yantra.ui.sync

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import ie.shoonya.yantra.ui.components.YantraIcon
import ie.shoonya.yantra.ui.components.YantraIcons
import ie.shoonya.yantra.ui.components.YantraMark
import ie.shoonya.yantra.ui.theme.YantraSpace
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ie.shoonya.yantra.ui.theme.Yantra
import ie.shoonya.yantra.ui.theme.YantraType
import ie.shoonya.yantra.ui.theme.YantraRadius

/** What a setup screen says back, and whether it should be read as a refusal. */
internal data class Said(val ok: Boolean, val message: String, val slug: String? = null)

/**
 * The two small things every setup screen needs: a sentence said back, and a way out to the web.
 *
 * These screens are mostly prose. Half of what they do is explain what is about to happen to
 * somebody's repository, and the other half is repeating what GitHub just said — so the sentence
 * *is* the interface here in a way it is not anywhere else in this app.
 */
@Composable
internal fun Note(text: String, bad: Boolean = false, @Suppress("UNUSED_PARAMETER") good: Boolean = false) {
    val y = Yantra.colors
    // Words on the page, with no pill behind them and no crimson (design-system C3, C6): crimson
    // is priority on a task row and nothing else, and a fill under a sentence is a card. A refusal
    // is said in the full ink, a little heavier, so it still reads first; anything else is quiet.
    Text(
        text,
        color = if (bad) y.textPrimary else y.textSecondary,
        fontSize = YantraType.meta,
        fontWeight = if (bad) FontWeight.W600 else FontWeight.W400,
        lineHeight = 18.sp,
        modifier = Modifier.fillMaxWidth().padding(vertical = YantraSpace.xs),
    )
}

/**
 * A way somewhere else, as a word: the secondary ink, a forward mark after it, and a press the
 * height of a row. It was an underlined accent link about 26dp tall — the accent is the person's
 * effort, not navigation, and a target that small was hard to hit (design-system C6, C15, C22).
 */
@Composable
internal fun Link(label: String, onClick: () -> Unit) {
    val y = Yantra.colors
    Row(
        Modifier
            .heightIn(min = 48.dp)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            color = y.textSecondary,
            fontSize = YantraType.meta,
            fontWeight = FontWeight.W600,
        )
        Spacer(Modifier.width(YantraSpace.xs))
        YantraIcon(YantraMark.Forward, size = YantraIcons.Small, tint = y.textDim)
    }
}
