package com.kingzcheung.xime.ui.keyboard

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.keyboard.SpatialCosts
import com.kingzcheung.xime.keyboard.SpatialTaps
import com.kingzcheung.xime.settings.ColemakLayout
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import com.kingzcheung.xime.viewmodel.KeyboardViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h800dp-xhdpi")
class SpatialSigmaTapTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @After fun reset() {
        SpatialTaps.clear()
        KeysConfigHelper.setActiveKeyboardSchema("")
        KeysConfigHelper.applyLetterLayouts()
    }

    @Test fun standardFieldUsesLiveSigma() = checkTaps("rime_ice", 'e')

    @Test fun colemakRootGeometryUsesLiveSigma() = checkTaps(ColemakLayout.ID, 'f')

    private fun checkTaps(schema: String, neighbor: Char) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        KeysConfigHelper.loadConfig(app)
        KeyboardThemes.initFromConfig(app)
        AppFonts.initialize(app)
        val vm = KeyboardViewModel(app)
        KeysConfigHelper.setActiveKeyboardSchema(schema)
        KeysConfigHelper.applyLetterLayouts()
        val prefs = SettingsPreferences.getPrefsPublic(app)
        val key = KeyboardInputPreferences.SPATIAL_SIGMA_KEY
        val saved = prefs.getFloat(key, 0f).takeIf { prefs.contains(key) }
        fun setSigma(value: Float?) {
            rule.runOnIdle {
                assertTrue(prefs.edit().apply {
                    if (value == null) remove(key) else putFloat(key, value)
                }.commit())
            }
            rule.waitForIdle()
        }

        val typed = mutableListOf<String>()
        var geometry: ProbabilityGeometrySnapshot? = null
        val observe: (ProbabilityGeometrySnapshot) -> Unit = { geometry = it }
        try {
            assertTrue(prefs.edit().remove(key).commit())
            rule.setContent {
                CompositionLocalProvider(
                    LocalKeyboardExplicitWidth provides true,
                    LocalKeyboardInputPreferences provides rememberKeyboardInputPreferences(),
                    LocalProbabilityGeometryObserver provides observe,
                ) {
                    MaterialTheme {
                        Box(Modifier.requiredSize(400.dp, 260.dp)) {
                            KeyboardLayout({ typed += it }, vm,
                                KeyboardCallbacks(onKeyPress = { _, _ -> }, onCandidateSelect = {}),
                                KeyboardUiState(currentSchemaId = schema), false, Modifier.requiredSize(400.dp, 260.dp))
                        }
                    }
                }
            }
            rule.waitForIdle()
            // 两种布局都选第一行内部相邻的两键，避开边缘键的额外留白。
            val (point, dx) = if (schema == "rime_ice") {
                rule.runOnIdle {
                    val field = checkNotNull(geometry) { "标准 26 键未注册概率场" }
                    val w = field.cells.getValue('w')
                    val next = field.cells.getValue(neighbor)
                    val center = Offset(w.x + w.width / 2f, w.y + w.height / 2f)
                    field.coordinates.localToRoot(center) to ((center.x - next.x - next.width / 2f) / next.width)
                }
            } else {
                assertNull(geometry)
                fun bounds(letter: Char) = rule.onNodeWithTag("qwerty-key:$letter", true).fetchSemanticsNode().boundsInRoot
                val center = bounds('w').center
                val next = bounds(neighbor)
                center to ((center.x - next.center.x) / next.width)
            }

            // 固定根坐标，不重建键盘。W 中心的对数密度为零，右邻键只差横向距离。
            fun tap(sigma: Float): Float {
                rule.runOnIdle { typed.clear(); SpatialTaps.clear() }
                rule.onRoot().performTouchInput { click(point) }
                return rule.runOnIdle {
                    assertEquals(listOf("w"), typed)
                    val cost = checkNotNull(SpatialTaps.poll('w')?.get(neighbor)) { "$schema 缺少 w → $neighbor 采样" }
                    val expected = (-dx * dx / (2f * sigma * sigma)).coerceAtLeast(-SpatialCosts.CAP)
                    assertEquals("$schema σ=$sigma", expected, cost, 0.001f)
                    cost
                }
            }
            val baseline = tap(0.45f)
            setSigma(0.10f)
            val narrow = tap(0.10f)
            setSigma(1f)
            val wide = tap(1f)
            assertTrue("$schema: $narrow < $baseline < $wide", narrow < baseline && baseline < wide)
            setSigma(null)
            assertEquals(baseline, tap(0.45f), 0.001f)
        } finally {
            setSigma(saved)
        }
    }
}
