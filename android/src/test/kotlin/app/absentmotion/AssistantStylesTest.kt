package app.absentmotion

import app.absentmotion.assistant.AssistantHistory
import app.absentmotion.assistant.AssistantHistoryEntry
import app.absentmotion.assistant.AssistantStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantStylesTest {
    @Test fun stylesHaveDistinctPrompts() {
        assertEquals(4, AssistantStyle.entries.size)
        assertEquals(4, AssistantStyle.entries.map { it.prompt }.toSet().size)
        assertTrue(AssistantStyle.Pop.prompt.contains("POP"))
        assertTrue(AssistantStyle.Neon.prompt.contains("lightglow"))
        assertEquals(AssistantStyle.Editorial, AssistantStyle.fromId("editorial"))
        assertNull(AssistantStyle.fromId("unknown"))
        assertNull(AssistantStyle.fromId(null))
    }

    @Test fun historyDedupesCapsAndKeepsStyle() {
        var entries = emptyList<AssistantHistoryEntry>()
        entries = AssistantHistory.add(entries, "pop FREY", "pop")
        entries = AssistantHistory.add(entries, "limpo título", "clean")
        entries = AssistantHistory.add(entries, "POP FREY", "neon")
        assertEquals(2, entries.size)
        assertEquals("POP FREY", entries.first().request)
        assertEquals("neon", entries.first().styleId)
        assertEquals(entries, AssistantHistory.add(entries, "  ", null))
        repeat(20) { entries = AssistantHistory.add(entries, "pedido $it", null) }
        assertEquals(AssistantHistory.MAX, entries.size)
        assertEquals("pedido 19", entries.first().request)
    }
}
