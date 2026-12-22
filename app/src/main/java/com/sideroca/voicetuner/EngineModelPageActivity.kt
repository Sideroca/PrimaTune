package com.sideroca.voicetuner

import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.sideroca.xiting.ui.core.codec.Json
import com.sideroca.xiting.ui.core.codec.ThemePackCodec
import com.sideroca.xiting.ui.core.layout.LayoutResolver
import com.sideroca.xiting.ui.core.model.BackgroundSpec
import com.sideroca.xiting.ui.core.model.CanvasSpec
import com.sideroca.xiting.ui.core.model.DocumentMetadata
import com.sideroca.xiting.ui.core.model.FillSpec
import com.sideroca.xiting.ui.core.model.HostKind
import com.sideroca.xiting.ui.core.model.LabelOverride
import com.sideroca.xiting.ui.core.model.LabelSpec
import com.sideroca.xiting.ui.core.model.LayoutProfile
import com.sideroca.xiting.ui.core.model.Layer
import com.sideroca.xiting.ui.core.model.NodeDef
import com.sideroca.xiting.ui.core.model.NodeOverride
import com.sideroca.xiting.ui.core.model.NodeType
import com.sideroca.xiting.ui.core.model.PaintSpec
import com.sideroca.xiting.ui.core.model.ResolvedNode
import com.sideroca.xiting.ui.core.model.ShapeSpec
import com.sideroca.xiting.ui.core.model.StrokeSpec
import com.sideroca.xiting.ui.core.model.TextAlign
import com.sideroca.xiting.ui.core.model.TransformSpec
import com.sideroca.xiting.ui.core.model.UiDocument
import com.sideroca.xiting.ui.core.model.UiRect
import com.sideroca.xiting.ui.renderer.UiPageEditorOverlay
import com.sideroca.xiting.ui.renderer.UiPageView
import java.io.File
import kotlin.math.max

/**
 * M1 first real page: 玲珑调音「设置 → 模型」页的引擎版（真实 Store / TtsProviders / 交互）。
 * 暂以独立预览 Activity 接入，验证后再替换 SettingsActivity 的 pageModel。
 */
class EngineModelPageActivity : AppCompatActivity() {

    private lateinit var store: Store
    private lateinit var pageView: UiPageView
    private lateinit var scroll: ScrollView
    private lateinit var colors: Skin.Colors
    private var currentTab = "voice"
    private val fields = LinkedHashMap<String, EditText>()
    private val currentNodes = LinkedHashMap<String, NodeDef>()
    private lateinit var editorOverlay: UiPageEditorOverlay
    private lateinit var editButton: TextView
    private lateinit var editTools: LinearLayout
    private lateinit var modeButton: TextView
    private lateinit var profileButton: TextView
    private val activeProfileByTab = HashMap<String, String>()
    private var editMode = false
    private var currentCanvasHeight = 2400f
    private var currentOverrides: MutableMap<String, NodeOverride> = HashMap()
    private val overridesByTab = HashMap<String, MutableMap<String, NodeOverride>>()

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        colors = Skin.colors(this)
        Skin.applyWindow(this, colors)

        val root = FrameLayout(this).apply { setBackgroundColor(colors.bg) }
        scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            setBackgroundColor(colors.bg)
        }
        pageView = UiPageView(this).also {
            scroll.addView(it, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        root.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        editorOverlay = UiPageEditorOverlay(this, pageView).apply {
            visibility = android.view.View.GONE
            onNodeRectChanged = { id, rect ->
                ensureEditingProfile()
                currentOverrides[id] = (currentOverrides[id] ?: NodeOverride()).copy(rect = rect)
                rebuildCurrentPage()
            }
            onLabelOffsetChanged = { id, dx, dy ->
                ensureEditingProfile()
                val old = currentOverrides[id]
                val oldLabel = old?.label
                currentOverrides[id] = (old ?: NodeOverride()).copy(
                    label = (oldLabel ?: LabelOverride()).copy(offsetX = dx, offsetY = dy)
                )
                rebuildCurrentPage()
            }
        }
        pageView.addView(editorOverlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val toolbar = buildToolbar()
        root.addView(toolbar, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ).apply { bottomMargin = dp(18f); leftMargin = dp(10f); rightMargin = dp(10f) })
        setContentView(root)

        pageView.setOnNodeClickListener { node -> if (!editMode) onNodeClick(node) }
        showTab("voice")
    }

    private fun buildToolbar(): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xCC1B1F24.toInt())
            setPadding(dp(8f), dp(6f), dp(8f), dp(6f))
        }
        editButton = toolbarText("编辑布局") { toggleEditMode() }
        bar.addView(editButton, LinearLayout.LayoutParams(0, dp(42f), 1f).apply { rightMargin = dp(4f) })
        profileButton = toolbarText("布局:原版") { toggleProfile() }
        bar.addView(profileButton, LinearLayout.LayoutParams(0, dp(42f), 1f).apply { rightMargin = dp(4f) })
        editTools = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = if (editMode) android.view.View.VISIBLE else android.view.View.GONE
        }
        modeButton = toolbarText("节点") {
            editorOverlay.mode = if (editorOverlay.mode == UiPageEditorOverlay.Mode.NODE)
                UiPageEditorOverlay.Mode.LABEL else UiPageEditorOverlay.Mode.NODE
            modeButton.text = if (editorOverlay.mode == UiPageEditorOverlay.Mode.NODE) "节点" else "文字"
            toast(if (editorOverlay.mode == UiPageEditorOverlay.Mode.NODE) "拖动节点位置 / 拖右下角改大小" else "拖动选中节点的文字位置")
        }
        editTools.addView(modeButton, LinearLayout.LayoutParams(0, dp(42f), 1f).apply { rightMargin = dp(4f) })
        editTools.addView(toolbarText("还原") {
            editorOverlay.selectedId?.let { id ->
                currentOverrides.remove(id)
                rebuildCurrentPage()
                editorOverlay.selectedId = null
            }
        }, LinearLayout.LayoutParams(0, dp(42f), 1f).apply { rightMargin = dp(4f) })
        editTools.addView(toolbarText("保存布局") {
            persistOverrides(currentTab)
            toast("布局已保存到本地")
        }, LinearLayout.LayoutParams(0, dp(42f), 1f))
        bar.addView(editTools, LinearLayout.LayoutParams(0, dp(42f), 2.2f))
        return bar
    }

    private fun toolbarText(text: String, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        textSize = 12.5f
        gravity = Gravity.CENTER
        setTextColor(0xFFF4F7FA.toInt())
        setPadding(dp(6f), 0, dp(6f), 0)
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }
    }

    private fun toggleEditMode() {
        editMode = !editMode
        editorOverlay.visibility = if (editMode) android.view.View.VISIBLE else android.view.View.GONE
        editTools.visibility = if (editMode) android.view.View.VISIBLE else android.view.View.GONE
        editButton.text = if (editMode) "退出编辑" else "编辑布局"
        if (!editMode) {
            persistOverrides(currentTab)
            editorOverlay.selectedId = null
        } else {
            toast("点控件选中；拖动移动；右下角手柄改大小；空白处可滚动")
        }
    }

    private fun showTab(tab: String) {
        currentTab = tab
        colors = Skin.colors(this)
        currentOverrides = overridesByTab.getOrPut(tab) { loadOverrides(tab) }
        if (!activeProfileByTab.containsKey(tab)) {
            val saved = getSharedPreferences("ui_engine_editor", 0).getString("profile_$tab", null)
            activeProfileByTab[tab] = saved ?: if (currentOverrides.isNotEmpty()) "user" else "default"
        }
        pageView.clearHosts()
        fields.clear()
        currentNodes.clear()
        val y = if (tab == "voice") buildVoicePage() else buildPolishPage()
        currentCanvasHeight = max(2400f, y + 180f)
        rebuildCurrentPage()
        editorOverlay.selectedId = null
        updateProfileButton()
    }

    private fun rebuildCurrentPage() {
        val doc = UiDocument(
            metadata = DocumentMetadata(
                pageId = "settings.model.$currentTab",
                title = "模型与接口",
                canvas = CanvasSpec(1373f, currentCanvasHeight),
            ),
            nodes = LinkedHashMap(currentNodes),
            profiles = linkedMapOf(
                "default" to LayoutProfile(
                    id = "default", name = "原版布局", extends = null,
                    background = BackgroundSpec(color = colors.bg),
                ),
                "user" to LayoutProfile(
                    id = "user", name = "自定义布局", extends = "default",
                    overrides = currentOverrides.toMap(),
                ),
            ),
            defaultProfileId = activeProfileByTab[currentTab] ?: "default",
        )
        pageView.setPage(LayoutResolver.resolve(doc, "default"))
    }

    private fun ensureEditingProfile() {
        if ((activeProfileByTab[currentTab] ?: "default") != "user") {
            activeProfileByTab[currentTab] = "user"
            persistActiveProfile()
            updateProfileButton()
        }
    }

    private fun updateProfileButton() {
        if (::profileButton.isInitialized) {
            profileButton.text = if ((activeProfileByTab[currentTab] ?: "default") == "user") "布局:自定义" else "布局:原版"
        }
    }

    private fun toggleProfile() {
        if (editMode) toggleEditMode()
        val cur = activeProfileByTab[currentTab] ?: "default"
        activeProfileByTab[currentTab] = if (cur == "user") "default" else "user"
        persistActiveProfile()
        rebuildCurrentPage()
        updateProfileButton()
        toast(if (activeProfileByTab[currentTab] == "default") "已切回原版布局" else "已切到自定义布局")
    }

    private fun persistActiveProfile() {
        val ed = getSharedPreferences("ui_engine_editor", 0).edit()
        for ((tab, id) in activeProfileByTab) ed.putString("profile_$tab", id)
        ed.apply()
    }

    private fun profileFile(tab: String): File = File(filesDir, "ui_engine_model_${tab}_profile.json")

    private fun loadOverrides(tab: String): MutableMap<String, NodeOverride> {
        val f = profileFile(tab)
        if (!f.isFile) return HashMap()
        return runCatching {
            val p = ThemePackCodec.decodeLayout(Json.parse(f.readText(Charsets.UTF_8)))
            p.overrides.toMutableMap()
        }.getOrElse { HashMap() }
    }

    private fun persistOverrides(tab: String) {
        runCatching {
            val profile = LayoutProfile(
                id = "user", name = "用户布局", extends = "default",
                overrides = (overridesByTab[tab] ?: currentOverrides).toMap()
            )
            profileFile(tab).writeText(Json.stringify(ThemePackCodec.encodeLayout(profile), pretty = true), Charsets.UTF_8)
        }
    }

    override fun onPause() {
        super.onPause()
        persistOverrides(currentTab)
        persistActiveProfile()
    }

    private fun addText(id: String, x: Float, y: Float, w: Float, h: Float, text: String, size: Float, color: Int, align: TextAlign = TextAlign.LEFT) {
        currentNodes[id] = NodeDef(
            id = id, type = NodeType.TEXT, layer = Layer.CONTENT,
            defaultGeometry = UiRect(x, y, w, h),
            label = LabelSpec(text = text, fontSize = size, color = color, align = align),
        )
    }

    private fun addCard(id: String, x: Float, y: Float, w: Float, h: Float) {
        currentNodes[id] = NodeDef(
            id = id, type = NodeType.SHAPE, layer = Layer.CONTENT,
            defaultGeometry = UiRect(x, y, w, h),
            defaultShape = ShapeSpec.RoundRect(56f),
            defaultPaint = PaintSpec(
                fill = FillSpec.Solid(colors.card),
                stroke = StrokeSpec(colors.line, 2.5f),
            ),
            defaultTransform = TransformSpec(z = -2f),
        )
    }

    private fun addButton(id: String, x: Float, y: Float, w: Float, h: Float, text: String, behavior: String, primary: Boolean = false) {
        currentNodes[id] = NodeDef(
            id = id, type = NodeType.COMPONENT, layer = Layer.CONTENT,
            behaviorId = behavior,
            defaultGeometry = UiRect(x, y, w, h),
            defaultShape = ShapeSpec.RoundRect(34f),
            defaultPaint = PaintSpec(
                fill = FillSpec.Solid(if (primary) colors.acc else colors.card2),
                stroke = StrokeSpec(if (primary) colors.acc else colors.line, 2.5f),
            ),
            label = LabelSpec(
                text = text, fontSize = 40f,
                color = if (primary) colors.onAcc else colors.txt,
                align = TextAlign.CENTER,
            ),
            defaultTransform = TransformSpec(z = 1f),
        )
    }

    private fun addChip(id: String, x: Float, y: Float, w: Float, h: Float, text: String, behavior: String, selected: Boolean) {
        currentNodes[id] = NodeDef(
            id = id, type = NodeType.COMPONENT, layer = Layer.CONTENT,
            behaviorId = behavior,
            defaultGeometry = UiRect(x, y, w, h),
            defaultShape = ShapeSpec.RoundRect(h / 2f),
            defaultPaint = PaintSpec(
                fill = FillSpec.Solid(if (selected) colors.sel else colors.card2),
                stroke = StrokeSpec(if (selected) colors.sel else colors.line, 2.5f),
            ),
            label = LabelSpec(
                text = text, fontSize = 32f,
                color = if (selected) colors.onAcc else colors.dim,
                align = TextAlign.CENTER,
            ),
            defaultTransform = TransformSpec(z = 1f),
        )
    }

    private fun addHost(id: String, x: Float, y: Float, w: Float, h: Float, hint: String = "", multiline: Boolean = false): EditText {
        currentNodes[id] = NodeDef(
            id = id, type = NodeType.HOST, layer = Layer.CONTENT, hostKind = HostKind.INPUT,
            defaultGeometry = UiRect(x, y, w, h),
            defaultShape = ShapeSpec.RoundRect(24f),
            defaultPaint = PaintSpec(
                fill = FillSpec.Solid(colors.card2),
                stroke = StrokeSpec(colors.line, 2f),
            ),
        )
        val et = EditText(this).apply {
            background = null
            setTextColor(colors.txt)
            setHintTextColor(colors.hint)
            textSize = 14f
            setHint(hint)
            setPadding(dp(12f), dp(7f), dp(12f), dp(7f))
            isSingleLine = !multiline
            inputType = if (multiline) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE else InputType.TYPE_CLASS_TEXT
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
        }
        fields[id] = et
        pageView.bindHost(id, et)
        return et
    }

    private fun addTabBar(): Float {
        addText("title", 60f, 36f, 1000f, 110f, "模型与接口", 72f, colors.txt)
        addText("subtitle", 60f, 140f, 1200f, 60f, "玲珑调音 · 引擎渲染真实页面（M1 预览）", 34f, colors.dim)
        addButton("tab.voice", 60f, 224f, 320f, 96f, "语音", "tab.voice", primary = currentTab == "voice")
        addButton("tab.polish", 400f, 224f, 320f, 96f, "润色", "tab.polish", primary = currentTab == "polish")
        return 360f
    }

    private fun labelAndHost(key: String, label: String, y: Float, value: String, hint: String = "", multiline: Boolean = false, height: Float = 132f): Float {
        addText("$key.label", 96f, y, 1100f, 56f, label, 36f, colors.dim)
        val et = addHost(key, 96f, y + 64f, 1180f, height, hint, multiline)
        et.setText(value)
        return y + 64f + height + 28f
    }

    private fun buildVoicePage(): Float {
        var y = addTabBar()
        val pid = store.providerId
        val p = TtsProviders.byId(pid) ?: TtsProviders.all.first()
        val cardTop = y - 10f
        addText("f.provider.label", 96f, y, 1100f, 56f, getString(R.string.label_llm_provider), 36f, colors.dim)
        y += 60f
        val providerEt = addHost("f.provider", 96f, y, 1180f, 132f, "输入或选择厂商")
        providerEt.setText(TtsProviders.display(p))
        y += 132f + 26f

        var cx = 96f
        var cy = y
        val maxX = 1276f
        for (prov in TtsProviders.all) {
            val w = max(190f, prov.name.length * 36f + 70f)
            if (cx + w > maxX) { cx = 96f; cy += 100f }
            addChip("chip.provider.${prov.id}", cx, cy, w, 82f, prov.name, "provider:${prov.id}", prov.id == pid)
            cx += w + 18f
        }
        y = cy + 82f + 40f

        val keyValue = store.providerKey(pid).ifBlank { if (pid == "aliyun-bailian") store.apiKey else "" }
        y = labelAndHost("f.base", "接口地址 Base URL", y, store.providerBaseUrl(pid), "https://...")
        y = labelAndHost("f.path", "端点路径 / Path", y, store.providerPath(pid), "留空 = 使用厂商默认")
        y = labelAndHost("f.auth", "鉴权方式 / Auth", y, store.providerAuth(pid), "例如 Authorization")
        y = labelAndHost("f.key", "API Key（${p.name}）", y, keyValue, p.keyHint)
        y = labelAndHost("f.ws", "业务空间 / GroupId", y, store.workspace, "业务空间 / GroupId")
        y = labelAndHost("f.model", "默认模型", y, store.lastModel, TtsProviders.modelsOf(pid).firstOrNull().orEmpty())

        val bw = 360f
        addButton("btn.paste", 96f, y, bw, 104f, "粘贴 Key", "voice.paste")
        addButton("btn.save", 96f + bw + 30f, y, bw, 104f, "保存 API", "voice.save", primary = true)
        addButton("btn.addModel", 96f + (bw + 30f) * 2f, y, bw, 104f, "＋ 添加模型", "voice.addModel")
        y += 104f + 40f
        addButton("btn.saveBottom", 96f, y, 1180f, 112f, "保存并返回", "voice.saveExit", primary = true)
        y += 112f + 30f
        addCard("voice.card", 54f, cardTop, 1265f, y - cardTop + 30f)
        return y
    }

    private fun buildPolishPage(): Float {
        var y = addTabBar()
        addCard("polish.card", 54f, y - 10f, 1265f, 3000f)
        addText("polish.note", 96f, y, 1180f, 70f, "LLM 润色 / 翻译配置（真实 Store）", 36f, colors.dim)
        y += 80f
        val preset = LlmPresets.match(store.llmBaseUrl)
        y = labelAndHost("f.llmProvider", "LLM 厂商", y, preset?.label ?: "", "可留空", height = 120f)
        y = labelAndHost("f.llmBase", "Base URL", y, store.llmBaseUrl, "https://api.deepseek.com/v1")
        y = labelAndHost("f.llmKey", "API Key", y, store.llmKey, "sk-...")
        y = labelAndHost("f.llmModel", "模型", y, store.llmModel, "deepseek-chat")
        y = labelAndHost("f.llmMaxTokens", "最大输出 Tokens（0 = 不限）", y, if (store.llmMaxTokens > 0) store.llmMaxTokens.toString() else "", "0", height = 120f)
        y = labelAndHost("f.llmTemp", "温度（留空 = 模型默认）", y, if (store.llmTemp >= 0) (store.llmTemp / 10.0).toString() else "", "0.7", height = 120f)
        y = labelAndHost("f.llmLevel", "思考档位（off / low / high 等）", y, store.llmLevel, "留空 = 不发送", height = 120f)
        y = labelAndHost("f.llmPrompt", "润色系统提示词", y, store.llmPrompt.ifBlank { LlmClient.DEFAULT_PROMPT }, "留空 = 内置默认", multiline = true, height = 300f)
        y = labelAndHost("f.transPrompt", "翻译系统提示词", y, store.transPrompt.ifBlank { LlmClient.DEFAULT_TRANS_PROMPT }, "留空 = 内置默认", multiline = true, height = 260f)
        y = labelAndHost("f.transEmail", "翻译收件邮箱", y, store.transEmail, "可选", height = 120f)
        y = labelAndHost("f.llmExtra", "补充说明", y, store.llmExtra, "可选：例如这个音色是谁", multiline = true, height = 240f)
        addButton("btn.polishSave", 96f, y, 1180f, 112f, "保存 LLM 配置", "polish.save", primary = true)
        y += 112f + 40f
        // shrink card to actual content
        currentNodes["polish.card"] = NodeDef(
            id = "polish.card", type = NodeType.SHAPE, layer = Layer.CONTENT,
            defaultGeometry = UiRect(54f, 350f, 1265f, y - 350f + 30f),
            defaultShape = ShapeSpec.RoundRect(56f),
            defaultPaint = PaintSpec(fill = FillSpec.Solid(colors.card), stroke = StrokeSpec(colors.line, 2.5f)),
            defaultTransform = TransformSpec(z = -2f),
        )
        return y
    }

    private fun onNodeClick(node: ResolvedNode) {
        val b = node.behaviorId ?: return
        when {
            b == "tab.voice" -> if (currentTab != "voice") {
                if (currentTab == "polish") savePolishFields()
                persistOverrides(currentTab)
                val sy = scroll.scrollY
                showTab("voice")
                scroll.post { scroll.scrollTo(0, sy) }
            }
            b == "tab.polish" -> if (currentTab != "polish") {
                if (currentTab == "voice") saveVoiceFields()
                persistOverrides(currentTab)
                val sy = scroll.scrollY
                showTab("polish")
                scroll.post { scroll.scrollTo(0, sy) }
            }
            b == "voice.paste" -> {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                val clip = cm?.primaryClip
                if (clip != null && clip.itemCount > 0) {
                    fields["f.key"]?.setText(clip.getItemAt(0).coerceToText(this).toString().trim())
                    toast(getString(R.string.toast_pasted_key))
                } else toast(getString(R.string.toast_clip_empty))
            }
            b == "voice.save" -> { saveVoiceFields(); toast(getString(R.string.toast_saved)) }
            b == "voice.saveExit" -> { saveVoiceFields(); toast(getString(R.string.toast_saved)); finish() }
            b == "voice.addModel" -> {
                saveVoiceFields()
                ModelAddDialog.show(this, store) { added, _ ->
                    if (!added.isNullOrBlank()) fields["f.model"]?.setText(added)
                }
            }
            b == "polish.save" -> { savePolishFields(); toast(getString(R.string.toast_saved)) }
            b.startsWith("provider:") -> {
                val id = b.removePrefix("provider:")
                if (TtsProviders.byId(id) != null) {
                    saveVoiceFields()
                    store.providerId = id
                    val models = TtsProviders.modelsOf(id, store.customModels(id))
                    if (store.lastModel.isBlank() || store.lastModel !in models) store.lastModel = models.firstOrNull().orEmpty()
                    val sy = scroll.scrollY
                    showTab("voice")
                    scroll.post { scroll.scrollTo(0, sy) }
                }
            }
        }
    }

    private fun saveVoiceFields(): Boolean {
        if (currentTab != "voice" || fields.isEmpty()) return false
        val rawProvider = fields["f.provider"]?.text?.toString().orEmpty()
        var pid = store.providerId
        val typedId = TtsProviders.idOf(rawProvider)
        if (TtsProviders.byId(typedId) != null) {
            pid = typedId
        } else {
            val norm = rawProvider.lowercase().filter { !it.isWhitespace() }
            TtsProviders.all.firstOrNull {
                it.name.lowercase().filter { c -> !c.isWhitespace() }.contains(norm) || it.id.lowercase().contains(norm)
            }?.let { pid = it.id }
        }
        store.providerId = pid
        val key = fields["f.key"]?.text?.toString().orEmpty().trim()
        store.setProviderKey(pid, key)
        if (pid == "aliyun-bailian") store.apiKey = key
        store.workspace = fields["f.ws"]?.text?.toString().orEmpty().trim()
        val modelId = TtsProviders.modelIdOf(fields["f.model"]?.text?.toString().orEmpty())
        if (modelId.isNotBlank()) store.lastModel = modelId
        store.setProviderBaseUrl(pid, fields["f.base"]?.text?.toString().orEmpty())
        store.setProviderPath(pid, fields["f.path"]?.text?.toString().orEmpty())
        store.setProviderAuth(pid, fields["f.auth"]?.text?.toString().orEmpty())
        store.addProviderBaseUrlToHistory(pid, store.providerBaseUrl(pid))
        store.addProviderKeyToHistory(pid, key)
        return true
    }

    private fun savePolishFields(): Boolean {
        if (currentTab != "polish" || fields.isEmpty()) return false
        store.llmBaseUrl = fields["f.llmBase"]?.text?.toString().orEmpty()
        store.llmKey = fields["f.llmKey"]?.text?.toString().orEmpty().trim()
        store.llmModel = fields["f.llmModel"]?.text?.toString().orEmpty()
        store.llmMaxTokens = fields["f.llmMaxTokens"]?.text?.toString()?.trim()?.toIntOrNull() ?: 0
        store.llmTemp = ((fields["f.llmTemp"]?.text?.toString()?.trim()?.toDoubleOrNull() ?: -0.1) * 10).toInt()
        store.llmLevel = fields["f.llmLevel"]?.text?.toString().orEmpty().trim()
        store.llmPrompt = fields["f.llmPrompt"]?.text?.toString().orEmpty()
        store.transPrompt = fields["f.transPrompt"]?.text?.toString().orEmpty()
        store.transEmail = fields["f.transEmail"]?.text?.toString().orEmpty().trim()
        store.llmExtra = fields["f.llmExtra"]?.text?.toString().orEmpty().trim()
        return true
    }
}
