package com.kingzcheung.xime.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.CustomLayoutManager
import com.kingzcheung.xime.settings.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class QwertySymbolEditorTest {
    @get:Rule val rule = createComposeRule()

    @Test fun fixedLayoutEditsSymbolsAcrossSchemesWithoutCreatingLayout() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // Allow one-time product migrations to record their own versions before we snapshot this key.
        KeysConfigHelper.loadConfig(context)
        val prefs = SettingsPreferences.getPrefsPublic(context)
        val upQ = "qwerty_symbols_zh_up.q"
        val previous = prefs.getString(upQ, null)
        val versionsKey = "qwerty_symbol_versions"
        val previousVersions = prefs.getString(versionsKey, null)
        val versionName = "test-${java.util.UUID.randomUUID()}"
        val english = QwertySwipeSymbols.load(context, true)
        val layouts = CustomKeyboardLayouts.load(context)
        val schema = SettingsPreferences.getCurrentSchema(context)
        try {
            // Inject an on-disk version written *before* sanitization, not via today's saver.
            val record = (listOf(versionName, "旧(9)★") + List(51) { "()" }).joinToString("\u001f")
            assertTrue(prefs.edit().remove(upQ).putString(versionsKey,
                listOfNotNull(previousVersions, record).joinToString("\u001e")).commit())
            rule.setContent { MaterialTheme { CustomLayoutManager("default", true) {} } }
            rule.onNodeWithText("编辑符号").performClick()
            rule.waitUntil(10_000) {
                rule.onAllNodes(hasTestTag("symbol-editor-up") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
            }
            saveUiEvidence("qwerty-symbol-editor", rule.onRoot())
            rule.onNodeWithTag("symbol-editor-up").performScrollTo().performTextReplacement("(★)!")
            rule.onNodeWithTag("symbol-editor-up").assertTextContains("★")
            // Text replacement focuses the field. Finish the real IME dismissal before
            // scrolling/clicking, so its asynchronous insets cannot move the save target.
            androidx.test.espresso.Espresso.closeSoftKeyboard()
            rule.onNodeWithText("保存符号").performScrollTo().assertIsDisplayed().assertIsEnabled().performClick()
            rule.waitUntil(10_000) {
                rule.onAllNodesWithText("已保存，键盘上立即生效").fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(QwertySwipeSymbols.load(context, false).toString(), "★",
                QwertySwipeSymbols.load(context, false)["up.q"])
            rule.onNodeWithContentDescription("返回").performClick()
            rule.onNodeWithText("编辑符号").assertExists()
            rule.onNodeWithText("编辑符号").performClick()
            rule.waitUntil(10_000) {
                rule.onAllNodes(hasTestTag("symbol-editor-up") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
            }
            rule.onNodeWithTag("symbol-editor-up").assertTextContains("★")
            saveUiEvidence("qwerty-symbol-editor-saved", rule.onRoot())
            rule.onNode(hasAnyAncestor(hasTestTag("symbol-version:$versionName")) and hasText("载入"))
                .performScrollTo().performClick()
            rule.onNodeWithTag("symbol-editor-up").assert(
                SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.EditableText,
                    androidx.compose.ui.text.AnnotatedString("旧9★")))
            rule.onNodeWithTag("symbol-editor-down").assert(
                SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.EditableText,
                    androidx.compose.ui.text.AnnotatedString("")))
            assertEquals(layouts, CustomKeyboardLayouts.load(context))
            assertEquals(schema, SettingsPreferences.getCurrentSchema(context))
            assertEquals(english, QwertySwipeSymbols.load(context, true))
            for (id in listOf("rime_ice", "double_pinyin_flypy")) {
                KeysConfigHelper.setActiveKeyboardSchema(id)
                assertEquals("★", KeysConfigHelper.getSwipeUpCommitValue("q", false))
                assertEquals("q", KeysConfigHelper.getKeyCommitValue("q", false))
            }
        } catch (failure: Throwable) {
            saveUiEvidence("qwerty-symbol-editor-failure", rule.onRoot())
            android.util.Log.e("SymbolEditorTest", "symbol editor failed; test value persisted=" +
                (QwertySwipeSymbols.load(context, false)["up.q"] == "★"))
            throw failure
        } finally {
            // Only Q-up was saved. Loading a version into the form must not persist the other slots.
            assertTrue(prefs.edit().apply {
                if (previous == null) remove(upQ) else putString(upQ, previous)
                if (previousVersions == null) remove(versionsKey) else putString(versionsKey, previousVersions)
            }.commit())
            KeysConfigHelper.loadConfig(context)
            KeysConfigHelper.setActiveKeyboardSchema(schema)
        }
    }
}
