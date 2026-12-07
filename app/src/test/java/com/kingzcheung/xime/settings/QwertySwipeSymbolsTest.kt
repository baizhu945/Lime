package com.kingzcheung.xime.settings

import com.kingzcheung.xime.keyboard.GestureAction
import org.junit.Assert.*
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class QwertySwipeSymbolsTest {
    @Test fun savedSymbolsAreReadBackIncludingExplicitlyEmptySlots() {
        val prefs = mock<android.content.SharedPreferences>()
        val context = mock<android.content.Context>()
        whenever(context.getSharedPreferences("kime_settings", android.content.Context.MODE_PRIVATE)).thenReturn(prefs)
        whenever(prefs.contains("qwerty_symbols_zh_up.q")).thenReturn(true)
        whenever(prefs.getString("qwerty_symbols_zh_up.q", "")).thenReturn("★")
        whenever(prefs.contains("qwerty_symbols_zh_down.q")).thenReturn(true)
        whenever(prefs.getString("qwerty_symbols_zh_down.q", "")).thenReturn("")
        assertEquals(mapOf("up.q" to "★", "down.q" to ""), QwertySwipeSymbols.load(context, false))
        assertEquals(emptyMap<String, String>(), QwertySwipeSymbols.load(context, true))
    }
    @get:org.junit.Rule val temp = org.junit.rules.TemporaryFolder()
    private val defaults get() = requireNotNull(javaClass.classLoader?.getResource("xime.yaml")).readText()
    @org.junit.Before fun loadActualLayoutBindings() {
        val assets = mock<android.content.res.AssetManager>()
        whenever(assets.open("xime.yaml")).thenAnswer { defaults.byteInputStream() }
        whenever(assets.open("xime.custom.yaml")).thenThrow(java.io.IOException("No custom override"))
        val context = mock<android.content.Context>()
        whenever(context.assets).thenReturn(assets)
        whenever(context.filesDir).thenReturn(temp.root)
        whenever(context.getSharedPreferences("kime_settings", android.content.Context.MODE_PRIVATE))
            .thenReturn(mock<android.content.SharedPreferences>())
        KeysConfigHelper.loadConfig(context)
    }
    @org.junit.After fun resetActiveProfile() { KeysConfigHelper.setActiveKeyboardSchema("") }

    @Test fun japaneseAndNineKeyDoNotReceiveAlphabeticPreset() {
        val original = KeysConfigHelper.parseKeyboardYamlSection(defaults, "qwerty")!!["a"]
        KeysConfigHelper.setActiveKeyboardSchema("japanese")
        assertEquals(KeysConfigHelper.parseKeyboardYamlSection(defaults, "qwerty_japanese")!!["a"],
            KeysConfigHelper.getKeyGesture("a", false))
        KeysConfigHelper.setActiveKeyboardSchema("t9")
        assertEquals(LayoutKind.T9, InputProfiles.current("t9").layout.kind)
        assertEquals(original, KeysConfigHelper.getKeyGesture("a", false))
    }

    @Test fun fourteenKeysUseTheirOwnSymbolsPerKey() {
        // 14 键按键配角标：双字母键整个键一套，不再分左右两半借 26 键字母的（用户 10-30）。
        for (schema in listOf("pinyin_14jian", "double_pinyin_flypy_14jian")) {
            KeysConfigHelper.setActiveKeyboardSchema(schema)
            assertEquals(InputLayout.MERGED14, InputProfiles.current(schema).layout)
            for (key in FourteenKeySymbols.keys) {
                val gesture = KeysConfigHelper.getKeyGesture(key, false)!!
                assertEquals("$schema $key 上", FourteenKeySymbols.up.getValue(key), gesture.swipeUp!!.value)
                assertEquals("$schema $key 下", FourteenKeySymbols.down.getValue(key), gesture.swipeDown!!.value)
                assertEquals(GestureAction.COMMIT, gesture.swipeUp.action)
                assertEquals(GestureAction.COMMIT, gesture.swipeDown.action)
                // 点按与长按仍是 14 键自己的配置。
                assertEquals(key, gesture.tap!!.label)
                assertNotNull(gesture.longPress)
                // Shift 或分体拆开的单字母沿用原来那个键的角标。
                for (letter in key.map(Char::toString)) {
                    val single = KeysConfigHelper.getKeyGesture(letter, false)!!
                    assertEquals("$schema $letter 上", FourteenKeySymbols.up.getValue(key), single.swipeUp!!.value)
                    assertEquals("$schema $letter 下", FourteenKeySymbols.down.getValue(key), single.swipeDown!!.value)
                }
            }
            // 空格旁的逗号键不是字母，保持 14 键配置。
            assertEquals("。", KeysConfigHelper.getKeyGesture("'", false)!!.swipeUp!!.label)
        }
        // 26 键不受影响。
        KeysConfigHelper.setActiveKeyboardSchema("rime_ice")
        assertEquals(QwertySwipeSymbols.up.getValue("e"), KeysConfigHelper.getKeyGesture("e", false)!!.swipeUp!!.value)
    }

    @Test fun fourteenKeyPresetIsDigitsThenSymbols() {
        assertEquals(listOf("qw", "er", "ty", "ui", "op", "as", "df", "gh", "jk", "l", "zx", "cv", "bn", "m"),
            FourteenKeySymbols.keys)
        // 前两排上方 1-0；第三排上方 、：！？。
        assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "、", "：", "！", "？"),
            FourteenKeySymbols.keys.map { FourteenKeySymbols.up.getValue(it) })
        // 前两排下方半角运算/网址符号，@ # % * 在 Shift+2/3/5/8 的位置，（ ）在 9、0 下；第三排下方 …… ～ 《 》。
        assertEquals(listOf("+", "@", "#", "/", "%", "-", "_", "*", "（", "）", "……", "～", "《", "》"),
            FourteenKeySymbols.keys.map { FourteenKeySymbols.down.getValue(it) })
        // 28 个位置不重复，也不和空格两边的逗号句号重复。
        val all = FourteenKeySymbols.up.values + FourteenKeySymbols.down.values
        assertEquals(28, all.toSet().size)
        assertTrue(all.none { it in setOf("，", "。", ",", ".") })
    }

    @Test fun fourteenKeyEditorOverridesWinAndEmptyMeansNoSymbol() {
        val original = KeyGestureConfig(swipeUp = GestureDef(label = "Ω", value = "Ω"))
        // 自定义 YAML 给这个键写的 swipe_up 顶替预设；设置页的修改又顶替 YAML。
        assertEquals("Ω", FourteenKeySymbols.apply("qw", original, emptyMap())!!.swipeUp!!.value)
        assertEquals("★", FourteenKeySymbols.apply("qw", original, mapOf("up.qw" to "★"))!!.swipeUp!!.value)
        val cleared = FourteenKeySymbols.apply("m", null, mapOf("down.m" to ""))!!.swipeDown!!
        assertEquals(GestureAction.NONE, cleared.action)
        assertEquals("w → qw", "qw", FourteenKeySymbols.keyOf("w"))
        assertEquals("'", FourteenKeySymbols.keyOf("'"))
        assertEquals("earth", FourteenKeySymbols.keyOf("earth"))
        assertNull(FourteenKeySymbols.apply("'", null, emptyMap()))
    }

    @Test fun presetMatchesEveryRequestedKeyExactly() {
        val keys = "qwertyuiopasdfghjklzxcvbnm"
        assertEquals(26, QwertySwipeSymbols.up.size)
        // 中文保留原上角标，下方原半角标点全部移除。英文不随之改变。
        assertEquals("1234567890～—…·¥、【】！（）：；《》？", keys.map { QwertySwipeSymbols.up.getValue(it.toString()) }.joinToString(""))
        assertEquals(List(26) { "" }, keys.map { QwertySwipeSymbols.down.getValue(it.toString()) })
        assertEquals("1234567890~-…·¥\\[]!():;<>?", keys.map { QwertySwipeSymbols.englishUp.getValue(it.toString()) }.joinToString(""))
        assertEquals("!@#$%^&*()≈+_'=|{}/\"`×÷≤≥°", keys.map { QwertySwipeSymbols.englishDown.getValue(it.toString()) }.joinToString(""))
    }
    @Test fun editorOverridesYamlAndPreservesTapAndLongPress() {
        val original = KeyGestureConfig(tap = GestureDef(value = "a"), longPress = LongPressConfig())
        val yaml = KeyGestureConfig(swipeUp = GestureDef(value = "existing"))
        assertEquals("existing", QwertySwipeSymbols.apply("a", original, emptyMap(), yaml)!!.swipeUp!!.value)
        val edited = QwertySwipeSymbols.apply("a", original, mapOf("up.a" to "★", "down.a" to ""), yaml)!!
        assertEquals("★", edited.swipeUp!!.value)
        assertEquals(GestureAction.NONE, edited.swipeDown!!.action)
        assertEquals(original.tap, edited.tap)
        assertEquals(original.longPress, edited.longPress)
        assertNull(QwertySwipeSymbols.apply("space", null, emptyMap(), null))
    }
    @Test fun savedVersionAndExplicitOverridesCannotReintroduceAsciiPunctuation() {
        val prefs = mock<android.content.SharedPreferences>()
        val context = mock<android.content.Context>()
        whenever(context.getSharedPreferences("kime_settings", android.content.Context.MODE_PRIVATE)).thenReturn(prefs)
        val punctuation = "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~"
        val retained = "中 文Az09（★）🙂"
        val raw = punctuation + retained
        whenever(prefs.getString("qwerty_symbol_versions", null)).thenReturn(
            (listOf("旧布局") + List(26) { raw } + List(26) { punctuation }).joinToString("\u001f"))
        val version = QwertySwipeSymbols.versions(context).getValue("旧布局")
        assertEquals(52, version.size)
        for (key in "qwertyuiopasdfghjklzxcvbnm".map(Char::toString)) {
            // Direct assignments and versions loaded by the editor use the same priority over YAML.
            val explicit = mapOf("up.$key" to raw, "down.$key" to punctuation)
            val yaml = KeyGestureConfig(swipeDown = GestureDef(label = "回退", value = "回退"))
            for (values in listOf(explicit, version)) {
                val gesture = QwertySwipeSymbols.apply(key, null, values, yaml)!!
                assertEquals(retained, gesture.swipeUp!!.value)
                assertEquals(retained, gesture.swipeUp.label)
                assertEquals(GestureAction.COMMIT, gesture.swipeUp.action)
                assertEquals("", gesture.swipeDown!!.value)
                assertEquals("", gesture.swipeDown.label)
                assertEquals(GestureAction.NONE, gesture.swipeDown.action)
            }
            val english = QwertySwipeSymbols.apply(key, null, explicit, yaml, english = true)!!
            assertEquals(raw, english.swipeUp!!.value)
            assertEquals(punctuation, english.swipeDown!!.value)
        }
    }

    @Test fun yamlFiltersTextButLeavesOtherGestureActionsIntact() {
        fun binding(fragment: String): KeyGestureConfig = parseKeyGestureConfig(
            com.charleskorn.kaml.Yaml.default.parseToYamlNode(fragment) as com.charleskorn.kaml.YamlMap)
        for (action in listOf("commit", "input")) {
            val yaml = binding("""
                swipe_up: { label: "中!文", value: "Az_ 9★!", action: "$action" }
                swipe_down: { label: "不要回退", value: "()", action: "$action" }
            """.trimIndent())
            val chinese = QwertySwipeSymbols.apply("o", null, emptyMap(), yaml)!!
            assertEquals("中文", chinese.swipeUp!!.label)
            assertEquals("Az 9★", chinese.swipeUp.value)
            assertEquals(yaml.swipeUp!!.action, chinese.swipeUp.action)
            assertEquals("", chinese.swipeDown!!.label)
            assertEquals("", chinese.swipeDown.value)
            assertEquals(GestureAction.NONE, chinese.swipeDown.action)
            val english = QwertySwipeSymbols.apply("o", null, emptyMap(), yaml, english = true)!!
            assertEquals(yaml.swipeUp, english.swipeUp)
            assertEquals(yaml.swipeDown, english.swipeDown)
        }
        // Multi-line metadata can differ from the scalar label/value; it must not bypass filtering.
        val lines = GestureDef(label = "词", labels = listOf("A-B", "?", "中文"), value = "词")
        val filtered = QwertySwipeSymbols.apply("p", null, emptyMap(), KeyGestureConfig(swipeDown = lines))!!
        assertEquals(lines.copy(labels = listOf("AB", "中文")), filtered.swipeDown)
        val multiline = binding("""
            swipe_up: { label: ["(", ")"], value: "（" }
            swipe_down: { label: ["(", ")"] }
        """.trimIndent())
        val effective = QwertySwipeSymbols.apply("o", null, emptyMap(), multiline)!!
        assertEquals("（", effective.swipeUp!!.label)
        assertEquals("（", effective.swipeUp.value)
        assertEquals("", effective.swipeDown!!.label)
        assertEquals("", effective.swipeDown.value)
        assertEquals(GestureAction.NONE, effective.swipeDown.action)
        val command = binding("""swipe_up: { label: "清空!", value: "clear_composition", action: "command" }""")
        assertEquals(command.swipeUp, QwertySwipeSymbols.apply("o", null, emptyMap(), command)!!.swipeUp)
    }

    @Test fun productionAccessorsAgreeOnChineseAndEnglishGestures() {
        KeysConfigHelper.setActiveKeyboardSchema("rime_ice")
        for (ascii in listOf(false, true)) for (key in QwertySwipeSymbols.keys.map(Char::toString)) {
            assertEquals(QwertySwipeSymbols.up(ascii)[key], KeysConfigHelper.getSwipeUpCommitValue(key, ascii))
            assertEquals(QwertySwipeSymbols.up(ascii)[key], KeysConfigHelper.getSwipeUpLabel(key, ascii))
            assertEquals(QwertySwipeSymbols.down(ascii)[key], KeysConfigHelper.getKeyGesture(key, ascii)!!.swipeDown!!.value)
            assertEquals(QwertySwipeSymbols.down(ascii)[key], KeysConfigHelper.getSwipeDownEnglishText(key, ascii))
            assertEquals(GestureAction.COMMIT, KeysConfigHelper.getSwipeUpAction(key, ascii))
            assertEquals(if (ascii) GestureAction.COMMIT else GestureAction.NONE, KeysConfigHelper.getSwipeDownAction(key, ascii))
        }
    }
}
