package ie.shoonya.yantra.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import ie.shoonya.yantra.BuildConfig
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Words drawn in the app's face for widgets — see [WText] for why they are pictures.
 *
 * Each picture is cropped to its ink: as wide as the longest line, as tall as its lines, so the
 * Image that shows it can be sized exactly and laid out like text.
 */
internal object TextPainter {

    private val faces = ConcurrentHashMap<Int, Typeface>()

    fun face(context: Context, font: Int): Typeface = faces.getOrPut(font) {
        runCatching { ResourcesCompat.getFont(context, font) }.getOrNull() ?: Typeface.DEFAULT
    }

    private fun paint(context: Context, sizeSp: Float, weight: WWeight, color: Color) =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = face(context, weight.font)
            textSize = sizeSp * context.resources.displayMetrics.scaledDensity
            this.color = color.toArgb()
            fontFeatureSettings = "tnum"
        }

    /** The text, wrapped to [maxWidthDp] in at most [maxLines] lines, ellipsized after that. */
    fun text(
        context: Context,
        text: String,
        sizeSp: Float,
        weight: WWeight,
        color: Color,
        maxWidthDp: Float,
        maxLines: Int,
    ): Bitmap? {
        if (text.isEmpty() || maxWidthDp <= 0f) return null
        val d = context.resources.displayMetrics.density
        val p = paint(context, sizeSp, weight, color)
        val room = (maxWidthDp * d).toInt().coerceAtLeast(1)
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, p, room)
            .setMaxLines(maxLines.coerceAtLeast(1))
            .setEllipsize(TextUtils.TruncateAt.END)
            .setIncludePad(false)
            .setLineSpacing(0f, 1.12f)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .build()
        var w = 0f
        for (i in 0 until layout.lineCount) w = maxOf(w, layout.getLineWidth(i))
        val bmp = Bitmap.createBitmap(
            w.toInt().coerceIn(1, room) + 2, layout.height.coerceAtLeast(1) + 2, Bitmap.Config.ARGB_8888,
        )
        layout.draw(Canvas(bmp))
        debugDump(context, "text", bmp)
        return bmp
    }

    /** How wide [text] is on one line, in dp — so a line can give its title what the time leaves. */
    fun widthDp(context: Context, text: String, sizeSp: Float, weight: WWeight): Float =
        paint(context, sizeSp, weight, Color.Black).measureText(text) / context.resources.displayMetrics.density

    /** How many lines [text] takes at [maxWidthDp], up to [maxLines] — so rows can be fitted. */
    fun lineCount(context: Context, text: String, sizeSp: Float, weight: WWeight, maxWidthDp: Float, maxLines: Int): Int {
        if (text.isEmpty()) return 1
        val d = context.resources.displayMetrics.density
        val p = paint(context, sizeSp, weight, Color.Black)
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, p, (maxWidthDp * d).toInt().coerceAtLeast(1))
            .setMaxLines(maxLines).setIncludePad(false).build()
        return layout.lineCount.coerceIn(1, maxLines)
    }

    /** One line of W800, tight, with the highlighter band behind its lower half when [wash] is set. */
    fun heading(context: Context, text: String, sizeSp: Float, color: Color, wash: Color?): Bitmap {
        val d = context.resources.displayMetrics.density
        val p = paint(context, sizeSp, WWeight.ExtraBold, color).apply { letterSpacing = -0.025f }
        val fm = p.fontMetrics
        val padX = 3 * d
        val w = p.measureText(text) + padX * 2
        val h = (fm.descent - fm.ascent)
        val bmp = Bitmap.createBitmap(w.toInt() + 1, h.toInt() + 1, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (wash != null) {
            // The band sits on the baseline and rises a little under half the cap height, as the
            // Week page draws it.
            val base = -fm.ascent
            val band = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = wash.toArgb() }
            c.drawRoundRect(RectF(0f, base - h * 0.36f, w, base + fm.descent * 0.55f), 2 * d, 2 * d, band)
        }
        c.drawText(text, padX, -fm.ascent, p)
        debugDump(context, "heading", bmp)
        return bmp
    }

    /**
     * The row's meta line, as the app draws it: the parts that need the reader as square chips
     * (radius 4, padding 6/1, caption W600) first, then the rest as one run of words joined by
     * " · " — the list as a coloured dot and its name in the secondary ink, tags in their soft tint
     * when they carry one, everything else dim. What does not fit is counted as a dim "+N".
     * Null when there is nothing to say: no meta, no line.
     */
    fun meta(
        context: Context,
        parts: List<ie.shoonya.yantra.ui.format.MetaPart>,
        workspaceId: String,
        sizeSp: Float,
        y: ie.shoonya.yantra.ui.theme.YantraColors,
        maxWidthDp: Float,
    ): Bitmap? {
        if (parts.isEmpty() || maxWidthDp <= 0f) return null
        val d = context.resources.displayMetrics.density
        val room = maxWidthDp * d
        val text = paint(context, sizeSp, WWeight.Medium, y.textDim)
        val chipText = paint(context, 11f, WWeight.SemiBold, y.textDim)
        val (chips, words) = parts.partition { it.kind == ie.shoonya.yantra.ui.format.MetaKind.CHIP }
        val padX = 6 * d
        val gap = 6 * d
        val fm = text.fontMetrics
        val h = maxOf(fm.descent - fm.ascent, chipText.fontMetrics.let { it.descent - it.ascent } + 2 * d) + 2 * d

        // Words, as many whole parts as fit after the chips; the rest become "+N".
        fun run(n: Int, hidden: Int): CharSequence {
            val sb = android.text.SpannableStringBuilder()
            words.take(n).forEachIndexed { i, part ->
                if (i > 0) sb.append(" · ")
                if (part.role == ie.shoonya.yantra.ui.format.MetaRole.LIST && part.dot != null) {
                    val s0 = sb.length
                    sb.append("● ")
                    val hue = Color(ie.shoonya.yantra.data.label.LabelPalette.display(part.dot!!, y.isDark))
                    sb.setSpan(android.text.style.ForegroundColorSpan(hue.toArgb()), s0, s0 + 1, 0)
                    sb.setSpan(android.text.style.RelativeSizeSpan(0.75f), s0, s0 + 1, 0)
                }
                val s0 = sb.length
                sb.append(part.text)
                val ink: Color? = when {
                    part.tone == ie.shoonya.yantra.ui.format.MetaTone.LATE -> y.overdue
                    part.tone == ie.shoonya.yantra.ui.format.MetaTone.TODAY -> y.dueText
                    // The list's own colour, softened like a label's; plain when it has none.
                    part.role == ie.shoonya.yantra.ui.format.MetaRole.LIST -> part.colour?.let {
                        val base = Color(ie.shoonya.yantra.data.label.LabelPalette.display(it, y.isDark))
                        androidx.compose.ui.graphics.lerp(base, if (y.isDark) Color.White else Color.Black, if (y.isDark) 0.45f else 0.35f)
                    } ?: y.textSecondary
                    part.role == ie.shoonya.yantra.ui.format.MetaRole.TAG && part.colour != null -> {
                        val base = Color(ie.shoonya.yantra.data.label.LabelPalette.display(part.colour!!, y.isDark))
                        androidx.compose.ui.graphics.lerp(base, if (y.isDark) Color.White else Color.Black, if (y.isDark) 0.45f else 0.35f)
                    }
                    else -> null
                }
                if (ink != null) sb.setSpan(android.text.style.ForegroundColorSpan(ink.toArgb()), s0, sb.length, 0)
            }
            if (hidden > 0) sb.append(if (n > 0) " · +$hidden" else "+$hidden")
            return sb
        }
        val chipW = chips.map { chipText.measureText(it.text) + padX * 2 }
        var x0 = chipW.sum() + gap * chips.size
        var shownWords = words.size
        while (shownWords > 0 && x0 + text.measureText(run(shownWords, words.size - shownWords).toString()) > room) shownWords--
        val tail = run(shownWords, words.size - shownWords)
        val tailW = if (tail.isEmpty()) 0f else text.measureText(tail.toString())
        val w = (if (tail.isEmpty()) x0 - gap else x0 + tailW).coerceIn(1f, room)

        val bmp = Bitmap.createBitmap(w.toInt() + 2, h.toInt() + 1, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        var x = 0f
        chips.forEachIndexed { i, part ->
            val (bg, ink) = when (part.tone) {
                ie.shoonya.yantra.ui.format.MetaTone.LATE -> y.overdueChipBg to y.overdue
                ie.shoonya.yantra.ui.format.MetaTone.TODAY -> y.dueChipBg to y.dueText
                else -> y.neutralChipBg to y.textSecondary
            }
            fill.color = bg.toArgb()
            c.drawRoundRect(RectF(x, 1 * d, x + chipW[i], h - 1 * d), 4 * d, 4 * d, fill)
            chipText.color = ink.toArgb()
            val cfm = chipText.fontMetrics
            c.drawText(part.text, x + padX, h / 2f - (cfm.ascent + cfm.descent) / 2f, chipText)
            x += chipW[i] + gap
        }
        if (tail.isNotEmpty()) {
            val layout = StaticLayout.Builder.obtain(tail, 0, tail.length, text, (room - x).toInt().coerceAtLeast(1))
                .setMaxLines(1).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
            c.save()
            c.translate(x, (h - layout.height) / 2f)
            layout.draw(c)
            c.restore()
        }
        debugDump(context, "meta", bmp)
        return bmp
    }

    /** Debug builds keep the last picture of each kind, for `run-as … cat cache/widget_*.png`. */
    private fun debugDump(context: Context, kind: String, bmp: Bitmap) {
        if (!BuildConfig.DEBUG && BuildConfig.BUILD_TYPE != "fast") return
        runCatching {
            File(context.cacheDir, "widget_$kind.png").outputStream().use {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }
}
