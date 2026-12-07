package dev.dimension.flare.ui.component

import kotlin.test.Test
import kotlin.test.assertEquals

class GlassGraphemeTest {
    @Test
    fun graphemesPreserveEmojiAndCombiningCharacters() {
        assertEquals(listOf("e\u0301", "👩🏽‍💻", "🇯🇵", "界"), glassGraphemes("e\u0301👩🏽‍💻🇯🇵界"))
    }
}
