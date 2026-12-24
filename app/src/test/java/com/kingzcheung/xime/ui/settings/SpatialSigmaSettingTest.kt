package com.kingzcheung.xime.ui.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h800dp-xhdpi")
class SpatialSigmaSettingTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val input get() = rule.onNodeWithTag("spatial-sigma-input")
    private val slider get() = rule.onNodeWithTag("spatial-sigma-slider")
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    @Test fun validDecimalFormatsAndInvalidOrPartialEdits() {
        for (text in listOf(".45", "0.45", "0,45", " 0.45 ")) assertEquals(0.45f, parseSpatialSigma(text))
        for (text in listOf("", ".", "0.", "0", "-0.5", "0.09", "1.01", "NaN", "Infinity", "1e-1", "0.555", "0..5")) {
            assertNull(text, parseSpatialSigma(text))
        }
    }

    private fun checkValue(expected: Float, text: String) {
        rule.waitForIdle()
        val progress = slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(expected, progress.current, 0.00001f)
        assertEquals(text, input.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        assertEquals(expected, KeyboardInputPreferences.read(app).spatialSigma, 0f)
    }

    @Test fun realPageSharesOneValueAcrossDraggingTypingResetAndReopening() {
        val prefs = SettingsPreferences.getPrefsPublic(app)
        val key = KeyboardInputPreferences.SPATIAL_SIGMA_KEY
        val before = prefs.all[key]
        val open = mutableStateOf(true)
        try {
            prefs.edit().remove(key).apply()
            rule.setContent { MaterialTheme {
                if (open.value) LayoutInputSettingsContent(LayoutInputCategory.Qwerty) {}
            } }
            checkValue(0.45f, "0.45")
            slider.performScrollTo().performTouchInput {
                swipe(Offset(width * 0.4f, centerY), Offset(width * 0.85f, centerY), 350)
            }
            val dragged = prefs.getFloat(key, -1f)
            assertTrue("dragged=$dragged", dragged in 0.75f..1f)
            checkValue(dragged, String.format(java.util.Locale.ROOT, "%.2f", dragged))
            input.performScrollTo().performClick().performTextReplacement("0,32")
            checkValue(0.32f, "0,32")
            input.performImeAction()
            checkValue(0.32f, "0.32")
            rule.runOnIdle { open.value = false }
            rule.waitForIdle()
            rule.runOnIdle { open.value = true }
            checkValue(0.32f, "0.32")
            input.performScrollTo().performClick()
            for (bad in listOf("0.", "-2", "0.09", "1.01", "0.321", "NaN")) {
                input.performTextReplacement(bad)
                checkValue(0.32f, bad)
            }
            input.performImeAction()
            checkValue(0.32f, "0.32")
            slider.performSemanticsAction(SemanticsActions.SetProgress) { it(0.1f) }
            checkValue(0.1f, "0.10")
            slider.performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }
            checkValue(1f, "1.00")
            rule.onNodeWithTag("spatial-sigma-reset").performScrollTo().performClick()
            checkValue(0.45f, "0.45")
        } finally {
            prefs.edit().apply {
                if (before == null) remove(key) else putFloat(key, before as Float)
            }.apply()
        }
    }
}
