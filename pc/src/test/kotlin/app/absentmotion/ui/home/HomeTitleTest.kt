package app.absentmotion.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeTitleTest {
    @Test
    fun theTitleFoldsToFmAndComesBack() {
        assertEquals("Frey Motion", TitleTrick.WORD)
        assertEquals("FM", TitleTrick.SHORT)
        assertEquals(TitleTrick.SHORT, TitleTrick.Kept.map { TitleTrick.WORD[it] }.joinToString(""))
        val end = TitleTrick.LENGTH_MS.toFloat()
        for (still in listOf(0f, end)) assertEquals(listOf(0f, 0f), listOf(TitleTrick.gathered(still), TitleTrick.folded(still)))
        assertEquals(listOf(1f, 0f), listOf(TitleTrick.gathered(700f), TitleTrick.folded(700f)))
        assertEquals(1f, TitleTrick.folded(2300f))
    }
}
