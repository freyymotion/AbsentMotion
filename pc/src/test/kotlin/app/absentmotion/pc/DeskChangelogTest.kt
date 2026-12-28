package app.absentmotion.pc

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.*
import app.absentmotion.desk.DeskApp
import app.absentmotion.desk.DeskAppState
import app.absentmotion.ui.home.HomeScreen
import app.absentmotion.ui.onboarding.ONBOARDING_DONE
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

@OptIn(ExperimentalTestApi::class)
class DeskChangelogTest {
    private val saved = listOf("am.data", "user.home", "am.exports").associateWith { System.getProperty(it) }

    @After fun restoreProperties() {
        saved.forEach { (name, value) -> if (value == null) System.clearProperty(name) else System.setProperty(name, value) }
    }

    private fun prepare(name: String) {
        System.setProperty("am.data", File("build/$name-data").also { it.deleteRecursively(); it.mkdirs() }.absolutePath)
        System.setProperty("user.home", File("build/$name-home").also { it.deleteRecursively(); it.mkdirs() }.absolutePath)
        System.setProperty("am.exports", File("build/$name-exports").also { it.deleteRecursively() }.absolutePath)
        DeskAppState().settings.apply { tutorialAsk = 0; onboarding = ONBOARDING_DONE; tutorialStep = null; tutorialProject = null }
    }

    private fun ComposeUiTest.settle(ms: Long = 700) { mainClock.advanceTimeBy(ms); waitForIdle() }

    @Test fun phoneHomeAndSettingsHaveNoWhatsNewEntry() {
        prepare("changelog")
        runSkikoComposeUiTest(size = Size(400f, 860f)) {
            val app = DeskAppState()
            setContent { HomeScreen(app.store, app.settings, onOpen = {}) }
            settle()
            assertTrue(onAllNodesWithContentDescription("Changelog").fetchSemanticsNodes().isEmpty())
            onNodeWithContentDescription("Settings").performClick()
            settle()
            assertTrue(onAllNodesWithText("What's new").fetchSemanticsNodes().isEmpty())
        }
    }

    @Test fun desktopHeaderHasNoCommunityOrChangelogEntry() {
        prepare("changelog-desk")
        runSkikoComposeUiTest(size = Size(1280f, 800f)) {
            val app = DeskAppState()
            setContent { DeskApp(app) }
            settle(900)
            assertTrue(onAllNodesWithText("Community").fetchSemanticsNodes().isEmpty())
            assertTrue(onAllNodesWithContentDescription("Changelog").fetchSemanticsNodes().isEmpty())
        }
    }
}
