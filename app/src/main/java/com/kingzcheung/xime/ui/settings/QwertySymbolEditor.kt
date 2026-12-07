package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.clickable
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.settings.*
import com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.SymbolInputMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun QwertySymbolEditor(onBack: () -> Unit, initialTarget: String? = null) {
    val context = LocalContext.current
    val inputSettings = rememberKeyboardInputPreferences()
    val reverseSwipe = inputSettings.reverseSymbolSwipe
    val topGesture = if (inputSettings.symbolInputMode == SymbolInputMode.LONG_PRESS) "长按"
        else if (reverseSwipe) "上拉" else "下拉"
    val bottomGesture = if (reverseSwipe) "下拉" else "上拉"
    val scope = rememberCoroutineScope()
    var english by rememberSaveable { mutableStateOf(false) }
    // 合并键布局按键编辑：内置 14 键（FourteenKeySymbols）或某个自建双字母布局（CustomLayoutSymbols，存布局 id）；
    // null 是 26 键。不为 null 时 english 一定是 false。
    var merged by rememberSaveable { mutableStateOf<String?>(null) }
    val fourteen = merged == FOURTEEN
    var customLayouts by remember { mutableStateOf<List<CustomKeyboardLayout>>(emptyList()) }
    val customLayout = customLayouts.firstOrNull { it.id == merged }
    var selected by rememberSaveable { mutableStateOf("q") }
    var values by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var originalOverrides by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var originalValues by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var loaded by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    // 26 键之外的固定栏（九键、笔画、手写、常用符号）；null 表示正在编辑 26 键角标。
    var sideTarget by rememberSaveable { mutableStateOf(initialTarget?.takeIf { key ->
        com.kingzcheung.xime.ui.keyboard.SideSymbolTarget.entries.any { it.key == key } }) }
    var reload by remember { mutableStateOf(0) }
    var pendingTab by remember { mutableStateOf<Pair<Boolean, String?>?>(null) }
    var pendingMerged by remember { mutableStateOf<String?>(null) }
    var dirty by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var versions by remember { mutableStateOf<Map<String, Map<String, String>>>(emptyMap()) }
    var versionName by rememberSaveable { mutableStateOf("") }
    fun back() { if (!busy) { if (dirty) discard = true else onBack() } }
    BackHandler { back() }
    LaunchedEffect(english, merged, reload) {
        loaded = false
        val layouts = withContext(Dispatchers.IO) {
            KeysConfigHelper.loadConfig(context)
            runCatching { CustomKeyboardLayouts.load(context).filter(CustomLayoutSymbols::editable) }.getOrDefault(emptyList())
        }
        customLayouts = layouts
        val custom = layouts.firstOrNull { it.id == merged }
        // 正在改的自建布局已经删掉或拆回单字母：回到中文26键。
        if (merged != null && merged != FOURTEEN && custom == null) { merged = null; return@LaunchedEffect }
        // Read the same effective gestures used by the keyboard, including existing YAML overrides.
        values = withContext(Dispatchers.IO) {
            if (merged == FOURTEEN) KeysConfigHelper.fourteenSymbolEditorValues(context)
            else if (custom != null) KeysConfigHelper.customLayoutSymbolEditorValues(context, custom)
            else KeysConfigHelper.qwertySymbolEditorValues(context, english)
        }
        originalOverrides = if (merged == FOURTEEN) FourteenKeySymbols.load(context)
            else if (custom != null) CustomLayoutSymbols.load(context, custom)
            else QwertySwipeSymbols.load(context, english)
        val boardKeys = if (merged == FOURTEEN) FourteenKeySymbols.keys
            else custom?.let(CustomLayoutSymbols::keys) ?: QwertySwipeSymbols.keys.map(Char::toString)
        if (selected !in boardKeys) selected = boardKeys.first()
        versions = withContext(Dispatchers.IO) { QwertySwipeSymbols.versions(context) }
        originalValues = values
        dirty = false
        loaded = true
    }
    fun applyTab(nextEnglish: Boolean, nextSide: String?, nextMerged: String? = null) {
        val discarded = dirty
        english = nextEnglish; merged = nextMerged; sideTarget = nextSide; message = ""
        if (discarded) reload++
    }
    // 26 键、14 键、自建布局角标未保存时，切走前先确认是否放弃。
    fun changeTab(nextEnglish: Boolean, nextSide: String?, nextMerged: String? = null) {
        if (nextEnglish == english && nextSide == sideTarget && nextMerged == merged) return
        if (dirty && (nextSide != null || nextEnglish != english || nextMerged != merged)) {
            pendingTab = nextEnglish to nextSide; pendingMerged = nextMerged
        } else applyTab(nextEnglish, nextSide, nextMerged)
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text("按键符号") }, navigationIcon = {
            IconButton(onClick = { back() }, enabled = !busy) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回")
            }
        })
    }) { padding ->
    Column(Modifier.fillMaxSize().padding(padding).imePadding()
        .settingsVerticalScroll().padding(16.dp)) {
    // 一处编辑所有“某个位置的第二输入”：26 键角标与各固定栏，用标签页切换。
    val sideTargets = com.kingzcheung.xime.ui.keyboard.SideSymbolTarget.entries
    val sideIndex = sideTargets.indexOfFirst { it.key == sideTarget }
    val customIndex = customLayouts.indexOfFirst { it.id == merged }
    PrimaryScrollableTabRow(selectedTabIndex = if (sideIndex >= 0) 3 + customLayouts.size + sideIndex
        else if (customIndex >= 0) 3 + customIndex else if (fourteen) 2 else if (english) 1 else 0,
        edgePadding = 0.dp) {
        Tab(selected = sideTarget == null && !english && merged == null, onClick = { changeTab(false, null) }, enabled = !busy,
            text = { Text("中文26键") })
        Tab(selected = sideTarget == null && english, onClick = { changeTab(true, null) }, enabled = !busy,
            text = { Text("英文26键") })
        Tab(selected = sideTarget == null && fourteen, onClick = { changeTab(false, null, FOURTEEN) }, enabled = !busy,
            text = { Text("中文14键") }, modifier = Modifier.testTag("symbol-target:k14"))
        // 自建的双字母布局各有一页，标签用布局自己的名字；没有合并键的自建布局按 26 键位置，在「中文26键」里改。
        customLayouts.forEach { layout ->
            Tab(selected = sideTarget == null && merged == layout.id, onClick = { changeTab(false, null, layout.id) }, enabled = !busy,
                text = { Text(layout.name) }, modifier = Modifier.testTag("symbol-target:${layout.id}"))
        }
        sideTargets.forEach { target ->
            Tab(selected = sideTarget == target.key, onClick = { changeTab(english, target.key, merged) }, enabled = !busy,
                text = { Text(target.label) }, modifier = Modifier.testTag("symbol-target:${target.key}"))
        }
    }
    Spacer(Modifier.height(12.dp))
    val side = sideTargets.firstOrNull { it.key == sideTarget }
    if (side != null) SettingsSection(title = side.label) { SideSymbolEditor(side) }
    else SettingsSection(title = "字母键符号") {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("先点一个${if (merged != null) "键" else "字母"}，再在下面两个框里改它的上方、下方符号，最后点「保存符号」。" +
                "键盘上${topGesture}输入上方、${bottomGesture}输入下方；框里留空表示这个位置不放符号。",
                style = MaterialTheme.typography.bodySmall)
            Text(if (fourteen) "14 键全拼、双拼共用这一套，按整个键改：前两排上方是 1-0、下方是半角符号，" +
                    "第三排上下都是中文标点。这里写什么就输入什么，不随全角／半角变化。"
                else if (customLayout != null) "只有「${customLayout.name}」用这一套，按整个键改。预设和 14 键同一条规则：" +
                    "按从左到右、从上到下的顺序，前 10 个键上方是 1-0、下方是半角符号，其余键上下都是中文标点。" +
                    "这里写什么就输入什么，不随全角／半角变化；之后再合并或拆开的键回到预设。"
                else if (english) "英文26键有自己的一套半角符号，换了字母排列也按位置用这一套，点「恢复预设」还原。"
                else "全拼、双拼等中文26键共用这一套，换了字母排列（Cyletix10、Colemak 等）也按位置用这一套：" +
                    "上方保留数字和中文标点，下方默认留空，可以补上中文符号。英文半角标点不用于这些角标；" +
                    "需要半角标点时可切到英文键盘。空格两边的逗号、句号仍跟随全角／半角设置。",
                style = MaterialTheme.typography.bodySmall)
            val boardRows = if (fourteen) FourteenKeySymbols.rows
                else customLayout?.let(CustomLayoutSymbols::rows)
                ?: QwertySwipeSymbols.rows.map { row -> row.map(Char::toString) }
            // 自建布局和键盘上一样按字母数分键宽（合并键两格宽），每排居中；26 键、14 键每键一格。
            // 打开「合并键均匀排布」时同键盘一样，合并键只比单字母键宽三分之一。
            fun width(key: String): Double = com.kingzcheung.xime.ui.keyboard.letterKeySpan(key, customLayout != null,
                inputSettings.evenMergedKeys).toDouble()
            val rowSlots = boardRows.maxOf { row -> row.sumOf(::width) }
            boardRows.forEach { row ->
                val units = row.sumOf(::width)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (units < rowSlots - 1e-3) Spacer(Modifier.weight(((rowSlots - units) / 2).toFloat()))
                    row.forEach { key ->
                        Surface(modifier = Modifier.weight(width(key).toFloat()).height(64.dp).testTag("symbol-editor-key:$key")
                            .clickable(enabled = loaded && !busy) { selected = key },
                            shape = RoundedCornerShape(8.dp),
                            color = if (selected == key) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.SpaceEvenly) {
                                Text(values["up.$key"].orEmpty(), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                Text(key.uppercase(), style = MaterialTheme.typography.titleMedium)
                                Text(values["down.$key"].orEmpty(), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                    }
                    if (units < rowSlots - 1e-3) Spacer(Modifier.weight(((rowSlots - units) / 2).toFloat()))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("up" to "上方（$topGesture）", "down" to "下方（$bottomGesture）").forEach { (direction, label) ->
                    val id = "$direction.$selected"
                    OutlinedTextField(value = values[id].orEmpty(), onValueChange = { value ->
                        val symbol = if (!english && merged == null) QwertySwipeSymbols.withoutEnglishPunctuation(value) else value
                        values = values + (id to symbol); dirty = true
                        message = if (symbol != value) "中文26键不使用英文半角标点" else ""
                    }, label = { Text("${selected.uppercase()} $label") }, singleLine = true,
                        enabled = loaded && !busy, modifier = Modifier.weight(1f).testTag("symbol-editor-$direction"))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // 中英文一致：点了立即恢复并保存。英文清掉修改即预设；中文写入预设符号（覆盖自定义 YAML）。
                TextButton(enabled = loaded && !busy, onClick = {
                    busy = true
                    val board = fourteen
                    val custom = customLayout
                    // 自建布局没有 YAML 那一层，清掉修改就是预设。
                    val preset = if (english || custom != null) emptyMap() else buildMap {
                        (if (board) FourteenKeySymbols.up else QwertySwipeSymbols.up).forEach { (k, v) -> put("up.$k", v) }
                        (if (board) FourteenKeySymbols.down else QwertySwipeSymbols.down).forEach { (k, v) -> put("down.$k", v) }
                    }
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) {
                            if (board) FourteenKeySymbols.save(context, preset)
                            else if (custom != null) CustomLayoutSymbols.save(context, custom, preset)
                            else QwertySwipeSymbols.save(context, english, preset)
                        } }
                            .onSuccess { message = if (board) "中文14键已恢复预设" else if (custom != null) "「${custom.name}」已恢复预设"
                                else if (english) "英文26键已恢复预设" else "中文26键已恢复预设"; reload++ }
                            .onFailure { message = "保存失败：${it.message}" }
                        busy = false
                    }
                }) { Text("恢复预设") }
                Button(enabled = loaded && dirty && !busy, onClick = {
                    busy = true
                    val displayedSnapshot = values
                    val snapshot = originalOverrides + values.filter { (key, value) -> originalValues[key] != value }
                    val board = fourteen
                    val custom = customLayout
                    scope.launch {
                        runCatching { withContext(Dispatchers.IO) {
                            if (board) FourteenKeySymbols.save(context, snapshot)
                            else if (custom != null) CustomLayoutSymbols.save(context, custom, snapshot)
                            else QwertySwipeSymbols.save(context, english, snapshot)
                        } }
                            .onSuccess { originalOverrides = snapshot; originalValues = displayedSnapshot; dirty = false; message = "已保存，键盘上立即生效" }
                            .onFailure { message = "保存失败：${it.message}" }
                        busy = false
                    }
                }) { Text(if (busy) "保存中…" else "保存符号") }
            }
            if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodySmall)
            // 布局版本存的是 26 键 52 个位置，14 键、自建布局页不显示。
            if (!english && merged == null) {
                HorizontalDivider()
                Text("布局版本", style = MaterialTheme.typography.titleSmall)
                Text("把当前这套另存为版本，以后可以一键载入切换；载入后点「保存符号」生效。",
                    style = MaterialTheme.typography.bodySmall)
                versions.keys.forEach { name ->
                    Row(Modifier.fillMaxWidth().testTag("symbol-version:$name"), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(enabled = loaded && !busy, onClick = {
                            values = versions.getValue(name).mapValues { QwertySwipeSymbols.withoutEnglishPunctuation(it.value) }
                            dirty = true
                            message = "已载入「$name」，点「保存符号」后生效"
                        }) { Text("载入") }
                        TextButton(enabled = !busy, onClick = {
                            runCatching { QwertySwipeSymbols.deleteVersion(context, name) }
                                .onSuccess { versions = QwertySwipeSymbols.versions(context); message = "已删除「$name」" }
                                .onFailure { message = "删除失败：${it.message}" }
                        }) { Text("删除") }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = versionName, onValueChange = { versionName = it },
                        label = { Text("版本名称") }, singleLine = true, enabled = loaded && !busy,
                        modifier = Modifier.weight(1f).testTag("symbol-version-name"))
                    Button(enabled = loaded && !busy && QwertySwipeSymbols.versionName(versionName).isNotEmpty(), onClick = {
                        val name = QwertySwipeSymbols.versionName(versionName)
                        runCatching { QwertySwipeSymbols.saveVersion(context, name, values) }
                            .onSuccess {
                                versions = QwertySwipeSymbols.versions(context); versionName = ""
                                message = "已另存为「$name」，同名版本会被覆盖"
                            }
                            .onFailure { message = "另存失败：${it.message}" }
                    }) { Text("另存为版本") }
                }
            }
        }
    }
    }
    }
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("放弃未保存的符号修改？") },
        confirmButton = { TextButton(onClick = { discard = false; onBack() }) { Text("放弃") } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text("继续编辑") } })
    pendingTab?.let { (nextEnglish, nextSide) ->
        AlertDialog(onDismissRequest = { pendingTab = null }, title = { Text("放弃未保存的符号修改？") },
            confirmButton = { TextButton(onClick = { pendingTab = null; applyTab(nextEnglish, nextSide, pendingMerged) }) { Text("放弃") } },
            dismissButton = { TextButton(onClick = { pendingTab = null }) { Text("继续编辑") } })
    }
}

/** [merged] 里表示内置中文 14 键；其他值是自建布局 id。 */
private val FOURTEEN = InputLayout.MERGED14.id
