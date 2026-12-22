package ie.shoonya.yantra

import ie.shoonya.yantra.data.format.ImageEmbed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImageEmbedTest {
    @Test
    fun `an item that is exactly one embed is a picture`() {
        assertEquals("pic-1", ImageEmbed.idOf("![[image:pic-1]]"))
        assertEquals("pic-1", ImageEmbed.idOf(ImageEmbed.of("pic-1")))
    }

    @Test
    fun `words around an embed keep it words`() {
        assertNull(ImageEmbed.idOf("see ![[image:pic-1]]"))
        assertNull(ImageEmbed.idOf(" ![[image:pic-1]]"))
        assertNull(ImageEmbed.idOf("![[image:a]]![[image:b]]"))
        assertNull(ImageEmbed.idOf("![[ink:pic-1]]"))
        assertNull(ImageEmbed.idOf(null))
    }
}
