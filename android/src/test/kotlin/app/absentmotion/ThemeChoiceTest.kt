package app.absentmotion

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import app.absentmotion.platform.HapticRoute
import app.absentmotion.platform.hapticIsClick
import app.absentmotion.platform.hapticRoute
import app.absentmotion.ui.theme.Themes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeChoiceTest {
    @Test fun everyChoiceResolvesToTheOnlyDarkTheme() {
        for (id in listOf(Themes.SYSTEM, Themes.DEFAULT, "Dark", "Daylight", "LightGreen", Themes.CUSTOM)) {
            assertEquals(Themes.DEFAULT, Themes.resolve(id, true))
            assertEquals(Themes.DEFAULT, Themes.resolve(id, false))
        }
    }

    @Test fun firstChoiceIsAlwaysTheOnlyDarkTheme() {
        assertEquals(Themes.DEFAULT, Themes.firstChoice(null, 0, false))
        assertEquals(Themes.DEFAULT, Themes.firstChoice(null, 2, false))
        assertEquals(Themes.DEFAULT, Themes.firstChoice("Daylight", 0, false))
        assertEquals(Themes.DEFAULT, Themes.firstChoice("Dark", 2, true))
    }

    @Test fun systemTouchFeedbackKeepsTheNormalPath() {
        assertEquals(HapticRoute.View, hapticRoute(appVibration = true, systemTouch = true))
        assertEquals(HapticRoute.View, hapticRoute(appVibration = false, systemTouch = true))
    }

    @Test fun vibratorIsUsedOnlyWhenTheAppSettingIsOnAndTheSystemOneIsOff() {
        assertEquals(HapticRoute.Vibrator, hapticRoute(appVibration = true, systemTouch = false))
        assertEquals(HapticRoute.None, hapticRoute(appVibration = false, systemTouch = false))
    }

    @Test fun longPressIsAClickAndTicksAreTicks() {
        assertTrue(hapticIsClick(HapticFeedbackType.LongPress))
        assertFalse(hapticIsClick(HapticFeedbackType.SegmentTick))
        assertFalse(hapticIsClick(HapticFeedbackType.SegmentFrequentTick))
        assertFalse(hapticIsClick(HapticFeedbackType.TextHandleMove))
    }
}
