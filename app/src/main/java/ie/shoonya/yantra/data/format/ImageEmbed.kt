package ie.shoonya.yantra.data.format

/**
 * A picture standing as a list item: `- ![[image:<id>]]`, `3. ![[image:<id>]]`.
 *
 * The same embed a picture line is written with (`![[image:<id>]]`, the file `pages/<id>.jpg`), as
 * the whole text of a bullet or numbered line. Nothing in the reader or writer changes for it — the
 * line is an ordinary list item whose text happens to be one embed — so it round-trips byte for byte
 * on every client; a client that has not learnt it shows the embed as the item's text.
 *
 * Only an item that is *exactly* one embed is a picture. Words around it keep it words.
 */
object ImageEmbed {
    private val WHOLE = Regex("""^!\[\[image:([^\]]+)]]$""")

    /** The picture's id when [text] is exactly one embed; null otherwise. */
    fun idOf(text: String?): String? = text?.let { WHOLE.find(it)?.groupValues?.get(1) }

    /** The embed for picture [id]. */
    fun of(id: String): String = "![[image:$id]]"
}
