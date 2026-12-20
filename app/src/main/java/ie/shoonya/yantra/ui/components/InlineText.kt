package ie.shoonya.yantra.ui.components

import androidx.compose.runtime.compositionLocalOf
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import ie.shoonya.yantra.data.format.Links
import ie.shoonya.yantra.data.format.PageCodec
import ie.shoonya.yantra.data.format.Markdown

/**
 * How a block's stored string becomes something to look at.
 *
 * Two constructs live in that string — emphasis (`**bold**`) and links (`[[Call Bob|^9f1e…]]`) —
 * and they are rendered by one file because they are answered by one question: *is there a caret in
 * this text right now?*
 *
 * ## The rule, and where it comes from
 *
 **Markers show only at the caret.** In a field, every emphasis and mark marker (`*`, `**`, `` ` ``,
 * `==`, `<u>…</u>`) is hidden and its formatting drawn — except the markers of the run the caret is
 * in or touching at either edge, which show, dimmed by [markdownSpans]. Live preview, the way
 * Obsidian does it. Off the caret a block reads like the finished page; at the caret you can see
 * exactly what you are editing.
 *
 * This replaced "markers stay put and are merely dimmed", which kept the shown string as long as the
 * stored one so [OffsetMapping.Identity] held by construction. The user found `==` and `<u>` too
 * loud to leave on every line. The cost is a hand-written mapping ([HideMapping]), and it is safe for
 * one reason: **a caret can never sit beside a hidden marker.** Touching a run is what reveals it, so
 * whatever offset a tap or an arrow key maps back to, the run it lands on is shown on the next
 * frame — the caret is never inside something invisible, and Backspace always eats a character the
 * person can see. The stored text is never stripped; only the drawing is.
 *
 * Which side of a hidden marker a tap lands on is settled once: just after the previous visible
 * character. Tapping after a bold word puts the caret inside the bold, so typing carries it on — the
 * way every editor carries the style of the character before the caret.
 *
 * A link cannot take that deal. Its markers are a UUID, and a paragraph reading
 * `See [[Call Bob|^9f1e2c3d-4a5b-6c7d-8e9f-0a1b2c3d4e5f]] before Friday` is not a document anyone
 * would keep writing in. **A link always collapses**, in a read-only row and under a live caret
 * alike, so what is on screen is a name and the id is never seen.
 *
 * That is only safe because of what a link *is* here, and three things have to hold together:
 *
 *  - **The offset table is exact.** [Links.collapse] reports where every original offset landed and
 *    [Links.inverse] walks it back; both directions are tested over every offset of a string.
 *    Nothing is approximated, so the caret is where the arithmetic says it is.
 *  - **A tap on a link follows it** ([followLinks]) rather than taking the caret. So the ordinary
 *    way of reaching the middle of a word cannot reach the middle of a link, and the offsets a
 *    caret can hold are the ones outside it, where the mapping is the identity plus a constant.
 *  - **Backspace over a link removes the whole link.** A collapsed run cannot be dismantled one
 *    invisible character at a time, which is the failure this design would otherwise have: five
 *    presses that change nothing on screen and then a broken `[[Call Bob|^9f1e` left in the file.
 *
 * The one way in that remains is an arrow key walking into a collapsed run, where the drawn caret
 * stops moving for as many presses as the hidden text is long. It is a real edge and it is left
 * alone: it needs a keyboard, and the alternative — showing the UUID to everyone, always — is worse
 * for every other case.
 *
 * ## Task titles
 *
 * A title is deliberately literal — it appears in widgets and notifications that cannot style
 * anything, so emphasis in one is dropped or shown raw and therefore means two different things in
 * two places. A link is the one exception, and it earns it by having a defined plain-text reading:
 * [Links.plain] reduces it to the words, everywhere, deterministically. Those surfaces show "Call
 * Bob", not brackets, and not nothing.
 */

/**
 * What a `[[…|^id]]` on this screen points at, by id, or null when nothing here knows.
 *
 * A composition local because the answer belongs to the *screen* — the node page has resolved every
 * id its blocks mention and the shared row composable has not — while the question is asked deep
 * inside a text field's transformation. Threading it down would mean a parameter on every row
 * composable between the two, most of which have no idea what a link is.
 *
 * The default resolves nothing, which is the correct behaviour and not a degraded one: a link then
 * renders the label stored in the file, which is exactly what that label is for.
 */
val LocalLinkResolver = compositionLocalOf<(String) -> String?> { { null } }

/**
 * What tapping a link does, or null where tapping it should do nothing.
 *
 * Navigation is a property of the screen too — a row composable is shared between the node page and
 * a smart list and has no navigator of its own — and it is separate from [LocalLinkResolver]
 * because the two are not the same permission. A row can know what a link is called without being
 * somewhere it makes sense to travel from.
 */
val LocalLinkOpener = compositionLocalOf<((String) -> Unit)?> { null }

/** Where the styling decisions live, so a row does not have to know the theme's field names. */
data class InlineStyle(
    /** Emphasis markers and the bracket furniture of a raw link. */
    val marker: Color,
    /** A link that resolves to something. */
    val link: Color,
    /** A link whose target is gone, or in a workspace this device has not added. */
    val brokenLink: Color,
    /**
     * The trailing tokens on a task line — `@sai`, `#bug`, `!high`, `due:…` — which the format
     * reads as fields and takes out of the title.
     *
     * Null leaves them plain, which is right for a surface that is only reading: a task drawn in a
     * list has already had its tokens parsed away and never shows them. It matters in a *field*,
     * where the characters are still there and the person needs to know what became of them.
     */
    val token: Color? = null,
)

/**
 * [text] rendered for reading: links collapsed to titles and clickable, emphasis applied and its
 * markers taken out.
 *
 * [resolve] answers "what is this id called now". Returning null falls back to the label stored in
 * the file, drawn in [InlineStyle.brokenLink] — the link still says what it meant, it just cannot
 * prove it. That is the honest rendering of a task in a repository you have not cloned, which is a
 * normal state and not an error.
 *
 * [onOpen] is null on surfaces where following a link makes no sense; the text then still collapses
 * and still tints, it just does not respond.
 */
fun inlineAnnotated(
    text: String,
    style: InlineStyle,
    resolve: (String) -> String? = { null },
    emphasis: Boolean = true,
    onOpen: ((String) -> Unit)? = null,
): AnnotatedString {
    val collapsed = Links.collapse(text, resolve)
    val body = collapsed.text
    val stripped = if (emphasis) stripEmphasis(body) else Pair(AnnotatedString(body), IntArray(body.length + 1) { it })
    val (base, map) = stripped

    return buildAnnotatedString {
        append(base)
        collapsed.shown.forEach { link ->
            val from = map[link.range.first]
            val to = map[link.range.last + 1]
            if (to <= from) return@forEach
            val colour = if (link.resolved) style.link else style.brokenLink
            addStyle(SpanStyle(color = colour, fontWeight = FontWeight.W600), from, to)
            if (onOpen != null) {
                addLink(
                    LinkAnnotation.Clickable(
                        tag = link.targetId,
                        styles = TextLinkStyles(SpanStyle(color = colour, fontWeight = FontWeight.W600)),
                    ) { onOpen(link.targetId) },
                    from,
                    to,
                )
            } else if (!link.resolved) {
                addStyle(SpanStyle(textDecoration = TextDecoration.Underline), from, to)
            }
        }
    }
}

/**
 * The same reduction with no styling at all, for a widget, a notification or the archive.
 *
 * Deliberately a plain [String] and deliberately in the data layer's terms. A surface that cannot
 * render must still be able to say what the task is called.
 *
 * "The same reduction" was half true until now: this collapsed links and left every emphasis
 * marker standing, so a task called `*urgent* thing` read as `*urgent* thing` on the one screen
 * whose whole job was to show it without markup. [inlineAnnotated] does both halves; so does this.
 */
fun inlinePlain(text: String, resolve: (String) -> String? = { null }): String =
    Markdown.plain(Links.plain(text, resolve))

/**
 * [text] with its emphasis applied and its markers removed, plus where each original offset landed.
 *
 * The offset table is the reason this is not just "delete the marker ranges": link spans are
 * computed against the collapsed string, and stripping markers moves them again. Two rewrites in a
 * row need one set of books.
 *
 * Only the outermost run of each emphasis nesting is unwrapped: emphasis inside emphasis keeps its
 * inner markers rather than risking an offset this cannot verify. Marks (highlight, underline)
 * always unwrap and carry a [MARK_TAG] annotation over their words for `inlineMarks` to draw; the
 * walk deletes characters one at a time against [Markdown.removedMarkers], so marks and emphasis
 * nesting either way round still land on exact offsets.
 */
private fun stripEmphasis(text: String): Pair<AnnotatedString, IntArray> {
    val runs = Markdown.runs(text)
    val map = IntArray(text.length + 1)
    if (runs.isEmpty()) {
        for (i in map.indices) map[i] = i
        return AnnotatedString(text) to map
    }
    val gone = Markdown.removedMarkers(text, runs)
    val out = StringBuilder(text.length)
    for (i in text.indices) {
        map[i] = out.length
        if (!gone[i]) out.append(text[i])
    }
    map[text.length] = out.length

    val body = out.toString()
    return buildAnnotatedString {
        append(body)
        Markdown.unwrapped(runs).forEach { run ->
            val from = map[run.inner.first]
            val to = map[run.inner.last + 1]
            if (to <= from) return@forEach
            if (run.kind.isMark) addStringAnnotation(MARK_TAG, markName(run.kind), from, to)
            else addStyle(styleFor(run.kind), from, to)
        }
    } to map
}

private fun styleFor(kind: Markdown.Kind): SpanStyle = when (kind) {
    Markdown.Kind.CODE -> SpanStyle(fontFamily = FontFamily.Monospace)
    Markdown.Kind.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
    Markdown.Kind.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
    Markdown.Kind.BOLD_ITALIC -> SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)
    // Marks change nothing about the letters; they are drawn beside them. See InlineMarks.
    Markdown.Kind.HIGHLIGHT, Markdown.Kind.UNDERLINE -> SpanStyle()
}

/**
 * What an editable field shows: emphasis and marks rendered with their markers hidden except at the
 * caret, links collapsed to the name they carry.
 *
 * See the note at the top of this file for the rule and why the mapping is safe.
 */
class InlineTransformation(
    private val style: InlineStyle,
    private val emphasis: Boolean,
    private val resolve: (String) -> String?,
    /**
     * Whether this field holds a **task line**, whose trailing words the format reads as fields.
     *
     * Off by default, and off for prose, where `@sai` is simply the characters `@sai`.
     */
    private val taskTokens: Boolean = false,
    /**
     * Whether this task line is still being written, and so will be read like capture when the
     * caret leaves it: dates and times anywhere in it ("friday", "6pm") are tinted as tokens are.
     */
    private val spoken: Boolean = false,
    /**
     * The caret or selection, in the stored text, or null when the field is not focused — then every
     * marker is hidden. Part of the identity: moving the caret is what reveals and hides markers.
     */
    private val caret: TextRange? = null,
) : VisualTransformation {

    override fun filter(text: AnnotatedString): TransformedText = render(text.text).let {
        TransformedText(it.text, it.mapping)
    }

    /** The links as drawn — in the shown string's offsets, which is what a tap is hit-tested in. */
    fun shownLinks(source: String): List<Links.Shown> = render(source).links

    private class Rendered(val text: AnnotatedString, val mapping: OffsetMapping, val links: List<Links.Shown>)

    /**
     * The trailing tokens, tinted where the parser says they start.
     *
     * The boundary comes from [PageCodec.tokenStart], which runs the real parser — a highlight that
     * drew a different line from the one the file format draws would promise the wrong thing
     * confidently, which is worse than promising nothing.
     *
     * One span for the whole run rather than one per token: they are a single thing from where the
     * reader sits — "these words are not the title any more" — and splitting them by kind would
     * invite a second classifier to disagree with the first.
     */
    private fun tokenSpans(source: String): List<AnnotatedString.Range<SpanStyle>> {
        val colour = style.token ?: return emptyList()
        if (!taskTokens) return emptyList()
        val tint = SpanStyle(color = colour, fontWeight = FontWeight.W700)
        val start = PageCodec.tokenStart(source)
        val trailing = if (start < source.length) listOf(AnnotatedString.Range(tint, start, source.length)) else emptyList()
        if (!spoken) return trailing
        val said = ie.shoonya.yantra.data.capture.CaptureParse.parse(source).let { p ->
            if (!p.hasAnything || p.title.isBlank()) emptyList()
            else p.spans
                .filter { it.kind == ie.shoonya.yantra.data.capture.Captured.Kind.DATE || it.kind == ie.shoonya.yantra.data.capture.Captured.Kind.TIME }
                .filter { it.range.first < start && it.range.last < source.length }
                .map { AnnotatedString.Range(tint, it.range.first, it.range.last + 1) }
        }
        return said + trailing
    }

    /**
     * Two rewrites in a row, each with exact books: links collapse (stored → collapsed), then
     * markers off the caret are hidden (collapsed → shown). Every span is computed in the collapsed
     * string, where the markdown parser runs, and carried through the second table.
     */
    private fun render(source: String): Rendered {
        val c: Links.Collapsed? = if (Links.hasLink(source)) Links.collapse(source, resolve) else null
        val body = c?.text ?: source
        fun toBody(i: Int): Int = c?.map?.get(i.coerceIn(0, c.map.size - 1)) ?: i.coerceIn(0, source.length)

        val runs = if (emphasis) Markdown.runs(body) else emptyList()
        val hide = HideMapping.of(body, runs, caret?.let { toBody(it.min) to toBody(it.max) })

        val spans = ArrayList<AnnotatedString.Range<SpanStyle>>()
        if (emphasis) spans += markdownSpans(body, style.marker)
        // Mapped into the collapsed string's coordinates, like the link spans below. A token is
        // always past the last link — it is what *follows* the title — so the mapping never lands
        // inside one.
        tokenSpans(source).forEach { r -> spans += AnnotatedString.Range(r.item, toBody(r.start), toBody(r.end)) }
        val links = c?.shown.orEmpty()
        links.forEach { link ->
            if (link.range.isEmpty()) return@forEach
            spans += AnnotatedString.Range(
                SpanStyle(color = if (link.resolved) style.link else style.brokenLink, fontWeight = FontWeight.W600),
                link.range.first,
                link.range.last + 1,
            )
        }
        val shown = buildAnnotatedString {
            append(hide.shown)
            spans.forEach { r ->
                val a = hide.forward(r.start)
                val b = hide.forward(r.end)
                if (b > a) addStyle(r.item, a, b)
            }
            if (emphasis) markRanges(body).forEach { r ->
                val a = hide.forward(r.start)
                val b = hide.forward(r.end)
                if (b > a) addStringAnnotation(MARK_TAG, r.item, a, b)
            }
        }
        val shownLinks = links.mapNotNull { l ->
            val a = hide.forward(l.range.first)
            val b = hide.forward(l.range.last + 1)
            if (b > a) l.copy(range = a until b) else null
        }
        val mapping: OffsetMapping = when {
            c == null && hide.isIdentity -> OffsetMapping.Identity
            c == null -> hide
            hide.isIdentity -> CollapseMapping(c.map, c.back)
            else -> object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int =
                    hide.originalToTransformed(c.map[offset.coerceIn(0, c.map.size - 1)])
                override fun transformedToOriginal(offset: Int): Int =
                    c.back[hide.transformedToOriginal(offset).coerceIn(0, c.back.size - 1)]
            }
        }
        return Rendered(shown, mapping, shownLinks)
    }

    /**
     * The resolver is part of the identity, and leaving it out was a real bug.
     *
     * A text field re-runs its transformation when the transformation changes, so a resolver that
     * learned the titles a frame later while comparing equal to the one that did not meant every
     * link on a freshly-opened page stayed drawn as unresolvable. Comparing lambdas by identity is
     * exactly right here: the caller holds it in a `remember` keyed on the title map, so it changes
     * when — and only when — the answers do.
     */
    override fun equals(other: Any?): Boolean =
        other is InlineTransformation && other.style == style && other.emphasis == emphasis &&
            other.taskTokens == taskTokens && other.spoken == spoken && other.resolve === resolve &&
            other.caret == caret

    override fun hashCode(): Int =
        (((style.hashCode() * 31 + emphasis.hashCode()) * 31 + taskTokens.hashCode()) * 31 +
            System.identityHashCode(resolve)) * 31 + caret.hashCode()
}

/**
 * Hides the markers of every run the caret is not touching, with the offset table both ways.
 *
 * Forward, a stored offset lands where its character is shown, or — for a hidden marker — where the
 * next shown character is. Backward, a shown offset lands **just after the previous shown
 * character**: one rule for every tap and arrow key, and it can only ever land beside a marker of
 * a run it is then touching, which reveals it (see the note at the top of this file).
 *
 * Which runs can hide is [Markdown.unwrapped]'s answer, the same one a read-only row strips by, so a
 * line reads the same with and without a caret in it. A run is *touched* by a caret at any offset
 * from just before its opening marker to just after its closing one; a selection touches every run
 * it overlaps.
 */
internal class HideMapping private constructor(
    val shown: String,
    private val fwd: IntArray,
    private val back: IntArray,
    val isIdentity: Boolean,
) : OffsetMapping {

    fun forward(offset: Int): Int = fwd[offset.coerceIn(0, fwd.size - 1)]

    override fun originalToTransformed(offset: Int): Int = forward(offset)

    override fun transformedToOriginal(offset: Int): Int = back[offset.coerceIn(0, back.size - 1)]

    companion object {
        /** [caret] is a (min, max) pair in [text]'s offsets, or null to hide everything hideable. */
        fun of(text: String, runs: List<Markdown.Run>, caret: Pair<Int, Int>?): HideMapping {
            val hideable = Markdown.unwrapped(runs).filterNot { run ->
                caret != null && run.outer.first <= caret.second && caret.first <= run.outer.last + 1
            }
            if (hideable.isEmpty()) {
                val same = IntArray(text.length + 1) { it }
                return HideMapping(text, same, same, isIdentity = true)
            }
            val gone = Markdown.markerChars(text, hideable)
            val out = StringBuilder(text.length)
            val fwd = IntArray(text.length + 1)
            val kept = ArrayList<Int>(text.length)
            for (i in text.indices) {
                fwd[i] = out.length
                if (!gone[i]) { out.append(text[i]); kept += i }
            }
            fwd[text.length] = out.length
            val back = IntArray(out.length + 1)
            for (t in 1..out.length) back[t] = kept[t - 1] + 1
            return HideMapping(out.toString(), fwd, back, isIdentity = false)
        }
    }
}

/**
 * The offset table [Links.collapse] produced, in the shape Compose asks for.
 *
 * Both directions are looked up rather than computed, and both clamp: Compose treats an offset
 * outside the corresponding string as a crash, not as a rounding error, and the two strings change
 * length on different frames while a field is being recomposed.
 */
private class CollapseMapping(
    private val forward: IntArray,
    private val backward: IntArray,
) : OffsetMapping {
    override fun originalToTransformed(offset: Int): Int =
        forward[offset.coerceIn(0, forward.size - 1)]

    override fun transformedToOriginal(offset: Int): Int =
        backward[offset.coerceIn(0, backward.size - 1)]
}

// ---- following a link from inside a text field ----------------------------------------------

/**
 * Makes a tap that lands on a collapsed link follow it, instead of putting the caret there.
 *
 * A read-only row gets this for free — an [AnnotatedString] carries a [LinkAnnotation] and Compose
 * handles the rest. `BasicTextField` does not: link annotations in a [VisualTransformation] are
 * drawn and never clicked, because inside a field every tap already means "put the caret here".
 * So the hit test is done by hand, against the *transformed* layout the field actually drew.
 *
 * It runs in [PointerEventPass.Initial], which is the whole trick: the initial pass walks parent to
 * child, so this sees the touch before the field's own gesture detector and can take it away. The
 * down is consumed only once the position is known to be on a link, so every other tap on the line
 * reaches the field untouched and behaves exactly as it did before.
 *
 * A gesture that turns into a drag is let go rather than navigated — you can still start a scroll
 * with your finger on a link, it just will not open anything on the way past.
 *
 * [spans] and [layout] are read through lambdas on purpose: both change on every keystroke, and
 * capturing them by value would pin the gesture block to whatever the line said when it was first
 * composed. That is the same stale-closure trap the swipe-to-start gesture documents.
 */
fun Modifier.followLinks(
    key: Any?,
    layout: () -> TextLayoutResult?,
    spans: () -> List<Links.Shown>,
    onOpen: ((String) -> Unit)?,
): Modifier {
    if (onOpen == null) return this
    return this.pointerInput(key, onOpen) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val hit = linkAt(layout(), spans(), down.position) ?: return@awaitEachGesture
            down.consume()
            // Long-press belongs to the row (it is how a block earns its handles), so a touch held
            // past that threshold is not this gesture's to answer.
            val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                waitForUpOrCancellation(PointerEventPass.Initial)
            }
            if (up != null) {
                up.consume()
                onOpen(hit)
            }
        }
    }
}

/** Which link, if any, sits under [position] in the drawn text. */
private fun linkAt(
    layout: TextLayoutResult?,
    spans: List<Links.Shown>,
    position: Offset,
): String? {
    if (layout == null || spans.isEmpty()) return null
    // Outside the glyphs entirely — the padding around a short line is the row's, not a link's.
    if (position.y < 0f || position.y > layout.size.height) return null
    val line = layout.getLineForVerticalPosition(position.y)
    if (position.x < 0f || position.x > layout.getLineRight(line)) return null
    val offset = layout.getOffsetForPosition(position)
    return spans.firstOrNull { offset >= it.range.first && offset <= it.range.last }?.targetId
}
