package com.sideroca.voicetuner

import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.Base64
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale

/**
 * 语音调控台 v0.2
 * 调参面板 → 百炼 CosyVoice 直连合成 → 试听 / 保存 / 分享 → 本地记录（回填、重抽）
 */
class MainActivity : AppCompatActivity() {

    // ---------------------------------------------------------------- 数据
    private data class Voice(val name: String, val id: String, val note: String)

    private data class Fmt(val key: String, val label: String, val format: String, val sampleRate: Int, val bitRate: Int?, val ext: String)

    private data class InstrChip(val label: String, val text: String, val forVoice: String? = null)

    private class BadJsonException(val label: String) : Exception()

    private data class RowRef(val take: Take, val playBtn: TextView, val prog: SeekLineView)

    private val voices = VoiceCatalog.builtIn.map { Voice(it.first, it.second, it.third) }
    private val customLabel get() = getString(R.string.vc_custom)

    private val formats = listOf(
        Fmt("wav24", "wav24 · 推荐", "wav", 24000, null, "wav"),
        Fmt("wav48", "wav48", "wav", 48000, null, "wav"),
        Fmt("wav16", "wav16", "wav", 16000, null, "wav"),
        Fmt("mp3_256", "mp3_256", "mp3", 24000, null, "mp3"),
        Fmt("mp3_128", "mp3_128", "mp3", 16000, null, "mp3")
    )

    /** 当前厂商**实际可选**的格式（按 TtsProviders.formats 过滤后的子集）——下拉与生成都用它 */
    private var fmtList: List<Fmt> = formats
    private var lastChipTheme: String? = null
    private var k5PlateMode = false
    private var tsPlateMode = false
    private var lastLayoutKey: String? = null
    private var k5StatusWrap: FrameLayout? = null
    private var scopeEditSession: ScopeEditSession? = null
    private var k5EditBall: K5EditBall? = null
    private var genShakeAnim: android.animation.ValueAnimator? = null
    private val pauseBadges = java.util.WeakHashMap<View, android.graphics.drawable.Drawable>()

    private val instrChips = listOf(
        InstrChip("温柔", "语气温柔治愈，语速偏慢，像在轻声安慰"),
        InstrChip("开心", "语气开心活泼，语速稍快，句尾轻快上扬"),
        InstrChip("悲伤", "语气悲伤低沉，语速缓慢，带一点哽咽感"),
        InstrChip("平静", "语气平静自然，语速平稳"),
        InstrChip("战斗", "语气凌厉果断，短促有力，字字分明"),
        InstrChip("从容讲述", "语气自信从容，带一点骄傲与得意；重点词稍加重音，句间有停顿；语速从容偏慢，情感有起伏。"),
        InstrChip("热情安利", "热情安利新发现：语气明亮带笑意，句尾轻快上扬；重点词稍加重音，句间留出停顿；语速从容不赶。"),
        InstrChip("演讲感", "像一段演讲：开场平稳，讲到重点时情绪上扬、放慢并加重；句间有呼吸感，结尾干脆有力。"),
        InstrChip("惊喜分享", "像对前辈分享惊喜：声音温柔轻软，但讲到重点时忍不住兴奋，语调明显起伏。"),
        InstrChip("艾丽妮·默认", "语气清冷平稳，带着审慎的高傲，吐字干脆利落", "艾丽妮"),
        InstrChip("艾丽妮·柔和", "语气放软放缓，带有一点不易察觉的温和与关切", "艾丽妮"),
        InstrChip("艾丽妮·不耐烦", "语气冷淡，语速略快，透出些许不耐烦", "艾丽妮"),
        InstrChip("艾雅法拉·默认", "声音温柔轻快，亲切自然，带一点点害羞", "艾雅法拉"),
        InstrChip("艾雅法拉·认真", "语气认真专注，语速平稳，像在耐心讲解研究", "艾雅法拉"),
        InstrChip("艾雅法拉·害羞", "声音轻软迟疑，带一点腼腆和试探", "艾雅法拉")
    )

    // ---------------------------------------------------------------- 语言选择（预置）
    private val langPresets = listOf(
        "zh" to "中文", "en" to "英语", "ja" to "日语", "ko" to "韩语",
        "de" to "德语", "fr" to "法语", "ru" to "俄语", "es" to "西班牙语",
        "it" to "意大利语", "pt" to "葡萄牙语", "th" to "泰语", "vi" to "越南语", "id" to "印尼语"
    )
    private val langSel = LinkedHashSet<String>()

    private val cTxt = Color.parseColor("#E8EEF8")
    private val cDim = Color.parseColor("#8D99AD")
    /** 破坏性动作（删除）的强调色：**跟随主题**（用户 2026-10-05：不要固定的红） */
    private fun deleteRed(): Int = Skin.colors(this).acc

    // ---------------------------------------------------------------- 状态
    private lateinit var store: Store
    private val client = DashScopeClient()
    private val mainHandler = Handler(Looper.getMainLooper())

    private val takes = mutableListOf<Take>()
    private val rowRefs = mutableListOf<RowRef>()
    /** 快速删除（整框 / 整版清空）判定：单次按住删除键连续删除 ≥1.8s；中断超过该间隔即视为松开 */
    private val HOLD_DEL_MS = 1800L
    private val HOLD_DEL_GAP_MS = 600L
    /** 情绪描述框快速删除：按住约 1.5s（加上输入法首次重复延迟约 2s） */
    private val INSTR_HOLD_DEL_MS = 1500L
    /** 模型下拉当前对应的厂商 + 自定义模型签名（避免重复重设 adapter 把展开的下拉关掉） */
    private var modelAdapterKey: String? = null
    private val customVoices = mutableListOf<CustomVoice>()

    // 建音色（声音复刻）
    private val REQ_PICK_AUDIO = 1001
    /** 音色试听模板：选一段本地音频 */
    private val REQ_VOICE_TEMPLATE = 1002
    private var pendingVoiceTemplateId: String? = null
    private val MAX_SAMPLE_BYTES = 15L * 1024 * 1024
    /** 本地记录首屏最多渲染多少条（其余点「显示全部」再看）——直接决定冷启动要建多少 View */
    // 2026-10-17：曾试过 25 → 8（省 ~200ms），用户不接受"首屏太少" → **恢复 25**，
    // 改为在"建卡本身"上提速（见 Skin.matchByConstantState 的建表缓存）。
    private val HISTORY_PREVIEW = 25
    /** 每次「显示更多」**再**追加多少条（渐进加载，避免一次建上千个 View） */
    // 2026-10-17 用户："点按钮不要展开 100 条，展开 25 条吧"
    private val HISTORY_PAGE = 25
    private var createDlg: AlertDialog? = null
    private var createFileTv: TextView? = null
    private var createStatus: TextView? = null
    private var createPrefixEt: EditText? = null
    private var createNameEt: EditText? = null
    private var pendingSample: File? = null
    private var pendingSampleDurMs = 0L
    private var pendingSampleMime = "audio/wav"

    private var player: MediaPlayer? = null
    private var playingId: String? = null
    /** 当前记录播放的 AudioFocus 代号（旧 completion 迟到时用它避免误停新播放） */
    private var playerFocusToken = 0
    /** 正在播放那行的细进度条（蓝线，无圆球；支持点击/拖拽定位） */
    private var playingProgress: SeekLineView? = null

    // 音色「试听」（长按删除卡片左侧按钮）：独立于记录播放器，避免动到记录行状态
    private var previewPlayer: MediaPlayer? = null
    private var previewCall: Cancellable? = null
    private var generateCall: Cancellable? = null
    private var previewToken = 0
    private var previewFocusToken = 0
    private val progTick = object : Runnable {
        override fun run() {
            val mp = player ?: return
            val id = playingId ?: return
            val p = rowRefs.firstOrNull { it.take.id == id }?.prog ?: playingProgress
            if (p != null) {
                val dur = try { mp.duration } catch (e: Exception) { -1 }
                if (dur > 0 && !p.dragging) p.setFraction(mp.currentPosition.toFloat() / dur)
            }
            mainHandler.postDelayed(this, 150)
        }
    }
    private var currentTake: Take? = null
    private var busy = false
    /** 「✅ 完成」状态出现的时间（用于短暂显示后自动消失） */
    private var doneStatusAt = 0L
    /** 高级参数里的 model 是否被用户手改过（onResume 时据此决定要不要用 store 覆盖） */
    private var modelTouched = false
    private var suppressModelWatch = false

    /**
     * **控件 → 参数名** 的声明表：某个输入控件该不该置灰，完全由这张表 + [TtsModels.supports] 决定。
     * 以后接新厂商 / 新模型，只改 TtsModels 里那张表即可 —— 界面代码零改动。
     */
    private val gatedControls: List<Pair<Int, String>> = listOf(
        R.id.sbRate to "rate", R.id.tvRate to "rate",
        R.id.sbPitch to "pitch", R.id.tvPitch to "pitch",
        R.id.sbVol to "volume", R.id.tvVol to "volume",
        R.id.etSeed to "seed", R.id.btnDice to "seed",
        R.id.etInstr to "instruction",
        R.id.etLangHints to "langhints",
        R.id.etHotfix to "hotfix",
        R.id.etExtra to "extra",
        R.id.cbSsml to "ssml"
    )

    /** 本地记录的音色筛选（null = 全部）；仅本次运行有效 */
    private var filterVoiceId: String? = null

    /** 本地记录是否已展开全部（默认只渲染最近 HISTORY_PREVIEW 条） */
    private var historyShown = HISTORY_PREVIEW

    /** 冷启动首屏只建这么多张（首帧后自动补齐）；第二遍起（JIT 热了）直接全建 */
    private val COLD_FIRST_ROWS = 8
    private var coldHistRender = true

    /** 当前音色（自绘选择器）：voiceIsCustom = 选了「自定义音色 ID…」 */
    private var currentVoiceId: String = ""
    private var voiceIsCustom = false

    // ---------------------------------------------------------------- 视图
    private lateinit var wpImg: ImageView
    private lateinit var wpScrim: View
    private lateinit var svRoot: ScrollView
    private lateinit var btnSettings: TextView
    private lateinit var llVoice: LinearLayout
    private lateinit var tvVoice: TextView
    private lateinit var ivVoiceArrow: ImageView
    private lateinit var ivVoiceInd: VoiceIndicatorView
    private lateinit var btnTranslate: TextView
    private lateinit var tvTransTarget: TextView
    private lateinit var tvTransEngine: TextView
    private lateinit var llTransBlocks: LinearLayout
    private lateinit var etProvMain: android.widget.AutoCompleteTextView
    /** 多版本翻译：生成时逐个跑（译版在上、原文在下）；非空时 generate() 用它当文本 */
    private val genQueue = ArrayDeque<String>()
    private var genTextOverride: String? = null
    /** 多版本翻译：所有译版都写进「合成文本」框（每行一版）；这里留一份清单给「生成＝全部生成」用 */
    private val transVersions = mutableListOf<String>()
    /** 本次翻译结果快照：生成记录时写进 Take.translations 供前端展开查看（不改变播放/合成） */
    private val pendingTranslations = mutableListOf<String>()
    /** 多译版「删除即整版清掉」：最后一次删除落在的版本下标（-1 = 无） */
    private var trDelLine = -1
    /** 「情绪 / 风格指令」快速删除：单次按住删除键连续删除超过 1.8s → 整框清空 */
    private var instrHoldStart = 0L
    private var instrHoldLast = 0L
    private var instrClearing = false
    /** 多译版快速删除：同样要求单次按住删除键连续删除超过 1.8s → 整版删除 */
    private var trHoldStart = 0L
    private var trHoldLast = 0L
    /** 最近一次文本变更（TextWatcher 的 onTextChanged 原始参数，用来区分“删除/打字/组词”） */
    private var editStart = 0
    private var editRemoved = 0
    private var editAdded = 0
    /** TextSanitizer 改写文本时防重入 */
    private var sanitizingText = false
    private lateinit var btnYi: TextView
    private lateinit var btnRun: TextView
    private lateinit var btnRole: TextView
    private lateinit var btnSmartFill: TextView
    private lateinit var etCustomVoice: EditText
    private lateinit var tvVoiceNote: TextView
    private lateinit var btnCreateVoice: TextView
    private lateinit var etText: EditText
    private lateinit var btnClearText: TextView
    private lateinit var etInstr: EditText
    private lateinit var llChips: LinearLayout
    private lateinit var etSeed: EditText
    private lateinit var btnDice: TextView
    private lateinit var sbRate: SeekBar
    private lateinit var tvRate: TextView
    private lateinit var sbPitch: SeekBar
    private lateinit var tvPitch: TextView
    private lateinit var sbVol: SeekBar
    private lateinit var tvVol: TextView
    private lateinit var spFormat: Spinner
    private lateinit var tvAdvanced: TextView
    private lateinit var llAdvanced: LinearLayout
    private lateinit var etModel: EditText
    private lateinit var etApiKey: EditText
    private lateinit var etLangHints: TextView
    private lateinit var etHotfix: EditText
    private lateinit var etExtra: EditText
    private lateinit var cbSsml: CheckBox
    private lateinit var btnGenerate: TextView
    private lateinit var btnCancel: TextView
    private lateinit var tvStatus: TextView
    private lateinit var cardResult: LinearLayout
    private lateinit var tvResultInfo: TextView
    private lateinit var btnResultSeed: android.view.View
    private lateinit var btnPlay: TextView
    private lateinit var btnShare: TextView
    private lateinit var btnExport: TextView
    private lateinit var btnClearHistory: TextView
    private lateinit var llHistoryTitle: LinearLayout
    private lateinit var tvHistoryTitle: TextView
    /** 参数卡片（已从文档流移到悬浮层 paramOverlay；底色固定白） */
    private lateinit var cardParams: LinearLayout
    private lateinit var paramOverlay: android.widget.FrameLayout
    private lateinit var paramScroll: android.widget.ScrollView
    private lateinit var paramScrollWrap: LinearLayout
    private var paramsShown = false
    private var paramsFromLeft = true
    /** 边缘内滑呼出参数卡片的手势状态 */
    private var edgeArmed = false
    private var edgeFromLeft = true
    private var edgeStartX = 0f
    private var edgeStartY = 0f
    private var edgeTriggered = false
    /** 卡片外触摸：轻点立即收回；按住横向拖动则跟手调整左右隐藏距离，松手再决定收回或回中 */
    private var outsideTouchActive = false
    private var outsideTouchDragging = false
    private var cardTouchActive = false
    private var cardTouchDragging = false
    private var cardTouchDownX = 0f
    private var cardTouchDownY = 0f
    private var outsideDownX = 0f
    private var outsideDownY = 0f
    /** 壁纸固定高度（防止 IME 弹出导致 window 缩高、centerCrop 重新缩放使壁纸“上跑”） */
    private var wpLockedHeight = 0
    private lateinit var llHistory: LinearLayout

    // ---------------------------------------------------------------- 生命周期
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tStart = android.os.SystemClock.elapsedRealtime()
        mark("onCreate 开始")
        if (!Store(this).langChosen) {                       // 首次安装：先选语言
            startActivity(Intent(this, WelcomeActivity::class.java))
            finish()
            return
        }
        Loc.apply(this)          // 界面语言（per-app locale）
        // 壁纸铺满状态栏：内容延伸到系统栏后面，再用 insets 给内容留白
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)
        // 返回键：参数浮卡显示时先收起卡片（含高级参数展开状态），而不是直接退出到桌面
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (::paramOverlay.isInitialized && paramsShown) {
                    hideParamsCard()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
        mark("setContentView 之后（窗口已铺）")
        runCatching {
            val mainRoot = findViewById<View>(R.id.mainRoot)
            val scrollRoot = findViewById<View>(R.id.svRoot)
            val overlayV = findViewById<View>(R.id.paramOverlay)
            val etTextV = findViewById<View>(R.id.etText)
            val genV = findViewById<View>(R.id.btnGenerate)
            var insetsReady = false
            var bottomInset = 0
            var maxHeightSet = false
            // 文本框最大高度：内容再长，也只长到「生成按钮底边仍在屏幕内（离底部 12dp）」为止；超出后框内滚动
            fun applyTextMaxHeight() {
                if (!insetsReady || maxHeightSet) return
                if (k5PlateMode || tsPlateMode) {
                    (etTextV as? android.widget.TextView)?.maxHeight = Int.MAX_VALUE
                    maxHeightSet = true
                    return
                }
                val rootH = mainRoot.height
                if (rootH <= 0 || etTextV.height <= 0 || genV.height <= 0) {
                    mainRoot.post { applyTextMaxHeight() }
                    return
                }
                val rLoc = IntArray(2)
                mainRoot.getLocationInWindow(rLoc)
                val eLoc = IntArray(2)
                etTextV.getLocationInWindow(eLoc)
                val gLoc = IntArray(2)
                genV.getLocationInWindow(gLoc)
                val scrollY = scrollRoot.scrollY
                val etTop = eLoc[1] - rLoc[1] + scrollY
                val etBottom = etTop + etTextV.height
                val genBottom = gLoc[1] - rLoc[1] + genV.height + scrollY
                val below = genBottom - etBottom
                // 极限位置在基础上再上移 5px（先 3px，后追加 2px）
                val avail = rootH - bottomInset - dp(12) - etTop - below - 5
                (etTextV as? android.widget.TextView)?.maxHeight = avail.coerceAtLeast(dp(80))
                maxHeightSet = true
            }
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(mainRoot) { _, insets ->
                val bars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                bottomInset = bars.bottom
                val k5Plate = Store(this@MainActivity).themeId == LeatherTheme.ID ||
                        Store(this@MainActivity).themeId == TianshuiTheme.ID
                // 整图主题（K5/天水碧）：内容从屏幕最顶端开始，底图盖到状态栏后面
                scrollRoot.setPadding(0, if (k5Plate) 0 else bars.top, 0, bars.bottom)
                overlayV.setPadding(0, bars.top, 0, bars.bottom)
                insetsReady = true
                mainRoot.post { applyTextMaxHeight() }
                insets
            }
            androidx.core.view.ViewCompat.requestApplyInsets(mainRoot)
            mainRoot.post { applyTextMaxHeight() }
        }
        // 卡片顶距只由卡片自己的 paddingTop 决定（把"卡片里第一个元素"的上边距清零，避免两者叠加）
        LayoutFix.flattenCardFirstTop(window.decorView, dp(8))
        store = Store(this)
        k5PlateMode = store.themeId == LeatherTheme.ID
        tsPlateMode = store.themeId == TianshuiTheme.ID
        store.hidePresetVoicesOnce()          // 预设音色默认隐藏（一次性）
        customVoices.addAll(store.loadCustomVoices())
        hiddenVoices.addAll(store.hiddenVoices)
        bindViews()
        pendingSaveFile = savedInstanceState?.getString("pendingSaveFile")?.let { File(it) }
        pendingVoiceTemplateId = savedInstanceState?.getString("pendingVoiceTemplateId")
        mark("bindViews 之后")
        setupVoicePicker()
        setupSliders()
        setupActions()
        mark("setup* 之后")

        takes.addAll(store.loadTakes())
        renderHistory()
        mark("读记录 + 建首屏记录卡 之后")
        migrateDurationsAsync()
        // 闹钟补排 / 预生成**挪到首帧之后**跑（用户 2026-10-15：冷启动白屏 3s+）
        window.decorView.post {
            mark("首帧之后（decorView.post）")
            runCatching { AlarmScheduler.apply(this) }   // 已保存的闹钟：启动时补排（幂等）
            runCatching {                                // 闹钟：还没预生成好 → 补跑（前台，不受后台限制）
                val ac = AlarmCfg.from(store.alarmJson)
                if (ac.enabled && !AlarmService.cacheMatches(this)) {
                    androidx.core.content.ContextCompat.startForegroundService(
                        this, Intent(this, AlarmService::class.java).putExtra(AlarmService.EXTRA, "pregen")
                    )
                }
            }
        }

        if (store.apiKey.isBlank()) {
            tvStatus.text = getString(R.string.first_run_hint)
        }
        installCrashGuard()
        showCrashIfAny()
        // Android 13+ 前台服务的通知需要这个权限（不给也不影响服务运行）
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED &&
            !store.notiAsked
        ) {
            store.notiAsked = true
            runCatching { requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 77) }
        }
        // ⚠️ 这里**不再调 applyLook()**：onResume 紧跟着就会调一次
        //    （以前冷启动 = 换肤两次：整棵视图树重刷 + 壁纸解码，白屏元凶之一）
    }

    /** 冷启动第一次 onResume：onCreate 已经 loadTakes + renderHistory 过一遍了，别再整表重载 */
    private var firstResume = true

    override fun onResume() {
        super.onResume()
        mark("onResume 开始")
        applyLook()
        mark("applyLook 之后（整树换肤 + 壁纸）")
        // 通用自由编辑保存的偏移/文字（按视图树路径）在进入页面后补应用一遍
        findViewById<View>(android.R.id.content)?.let { c ->
            c.post { FreeUiEdit.applyAll(c) }
        }
        // 用户 2026-10-10：闹钟正响时打开 App → **立刻停止响铃**。
        // （以前 App 里没有任何地方能停，划掉最近任务也停不掉，只能干等——体验最差的那个 bug）
        runCatching { AlarmService.stopIfRinging(this) }
        // 设置页可能删/改过记录、音色、隐藏列表 → 以 Store 为准整表重载（Store = 唯一数据源）
        // 冷启动第一次不重载：onCreate 刚读过一遍（省掉"再读一次 JSON + 再建 25 张记录卡 + 再换肤"）
        if (firstResume) firstResume = false else reloadFromStore()
        // 设置页点了「回填」→ 在这里应用（跨页交接）
        val pendingFill = store.pendingFillId
        if (pendingFill.isNotBlank()) {
            store.pendingFillId = ""
            takes.firstOrNull { it.id == pendingFill }?.let {
                fillFrom(it)
                svRoot.smoothScrollTo(0, 0)
                toast(getString(R.string.toast_backfill_done))
            }
        }
        // 与设置页保持同一个事实源：厂商 / 模型 / 格式都以 Store 为准同步回来
        syncProviderField()
        updateModelAdapter(force = true)
        rebuildFormats()
        if (TtsProviders.modelIdOf(etModel.text?.toString().orEmpty()) != store.lastModel) {
            setModelField(store.lastModel)
        } else {
            modelTouched = false
        }
        val ek = effectiveKey()
        if (etApiKey.text.toString() != ek) etApiKey.setText(ek)
        (etApiKey as? android.widget.AutoCompleteTextView)?.setAdapter(ContainsAdapter(this, keyHistory()))
        clearDoneStatusIfStale()
    }

    /**
     * 以 Store（唯一数据源）整表重载，修掉「设置页删了记录/音色，主页还显示旧的」这类跨页不同步。
     * 原来只在 onCreate 读一次，onResume 只换肤 → 内存缓存会一直停留在旧数据。
     */
    private fun reloadFromStore() {
        takes.clear(); takes.addAll(store.loadTakes())
        customVoices.clear(); customVoices.addAll(store.loadCustomVoices())
        hiddenVoices.clear(); hiddenVoices.addAll(store.hiddenVoices)
        if (!voiceIsCustom && allVoices().none { it.id == currentVoiceId }) {
            setVoice(null)          // 音色被删/隐藏后回落："当前音色"变了就清空骰子
        }
        fitVoiceWidth()
        syncVoiceUi()
        renderHistory()
    }

    /** 当前厂商**真正生效**的那份 Key（生成/复刻都用它，界面展示也用这份 → 不会再两处不一致） */
    private fun effectiveKey(): String {
        val pid = store.providerId
        return store.providerKey(pid).ifBlank { if (pid == "aliyun-bailian") store.apiKey else "" }
    }

    /** 首页密钥栏的下拉历史：用过的密钥 + 当前这一份 */
    private fun keyHistory(): List<String> {
        val pid = store.providerId
        val list = ArrayList(store.providerKeyHistory(pid))
        val cur = effectiveKey()
        if (cur.isNotBlank() && !list.contains(cur)) list.add(0, cur)
        return list
    }

    /**
     * 缺 Key 时的引导：展开「高级参数」（这样能看到「TTS 厂商」芯片），
     * 并明确告诉用户**密钥在设置页**（主页已不再暴露密钥框）。
     */
    private fun revealApiKeyField() {
        if (!store.advExpanded) {
            setAdvanced(true, animate = false)
            store.advExpanded = true
        }
        toast(getString(R.string.keys_hint))
    }

    /** 设置「模型」输入框并把它标记为"未被用户手改" */
    private fun setModelField(v: String) {
        suppressModelWatch = true
        (etModel as? android.widget.AutoCompleteTextView)?.setText(v, false)
            ?: etModel.setText(v)
        suppressModelWatch = false
        modelTouched = false
    }

    /** v0.3：主题 + 壁纸统一入口（设置页改完回来即生效） */
    // ── 启动耗时打点（2026-10-17 探针）：只记事实，不改逻辑。
    //    产物：filesDir/startup.txt（保留最近 ~8KB），点「诊断快照」时也会一起带出来。
    private var tStart = 0L
    private fun mark(label: String) {
        if (tStart == 0L) return
        runCatching {
            val f = java.io.File(filesDir, "startup.txt")
            if (f.length() > 8000) f.delete()
            f.appendText(
                TimeFmt.log() +
                    String.format(java.util.Locale.US, "  +%5d ms  %s%n",
                        android.os.SystemClock.elapsedRealtime() - tStart, label)
            )
        }
    }

    private fun applyLook() {
        val c = Skin.colors(this)
        val k5Now = c.art == LeatherTheme.ID
        val layoutNow = when (store.themeId) {
            LeatherTheme.ID -> "k5"
            TianshuiTheme.ID -> "ts"
            else -> "std"
        }
        val prevLayout = lastLayoutKey
        if (prevLayout != null && prevLayout != layoutNow) {
            lastLayoutKey = layoutNow
            recreate()
            return
        }
        lastLayoutKey = layoutNow
        Skin.applyWindow(this, c)
        Skin.apply(window.decorView, c)
        // 状态栏透明：壁纸铺到状态栏后面；无壁纸时露出的窗口底色 = 主题底色
        runCatching { window.statusBarColor = Color.TRANSPARENT }
        Wp.applySlot(this, wpImg, wpScrim, store.wpMain, store.scrimMain, c.bg)
        updateStatusBarTone(store.wpMain, store.scrimMain, c.bg, c.light)
        lockWallpaperHeight()
        // 下拉浮层：底色 / 描边 / 宽度 跟随主题（音色选择器已改为自绘，见 showVoicePickerPopup）
        val ddw = resources.displayMetrics.widthPixels - dp(28)
        ivVoiceInd.indicatorColor = runCatching { Color.parseColor(store.indicatorColor) }
            .getOrDefault(0xFF2FE39B.toInt())
        spFormat.setPopupBackgroundDrawable(Skin.shapeDp(this, c.bg, c.line, 12f))
        spFormat.setDropDownWidth(ddw)
        // 主页「密钥」下拉同样是 AutoCompleteTextView —— 不刷底就是系统深色弹层（黑卡）
        (etApiKey as? android.widget.AutoCompleteTextView)
            ?.setDropDownBackgroundDrawable(Skin.shapeDp(this, c.card, c.line, 12f, 100, 1f))
        // 结果卡三颗按钮与记录卡统一成"玻璃按键"
        listOf(btnPlay, btnShare, btnExport).forEach { it.background = glassBg(); it.tag = "bg:keep" }

        // ⑭ 色彩派生（《夕汀前端规范》2026-10-05）：中国传统色 · 浅色 26 套
        rebuildFormats()      // 换厂商回来 → 格式下拉按新厂商过滤
        val dv = Palettes.derivOf(store.themeId)
        val pal = Palettes.byId(store.themeId)
        val bR = (pal?.btnRadius ?: 12).toFloat()
        // 「生成」主行动按钮：提亮提纯实色 + 按"白字线"配的字色（未列入的配色回退给 Skin 照常处理）
        if (c.art == LeatherTheme.ID) {
            btnGenerate.background = LeatherDrawable(this, LeatherTheme.Style.PRIMARY, 14f, 100, false, R.drawable.bg_btn_primary)
            btnGenerate.tag = "bg:keep"
            btnGenerate.setTextColor(0xFFF5EEE2.toInt())
        } else if (dv != null) {
            btnGenerate.background = genButtonBg(dv.gen, bR)
            btnGenerate.tag = "bg:keep"
            // 「生成」字色**统一白字**（用户 2026-10-05：绿/金系原先用主题近黑，觉得不好看；已看过预览）
            btnGenerate.setTextColor(if (dv.genText != 0) dv.genText else 0xFFFFFFFF.toInt())
        } else {
            btnGenerate.tag = null
            btnGenerate.background = ContextCompat.getDrawable(this, R.drawable.bg_btn_primary)
            btnGenerate.setTextColor(0xFFFFFFFF.toInt())
        }
        // 常态复位：不在生成中时必须恢复为可用 + 不透明（避免残留的 0.55 透明度把常态变浅）
        if (!busy) {
            btnGenerate.isEnabled = true
            btnGenerate.alpha = 1f
        }
        // ⚠️ 这两个以前只在 bindViews 里刷一次 → 换主题后**留在旧色**（竹青下仍是蓝）→ 现在并入 applyLook。
        // 智能填参：统一用主题 accent 玻璃底 + accent 字
        btnSmartFill.background = glassBg()
        btnSmartFill.tag = "bg:keep"
        btnSmartFill.setTextColor(c.acc)
        // 「角色提示词」：淡底 + 细边、字色走 dim；圆角收紧到 5dp，保持长方形感（防止看起来像长条面包）
        btnRole.background = Skin.shapeDp(this, c.card2, c.line, 5f, 100, 1f)
        btnRole.tag = "bg:keep"
        btnRole.setTextColor(if (dv != null && dv.spark != 0) dv.spark else c.dim)
        // 「翻译」是同一款 accent 玻璃，一并刷新（字色保持原样，不动它的观感）
        btnTranslate.background = glassBg()
        btnTranslate.tag = "bg:keep"
        syncTransEngineUi()      // 「翻译方式」那行：显示当前实际走哪家（LLM / 免费接口）
        styleParamsCardWhite()   // 白卡自管配色（Skin 会跳过这棵子树）
        if (k5Now) applyK5PlateLayout()
        else if (store.themeId == TianshuiTheme.ID) applyTianshuiPlateLayout()
        else removeK5EditBall()
        if (::llChips.isInitialized && lastChipTheme != store.themeId) renderChips()
    }

    private fun k5Lp(
        v: View?, w: Int? = null, h: Int? = null,
        l: Int? = null, t: Int? = null, r: Int? = null, b: Int? = null
    ) {
        v ?: return
        val lp = v.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if (w != null) lp.width = w
        if (h != null) lp.height = h
        if (l != null) lp.leftMargin = l
        if (t != null) lp.topMargin = t
        if (r != null) lp.rightMargin = r
        if (b != null) lp.bottomMargin = b
        v.layoutParams = lp
    }

    /**
     * K5/K6 专用布局（整图不切）：
     *  - 上半页 K5 原图当底板，原生透明控件按 K5 空白槽位精确叠上去；
     *  - 本地记录用 K6 记录卡做纵向九宫格，高度随内容/展开收起变化；
     *  - 独立主题不做外语适配，固定中文短标签。
     */
    private fun applyK5PlateLayout() {
        val sw = resources.displayMetrics.widthPixels
        val scale = sw / 1373f
        fun ks(v: Float): Int = (v * scale).toInt()
        val rootLL = findViewById<LinearLayout>(R.id.llRoot) ?: return
        rootLL.setPadding(0, 0, 0, 0)
        findViewById<View>(R.id.svRoot)?.let { sv ->
            sv.setPadding(sv.paddingLeft, 0, sv.paddingRight, sv.paddingBottom)
        }
        rootLL.background = K5PageBgDrawable(this)
        rootLL.minimumHeight = resources.displayMetrics.heightPixels
        bindLongPressEdit(rootLL)
        // K5 主题不铺用户壁纸，底图本身就是皮肤
        findViewById<View>(R.id.wpImg)?.visibility = View.GONE
        findViewById<View>(R.id.wpScrim)?.visibility = View.GONE

        // ── 顶部：K5 图上已经画了品牌字，原生只保留“设置”按钮的透明点击区
        val header = btnSettings.parent as LinearLayout
        k5Lp(header, LinearLayout.LayoutParams.MATCH_PARENT, ks(394f), 0, 0, 0, 0)
        header.setPadding(0, 0, 0, 0)
        header.gravity = Gravity.TOP
        header.getChildAt(0)?.visibility = View.INVISIBLE
        k5Lp(btnSettings, ks(229f), ks(142f), null, ks(227f), ks(30f), null)
        btnSettings.background = null
        btnSettings.tag = "bg:keep"
        btnSettings.text = "设置"
        btnSettings.textSize = 13f
        btnSettings.setTextColor(0xFFF2E9DD.toInt())
        btnSettings.setPadding(0, 0, 0, 0)
        btnSettings.gravity = Gravity.CENTER
        btnSettings.includeFontPadding = false
        btnSettings.minWidth = 0; btnSettings.minHeight = 0

        // ── 主输入卡（K5 外卡区域 y 394..1883）
        val cardTop = findViewById<LinearLayout>(R.id.cardTop)
        k5Lp(cardTop, ks(1280f), ks(1489f), ks(53f), 0, ks(40f), 0)
        cardTop.setPadding(0, 0, 0, 0)
        cardTop.background = null
        cardTop.tag = "bg:keep"

        // 音色行（高 246，按钮落在 y=443..543）
        val voiceRow = llVoice.parent as LinearLayout
        k5Lp(voiceRow, LinearLayout.LayoutParams.MATCH_PARENT, ks(246f), 0, 0, 0, 0)
        voiceRow.setPadding(0, ks(49f), 0, 0)
        voiceRow.gravity = Gravity.TOP
        // 宽度交给 fitVoiceWidth（按最长音色名算固定宽度），这样名字长短不影响三角位置
        k5Lp(llVoice, null, ks(100f), 0, 0, 0, 0)
        llVoice.setPadding(ks(45f), 0, 0, 0)
        llVoice.gravity = Gravity.CENTER_VERTICAL
        val tvVoiceV = findViewById<TextView>(R.id.tvVoice)
        // 音色文字/箭头的权重布局沿用 64 套配色：文字占主权重，三角固定在右侧
        k5Lp(tvVoiceV, 0, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0)
        (tvVoiceV.layoutParams as? LinearLayout.LayoutParams)?.let {
            it.weight = 1f; tvVoiceV.layoutParams = it
        }
        tvVoiceV.textSize = 17.2f
        tvVoiceV.setTextColor(0xFFF2E9DD.toInt())
        tvVoiceV.setPadding(0, 0, 0, 0)
        findViewById<View>(R.id.tvVoiceNote)?.visibility = View.GONE
        for (i in 0 until llVoice.childCount) {
            val ch = llVoice.getChildAt(i)
            if (ch is android.widget.Space) { ch.visibility = View.VISIBLE }
        }
        val arrowV = findViewById<View>(R.id.ivVoiceArrow)
        k5Lp(arrowV, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0)
        K5Calib.bind(this, arrowV, "voice_arrow")
        k5Lp(btnCreateVoice, ks(287f), ks(100f), 0, 0, ks(68f), 0)
        btnCreateVoice.text = "＋ 建音色"
        btnCreateVoice.textSize = 12.4f
        btnCreateVoice.setTextColor(0xFFF2E9DD.toInt())
        btnCreateVoice.background = null
        btnCreateVoice.tag = "bg:keep"
        btnCreateVoice.setPadding(0, 0, 0, 0)
        btnCreateVoice.gravity = Gravity.CENTER
        btnCreateVoice.minWidth = 0; btnCreateVoice.minHeight = 0

        // 正文输入框（K5 大文本框区域）
        val tbFrame = etText.parent as View
        k5Lp(tbFrame, ks(1172f), ks(698f), ks(45f), 0, ks(63f), 0)
        tbFrame.background = null
        k5Lp(etText, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT, 0, 0, 0, 0)
        etText.background = null
        etText.tag = "bg:keep"
        etText.setPadding(ks(40f), ks(36f), ks(90f) + dp(3), ks(36f))
        etText.textSize = 15.2f
        etText.setTextColor(0xFFF2E9DD.toInt())
        etText.setHintTextColor(0xFF9C8E80.toInt())
        etText.maxHeight = Int.MAX_VALUE
        btnClearText.background = null
        btnClearText.tag = "bg:keep"
        btnClearText.setTextColor(0xFFD8C8B7.toInt())
        btnClearText.textSize = 12f

        // 角色提示词 + 情绪/风格指令 + 润/译
        val opRow = btnRole.parent as LinearLayout
        k5Lp(opRow, ks(1172f), ks(120f), ks(45f), ks(18f), ks(63f), 0)
        opRow.gravity = Gravity.CENTER_VERTICAL
        opRow.setPadding(0, 0, 0, 0)
        k5Lp(btnRole, ks(318f), ks(120f), 0, 0, 0, 0)
        btnRole.text = "角色提示词"
        btnRole.textSize = 12.4f
        btnRole.setTextColor(0xFFF0E5D6.toInt())
        btnRole.background = null
        btnRole.tag = "bg:keep"
        btnRole.setPadding(0, 0, 0, 0)
        btnRole.gravity = Gravity.CENTER
        btnRole.minWidth = 0; btnRole.minHeight = 0
        if (opRow.childCount >= 4) {
            val labelV = opRow.getChildAt(1) as TextView
            (labelV.layoutParams as? LinearLayout.LayoutParams)?.let {
                it.width = 0; it.weight = 1f; it.leftMargin = ks(24f); it.marginStart = ks(24f)
                labelV.layoutParams = it
            }
            labelV.text = "情绪 / 风格指令（≤128 字）"
            labelV.textSize = 12.4f
            labelV.setTextColor(0xFFCFC0AF.toInt())
            labelV.gravity = Gravity.CENTER_VERTICAL
            labelV.maxLines = 1
            labelV.ellipsize = TextUtils.TruncateAt.END
            for (j in 2..3) {
                val t = opRow.getChildAt(j) as TextView
                // 「润」「译」沿用 64 套配色的 36×30dp 布局，只换颜色
                k5Lp(t, dp(36), dp(30), 0, 0, 0, 0)
                t.setPadding(0, 0, 0, 0)
                t.background = null
                t.tag = "bg:keep"
                t.textSize = 11f
                t.setTextColor(0xFFCFC0AF.toInt())
                t.gravity = Gravity.CENTER
            }
        }

        // 情绪指令输入框
        k5Lp(etInstr, ks(1172f), ks(205f), ks(45f), ks(18f), ks(63f), 0)
        etInstr.background = null
        etInstr.tag = "bg:keep"
        etInstr.setPadding(ks(42f), ks(36f), ks(42f), ks(36f))
        etInstr.textSize = 14.2f
        etInstr.setTextColor(0xFFE6D8C7.toInt())
        etInstr.setHintTextColor(0xFF9C8E80.toInt())

        // 芯片横滑容器（高度 130）
        val chipScroll = llChips.parent as View
        k5Lp(chipScroll, LinearLayout.LayoutParams.MATCH_PARENT, ks(130f), 0, ks(14f), 0, 0)
        chipScroll.setPadding(0, 0, 0, 0)
        k5Lp(llChips, LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT, 0, 0, 0, 0)
        llChips.setPadding(0, 0, 0, 0)

        // ── 智能填参 + 生成（actionDock）
        val dock = findViewById<LinearLayout>(R.id.actionDock)
        k5Lp(dock, LinearLayout.LayoutParams.MATCH_PARENT, ks(388f), 0, ks(17f), 0, 0)
        dock.setPadding(0, 0, 0, 0)
        k5Lp(btnSmartFill, ks(1280f), ks(156f), ks(53f), 0, 0, 0)
        btnSmartFill.text = "✦ 智能填参（自动对齐厂商 · 风格指令 · 情感标签）"
        btnSmartFill.textSize = 13f
        btnSmartFill.setTextColor(0xFFF2E9DD.toInt())
        btnSmartFill.background = null
        btnSmartFill.tag = "bg:keep"
        btnSmartFill.setPadding(0, 0, 0, 0)
        btnSmartFill.gravity = Gravity.CENTER
        btnSmartFill.minWidth = 0; btnSmartFill.minHeight = 0
        k5Lp(btnGenerate, ks(1256f), ks(212f), ks(58f), ks(20f), 0, 0)
        btnGenerate.text = "生成"
        btnGenerate.textSize = 18f
        btnGenerate.setTextColor(0xFFF5EEE2.toInt())
        btnGenerate.background = null
        btnGenerate.tag = "bg:keep"
        btnGenerate.setPadding(0, 0, 0, 0)
        btnGenerate.gravity = Gravity.CENTER
        btnGenerate.minWidth = 0; btnGenerate.minHeight = 0
        K5Calib.bindText(this, btnSmartFill, "smartfill", "✦ 智能填参（自动对齐厂商 · 风格指令 · 情感标签）")
        K5Calib.bindText(this, btnGenerate, "gen_btn", "生成")

        // 取消 / 状态条：放进生成按钮与结果卡之间的 116px 空隙，避免挤压版面
        if (k5StatusWrap == null) {
            val wrap = FrameLayout(this)
            (btnCancel.parent as? ViewGroup)?.removeView(btnCancel)
            (tvStatus.parent as? ViewGroup)?.removeView(tvStatus)
            val clp = FrameLayout.LayoutParams(ks(170f), ks(64f), Gravity.TOP or Gravity.END)
            clp.rightMargin = ks(53f); clp.topMargin = ks(10f)
            wrap.addView(btnCancel, clp)
            val slp = FrameLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ks(70f))
            slp.leftMargin = ks(53f); slp.rightMargin = ks(53f); slp.topMargin = ks(12f)
            wrap.addView(tvStatus, slp)
            val idx = rootLL.indexOfChild(dock) + 1
            rootLL.addView(wrap, idx, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ks(116f)))
            k5StatusWrap = wrap
            btnCancel.background = null
            btnCancel.tag = "bg:keep"
            btnCancel.text = ""     // K5 不显示「取消」两字，保留右侧透明点击热区用于取消
            btnCancel.contentDescription = "取消"
            btnCancel.textSize = 12.5f
            btnCancel.setTextColor(0xFFE2C186.toInt())
            btnCancel.setPadding(0, 0, 0, 0)
            btnCancel.gravity = Gravity.CENTER
            btnCancel.minWidth = 0; btnCancel.minHeight = 0
            tvStatus.setTextColor(0xFFCFC0AF.toInt())
            tvStatus.textSize = 12.2f
            tvStatus.maxLines = 1
            tvStatus.ellipsize = TextUtils.TruncateAt.END
            tvStatus.setSingleLine(true)
            tvStatus.setPadding(0, 0, 0, 0)
            tvStatus.gravity = Gravity.CENTER_VERTICAL
            K5Calib.bind(this, tvStatus, "status")
        }

        // ── K5 底部那张 3 按钮卡 = “本次结果”卡
        cardResult.visibility = View.VISIBLE
        k5Lp(cardResult, ks(1283f), ks(450f), ks(52f), 0, ks(38f), 0)
        cardResult.setPadding(0, 0, 0, 0)
        cardResult.background = null
        cardResult.tag = "bg:keep"
        if (cardResult.childCount >= 3) {
            val resLabel = cardResult.getChildAt(0) as TextView
            k5Lp(resLabel, ViewGroup.LayoutParams.WRAP_CONTENT, ks(70f), ks(80f), ks(40f), 0, 0)
            resLabel.text = "本次结果"
            resLabel.textSize = 12.5f
            resLabel.includeFontPadding = false
            resLabel.setTextColor(0xFFCFC0AF.toInt())
            resLabel.setPadding(0, 0, 0, 0)
            resLabel.gravity = Gravity.CENTER_VERTICAL
            resLabel.background = null
            K5Calib.bindText(this, resLabel, "res_label", "本次结果")
            val infoWrap = cardResult.getChildAt(1) as View
            k5Lp(infoWrap, LinearLayout.LayoutParams.MATCH_PARENT, ks(130f), ks(80f), ks(10f), ks(80f), 0)
            k5Lp(tvResultInfo, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT, 0, 0, 0, 0)
            tvResultInfo.textSize = 13.5f
            tvResultInfo.setTextColor(0xFFF2E9DD.toInt())
            tvResultInfo.setPadding(0, 0, 0, 0)
            tvResultInfo.maxLines = 2
            tvResultInfo.ellipsize = TextUtils.TruncateAt.END
            K5Calib.bind(this, tvResultInfo, "res_info")
            val btnScroll = cardResult.getChildAt(2) as HorizontalScrollView
            k5Lp(btnScroll, LinearLayout.LayoutParams.MATCH_PARENT, ks(110f), 0, ks(28f), 0, 0)
            btnScroll.setPadding(0, 0, 0, 0)
            val btnRow2 = btnScroll.getChildAt(0) as LinearLayout
            // K5 底部卡三个按钮在原图里的真实槽位（相对卡片左边）
            val slots = listOf(
                Triple(btnPlay, "播放", floatArrayOf(56f, 242f)),
                Triple(btnShare, "分享", floatArrayOf(43f, 191f)),
                Triple(btnExport, "下载", floatArrayOf(34f, 171f))
            )
            for ((v, label, wh) in slots) {
                val lp = LinearLayout.LayoutParams(ks(wh[1]), ks(110f))
                lp.leftMargin = ks(wh[0])
                v.layoutParams = lp
                v.text = label
                v.textSize = 11.5f
                v.setTextColor(0xFFF2E9DD.toInt())
                v.background = null
                v.tag = "bg:keep"
                v.setPadding(0, 0, 0, 0)
                v.gravity = Gravity.CENTER
                v.isSingleLine = true
                v.includeFontPadding = false
                v.minWidth = 0; v.minHeight = 0
                if (v === btnPlay) v.setPadding(ks(70f), 0, 0, 0)
                if (v === btnShare) v.setPadding(ks(14f), 0, 0, 0)
                when (v) {
                    btnPlay -> K5Calib.bindText(this, v, "res_btn_play", label)
                    btnShare -> K5Calib.bindText(this, v, "res_btn_share", label)
                    btnExport -> K5Calib.bindText(this, v, "res_btn_down", label)
                }
            }
        }

        // ── 本地记录：标题行 + K6 记录卡
        val histHeaderRow = llHistoryTitle.parent as LinearLayout
        val histCard = histHeaderRow.parent as LinearLayout
        // K6 外框顶部条（含右上角清空按钮）作为本地记录标题栏
        k5Lp(histCard, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, ks(56f), ks(24f), ks(55f), 0)
        histCard.setPadding(0, 0, 0, 0)
        histCard.background = K6FrameDrawable(this)
        histCard.tag = "bg:keep"
        k5Lp(histHeaderRow, LinearLayout.LayoutParams.MATCH_PARENT, ks(147f), 0, 0, 0, 0)
        histHeaderRow.setPadding(ks(42f), 0, ks(35f), 0)
        histHeaderRow.gravity = Gravity.CENTER_VERTICAL
        histHeaderRow.tag = "bg:keep"
        histHeaderRow.background = null
        tvHistoryTitle.text = "本地记录"
        tvHistoryTitle.textSize = 15f
        tvHistoryTitle.setTextColor(0xFFF2E9DD.toInt())
        tvHistoryTitle.setPadding(0, 0, 0, 0)
        findViewById<ImageView>(R.id.btnVoiceFilter)?.setColorFilter(0xFFF2E9DD.toInt())
        K5Calib.bindText(this, tvHistoryTitle, "rec_title", "本地记录")
        findViewById<ImageView>(R.id.btnVoiceFilter)?.let { K5Calib.bind(this, it, "rec_title") }
        // 与 K6 头图里烘焙的按钮槽精确对齐：x 1050..1227、y 22..120（框宽 1262）
        k5Lp(btnClearHistory, ks(177f), ks(98f), 0, 0, 0, 0)
        K5Calib.bindText(this, btnClearHistory, "rec_clear", "清空", 0f, -2.5f)
        btnClearHistory.background = null
        btnClearHistory.tag = "bg:keep"
        btnClearHistory.text = "清空"
        btnClearHistory.textSize = 13f
        btnClearHistory.includeFontPadding = false
        btnClearHistory.setTextColor(0xFFF2E9DD.toInt())
        btnClearHistory.setPadding(0, 0, 0, 0)
        btnClearHistory.gravity = Gravity.CENTER
        btnClearHistory.minWidth = 0; btnClearHistory.minHeight = 0
        llHistory.setPadding(ks(13.5f), 0, ks(13.5f), ks(58f))
        k5Lp(llHistory, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0)

        // 页脚
        val footer = rootLL.getChildAt(rootLL.childCount - 1) as? TextView
        footer?.setTextColor(0xFF4A3E35.toInt())
        footer?.textSize = 11f
        k5Lp(footer, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, 0, ks(30f), 0, ks(40f))
    }

    private fun applyTianshuiPlateLayout() {
        val sw = resources.displayMetrics.widthPixels
        val scale = sw / 1373f
        fun ks(v: Float): Int = (v * scale).toInt()
        val rootLL = findViewById<LinearLayout>(R.id.llRoot) ?: return
        rootLL.setPadding(0, 0, 0, 0)
        findViewById<View>(R.id.svRoot)?.let { sv ->
            sv.setPadding(sv.paddingLeft, 0, sv.paddingRight, sv.paddingBottom)
        }
        // B 方案：纯水墨背景固定在视口；K23 的 UI 透明层随 rootLL 内容一起滚动（气泡/文字不脱节）
        val mainRootV = findViewById<View>(R.id.mainRoot)
        mainRootV?.background = TianshuiTheme.pageBgDrawable(this)
        rootLL.background = TianshuiTheme.uiOverlayDrawable(this)
        findViewById<View>(R.id.svRoot)?.background = null
        rootLL.minimumHeight = resources.displayMetrics.heightPixels
        bindLongPressEdit(rootLL)
        // K5 主题不铺用户壁纸，底图本身就是皮肤
        findViewById<View>(R.id.wpImg)?.visibility = View.GONE
        findViewById<View>(R.id.wpScrim)?.visibility = View.GONE

        // ── 顶部：K23 底图没有品牌字，恢复原生「玲珑调音 / Prima Tune」叠在左上角
        val header = btnSettings.parent as LinearLayout
        k5Lp(header, LinearLayout.LayoutParams.MATCH_PARENT, ks(394f), 0, 0, 0, 0)
        header.setPadding(0, 0, 0, 0)
        header.gravity = Gravity.TOP
        val brand = header.getChildAt(0) as? LinearLayout
        brand?.visibility = View.VISIBLE
        brand?.setPadding(ks(145f), ks(195f), 0, 0)
        (brand?.getChildAt(0) as? ImageView)?.visibility = View.GONE
        val brandTexts = brand?.getChildAt(1) as? LinearLayout
        (brandTexts?.getChildAt(0) as? TextView)?.apply {
            setTextColor(0xFF33454F.toInt())
            textSize = 20f
        }
        (brandTexts?.getChildAt(1) as? TextView)?.apply {
            setTextColor(0xFF5E7585.toInt())
            textSize = 11f
        }
        k5Lp(btnSettings, ks(229f), ks(142f), null, ks(227f), ks(30f), null)
        btnSettings.background = null
        btnSettings.tag = "bg:keep"
        btnSettings.text = "设置"
        btnSettings.textSize = 13f
        btnSettings.setTextColor(0xFF33454F.toInt())
        btnSettings.setPadding(0, 0, 0, 0)
        btnSettings.gravity = Gravity.CENTER
        btnSettings.includeFontPadding = false
        btnSettings.minWidth = 0; btnSettings.minHeight = 0

        // ── 主输入卡（K5 外卡区域 y 394..1883）
        val cardTop = findViewById<LinearLayout>(R.id.cardTop)
        k5Lp(cardTop, ks(1280f), ks(1489f), ks(53f), 0, ks(40f), 0)
        cardTop.setPadding(0, 0, 0, 0)
        cardTop.background = null
        cardTop.tag = "bg:keep"

        // 音色行（高 246，按钮落在 y=443..543）
        val voiceRow = llVoice.parent as LinearLayout
        k5Lp(voiceRow, LinearLayout.LayoutParams.MATCH_PARENT, ks(246f), 0, 0, 0, 0)
        voiceRow.setPadding(0, ks(49f), 0, 0)
        voiceRow.gravity = Gravity.TOP
        // 宽度交给 fitVoiceWidth（按最长音色名算固定宽度），这样名字长短不影响三角位置
        k5Lp(llVoice, null, ks(100f), 0, 0, 0, 0)
        llVoice.setPadding(ks(45f), 0, 0, 0)
        llVoice.gravity = Gravity.CENTER_VERTICAL
        val tvVoiceV = findViewById<TextView>(R.id.tvVoice)
        // 音色文字/箭头的权重布局沿用 64 套配色：文字占主权重，三角固定在右侧
        k5Lp(tvVoiceV, 0, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0)
        (tvVoiceV.layoutParams as? LinearLayout.LayoutParams)?.let {
            it.weight = 1f; tvVoiceV.layoutParams = it
        }
        tvVoiceV.textSize = 17.2f
        tvVoiceV.setTextColor(0xFF33454F.toInt())
        tvVoiceV.setPadding(0, 0, 0, 0)
        findViewById<View>(R.id.tvVoiceNote)?.visibility = View.GONE
        for (i in 0 until llVoice.childCount) {
            val ch = llVoice.getChildAt(i)
            if (ch is android.widget.Space) { ch.visibility = View.VISIBLE }
        }
        val arrowV = findViewById<View>(R.id.ivVoiceArrow)
        k5Lp(arrowV, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0)
        k5Lp(btnCreateVoice, ks(287f), ks(100f), 0, 0, ks(68f), 0)
        btnCreateVoice.text = "＋ 建音色"
        btnCreateVoice.textSize = 12.4f
        btnCreateVoice.setTextColor(0xFF33454F.toInt())
        btnCreateVoice.background = null
        btnCreateVoice.tag = "bg:keep"
        btnCreateVoice.setPadding(0, 0, 0, 0)
        btnCreateVoice.gravity = Gravity.CENTER
        btnCreateVoice.minWidth = 0; btnCreateVoice.minHeight = 0

        // 正文输入框（K5 大文本框区域）
        val tbFrame = etText.parent as View
        k5Lp(tbFrame, ks(1172f), ks(698f), ks(45f), 0, ks(63f), 0)
        tbFrame.background = null
        k5Lp(etText, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT, 0, 0, 0, 0)
        etText.background = null
        etText.tag = "bg:keep"
        etText.setPadding(ks(40f), ks(36f), ks(90f) + dp(3), ks(36f))
        etText.textSize = 15.2f
        etText.setTextColor(0xFF33454F.toInt())
        etText.setHintTextColor(0xFF8CA5AE.toInt())
        etText.maxHeight = Int.MAX_VALUE
        btnClearText.background = null
        btnClearText.tag = "bg:keep"
        btnClearText.setTextColor(0xFF5E7585.toInt())
        btnClearText.textSize = 12f

        // 角色提示词 + 情绪/风格指令 + 润/译
        val opRow = btnRole.parent as LinearLayout
        k5Lp(opRow, ks(1172f), ks(120f), ks(45f), ks(18f), ks(63f), 0)
        opRow.gravity = Gravity.CENTER_VERTICAL
        opRow.setPadding(0, 0, 0, 0)
        k5Lp(btnRole, ks(318f), ks(120f), 0, 0, 0, 0)
        btnRole.text = "角色提示词"
        btnRole.textSize = 12.4f
        btnRole.setTextColor(0xFF33454F.toInt())
        btnRole.background = null
        btnRole.tag = "bg:keep"
        btnRole.setPadding(0, 0, 0, 0)
        btnRole.gravity = Gravity.CENTER
        btnRole.minWidth = 0; btnRole.minHeight = 0
        if (opRow.childCount >= 4) {
            val labelV = opRow.getChildAt(1) as TextView
            (labelV.layoutParams as? LinearLayout.LayoutParams)?.let {
                it.width = 0; it.weight = 1f; it.leftMargin = ks(24f); it.marginStart = ks(24f)
                labelV.layoutParams = it
            }
            labelV.text = "情绪 / 风格指令（≤128 字）"
            labelV.textSize = 12.4f
            labelV.setTextColor(0xFF5E7585.toInt())
            labelV.gravity = Gravity.CENTER_VERTICAL
            labelV.maxLines = 1
            labelV.ellipsize = TextUtils.TruncateAt.END
            for (j in 2..3) {
                val t = opRow.getChildAt(j) as TextView
                // 「润」「译」沿用 64 套配色的 36×30dp 布局，只换颜色
                k5Lp(t, dp(36), dp(30), 0, 0, 0, 0)
                t.setPadding(0, 0, 0, 0)
                t.background = null
                t.tag = "bg:keep"
                t.textSize = 11f
                t.setTextColor(0xFF5E7585.toInt())
                t.gravity = Gravity.CENTER
            }
        }

        // 情绪指令输入框
        k5Lp(etInstr, ks(1172f), ks(205f), ks(45f), ks(18f), ks(63f), 0)
        etInstr.background = null
        etInstr.tag = "bg:keep"
        etInstr.setPadding(ks(42f), ks(36f), ks(42f), ks(36f))
        etInstr.textSize = 14.2f
        etInstr.setTextColor(0xFF33454F.toInt())
        etInstr.setHintTextColor(0xFF8CA5AE.toInt())

        // 芯片横滑容器（高度 130）
        val chipScroll = llChips.parent as View
        k5Lp(chipScroll, LinearLayout.LayoutParams.MATCH_PARENT, ks(130f), 0, ks(14f), 0, 0)
        chipScroll.setPadding(0, 0, 0, 0)
        k5Lp(llChips, LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT, 0, 0, 0, 0)
        llChips.setPadding(0, 0, 0, 0)

        // ── 智能填参 + 生成（actionDock）
        val dock = findViewById<LinearLayout>(R.id.actionDock)
        k5Lp(dock, LinearLayout.LayoutParams.MATCH_PARENT, ks(388f), 0, ks(17f), 0, 0)
        dock.setPadding(0, 0, 0, 0)
        k5Lp(btnSmartFill, ks(1280f), ks(156f), ks(53f), 0, 0, 0)
        btnSmartFill.text = "✦ 智能填参（自动对齐厂商 · 风格指令 · 情感标签）"
        btnSmartFill.textSize = 13f
        btnSmartFill.setTextColor(0xFF33454F.toInt())
        btnSmartFill.background = null
        btnSmartFill.tag = "bg:keep"
        btnSmartFill.setPadding(0, 0, 0, 0)
        btnSmartFill.gravity = Gravity.CENTER
        btnSmartFill.minWidth = 0; btnSmartFill.minHeight = 0
        k5Lp(btnGenerate, ks(1256f), ks(212f), ks(58f), ks(20f), 0, 0)
        btnGenerate.text = "生成"
        btnGenerate.textSize = 18f
        btnGenerate.setTextColor(0xFFF8FDFD.toInt())
        btnGenerate.background = null
        btnGenerate.tag = "bg:keep"
        btnGenerate.setPadding(0, 0, 0, 0)
        btnGenerate.gravity = Gravity.CENTER
        btnGenerate.minWidth = 0; btnGenerate.minHeight = 0

        // 取消 / 状态条：放进生成按钮与结果卡之间的 116px 空隙，避免挤压版面
        if (k5StatusWrap == null) {
            val wrap = FrameLayout(this)
            (btnCancel.parent as? ViewGroup)?.removeView(btnCancel)
            (tvStatus.parent as? ViewGroup)?.removeView(tvStatus)
            val clp = FrameLayout.LayoutParams(ks(170f), ks(64f), Gravity.TOP or Gravity.END)
            clp.rightMargin = ks(53f); clp.topMargin = ks(10f)
            wrap.addView(btnCancel, clp)
            val slp = FrameLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ks(70f))
            slp.leftMargin = ks(53f); slp.rightMargin = ks(53f); slp.topMargin = ks(12f)
            wrap.addView(tvStatus, slp)
            val idx = rootLL.indexOfChild(dock) + 1
            rootLL.addView(wrap, idx, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ks(116f)))
            k5StatusWrap = wrap
            btnCancel.background = null
            btnCancel.tag = "bg:keep"
            btnCancel.text = ""     // K5 不显示「取消」两字，保留右侧透明点击热区用于取消
            btnCancel.contentDescription = "取消"
            btnCancel.textSize = 12.5f
            btnCancel.setTextColor(0xFF5AA4AE.toInt())
            btnCancel.setPadding(0, 0, 0, 0)
            btnCancel.gravity = Gravity.CENTER
            btnCancel.minWidth = 0; btnCancel.minHeight = 0
            tvStatus.setTextColor(0xFF5E7585.toInt())
            tvStatus.textSize = 12.2f
            tvStatus.maxLines = 1
            tvStatus.ellipsize = TextUtils.TruncateAt.END
            tvStatus.setSingleLine(true)
            tvStatus.setPadding(0, 0, 0, 0)
            tvStatus.gravity = Gravity.CENTER_VERTICAL
        }

        // ── K5 底部那张 3 按钮卡 = “本次结果”卡
        cardResult.visibility = View.VISIBLE
        k5Lp(cardResult, ks(1283f), ks(450f), ks(52f), 0, ks(38f), 0)
        cardResult.setPadding(0, 0, 0, 0)
        cardResult.background = null
        cardResult.tag = "bg:keep"
        if (cardResult.childCount >= 3) {
            val resLabel = cardResult.getChildAt(0) as TextView
            k5Lp(resLabel, ViewGroup.LayoutParams.WRAP_CONTENT, ks(70f), ks(80f), ks(40f), 0, 0)
            resLabel.text = "本次结果"
            resLabel.textSize = 12.5f
            resLabel.includeFontPadding = false
            resLabel.setTextColor(0xFF5E7585.toInt())
            resLabel.setPadding(0, 0, 0, 0)
            resLabel.gravity = Gravity.CENTER_VERTICAL
            resLabel.background = null
            val infoWrap = cardResult.getChildAt(1) as View
            k5Lp(infoWrap, LinearLayout.LayoutParams.MATCH_PARENT, ks(130f), ks(80f), ks(10f), ks(80f), 0)
            k5Lp(tvResultInfo, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT, 0, 0, 0, 0)
            tvResultInfo.textSize = 13.5f
            tvResultInfo.setTextColor(0xFF33454F.toInt())
            tvResultInfo.setPadding(0, 0, 0, 0)
            tvResultInfo.maxLines = 2
            tvResultInfo.ellipsize = TextUtils.TruncateAt.END
            val btnScroll = cardResult.getChildAt(2) as HorizontalScrollView
            k5Lp(btnScroll, LinearLayout.LayoutParams.MATCH_PARENT, ks(110f), 0, ks(28f), 0, 0)
            btnScroll.translationY = ks(52f).toFloat()
            btnScroll.setPadding(0, 0, 0, 0)
            val btnRow2 = btnScroll.getChildAt(0) as LinearLayout
            // K5 底部卡三个按钮在原图里的真实槽位（相对卡片左边）
            val slots = listOf(
                Triple(btnPlay, "播放", floatArrayOf(56f, 242f)),
                Triple(btnShare, "分享", floatArrayOf(43f, 191f)),
                Triple(btnExport, "下载", floatArrayOf(34f, 171f))
            )
            for ((v, label, wh) in slots) {
                val lp = LinearLayout.LayoutParams(ks(wh[1]), ks(110f))
                lp.leftMargin = ks(wh[0])
                v.layoutParams = lp
                v.text = label
                v.textSize = 11.5f
                v.setTextColor(0xFF33454F.toInt())
                v.background = null
                v.tag = "bg:keep"
                v.setPadding(0, 0, 0, 0)
                v.gravity = Gravity.CENTER
                v.isSingleLine = true
                v.includeFontPadding = false
                v.minWidth = 0; v.minHeight = 0
                if (v === btnPlay) v.setPadding(ks(70f), 0, 0, 0)
                if (v === btnShare) v.setPadding(ks(14f), 0, 0, 0)
            }
        }

        // ── 本地记录：整块玻璃面板 + 原生记录卡（K22 天水碧风格）
        val histHeaderRow = llHistoryTitle.parent as LinearLayout
        val histCard = histHeaderRow.parent as LinearLayout
        k5Lp(histCard, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, ks(75f), ks(24f), ks(53f), 0)
        histCard.setPadding(0, 0, 0, 0)
        histCard.background = TianshuiSliceDrawable(this, TianshuiTheme.Style.CARD, false, 100)
        histCard.tag = "bg:keep"
        k5Lp(histHeaderRow, LinearLayout.LayoutParams.MATCH_PARENT, ks(150f), 0, 0, 0, 0)
        histHeaderRow.setPadding(ks(50f), 0, ks(40f), 0)
        histHeaderRow.gravity = Gravity.CENTER_VERTICAL
        histHeaderRow.background = null
        histHeaderRow.tag = "bg:keep"
        tvHistoryTitle.text = "本地记录"
        tvHistoryTitle.textSize = 15f
        tvHistoryTitle.setTextColor(0xFF33454F.toInt())
        tvHistoryTitle.setPadding(0, 0, 0, 0)
        findViewById<ImageView>(R.id.btnVoiceFilter)?.setColorFilter(0xFF33454F.toInt())
        k5Lp(btnClearHistory, ks(170f), ks(96f), 0, 0, 0, 0)
        btnClearHistory.background = null
        btnClearHistory.tag = "bg:keep"
        btnClearHistory.text = "清空"
        btnClearHistory.textSize = 13f
        btnClearHistory.includeFontPadding = false
        btnClearHistory.setTextColor(0xFF33454F.toInt())
        btnClearHistory.setPadding(0, 0, 0, 0)
        btnClearHistory.gravity = Gravity.CENTER
        btnClearHistory.minWidth = 0; btnClearHistory.minHeight = 0
        llHistory.setPadding(ks(50f), ks(10f), ks(32f), ks(45f))
        k5Lp(llHistory, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, 0, 0, 0, 0)
    }

    private fun ensureK5EditBall() {
        if (k5EditBall != null) return
        val content = findViewById<ViewGroup>(android.R.id.content) ?: return
        val size = dp(44)
        val ball = K5EditBall(this)
        ball.contentDescription = "打开界面编辑"
        ball.onTap = { startScopeEdit() }
        content.addView(ball, FrameLayout.LayoutParams(size, size))
        k5EditBall = ball
        ball.post { ball.restorePosition() }
    }

    private fun removeK5EditBall() {
        k5EditBall?.let { b -> (b.parent as? ViewGroup)?.removeView(b) }
        k5EditBall = null
    }

    /** 参数浮卡固定白底 + 深色字（不跟主题换色；Skin 用 tag=skin:skip 跳过这棵子树） */
    private fun styleParamsCardWhite() {
        if (!::cardParams.isInitialized) return
        val card = cardParams
        val c = Skin.colors(this)
        val k5 = c.art == LeatherTheme.ID
        val dark = if (k5) c.txt else 0xFF1F2329.toInt()
        val sub = if (k5) c.dim else 0xFF5F6673.toInt()
        val hint = if (k5) c.hint else 0xFF9AA1AC.toInt()
        val inputBg = if (k5) c.card2 else 0xFFF5F6F8.toInt()
        val line = if (k5) c.line else 0xFFDCE0E6.toInt()
        val btnBg = if (k5) c.card2 else 0xFFEEF0F3.toInt()
        val cardBg = if (k5) c.card else 0xFFFFFFFF.toInt()
        val cardStroke = if (k5) c.line else 0xFFE3E6EB.toInt()
        val acc = c.acc
        card.tag = "skin:skip"
        if (c.art == TianshuiTheme.ID) {
            card.background = TianshuiSliceDrawable(this, TianshuiTheme.Style.CARD, false, 100, 0, R.drawable.ts_param_card)
        } else {
            card.background = Skin.shapeDp(this, cardBg, cardStroke, 18f, 100, 1f)
        }
        card.elevation = dp(10).toFloat()
        fun walk(v: View) {
            when (v) {
                is SeekBar -> {
                    v.progressTintList = ColorStateList.valueOf(acc)
                    v.progressBackgroundTintList = ColorStateList.valueOf(line)
                    v.thumbTintList = ColorStateList.valueOf(acc)
                }
                is CheckBox -> {
                    v.setTextColor(dark)
                    v.buttonTintList = ColorStateList.valueOf(acc)
                }
                is Spinner -> {
                    v.background = Skin.shapeDp(this, inputBg, line, 10f, 100, 1f)
                    v.tag = "bg:keep"
                    v.setPopupBackgroundDrawable(Skin.shapeDp(this, cardBg, line, 12f, 100, 1f))
                }
                is AutoCompleteTextView -> {
                    v.setTextColor(dark)
                    v.setHintTextColor(hint)
                    v.background = Skin.shapeDp(this, inputBg, line, 10f, 100, 1f)
                    v.tag = "bg:keep"
                    v.setDropDownBackgroundDrawable(Skin.shapeDp(this, c.card, c.line, 12f, 100, 1f))
                }
                is EditText -> {
                    v.setTextColor(dark)
                    v.setHintTextColor(hint)
                    v.background = Skin.shapeDp(this, inputBg, line, 10f, 100, 1f)
                    v.tag = "bg:keep"
                }
                is TextView -> {
                    when (v.id) {
                        R.id.btnDice -> {
                            // 圆角正方形骰子按钮（稍大一点，避免显得扁平）
                            v.setTextColor(dark)
                            v.background = Skin.shapeDp(this, btnBg, line, 12f, 100, 1f)
                            v.tag = "bg:keep"
                            v.gravity = Gravity.CENTER
                            v.setPadding(0, 0, 0, 0)
                            v.textSize = 19f
                            val lp = v.layoutParams
                            if (lp is LinearLayout.LayoutParams) {
                                lp.width = dp(46)
                                lp.height = dp(46)
                                v.layoutParams = lp
                            } else if (lp != null) {
                                lp.width = dp(46)
                                lp.height = dp(46)
                                v.layoutParams = lp
                            }
                        }
                        R.id.btnAddModel, R.id.btnTranslate -> {
                            v.setTextColor(dark)
                            v.background = Skin.shapeDp(this, btnBg, line, 10f, 100, 1f)
                            v.tag = "bg:keep"
                        }
                        R.id.tvAdvanced -> {
                            v.setTextColor(sub)
                            v.background = null
                        }
                        R.id.etLangHints, R.id.tvTransEngine, R.id.tvTransTarget -> {
                            v.setTextColor(dark)
                            v.setHintTextColor(hint)
                            v.background = Skin.shapeDp(this, inputBg, line, 10f, 100, 1f)
                            v.tag = "bg:keep"
                        }
                        R.id.tvParamNote -> v.setTextColor(sub)
                        else -> v.setTextColor(dark)
                    }
                }
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(card)
    }

    /** 计算参数浮卡的落点并滑入：固定居中（不随首页滚动位置变化）；内容超出可上下滚动 */
    private fun showParamsCard(fromLeft: Boolean) {
        if (paramsShown || !::paramOverlay.isInitialized) return
        val root = findViewById<View>(R.id.mainRoot) ?: return
        val overlay = paramOverlay
        val card = cardParams
        val scroll = paramScroll
        val wrap = paramScrollWrap
        val w = root.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val margin = dp(14)
        val cardW = (w - margin * 2).coerceAtLeast(1)
        card.animate().cancel()
        card.layoutParams = LinearLayout.LayoutParams(
            cardW, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            leftMargin = margin
            rightMargin = margin
        }
        // 顶部留白收紧到普通卡片内距（不再额外扩 8%），避免「种子」上方空白过大
        val baseTopPadding = dp(8)
        card.setPadding(card.paddingLeft, baseTopPadding, card.paddingRight, card.paddingBottom)
        card.measure(
            View.MeasureSpec.makeMeasureSpec(cardW, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val h0 = card.measuredHeight
        val availH = (root.height - overlay.paddingTop - overlay.paddingBottom).coerceAtLeast(1)
        val topPad = if (h0 + dp(20) <= availH) {
            ((availH - h0) / 2).coerceAtLeast(dp(8))
        } else {
            dp(12)      // 内容高于可视区：贴顶显示，内部 ScrollView 上下滚动
        }
        wrap.setPadding(0, topPad, 0, dp(16))
        scroll.scrollTo(0, 0)
        card.visibility = View.VISIBLE
        overlay.visibility = View.VISIBLE
        paramsShown = true
        paramsFromLeft = fromLeft
        styleParamsCardWhite()
        val distance = cardW + margin + dp(48)
        card.translationX = if (fromLeft) -distance.toFloat() else distance.toFloat()
        card.alpha = 0f
        card.animate()
            .translationX(0f)
            .alpha(1f)
            .setDuration(190)
            .setInterpolator(DecelerateInterpolator(1.6f))
            .start()
    }

    /** 收起参数浮卡时把「高级参数」折叠回去，下次重新打开保持收起状态 */
    private fun collapseAdvancedOnCardClose() {
        if (::llAdvanced.isInitialized && ::tvAdvanced.isInitialized) {
            setAdvanced(false, animate = false)
        }
        if (::store.isInitialized) store.advExpanded = false
    }

    private fun hideParamsCard() {
        hideParamsCardTo(if (paramsFromLeft) -1 else 1)
    }

    private fun hideParamsCardTo(side: Int) {
        if (!paramsShown || !::paramOverlay.isInitialized) return
        paramsShown = false
        collapseAdvancedOnCardClose()
        val card = cardParams
        val overlay = paramOverlay
        card.animate().cancel()
        val w = card.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val toX = (w + dp(60)).toFloat() * (if (side < 0) -1 else 1)
        card.animate()
            .translationX(toX)
            .alpha(0f)
            .setDuration(150)
            .setInterpolator(AccelerateInterpolator())
            .withEndAction {
                if (!paramsShown) {
                    overlay.visibility = View.GONE
                    card.translationX = 0f
                    card.alpha = 1f
                }
            }
            .start()
        hideImeAndClearFocus()
    }

    private fun hideParamsCardInstant() {
        if (!::paramOverlay.isInitialized) return
        paramsShown = false
        collapseAdvancedOnCardClose()
        cardParams.animate().cancel()
        cardParams.translationX = 0f
        cardParams.alpha = 1f
        paramOverlay.visibility = View.GONE
    }

    private var statusToneToken = 0

    /** 状态栏图标明暗：有壁纸时按壁纸顶部（叠加遮罩后）亮度自动切；无壁纸回退主题 */
    private fun updateStatusBarTone(path: String?, scrimPct: Int, baseColor: Int, fallbackLight: Boolean) {
        val token = ++statusToneToken
        if (path.isNullOrEmpty() || !java.io.File(path).exists()) {
            runCatching {
                androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                    .isAppearanceLightStatusBars = fallbackLight
            }
            return
        }
        Wp.topIsLight(path, scrimPct, baseColor) { light ->
            if (token != statusToneToken) return@topIsLight
            runCatching {
                androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                    .isAppearanceLightStatusBars = light
            }
        }
    }

    /** 壁纸按“键盘未弹出时的整屏高度”固定渲染，IME 弹出只从底部被遮住，图片不会再重新 centerCrop 上移 */
    private fun lockWallpaperHeight() {
        val root = findViewById<View>(R.id.mainRoot) ?: return
        if (wpLockedHeight <= 0) {
            if (root.height > 0) wpLockedHeight = root.height
            else { root.post { lockWallpaperHeight() }; return }
        }
        fun applyH(v: View?) {
            v ?: return
            val lp = v.layoutParams ?: return
            if (lp.height != wpLockedHeight) {
                lp.height = wpLockedHeight
                v.layoutParams = lp
            }
        }
        applyH(wpImg)
        applyH(wpScrim)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (edgeTriggered) {
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
                edgeTriggered = false
            }
            return true
        }
        if (::store.isInitialized && ::paramOverlay.isInitialized && !paramsShown) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val edge = dp(30)
                    val w = resources.displayMetrics.widthPixels
                    edgeArmed = false
                    if (ev.x <= edge) {
                        edgeArmed = true; edgeFromLeft = true
                        edgeStartX = ev.x; edgeStartY = ev.y
                    } else if (ev.x >= w - edge) {
                        edgeArmed = true; edgeFromLeft = false
                        edgeStartX = ev.x; edgeStartY = ev.y
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (edgeArmed) {
                        val dx = ev.x - edgeStartX
                        val dy = ev.y - edgeStartY
                        if (Math.abs(dx) > dp(16) && Math.abs(dx) > Math.abs(dy) * 1.1f) {
                            if ((edgeFromLeft && dx > 0) || (!edgeFromLeft && dx < 0)) {
                                edgeArmed = false
                                edgeTriggered = true
                                showParamsCard(edgeFromLeft)
                                return true
                            }
                        }
                        if (Math.abs(dy) > dp(55) && Math.abs(dy) > Math.abs(dx) * 1.5f) {
                            edgeArmed = false
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> edgeArmed = false
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun bindViews() {
        svRoot = findViewById(R.id.svRoot)
        wpImg = findViewById(R.id.wpImg)
        wpScrim = findViewById(R.id.wpScrim)
        btnSettings = findViewById(R.id.btnSettings)
        llVoice = findViewById(R.id.llVoice)
        tvVoice = findViewById(R.id.tvVoice)
        ivVoiceArrow = findViewById(R.id.ivVoiceArrow)
        ivVoiceInd = findViewById(R.id.ivVoiceInd)
        btnTranslate = findViewById(R.id.btnTranslate)
        tvTransTarget = findViewById(R.id.tvTransTarget)
        tvTransEngine = findViewById(R.id.tvTransEngine)
        tvTransEngine.setOnClickListener { showTransEnginePick() }
        llTransBlocks = findViewById(R.id.llTransBlocks)
        etProvMain = findViewById(R.id.etProvMain)
        setupProviderField()
        btnYi = findViewById(R.id.btnYi)
        btnRun = findViewById(R.id.btnRun)
        btnRole = findViewById(R.id.btnRole)
        btnSmartFill = findViewById(R.id.btnSmartFill)
        etCustomVoice = findViewById(R.id.etCustomVoice)
        tvVoiceNote = findViewById(R.id.tvVoiceNote)
        btnCreateVoice = findViewById(R.id.btnCreateVoice)
        etText = findViewById(R.id.etText)
        (etText as? ScrollBodyEditText)?.bindScrollTarget(svRoot)
        btnClearText = findViewById(R.id.btnClearText)
        etInstr = findViewById(R.id.etInstr)
        // 清空叉号：清空正文，同时清掉情绪/风格指令框（以及种子），并退出多译版模式
        btnClearText.setOnClickListener {
            transVersions.clear(); pendingTranslations.clear(); trDelLine = -1; trHoldStart = 0L; trHoldLast = 0L
            etText.setText("")
            etInstr.setText("")
            if (::etSeed.isInitialized) etSeed.setText("")
            etText.requestFocus()
        }
        // 「情绪 / 风格指令」：① 任何改动（选情感按钮 / 手输）都清空骰子，让模型重新自由发挥；
        // ② 快速删除改为：**单次按住删除键连续删除超过 1.8s** 才整框清空（松开或间隔太久重新计时）。
        etInstr.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                // 粘贴富文本时自动清掉零宽字符/异常空格（防重入；输入法组词中不动）
                if (!sanitizingText) {
                    val composingInstr = (s as? android.text.Spannable)?.let {
                        android.view.inputmethod.BaseInputConnection.getComposingSpanStart(it) >= 0
                    } ?: false
                    val raw = s?.toString().orEmpty()
                    val clean = if (composingInstr) raw else TextSanitizer.clean(raw)
                    if (clean != raw) {
                        sanitizingText = true
                        val pos = etInstr.selectionStart.coerceAtLeast(0)
                        etInstr.setText(clean)
                        etInstr.setSelection(pos.coerceIn(0, clean.length))
                        sanitizingText = false
                        return
                    }
                }
                // 指令一变 → 骰子清空（与改正文/换音色同一套规则）
                if (::etSeed.isInitialized && etSeed.text.isNotEmpty()) etSeed.setText("")
                if (instrClearing) return
                if (count > 0) { instrHoldStart = 0L; instrHoldLast = 0L; return }
                if (before <= 0) return
                val now = android.os.SystemClock.uptimeMillis()
                if (instrHoldStart == 0L || now - instrHoldLast > HOLD_DEL_GAP_MS) instrHoldStart = now
                instrHoldLast = now
                if (now - instrHoldStart >= INSTR_HOLD_DEL_MS && !etInstr.text.isNullOrEmpty()) {
                    instrHoldStart = 0L; instrHoldLast = 0L
                    instrClearing = true
                    etInstr.setText("")
                    instrClearing = false
                    toast(getString(R.string.instr_quick_deleted))
                }
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        llChips = findViewById(R.id.llChips)
        etSeed = findViewById(R.id.etSeed)
        // 文本一变（含被清空）→ **骰子清空**：下次生成重新拿随机种子，让模型"自由发挥"（用户 2026-10-05）
        //（放在 etSeed 初始化之后挂，避免启动路径上 watcher 先触发、lateinit 还没就绪）
        etText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                editStart = start; editRemoved = before; editAdded = count
            }
            override fun afterTextChanged(s: android.text.Editable?) {
                if (::etSeed.isInitialized && etSeed.text.isNotEmpty()) etSeed.setText("")
                // 粘贴富文本 → 自动清掉零宽字符/异常「半宽空格」；多译版模式中不打断版本块
                if (!sanitizingText && transVersions.isEmpty()) {
                    val composing = (s as? android.text.Spannable)?.let {
                        android.view.inputmethod.BaseInputConnection.getComposingSpanStart(it) >= 0
                    } ?: false
                    val raw = s?.toString().orEmpty()
                    val clean = if (composing) raw else TextSanitizer.clean(raw)
                    if (clean != raw) {
                        sanitizingText = true
                        val pos = etText.selectionStart.coerceAtLeast(0)
                        etText.setText(clean)
                        etText.setSelection(pos.coerceIn(0, clean.length))
                        sanitizingText = false
                        return
                    }
                }
                val composing = (s as? android.text.Spannable)?.let {
                    android.view.inputmethod.BaseInputConnection.getComposingSpanStart(it) >= 0
                } ?: false
                handleMultiVersionEdit(s?.toString() ?: "", editStart, editRemoved, editAdded, composing)
                // 大段粘贴/程序写入：最后停留在文本最上方（如 123…），不要自动滚到末尾
                if (editAdded > 30) {
                    etText.post { etText.scrollTo(0, 0) }
                    etText.postDelayed({ etText.scrollTo(0, 0) }, 80)
                }
                // 文本被编辑/清空后，「✅ 完成」不再成立，立刻收掉
                clearDoneStatusIfStale(edited = true)
            }
        })
        btnDice = findViewById(R.id.btnDice)
        sbRate = findViewById(R.id.sbRate)
        Ratchet.attach(sbRate, 5) { onParamChanged() }   // 语速：0.05 一档
        tvRate = findViewById(R.id.tvRate)
        sbPitch = findViewById(R.id.sbPitch)
        Ratchet.attach(sbPitch, 5) { onParamChanged() }  // 音调：0.05 一档
        tvPitch = findViewById(R.id.tvPitch)
        sbVol = findViewById(R.id.sbVol)
        Ratchet.attach(sbVol, 2) { onParamChanged() }    // 音量：2% 一档
        tvVol = findViewById(R.id.tvVol)
        spFormat = findViewById(R.id.spFormat)
        tvAdvanced = findViewById(R.id.tvAdvanced)
        llAdvanced = findViewById(R.id.llAdvanced)
        etModel = findViewById(R.id.etModel)
        // 记录用户是否手改过 model（onResume 时据此决定要不要用 store 覆盖，避免丢输入）
        etModel.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                if (!suppressModelWatch) {
                    modelTouched = true
                    if (::store.isInitialized && ::etModel.isInitialized) {
                        val mid = TtsProviders.modelIdOf(s?.toString().orEmpty())
                        if (mid.isNotBlank() && store.lastModel != mid) store.lastModel = mid
                    }
                }
                if (::store.isInitialized && ::etModel.isInitialized) syncGatedControls()
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
        // 模型：点击/聚焦即弹下拉（当前厂商的模型清单；也可直接手输）
        updateModelAdapter(force = true)
        findViewById<TextView>(R.id.btnAddModel)?.let { b ->
            fx(b)
            b.setOnClickListener { openAddModelDialog() }
        }
        etApiKey = findViewById(R.id.etApiKey)
        // 隐藏的旧密钥框仅作展示，不再挂 TextWatcher 写回 store.apiKey（防止跨厂商 Key 污染 legacy 字段）
        etLangHints = findViewById(R.id.etLangHints)
        etHotfix = findViewById(R.id.etHotfix)
        etExtra = findViewById(R.id.etExtra)
        cbSsml = findViewById(R.id.cbSsml)
        btnGenerate = findViewById(R.id.btnGenerate)
        btnCancel = findViewById(R.id.btnCancel)
        tvStatus = findViewById(R.id.tvStatus)
        tvStatus.visibility = if (tvStatus.text.isNullOrEmpty()) View.GONE else View.VISIBLE
        tvStatus.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                tvStatus.visibility = if (s.isNullOrEmpty()) View.GONE else View.VISIBLE
            }
        })
        cardResult = findViewById(R.id.cardResult)
        tvResultInfo = findViewById(R.id.tvResultInfo)
        btnResultSeed = findViewById(R.id.btnResultSeed)
        btnResultSeed.setOnClickListener {
            val r = currentSeedRange() ?: return@setOnClickListener
            val ns = r.random()
            if (::etSeed.isInitialized) etSeed.setText(ns.toString())
            tvStatus.text = getString(R.string.seed_rerolled, ns)
        }
        tvResultInfo.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> positionResultDiceButton() }
        btnPlay = findViewById(R.id.btnPlay)
        btnShare = findViewById(R.id.btnShare)
        btnExport = findViewById(R.id.btnExport)
        btnClearHistory = findViewById(R.id.btnClearHistory)
        llHistory = findViewById(R.id.llHistory)
        llHistoryTitle = findViewById(R.id.llHistoryTitle)
        tvHistoryTitle = findViewById(R.id.tvHistoryTitle)

        // 参数卡片：默认隐藏（不占文档流），从左右边缘内滑呼出为白色浮卡；点卡片外收起
        cardParams = findViewById(R.id.cardParams)
        paramOverlay = findViewById(R.id.paramOverlay)
        paramScroll = findViewById(R.id.paramScroll)
        paramScrollWrap = findViewById(R.id.paramScrollWrap)
        cardParams.isClickable = true
        cardParams.setOnClickListener { /* 吃掉卡片内空白处点击，避免穿透到遮罩关闭 */ }
        paramOverlay.setOnClickListener { hideParamsCard() }
        // 打开高级参数后卡片很高、外点区域很小：在卡片自身的空白处左右拖动也能收起（松手即收回）
        cardParams.setOnTouchListener { _, ev ->
            val slop = android.view.ViewConfiguration.get(this).scaledTouchSlop
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    cardTouchActive = true
                    cardTouchDragging = false
                    cardTouchDownX = ev.rawX
                    cardTouchDownY = ev.rawY
                    cardParams.animate().cancel()
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (cardTouchActive) {
                        val dx = ev.rawX - cardTouchDownX
                        val dy = ev.rawY - cardTouchDownY
                        if (!cardTouchDragging && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.1f) {
                            cardTouchDragging = true
                        }
                        if (cardTouchDragging) {
                            val w = cardParams.width.coerceAtLeast(1)
                            val max = (w + dp(48)).toFloat()
                            val tx = dx.coerceIn(-max, max)
                            cardParams.translationX = tx
                            val prog = (Math.abs(tx) / w).coerceIn(0f, 1f)
                            cardParams.alpha = 1f - prog * 0.35f
                            return@setOnTouchListener true
                        }
                    }
                    false
                }
                MotionEvent.ACTION_UP -> {
                    if (cardTouchDragging) {
                        hideParamsCardTo(if (cardParams.translationX < 0) -1 else 1)
                        cardTouchActive = false
                        cardTouchDragging = false
                        true
                    } else {
                        cardTouchActive = false
                        false
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (cardTouchDragging) {
                        cardParams.animate().translationX(0f).alpha(1f)
                            .setDuration(160).setInterpolator(DecelerateInterpolator()).start()
                    }
                    cardTouchActive = false
                    cardTouchDragging = false
                    false
                }
                else -> false
            }
        }
        paramScroll.setOnTouchListener { _, ev ->
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                val r = android.graphics.Rect()
                val ok = cardParams.getGlobalVisibleRect(r)
                if (!ok || !r.contains(ev.rawX.toInt(), ev.rawY.toInt())) {
                    outsideTouchActive = true
                    outsideTouchDragging = false
                    outsideDownX = ev.rawX
                    outsideDownY = ev.rawY
                    cardParams.animate().cancel()
                    true
                } else false
            } else if (outsideTouchActive) {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_MOVE -> {
                        val dx = ev.rawX - outsideDownX
                        val dy = ev.rawY - outsideDownY
                        val slop = android.view.ViewConfiguration.get(this).scaledTouchSlop
                        if (!outsideTouchDragging && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) {
                            outsideTouchDragging = true
                        }
                        if (outsideTouchDragging) {
                            val w = cardParams.width.coerceAtLeast(1)
                            val max = (w + dp(48)).toFloat()
                            val tx = dx.coerceIn(-max, max)
                            cardParams.translationX = tx
                            val prog = (Math.abs(tx) / w).coerceIn(0f, 1f)
                            cardParams.alpha = 1f - prog * 0.35f
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (outsideTouchDragging) {
                            // 用户 2026-12-16：拖动后松手就收回，不再按 25% 距离回弹
                            val tx = cardParams.translationX
                            hideParamsCardTo(if (tx < 0) -1 else 1)
                        } else {
                            hideParamsCard()
                        }
                        outsideTouchActive = false
                        outsideTouchDragging = false
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        if (outsideTouchDragging) {
                            cardParams.animate().translationX(0f).alpha(1f)
                                .setDuration(160)
                                .setInterpolator(DecelerateInterpolator())
                                .start()
                        }
                        outsideTouchActive = false
                        outsideTouchDragging = false
                        true
                    }
                    else -> true
                }
            } else false
        }
        styleParamsCardWhite()

        // 点按反馈：小按钮 = 水波（记录卡里另有"留痕"），主行动 = 水波 + 下沉
        listOf<View>(btnSettings, btnCreateVoice, btnDice, btnCancel, btnPlay,
            btnShare, btnExport, btnClearHistory, btnClearText, tvAdvanced).forEach { fx(it) }
        fxPrimary(btnGenerate)

        setAdvanced(store.advExpanded, animate = false)

        // 空白处点按也有"留痕"（整页常驻；滚动不算——位移超过阈值就跳过）
        findViewById<View>(R.id.llRoot)?.let { TapFx.tapAnywhere(it) { Skin.colors(this).acc } }

        // 首页密钥栏也吃"用过的密钥"历史：点一下/输一个字就弹（和设置页同一套）
        (etApiKey as? android.widget.AutoCompleteTextView)?.let { ac ->
            ac.setAdapter(ContainsAdapter(this, keyHistory()))
            ac.threshold = 0
            ac.setOnClickListener { ac.showDropDown() }
            ac.setOnFocusChangeListener { _, has -> if (has) ac.showDropDown() }
        }

        // 翻译：一键把文本框内容翻成目标语言（内置免费接口，不跳 App）
        btnTranslate.background = glassBg()
        btnTranslate.tag = "bg:keep"
        fx(btnTranslate, findViewById(R.id.llRoot))
        btnTranslate.setOnClickListener { translateText() }
        tvTransTarget.setOnClickListener { pickTransLangs() }
        syncTransUi()

        // 悬浮「译」：判定 48dp、字形小而浅；位置 = 文本框✕所在竖线 × 屏幕竖直中心
        // ⚠️ 2026-10-15 用户反馈：这两个小字**没有点按特效**像"点了没反应" → 补上水波 + 留痕星点
        // （旧注释担心"涟漪在字上闪一下像变色"，实测不如"完全没反馈"糟）
        btnYi.setTextColor((Skin.colors(this).dim and 0x00FFFFFF) or (0x8A shl 24))
        fx(btnYi, findViewById(R.id.llRoot))
        // 智能填参：给 LLM 一条请求 → 自动挑厂商 / 写风格指令 / 生成纠错表
        btnSmartFill.background = glassBg()
        btnSmartFill.tag = "bg:keep"
        // 原来是 @color/dim（灰字压透明底）→ 看着"发闷、不亮"；改主色字，玻璃底才立起来
        btnSmartFill.setTextColor(Skin.colors(this).acc)
        fx(btnSmartFill, findViewById(R.id.mainRoot))
        btnSmartFill.setOnClickListener { smartFill() }

        // 一物两用：文本框**空**→ 选目标语言；文本框**有字**→ 直接翻译
        btnRun.setTextColor((Skin.colors(this).dim and 0x00FFFFFF) or (0x8A shl 24))
        fx(btnRun, findViewById(R.id.llRoot))      // 同上：补点按反馈（用户 2026-10-15）
        btnRun.setOnClickListener { polishText() }
        // 「角色提示词」：写这个音色的人设（喂给 AI，不是给 TTS）。**保持旧版淡底细边**，字色随主题 dim。
        btnRole.setTextColor(Skin.colors(this).dim)
        fx(btnRole, findViewById(R.id.llRoot))
        btnRole.setOnClickListener { openRoleDialog() }
        // 「译」：直接按"高级参数里选好的语言"翻译（不再看文本框空不空——那正是旧机制的病根）
        btnYi.setOnClickListener { translateText() }
        styleParamsCardWhite()
    }

    /** 润色：把文本框内容交给 LLM 润色成"适合朗读的稿子"，原地替换 */
    private fun polishText() {
        val text = etText.text.toString().trim()
        if (text.isEmpty()) { toast(getString(R.string.toast_need_text)); return }
        if (store.llmKey.isBlank()) {
            toast(getString(R.string.need_llm_polish))
            openSettings()
            return
        }
        llmRewrite(false, text)
    }

    /**
     * 翻译（新机制 · 2026-10-05 用户定稿）：
     *   高级参数里**多选语言** → 系统判定源语言 → 翻成"所选语言里除源语言之外的"。
     *   · 勾 2 种 = 互译：只出一版，**原地替换**；
     *   · 勾 3 种＋ = 多版本：**所有译版都写进「合成文本」这一个框**（每行一版）；「生成」逐个生成。
     *   · 配了 LLM 且只出一版时，优先走 LLM（质量好）。
     */
    private fun translateText() {
        val text = etText.text.toString().trim()
        if (text.isEmpty()) { toast(getString(R.string.toast_need_text)); return }
        val langs = store.transLangList()
        if (langs.isEmpty()) { toast(getString(R.string.need_trans_lang)); return }

        val src = detectLangName(text)
        var targets = if (src.isNotEmpty() && langs.contains(src)) langs.filter { it != src } else langs
        if (targets.isEmpty()) targets = langs

        // 用户 2026-10-14：翻译方式**可选**（以前只按"有没有 LLM Key"暗自动，用户不知道用的是哪家）
        val useLlm = when (store.transEngine) {
            "llm" -> true
            "free" -> false
            else -> store.llmKey.isNotBlank()
        }
        if (useLlm && store.llmKey.isBlank()) {
            toast(getString(R.string.trans_need_llm)); return
        }

        clearTransBlocks()
        pendingTranslations.clear()
        tvStatus.text = getString(R.string.st_translating)
        btnTranslate.isEnabled = false

        if (targets.size <= 1) {
            val t = targets.first()
            store.trTarget = t
            if (useLlm) { btnTranslate.isEnabled = true; llmRewrite(true, text); return }
            TransClient.translate(text, t, store.trLastSource, store.transEmail) { out, err, s ->
                ui {
                    btnTranslate.isEnabled = true
                    if (out != null) {
                        if (etText.text.toString().trim() != text) {
                            tvStatus.text = getString(R.string.toast_ai_stale)
                            return@ui
                        }
                        s?.let { store.trLastSource = it }
                        transVersions.clear()
                        pendingTranslations.clear()
                        pendingTranslations.add(text)          // 保留原文作为一版
                        if (out.trim() != text.trim()) pendingTranslations.add(out)
                        etText.setText(out)
                        tvStatus.text = getString(R.string.trans_done, t)
                    } else {
                        tvStatus.text = "❌ " + (err ?: getString(R.string.trans_failed)); toast(err ?: getString(R.string.trans_failed))
                    }
                }
            }
        } else {
            TransClient.translateMany(text, targets, store.transEmail, store.trLastSource) { map, err ->
                ui {
                    btnTranslate.isEnabled = true
                    if (map == null || map.isEmpty()) {
                        tvStatus.text = "❌ " + (err ?: getString(R.string.trans_failed)); toast(err ?: getString(R.string.trans_failed))
                    } else {
                        if (etText.text.toString().trim() != text) {
                            tvStatus.text = getString(R.string.toast_ai_stale)
                            return@ui
                        }
                        transVersions.clear()
                        transVersions.addAll(map.values)
                        pendingTranslations.clear()
                        pendingTranslations.add(text)          // 原文也作为一版
                        for (v in map.values) {
                            if (v.trim() != text.trim() && pendingTranslations.none { it.trim() == v.trim() }) {
                                pendingTranslations.add(v)
                            }
                        }
                        etText.setText(transVersions.joinToString("\n"))
                        tvStatus.text = getString(R.string.trans_multi_done, map.keys.joinToString(" · "))
                    }
                }
            }
        }
    }

    /** 源语言判定：假名/谚文/西里尔/阿拉伯/泰文优先，其次比"中文字数 vs 拉丁字母数" */
    private fun detectLangName(s: String): String {
        var cjk = 0; var kana = 0; var hangul = 0; var cyr = 0; var arab = 0; var thai = 0; var latin = 0
        for (ch in s) {
            val code = ch.code
            when {
                code in 0x3040..0x30FF -> kana++
                code in 0xAC00..0xD7AF -> hangul++
                code in 0x0400..0x04FF -> cyr++
                code in 0x0600..0x06FF -> arab++
                code in 0x0E00..0x0E7F -> thai++
                code in 0x4E00..0x9FFF -> cjk++
                (code in 65..90) || (code in 97..122) -> latin++
            }
        }
        if (kana > 0) return "日语"
        if (hangul > 0) return "韩语"
        if (cyr > 0) return "俄语"
        if (arab > 0) return "阿拉伯语"
        if (thai > 0) return "泰语"
        return if (cjk > 0 && cjk >= latin) "中文" else if (latin > 0) "英语" else ""
    }

    /** 清掉所有"译版块" */
    private fun clearTransBlocks() {
        llTransBlocks.removeAllViews()
        llTransBlocks.visibility = View.GONE
    }

    /**
     * 「多译版」状态下（一次翻出好几版，都写进「合成文本」框、每版之间用换行分隔）：
     * **单次按住删除键连续删除超过 1.8s** → **整版删除**（这一版消失、其余版上移）。
     * - 普通逐字删除只同步这一版，不再因为删了 2 个字就整版消失；
     * - 打字 / 替换 / 整段清空 → 退出多译版模式（沿用原行为）；
     * - **版本内部可以含换行**（多段原文的译文）——按“版本块”定位，不再按行号；
     * - 输入法组词中的插入不退出模式（否则 `transVersions` 会被提前清空，后面再删就没反应）。
     */
    private fun handleMultiVersionEdit(
        newText: String, start: Int, removed: Int, added: Int, composing: Boolean
    ) {
        if (transVersions.isEmpty()) { trDelLine = -1; trHoldStart = 0L; trHoldLast = 0L; return }
        val old = transVersions.joinToString("\n")
        if (newText == old) return

        // 打字 / 替换 → 退出多译版模式；输入法“组词中”的插入不算
        if (added > 0) {
            if (!composing) {
                transVersions.clear(); trDelLine = -1
                trHoldStart = 0L; trHoldLast = 0L
            } else {
                trHoldStart = 0L; trHoldLast = 0L
            }
            return
        }
        if (removed <= 0) return
        if (newText.isEmpty()) {                         // 整段删光
            transVersions.clear(); pendingTranslations.clear(); trDelLine = -1; trHoldStart = 0L; trHoldLast = 0L
            return
        }

        // 每一版在整段文本里的起点（版本内部可以含换行）
        val starts = IntArray(transVersions.size)
        var pos = 0
        for (i in transVersions.indices) {
            starts[i] = pos
            pos += transVersions[i].length + 1           // + 版间分隔换行
        }

        // 定位删除起点落在哪一版；落在版间换行上 = 跨版编辑 → 退出模式
        var vi = -1
        for (i in transVersions.indices) {
            val s = starts[i]
            val e = s + transVersions[i].length
            if (start in s until e || (i == transVersions.lastIndex && start == e)) { vi = i; break }
        }
        if (vi < 0) { transVersions.clear(); trDelLine = -1; trHoldStart = 0L; trHoldLast = 0L; return }

        val vs = starts[vi]
        val ve = vs + transVersions[vi].length
        if (start < vs || start + removed > ve) {         // 选中内容跨了版本/换行
            transVersions.clear(); pendingTranslations.clear(); trDelLine = -1; trHoldStart = 0L; trHoldLast = 0L
            return
        }

        val local = start - vs
        val localEnd = local + removed
        trDelLine = vi
        val now = android.os.SystemClock.uptimeMillis()
        if (trHoldStart == 0L || now - trHoldLast > HOLD_DEL_GAP_MS) trHoldStart = now
        trHoldLast = now
        val holding = now - trHoldStart >= HOLD_DEL_MS

        if (!holding) {
            // 普通删除：只同步当前版本文字（不再 2 字就整版删）
            val updated = transVersions[vi].removeRange(local, localEnd)
            if (updated.isEmpty()) {
                transVersions.removeAt(vi)
                trDelLine = -1; trHoldStart = 0L; trHoldLast = 0L
                if (transVersions.isEmpty()) {
                    etText.setText("")
                    return
                }
                etText.setText(transVersions.joinToString("\n"))
                etText.setSelection(0)
                return
            }
            transVersions[vi] = updated
            trDelLine = -1
            return
        }
        // 按住超过 1.8s → 整版删除（只删这一版）
        trDelLine = -1; trHoldStart = 0L; trHoldLast = 0L
        transVersions.removeAt(vi)
        if (transVersions.isEmpty()) {
            etText.setText("")
            return
        }
        val joined = transVersions.joinToString("\n")
        // 2026-10-18 用户：整版删掉后手没刹住，退格会接着把下一版也删掉。
        // 最稳的办法：把光标送回开头。继续按退格前面没字可删，不会连锁误删；
        // 想删下一版必须自己重新把光标点进去。
        etText.setText(joined)
        etText.setSelection(0)
        toast(getString(R.string.trans_version_deleted))
    }

    /** 走 LLM：translate=true 翻译 / false 润色 */
    private fun llmRewrite(translate: Boolean, text: String) {
        val sys = if (translate)
            store.transPrompt.ifBlank { LlmClient.DEFAULT_TRANS_PROMPT }.replace("{target}", store.trTarget)
        else
            store.llmPrompt.ifBlank { LlmClient.DEFAULT_POLISH_PROMPT }
        tvStatus.text = if (translate) getString(R.string.llm_trans_busy) else getString(R.string.llm_polish_busy)
        btnTranslate.isEnabled = false
        // 润色时带上「音色 + 角色提示词」（给世界知识不足的模型补背景）；翻译则只给正文
        val userMsg = if (!translate && roleVoiceId().isNotBlank()) buildString {
            val nm = voiceNameOf(roleVoiceId())
            if (nm.isNotBlank()) append(getString(R.string.pfx_voice)).append(nm).append('\n')
            val role = store.rolePrompt(roleVoiceId())
            if (role.isNotBlank()) append(getString(R.string.pfx_role)).append(role).append('\n')
            append("内容：\n").append(text)
        } else text
        LlmClient.ask(
            store.llmBaseUrl, store.llmKey, store.llmModel, sys, userMsg,
            store.llmMaxTokens, store.llmTemp / 10.0, store.llmLevel
        ) { out, err ->
            ui {
                btnTranslate.isEnabled = true
                if (out != null) {
                    if (etText.text.toString().trim() != text) {
                        tvStatus.text = getString(R.string.toast_ai_stale)
                        btnTranslate.isEnabled = true
                        return@ui
                    }
                    transVersions.clear()          // 整段替换 = 退出多译版模式
                    if (translate) {
                        pendingTranslations.clear()
                        pendingTranslations.add(text)          // 原文也保留一版
                        if (out.trim() != text.trim()) pendingTranslations.add(out)
                    }
                    etText.setText(out)
                    tvStatus.text = if (translate) getString(R.string.llm_trans_done, store.trTarget) else getString(R.string.llm_polish_done)
                } else {
                    tvStatus.text = "❌ " + (err ?: getString(R.string.common_fail))
                    toast(err ?: getString(R.string.common_fail))
                }
            }
        }
    }



    /**
     * 智能填参（2026-10-15 改版 · **两条请求并发**）。
     *
     * 为什么拆成两条：这两件事是**完全不同的任务**，塞进同一条 prompt 模型会互相干扰
     * （实测：让它同时"写风格指令 + 给原文加标签"，它跑去写台词了）：
     *   · A) 情绪 / 风格指令（＋纠错表）→ 写进 **`etInstr` / `etHotfix`**
     *   · B) 给原文加情感标签            → 写回 **`etText`**（就是"文本"那个框）
     * 两个框是分开的，所以两条请求各写各的、互不覆盖；同时发出（并发），谁先回谁先落。
     *
     * 进函数还多做一件事：**校验"当前音色"是否属于"当前 TTS 厂商"**，
     * 不属于就自动切过去（前提：目标厂商已存过 Key；没 Key 只提示，绝不静默切）。
     */
    private fun smartFill() {
        val text = etText.text.toString().trim()
        if (text.isEmpty()) {
            toast(getString(R.string.toast_need_text))
            return
        }
        if (store.llmKey.isBlank()) {
            toast(getString(R.string.need_llm_key_smart))
            openSettings()
            return
        }

        // ── ⓪ 音色 ↔ 厂商 自动校正（会改 store.providerId；返回一句要显示的话） ──
        val alignNote = alignProviderToVoice()

        // 当前界面里实际填的模型优先（可能手改过还没生成）；空则回退 lastModel / 厂商首模型
        val modelNow = TtsProviders.modelIdOf(etModel.text.toString().trim())
            .ifBlank { store.lastModel }
            .ifBlank { TtsProviders.modelsOf(store.providerId, store.customModels(store.providerId)).firstOrNull().orEmpty() }
        if (modelNow.isNotBlank()) store.lastModel = modelNow

        val vidNow = selectedVoiceId()
        val voice = allVoices().firstOrNull { it.id == vidNow }?.name?.takeIf { it.isNotBlank() }
            ?: if (voiceIsCustom && vidNow.isNotBlank()) vidNow else getString(R.string.voice_custom)
        // 当前 TTS 厂商 + 模型 + 支持的参数 + 正文标签语法：系统按当前配置自动附带（不让模型猜）
        val prov = TtsProviders.byId(store.providerId)
        val instrOk = TtsModels.supports(store.providerId, modelNow, "instruction")
        val tagSpec = TtsCaps.tagSpec(store.providerId, modelNow)
        val head = buildString {
            if (prov != null) {
                append(getString(R.string.pfx_provider)).append(prov.name).append("（").append(prov.id).append("）\n")
                append(getString(R.string.pfx_model)).append(modelNow.ifBlank { getString(R.string.not_specified) }).append('\n')
                val params = TtsModels.supportedNames(store.providerId, modelNow)
                append(getString(R.string.pfx_params)).append(if (params.isEmpty()) getString(R.string.params_only_text_voice) else params.joinToString("、")).append('\n')
                append(getString(R.string.pfx_tags)).append(tagSpec.guide).append('\n')
                if (!instrOk) append(getString(R.string.pfx_no_instr)).append('\n')
            }
            append(getString(R.string.pfx_voice)).append(voice.ifBlank { getString(R.string.not_specified) }).append('\n')
            val role = store.rolePrompt(roleVoiceId())
            if (role.isNotBlank()) append(getString(R.string.pfx_role)).append(role).append('\n')
            if (store.llmExtra.isNotBlank()) append(getString(R.string.pfx_extra)).append(store.llmExtra).append('\n')
        }

        tvStatus.text = getString(R.string.smartfill_busy)
        btnSmartFill.isEnabled = false

        // 两条请求各自完成 → 汇总（两条都落定才重新放开按钮）
        var instrRes: String? = null
        var tagRes: String? = null
        fun settle() {
            if (instrRes == null || tagRes == null) return
            btnSmartFill.isEnabled = true
            val a = instrRes!!
            val b = tagRes!!
            tvStatus.text = buildString {
                append(when (a) {
                    OK -> getString(R.string.smartfill_a_ok)
                    SKIP -> getString(R.string.smartfill_a_skip)      // 该模型不吃风格指令
                    else -> getString(R.string.smartfill_a_bad, a)
                })
                append("　")
                append(when (b) {
                    OK -> getString(R.string.smartfill_b_ok)
                    SKIP -> getString(R.string.smartfill_b_skip)
                    else -> getString(R.string.smartfill_b_bad, b)
                })
                if (!alignNote.isNullOrBlank()) append('\n').append(alignNote)
            }
        }

        // ── A) 情绪 / 风格指令 + 纠错表 → etInstr / etHotfix ──
        //    2026-10-15 修"风格指令加工失败"：① 服务端强制 JSON（jsonMode）
        //    ② 把 JSON 要求**放在 user 消息末尾**（模型对最后一句最敏感；只写在 system 里常被忽略）
        //    ③ 该模型本来就不吃风格指令（如普通 Qwen-TTS）→ 直接跳过，别让 LLM 白写
        if (!instrOk) {
            instrRes = SKIP
            settle()
        } else LlmClient.ask(
            store.llmBaseUrl, store.llmKey, store.llmModel,
            store.llmPrompt.ifBlank { LlmClient.DEFAULT_PROMPT },
            head + getString(R.string.pfx_text) + "\n" + text +
                "\n\n只输出 JSON（不要解释、不要代码块、不要引号）：" +
                "{\"instruction\":\"一句自然语言风格指令\"}",
            store.llmMaxTokens, store.llmTemp / 10.0, store.llmLevel,
            jsonMode = true
        ) { out, err ->
            ui {
                instrRes = if (out == null) (err ?: getString(R.string.toast_req_fail))
                else if (applySmartFill(out)) OK
                else getString(R.string.smartfill_bad, out.take(60))
                settle()
            }
        }

        // ── B) 给原文加情感标签 → etText（**不动** etInstr）──
        if (!tagSpec.supported) {
            tagRes = SKIP          // 该模型不吃正文标签：不要往原文里乱塞 [标签]
            settle()
        } else LlmClient.ask(
            store.llmBaseUrl, store.llmKey, store.llmModel,
            LlmClient.DEFAULT_TAG_PROMPT,
            head + getString(R.string.pfx_text_raw) + "\n" + text,
            store.llmMaxTokens, store.llmTemp / 10.0, store.llmLevel
        ) { out, err ->
            ui {
                tagRes = if (out == null) (err ?: getString(R.string.toast_req_fail)) else {
                    val tagged = stripCodeFence(out).trim()
                    // 安全网：必须保留原文全部字词、只是额外插入标签；
                    // 否则（例如模型只回了情绪描述/标签）一律不覆盖正文，避免生成时念错内容
                    val tagRe = Regex("""\[[^\]]{1,80}\]|（[^）]{1,80}）|\([^)]{1,80}\)|<[^>]{1,80}>""")
                    val hasTag = tagged.isNotEmpty() && tagRe.containsMatchIn(tagged) &&
                        (tagged != text || tagRe.containsMatchIn(text))
                    // 原文里可能本来就带标签/括号：两边都剥掉标签再比对，避免误判“没保留原文”
                    val stripped = tagged.replace(tagRe, "").filterNot { it.isWhitespace() }
                    val orig = text.replace(tagRe, "").filterNot { it.isWhitespace() }
                    when {
                        !hasTag -> getString(R.string.smartfill_tag_none)
                        stripped != orig -> getString(R.string.smartfill_tag_none)
                        etText.text.toString().trim() != text -> getString(R.string.toast_ai_stale)
                        else -> { etText.setText(tagged); OK }
                    }
                }
                settle()
            }
        }
    }

    /** 两条请求共用的哨兵（别用字面量散在各处） */
    private val OK = "OK"
    private val SKIP = "SKIP"

    /** 去掉 ```json / ``` 之类的围栏（模型很爱加） */
    private fun stripCodeFence(s: String): String =
        s.replace(Regex("^\\s*```[a-zA-Z]*\\s*"), "").replace(Regex("\\s*```\\s*$"), "")

    /**
     * 音色 ↔ 厂商 自动校正（用户 2026-10-15 要求）。
     * 返回一句要显示在状态栏的话；不需要动/没话说 → null。
     *
     * · 认不出这个音色属于哪家 → **不动**（不猜）
     * · 认得出且和当前厂商一致 → 不动
     * · 不一致 → 目标厂商**已存 Key** 才切；否则只提示，避免切过去反而不能用
     */
    private fun alignProviderToVoice(): String? {
        val want = VoiceProviders.of(selectedVoiceId(), customVoices) ?: return null
        if (want == store.providerId) return null
        val target = TtsProviders.byId(want) ?: return null
        val k = store.providerKey(want).ifBlank { if (want == VoiceProviders.BAILIAN) store.apiKey else "" }
        if (k.isBlank()) return getString(R.string.smartfill_prov_nokey, target.name)
        store.providerId = want
        val models = TtsProviders.modelsOf(want, store.customModels(want))
        val saved = store.lastModel
        if (models.isNotEmpty() && (saved.isBlank() || saved !in models)) {
            val chosen = models.firstOrNull().orEmpty()
            if (chosen.isNotBlank()) store.lastModel = chosen
        }
        setModelField(store.lastModel)
        rebuildFormats()
        syncProviderField()
        syncVoiceUi()
        return getString(R.string.smartfill_prov_switched, target.name)
    }

    /** 解析并应用 LLM 的建议（容错：从返回里抠出第一个 { ... } 再解析） */
    /**
     * 解析并应用 LLM 的建议（容错：剥围栏 → 抠第一个 `{ … }` 再解析）。
     *
     * ⚠️ 2026-10-15 用户要求：**「智能填参」不再管纠错表（`hot_fix`）**。
     * 那是发给 TTS 的**发音修正**参数（多音字/专名注音），属于"用户按需手填"的东西，
     * 不该让 LLM 顺手改；厂商/模型的基础条件也由**软件**拼好，不回头相信 LLM 的 `provider`。
     * → 这里只认 `instruction`（风格指令）。
     */
    private fun applySmartFill(raw0: String): Boolean = try {
        val raw = stripCodeFence(raw0)          // 模型爱加 ```json 围栏 → 先剥掉
        val s = raw.indexOf('{')
        val e = raw.lastIndexOf('}')
        if (s < 0 || e <= s) false else {
            val o = JSONObject(raw.substring(s, e + 1))
            val instr = o.optString("instruction").trim()
            if (instr.isEmpty()) false else {
                etInstr.setText(instr)
                true
            }
        }
    } catch (ex: Exception) {
        false
    }

    /** 刷新翻译相关文案（目标语言） */
    private fun syncTransUi() {
        val ls = store.transLangList()
        tvTransTarget.text = if (ls.isEmpty()) "" else ls.joinToString(" · ")
        syncTransEngineUi()
    }

    /**
     * 「翻译方式」那一行：显示**当前实际会走哪家**（用户 2026-10-14：
     * 以前只按"有没有 LLM Key"暗自动，用户根本看不出用的是 LLM 还是免费接口）。
     */
    private fun syncTransEngineUi() {
        if (!::tvTransEngine.isInitialized) return
        val mode = when (store.transEngine) {
            "llm" -> getString(R.string.trans_engine_llm)
            "free" -> getString(R.string.trans_engine_free)
            else -> getString(R.string.trans_engine_auto)
        }
        val eff = if (store.transEngine != "free" &&
            (store.transEngine == "llm" || store.llmKey.isNotBlank())
        ) {
            "LLM" + store.llmModel.takeIf { it.isNotBlank() }?.let { "（$it）" }.orEmpty()
        } else getString(R.string.trans_eff_free)
        tvTransEngine.text = getString(R.string.trans_engine_fmt, mode, eff)
    }

    /** 选「翻译方式」：自动 / 只用 LLM / 只用免费接口（自绘行；✓ **紧跟文字**，不再顶到卡片最右边） */
    private fun showTransEnginePick() {
        val c = Skin.colors(this)
        var pop: android.widget.PopupWindow? = null
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        val opts = listOf(
            "auto" to getString(R.string.trans_engine_auto),
            "llm" to getString(R.string.trans_engine_llm),
            "free" to getString(R.string.trans_engine_free)
        )
        for ((code, name) in opts) {
            val on = store.transEngine == code
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                // 2026-10-15 用户：这三项离卡片左边太远 → 左内距 16 → 10
                setPadding(dp(10), dp(12), dp(16), dp(12))
                isClickable = true
                isFocusable = true
            }
            row.addView(TextView(this).apply {
                text = name
                setTextColor(if (on) c.acc else c.txt)
                textSize = 14f
                // 去掉 weight=1：否则 ✓ 被推到卡片最右边（用户 2026-10-15）
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            })
            if (on) row.addView(TextView(this).apply {
                text = "✓"
                setTextColor(c.acc)
                textSize = 14f
                setPadding(dp(6), 0, 0, 0)          // ✓ 紧跟文字右边
            })
            fx(row)
            row.setOnClickListener {
                pop?.dismiss()
                store.transEngine = code
                syncTransEngineUi()
            }
            box.addView(row)
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Skin.shapeDp(this@MainActivity, c.bg, c.line, 12f)
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        panel.addView(box)
        val w = minOf(dp(320), resources.displayMetrics.widthPixels - dp(32))
        pop = android.widget.PopupWindow(panel, w, ViewGroup.LayoutParams.WRAP_CONTENT, true)
        pop.inputMethodMode = android.widget.PopupWindow.INPUT_METHOD_NOT_NEEDED
        pop.isOutsideTouchable = true
        pop.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        pop.elevation = dp(8).toFloat()
        pop.showAsDropDown(tvTransEngine, 0, dp(2))
    }

    /**
     * 选目标语言。
     * 注意：不能用 setSingleChoiceItems —— 它的列表项吃系统 textColorPrimary（近白），
     * 在浅色主题的弹窗底板上会**看不见字**（实测）。这里改成自带主题色的自定义行。
     */
    /**
     * 「翻译语言」**多选**弹窗（点高级参数里那个字段打开）。
     * 勾几种决定行为：2 种＝互译；3 种＋＝多版本（译版在上、原文压底）。
     */
    private fun pickTransLangs() {
        val c = Skin.colors(this)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(18), dp(6), dp(18), dp(6))
        val draft = LinkedHashSet(store.transLangList())
        val rows = ArrayList<TextView>()

        fun refresh() {
            for (tv in rows) {
                val nm = tv.tag as? String ?: ""
                val on = draft.contains(nm)
                tv.text = (if (on) "✓ " else "　 ") + nm
                tv.setTextColor(if (on) c.acc else c.txt)
            }
        }

        for (name in TransClient.targetNames()) {
            val tv = TextView(this)
            // ⚠️ 名字存进 tag —— **不能从 tv.text 反推**：初始为空 → 每行只剩空格 → 弹窗整页空白（bug）
            tv.tag = name
            tv.textSize = 15f
            tv.setPadding(dp(4), dp(11), dp(4), dp(11))
            tv.isClickable = true
            tv.isFocusable = true
            fx(tv)
            tv.setOnClickListener {
                val nm = tv.tag as? String ?: return@setOnClickListener
                if (draft.contains(nm)) draft.remove(nm) else draft.add(nm)
                refresh()
            }
            rows.add(tv)
            box.addView(tv)
        }
        refresh()

        val sc = ScrollView(this)
        sc.addView(box)
        val dlg = AlertDialog.Builder(this)
            .setTitle(getString(R.string.trans_langs_title))
            .setView(sc)
            .setPositiveButton(getString(R.string.common_ok)) { _, _ ->
                store.transLangs = draft.joinToString(",")
                syncTransUi()
                toast(getString(R.string.trans_langs_toast, if (draft.isEmpty()) getString(R.string.trans_none) else draft.joinToString(" · ")))
            }
            .setNegativeButton(getString(R.string.common_cancel), null)
            .create()
        dlg.setOnShowListener {
            skinDialog(dlg)
            sc.layoutParams = android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, (resources.displayMetrics.density * 300).toInt()
            )
            dlg.window?.setLayout(
                (resources.displayMetrics.widthPixels * 0.72).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        dlg.setCanceledOnTouchOutside(true)
        dlg.show()
    }

    /** 高级参数展开/收起：180ms 高度过渡（原来瞬变） */
    private fun setAdvanced(show: Boolean, animate: Boolean) {
        tvAdvanced.text = if (show) getString(R.string.adv_expand) else getString(R.string.adv_collapse)
        if (!animate) {
            llAdvanced.visibility = if (show) View.VISIBLE else View.GONE
            return
        }
        if (show) {
            llAdvanced.visibility = View.VISIBLE
            llAdvanced.alpha = 0f
            val w = llAdvanced.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
            llAdvanced.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            val h = llAdvanced.measuredHeight
            val a = android.animation.ValueAnimator.ofInt(0, h)
            a.addUpdateListener {
                llAdvanced.layoutParams = llAdvanced.layoutParams.apply { height = it.animatedValue as Int }
                llAdvanced.requestLayout()
            }
            a.addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(an: android.animation.Animator) {
                    llAdvanced.layoutParams = llAdvanced.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
                    llAdvanced.requestLayout()
                }
            })
            a.duration = 180; a.start()
            llAdvanced.animate().alpha(1f).setDuration(180).start()
        } else {
            val h = llAdvanced.height
            if (h <= 0) { llAdvanced.visibility = View.GONE; return }
            val a = android.animation.ValueAnimator.ofInt(h, 0)
            a.addUpdateListener {
                llAdvanced.layoutParams = llAdvanced.layoutParams.apply { height = it.animatedValue as Int }
                llAdvanced.alpha = 1f - it.animatedFraction
                llAdvanced.requestLayout()
            }
            a.addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(an: android.animation.Animator) {
                    llAdvanced.layoutParams = llAdvanced.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
                    llAdvanced.visibility = View.GONE
                    llAdvanced.alpha = 1f
                }
            })
            a.duration = 180; a.start()
        }
    }

    /** 点按水波（+ 传 root 时在该卡片里迸"留痕"星点） */
    private fun fx(v: View?, root: View? = null) {
        v ?: return
        TapFx.press(v, Skin.colors(this).acc, root)
    }

    /** 主行动按钮：额外加"按下下沉 / 松手回弹" */
    private fun fxPrimary(v: View?) {
        v ?: return
        TapFx.press(v, Skin.colors(this).acc, null, primary = true)
    }

    /** 下拉浮层适配器：浮层条目文字颜色跟随主题（其余沿用系统样式） */
    private class ThemedSpinnerAdapter(
        ctx: Context, items: List<String>, private val fixedInk: Int? = null
    ) : ArrayAdapter<String>(ctx, android.R.layout.simple_spinner_item, items) {
        init {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = super.getView(position, convertView, parent)
            // ⚠️ 显式声明角色（Skin.setRole）：否则换主题后 Skin 认不出它的字色角色 → 字色**停在旧主题**
            //（症状：深色主题下格式那行仍是黑字）
            (v as? TextView)?.let {
                it.setTextColor(fixedInk ?: Skin.colors(parent.context).txt)
                if (fixedInk == null) Skin.setRole(it, "txt")
            }
            pressFx(v, parent)
            return v
        }

        override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = super.getDropDownView(position, convertView, parent)
            (v as? TextView)?.let {
                it.setTextColor(fixedInk ?: Skin.colors(v.context).txt)
                if (fixedInk == null) Skin.setRole(it, "txt")
            }
            // 下拉卡片里的每一项也给点按反馈：水波 + 留痕（留痕画在它所在的那个列表上）
            TapFx.press(v, Skin.colors(v.context).acc, rootAtTouch = { (v.parent as? View) })
            return v
        }

        /** 收起状态的那个控件本身也给反馈（留痕画在它自己的父容器上） */
        private fun pressFx(v: View, parent: ViewGroup) {
            TapFx.press(v, Skin.colors(v.context).acc, rootAtTouch = { parent })
        }
    }

    private fun setupVoicePicker() {
        llVoice.setOnClickListener { showVoicePickerPopup() }
        if (currentVoiceId.isEmpty()) currentVoiceId = allVoices().firstOrNull()?.id ?: ""
        fitVoiceWidth()
        syncVoiceUi()

        setModelField(store.lastModel)
        rebuildFormats()
    }

    /**
     * 主页「格式」下拉：**只列当前厂商支持的**（不可能选的就不显示，而不是列出来再置灰）。
     * 依据 `TtsProviders.formats`（单一数据源）。
     */
    private fun rebuildFormats() {
        if (!::spFormat.isInitialized) return        // 同上：可能被早于 findViewById 的调用链碰到
        val sup = TtsProviders.byId(store.providerId)?.formats ?: formats.map { it.key }
        val sub = formats.filter { it.key in sup }.ifEmpty { formats }
        val keep = fmtList.getOrNull(spFormat.selectedItemPosition)?.key
        fmtList = sub
        val fmtInk = if (k5PlateMode) Skin.colors(this).txt else 0xFF1F2329.toInt()
        spFormat.adapter = ThemedSpinnerAdapter(this, sub.map { it.label }, fixedInk = fmtInk)
        val idx = sub.indexOfFirst { it.key == keep }.let { if (it >= 0) it else 0 }
        spFormat.setSelection(idx)
    }

    /** 展开态宽度对齐原 Spinner：取最长条目宽度 → 名字靠左、三角靠右 */
    private fun fitVoiceWidth() {
        val longest = (allVoices().map { it.name } + customLabel).maxByOrNull { it.length } ?: ""
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.typeface = tvVoice.typeface
        p.textSize = tvVoice.textSize
        val w = p.measureText(longest) + dp(10 + 10 + 8) + dp(24 + 10)   // ⌀ 指示符 + 间距
        val lp = llVoice.layoutParams
        lp.width = w.toInt()
        llVoice.layoutParams = lp
    }

    /** 内置音色里被用户隐藏掉的（本地生效，可恢复） */
    private val hiddenVoices = mutableSetOf<String>()

    /** 全部音色 = 内置（去掉已隐藏的） + 自建 */
    private fun allVoices(): List<Voice> =
        voices.filter { it.id !in hiddenVoices } +
            customVoices.map { Voice(it.name, it.id, getString(R.string.voice_self_prefix, it.prefix)) }

    /** 设为某个音色（voiceId 为空/已失效时回落到第一个） */
    private fun setVoice(voiceId: String?) {
        val beforeVoice = currentVoiceId
        val all = allVoices()
        if (voiceId != null && all.any { it.id == voiceId }) {
            currentVoiceId = voiceId
            voiceIsCustom = false
        } else if (all.none { it.id == currentVoiceId }) {
            currentVoiceId = all.firstOrNull()?.id ?: ""
            voiceIsCustom = false
        }
        // 换音色 → **清空骰子**：文本不变、只换音色时，让新音色从随机种子重新"自由发挥"（用户 2026-10-05）
        if (beforeVoice != currentVoiceId) etSeed.setText("")
        fitVoiceWidth()
        syncVoiceUi()
    }

    /**
     * 只设初值 + 刷一次标签。**不能**在这里再 setOnSeekBarChangeListener ——
     * 那会把 bindViews() 里 ratchet() 装的监听器覆盖掉（v0.5.5 的棘轮卡位/轻震就是这样被废掉的）。
     */
    private fun setupSliders() {
        sbRate.progress = 50
        sbPitch.progress = 50
        sbVol.progress = 50
        onParamChanged()
    }

    private fun setupActions() {
        btnSettings.setOnClickListener { openSettings() }
        btnCreateVoice.setOnClickListener {
            // 声音复刻目前只有百炼实现：别的厂商点了必然失败，直接拦下并说明
            if (TtsProviders.byId(store.providerId)?.canClone != true) {
                toast(getString(R.string.clone_unsupported, TtsProviders.byId(store.providerId)?.name ?: ""))
                return@setOnClickListener
            }
 openCreateVoice() }
        btnDice.setOnClickListener {
            val r = currentSeedRange() ?: return@setOnClickListener
            etSeed.setText(r.random().toString())
        }
        tvAdvanced.setOnClickListener {
            val show = llAdvanced.visibility != View.VISIBLE
            setAdvanced(show, animate = true)
            store.advExpanded = show
        }
        btnGenerate.setOnClickListener {
            playGenerateShake()
            startGenerateAll()
        }
        btnCancel.setOnClickListener {
            if (busy) {
                generateCall?.cancel()
                generateCall = null
                finishBusy()
                tvStatus.text = getString(R.string.st_cancelled)
            }
        }
        btnPlay.setOnClickListener { currentTake?.let { toggleTake(it) } }
        btnShare.setOnClickListener { currentTake?.let { shareTake(it) } }
        btnExport.setOnClickListener { currentTake?.let { exportTake(it) } }
        btnClearHistory.setOnClickListener { confirmClearHistory() }
        llHistoryTitle.setOnClickListener { showVoiceFilterPopup() }
        bindLongPressEdit(llHistoryTitle)
        etLangHints.setOnClickListener { openLangPicker() }
    }

    /** 「生成」点击反馈：像 PressButton 一样被挤压一下再回弹（80ms 压下 + Overshoot 回弹） */
    private fun playGenerateShake() {
        if (!::btnGenerate.isInitialized) return
        btnGenerate.animate().cancel()
        btnGenerate.animate()
            .scaleX(0.88f).scaleY(0.88f)
            .setDuration(80)
            .setInterpolator(android.view.animation.DecelerateInterpolator())
            .withEndAction {
                btnGenerate.animate()
                    .scaleX(1f).scaleY(1f)
                    .setDuration(190)
                    .setInterpolator(android.view.animation.OvershootInterpolator(1.6f))
                    .start()
            }
            .start()
    }

    /** 只刷新三根滑条的数字标签（不碰 progress、不换肤 → 不会和拖动打架） */
    private fun onParamChanged() {
        tvRate.text = fmtNum(0.5 + sbRate.progress * 0.01)
        tvPitch.text = fmtNum(0.5 + sbPitch.progress * 0.01)
        tvVol.text = sbVol.progress.toString()
    }

    /** 角色提示词挂在哪个音色上（自定义音色时用输入的 ID） */
    private fun roleVoiceId(): String =
        if (voiceIsCustom) etCustomVoice.text.toString().trim() else currentVoiceId

    /** 「角色提示词」：给当前音色写人设 —— 只喂给 AI 助手（润色/写台词），不发给 TTS。 */
    private fun openRoleDialog() {
        val vid = roleVoiceId()
        if (vid.isBlank()) {
            toast(getString(R.string.need_voice))
            return
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val who = TextView(this).apply {
            text = getString(R.string.role_desc, voiceNameOf(vid))
            setTextColor(cDim)
            textSize = 12f
        }
        box.addView(who)
        val et = EditText(this).apply {
            setText(store.rolePrompt(vid))
            hint = getString(R.string.role_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
            minLines = 3
            setTextColor(cTxt)
            setHintTextColor(cDim)
            textSize = 14f
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        box.addView(et)
        val sc = ScrollView(this)
        sc.addView(box)
        val dlg = AlertDialog.Builder(this)
            .setTitle(getString(R.string.role_title))
            .setView(sc)
            .setPositiveButton(getString(R.string.common_save)) { _, _ ->
                store.setRolePrompt(vid, et.text.toString().trim())
                toast(getString(R.string.role_saved))
            }
            .setNegativeButton(getString(R.string.common_cancel), null)
            .create()
        dlg.setOnShowListener { skinDialog(dlg) }
        dlg.show()
    }

    /** 「自定义音色 ID…」→ 弹一张卡片：① 填厂商那边的音色 ID ② 给它起个中文名 */
    private fun openCustomIdDialog() {
        val c = Skin.colors(this)
        val d = dp(16)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d, dp(6), d, 0)
        }
        val etId = EditText(this).apply {
            hint = getString(R.string.role_hint_id)
            setSingleLine(true)
            setText(if (voiceIsCustom) etCustomVoice.text.toString().trim() else "")
        }
        val etName = EditText(this).apply {
            hint = getString(R.string.custom_name_hint)
            setSingleLine(true)
            setText("")
        }
        box.addView(etId, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        box.addView(etName, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val dlg = AlertDialog.Builder(this)
            .setTitle(getString(R.string.voice_custom))
            .setView(box)
            .setPositiveButton(getString(R.string.common_import)) { _, _ ->
                val id = etId.text.toString().trim()
                val nm = etName.text.toString().trim()
                if (id.isEmpty()) {
                    toast(getString(R.string.voice_id_empty))
                    return@setPositiveButton
                }
                val name = nm.ifEmpty { getString(R.string.voice_custom) }
                // 存进getString(R.string.voice_self)列表（这样它能出现在下拉里，也能在「管理音色」里改名/删除）
                if (customVoices.none { it.id == id }) {
                    // 归属厂商：先按 id 前缀认（cosyvoice-* → 百炼），认不出就记"当前厂商"
                    customVoices.add(CustomVoice(id, name, "", System.currentTimeMillis(),
                        VoiceProviders.of(id, customVoices) ?: store.providerId))
                    store.saveCustomVoices(customVoices)
                }
                etCustomVoice.setText(id)
                setVoice(id)
                syncVoiceUi()
                toast(getString(R.string.toast_joined, name))
            }
            .setNegativeButton(getString(R.string.common_cancel), null)
            .create()
        dlg.setOnShowListener { skinDialog(dlg) }   // 跟随主题（原来没接换肤，弹窗是默认深灰）
        dlg.show()
    }


    /** 当前 (厂商, 模型) 的种子范围；null = 当前模型不支持种子 */
    private fun currentSeedRange(): LongRange? {
        val m = TtsProviders.modelIdOf(etModel.text?.toString().orEmpty().trim()).ifBlank { store.lastModel }
        return TtsCaps.seedRange(store.providerId, m)
    }

    /** 按当前厂商+模型刷新参数置灰（不支持的参数置灰且不可点） */
    private fun syncGatedControls() {
        val m = if (::etModel.isInitialized) TtsProviders.modelIdOf(etModel.text?.toString().orEmpty().trim()).ifBlank { store.lastModel } else store.lastModel
        gatedControls.forEach { (id, param) ->
            val ok = TtsModels.supports(store.providerId, m, param)
            findViewById<View>(id)?.apply { isEnabled = ok; alpha = if (ok) 1f else 0.4f }
        }
        if (::btnResultSeed.isInitialized) {
            val ok = TtsCaps.seedRange(store.providerId, m) != null
            btnResultSeed.isEnabled = ok
            btnResultSeed.isClickable = ok
        }
    }
    private fun syncVoiceUi() {
        // P0.5：按所选模型置灰不适用的参数（数据驱动，见 TtsModels.supports）
        // 一律按 View 取（View 本身就有 isEnabled/alpha）—— 之前按具体类型强取，
        // 遇到 id 实际是别的控件（如语言提示栏其实是 TextView）会 ClassCastException 崩在启动路径上
        syncGatedControls()
        // 「+ 建音色」：当前厂商不支持复刻就置灰（避免点了白等）
        val canClone = TtsProviders.byId(store.providerId)?.canClone == true
        findViewById<TextView>(R.id.btnCreateVoice)?.apply {
            isEnabled = canClone
            alpha = if (canClone) 1f else 0.4f
        }

        findViewById<TextView>(R.id.tvParamNote)?.apply {
            // 首次使用引导：一个厂商都没配 → 直接告诉他去哪配（普通用户不用去看文档）
            val noKey = TtsProviders.all.none { p ->
                p.shape == "system" || store.providerKey(p.id).isNotBlank() || store.apiKey.isNotBlank() && p.id == "aliyun-bailian"
            }
            // 不再列"不支持什么"（太长太丑）——只保留"一个厂商都没配"的引导
            text = if (noKey) "还没配置任何厂商：进「设置 → 模型」选厂商、填 Key 就能用。\n本机「系统 TTS」不需要 Key，也可以直接选它先试一句。" else ""
            visibility = if (text.isNullOrBlank()) View.GONE else View.VISIBLE
        }
        val all = allVoices()
        val cur = all.firstOrNull { it.id == currentVoiceId }
        tvVoice.text = if (voiceIsCustom) customLabel else (cur?.name ?: all.firstOrNull()?.name ?: "")
        if (voiceIsCustom) {
            etCustomVoice.visibility = if (k5PlateMode) View.GONE else View.VISIBLE
            tvVoiceNote.text = getString(R.string.hint_custom_voice)
        } else {
            etCustomVoice.visibility = View.GONE
            tvVoiceNote.text = cur?.note ?: ""
        }
        renderChips()
        syncProviderField()
    }

    private var suppressProviderWatch = false

    /** 切换主页 TTS 厂商：同步默认模型 + 模型下拉清单 + 参数置灰 + 格式清单 */
    private fun applyMainProvider(id: String, rewriteField: Boolean) {
        val p = TtsProviders.byId(id) ?: return
        store.providerId = p.id
        val models = TtsProviders.modelsOf(p.id, store.customModels(p.id))
        val saved = store.lastModel
        val chosen = if (saved.isNotBlank() && saved in models) saved else models.firstOrNull().orEmpty()
        if (models.isNotEmpty()) {
            if (chosen.isNotBlank()) {
                store.lastModel = chosen
                setModelField(chosen)
            }
        } else if (saved.isNotBlank()) {
            setModelField(saved)         // 自定义渠道无预设模型：保留已填模型
        }
        val typedBefore = etProvMain.text?.toString().orEmpty()
        suppressProviderWatch = true
        syncVoiceUi()                    // renderChips + syncProviderField（写厂商显示 + 刷新模型 adapter）
        if (!rewriteField) etProvMain.setText(typedBefore, false)
        suppressProviderWatch = false
        updateModelAdapter(force = true)
        rebuildFormats()
    }

    /** 主页「TTS 厂商」：**填空 ＋ 下拉**（点一下弹可选清单；也可直接打字筛） */
    private fun setupProviderField() {
        if (!::etProvMain.isInitialized) return
        etProvMain.setAdapter(ContainsAdapter(this, TtsProviders.all.map { TtsProviders.display(it) }))
        etProvMain.threshold = 0
        etProvMain.setOnClickListener { etProvMain.showDropDown() }
        etProvMain.setOnFocusChangeListener { _, has -> if (has) etProvMain.showDropDown() }
        etProvMain.setOnItemClickListener { _, _, _, _ ->
            val id = TtsProviders.idOf(etProvMain.text.toString())
            if (TtsProviders.byId(id) != null) applyMainProvider(id, rewriteField = true)
        }
        etProvMain.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (suppressProviderWatch) return
                val typed = s?.toString().orEmpty().trim()
                if (typed.isEmpty()) return
                val hit = TtsProviders.byId(TtsProviders.idOf(typed)) ?: run {
                    val norm = typed.lowercase().filter { !it.isWhitespace() }
                    TtsProviders.all.firstOrNull {
                        it.id.equals(typed, true) || it.name.equals(typed, true) ||
                            TtsProviders.display(it).lowercase().filter { c -> !c.isWhitespace() } == norm
                    }
                }
                if (hit != null && hit.id != store.providerId) applyMainProvider(hit.id, rewriteField = false)
            }
        })
    }

    /** 把当前厂商写进那个填空栏（false = 不触发筛选） */
    private fun syncProviderField() {
        if (!::etProvMain.isInitialized) return
        val p = TtsProviders.byId(store.providerId)
        val prev = suppressProviderWatch
        suppressProviderWatch = true
        etProvMain.setText(if (p == null) "" else TtsProviders.display(p), false)
        suppressProviderWatch = prev
        updateModelAdapter()
    }

    /** 主页「模型」下拉：当前厂商的模型清单 + 用户手动添加的新模型（点一下/聚焦就展开；也可直接手输） */
    private fun updateModelAdapter(force: Boolean = false) {
        val ac = etModel as? android.widget.AutoCompleteTextView ?: return
        val pid = store.providerId
        val key = pid + "|" + store.customModels(pid).joinToString(",")
        if (!force && modelAdapterKey == key) return
        modelAdapterKey = key
        ac.setAdapter(ContainsAdapter(this, TtsProviders.modelDisplays(pid, store.customModels(pid))))
        ac.threshold = 0
        ac.setOnClickListener { showModelDropdown(ac) }
        ac.setOnFocusChangeListener { _, has -> if (has) showModelDropdown(ac) }
    }

    /** 每次展开前重设 adapter：避免上次输入/选择把清单过滤成只剩当前一项 */
    private fun showModelDropdown(ac: android.widget.AutoCompleteTextView) {
        val pid = store.providerId
        val key = pid + "|" + store.customModels(pid).joinToString(",")
        if (key != modelAdapterKey) updateModelAdapter(force = true)
        ac.setAdapter(ContainsAdapter(this, TtsProviders.modelDisplays(pid, store.customModels(pid))))
        ac.threshold = 0
        ac.showDropDown()
    }

    /** 「添加模型」：把公司新出的模型 ID 加进当前厂商的模型列表（持久保存，下拉直接可见） */
    private fun openAddModelDialog() {
        ModelAddDialog.show(this, store) { added, removed ->
            updateModelAdapter(force = true)
            if (added != null) {
                store.lastModel = added
                setModelField(added)
                syncVoiceUi()
            } else if (removed != null) {
                val cur = TtsProviders.modelIdOf(etModel.text.toString().trim())
                if (cur == removed) {
                    val models = TtsProviders.modelsOf(store.providerId, store.customModels(store.providerId))
                    val fallback = models.firstOrNull().orEmpty()
                    store.lastModel = fallback
                    setModelField(fallback)
                    syncVoiceUi()
                }
            }
        }
    }

    private fun selectedVoiceId(): String =
        if (voiceIsCustom) etCustomVoice.text.toString().trim() else currentVoiceId

    /**
     * 音色 id → 显示名。
     * 先查当前音色列表；查不到就**回退到记录里存的名字**（每条记录自带 voiceName）——
     * 否则自建音色一旦被删除/改过名，筛选下拉里就会一片「自定义音色」（实测踩到）。
     */
    private fun voiceNameOf(id: String): String =
        allVoices().firstOrNull { it.id == id }?.name
            ?: takes.firstOrNull { it.voiceId == id }?.voiceName?.takeIf { it.isNotBlank() }
            ?: getString(R.string.voice_custom)

    /**
     * 「自定义音色 ID…」那一行的强调色 —— **固定金，不跟主题**（用户 2026-10-15 钦定）。
     *
     * 取值：**`#9E8368`** —— 就是「润色中…」那行状态字用的 `dim/subText` 色（竹青主题的 subText）。
     * 为什么是它：这一行 v1.7.0 之前一直是 `c.dim`（用户记忆里的"漂亮的金色"其实是这个**暗金／古铜**，
     * 不是配色里的明黄 `#F0C239`，也不是 v0.3 描金的 `#EACD76`——2026-10-15 两轮实测否决）。
     *
     * 为什么固定：原先取主题 `barBg`，绿/蓝主题会露出闷黄 `#F0C239`，观感不对；现任何主题都用这一支。
     * 附带好处：`#9E8368` 在浅底约 3.5:1、深底约 4.3:1，比 `#F0C239`(1.7:1) 可读得多。
     */
    private val customVoiceGold = 0xFF9E8368.toInt()

    private fun emphasizeColor(@Suppress("UNUSED_PARAMETER") c: Skin.Colors): Int = customVoiceGold

    private fun renderChips() {
        llChips.removeAllViews()
        if (k5PlateMode || tsPlateMode) {
            val plateTxt = if (tsPlateMode) 0xFF33454F.toInt() else 0xFFF2E9DD.toInt()
            val plateClear = if (tsPlateMode) 0xFF6F8C98.toInt() else 0xFFB9A37F.toInt()
            // 五颗固定胶囊：中文短标签；背景/胶囊形状都在底图里
            val scale = resources.displayMetrics.widthPixels / 1373f
            fun ks(v: Float): Int = (v * scale).toInt()
            val labels = listOf("温柔", "开心", "悲伤", "平静", "战斗")
            val leftGaps = floatArrayOf(46f, 21f, 20f, 14f, 4f)
            for ((i, label) in labels.withIndex()) {
                val tv = TextView(this)
                tv.text = label
                tv.textSize = 12.2f
                tv.setTextColor(plateTxt)
                tv.gravity = Gravity.CENTER
                tv.background = null
                tv.tag = "bg:keep"
                tv.isClickable = true
                tv.isFocusable = true
                fx(tv)
                val lp = LinearLayout.LayoutParams(ks(189f), ks(130f))
                lp.leftMargin = ks(leftGaps[i])
                tv.layoutParams = lp
                val chip = instrChips.firstOrNull { it.label == label }
                if (chip != null) tv.setOnClickListener {
                    etInstr.setText(chip.text)
                    etSeed.setText("")
                }
                llChips.addView(tv)
                if (k5PlateMode) K5Calib.bindText(this, tv, "chip_$i", label)
            }
            val clear = TextView(this)
            clear.text = "清空"
            clear.textSize = 12.2f
            clear.setTextColor(plateClear)
            clear.gravity = Gravity.CENTER
            clear.background = null
            clear.tag = "bg:keep"
            clear.isClickable = true
            clear.isFocusable = true
            fx(clear)
            clear.setOnClickListener { etInstr.setText(""); etSeed.setText("") }
            val clp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ks(130f))
            clp.leftMargin = ks(30f)
            clear.layoutParams = clp
            llChips.addView(clear)
            if (k5PlateMode) K5Calib.bindText(this, clear, "chips_clear", "清空")
            lastChipTheme = store.themeId
            return
        }
        val vName = if (voiceIsCustom) "" else (allVoices().firstOrNull { it.id == currentVoiceId }?.name ?: "")
        val list = instrChips.filter { it.forVoice == null || vName.contains(it.forVoice) }
        for (chip in list) {
            val tv = TextView(this)
            tv.text = chip.label
            tv.setTextColor(cDim)
            tv.textSize = 13f
            tv.background = ContextCompat.getDrawable(this, R.drawable.bg_chip)
            tv.setPadding(dp(12), dp(6), dp(12), dp(6))
            tv.isClickable = true
            tv.isFocusable = true
            fx(tv)
            tv.setOnClickListener { etInstr.setText(chip.text); etSeed.setText("") }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.rightMargin = dp(8)
            tv.layoutParams = lp
            llChips.addView(tv)
        }
        // 清空
        val clear = TextView(this)
        clear.text = getString(R.string.clear_ok)
        clear.setTextColor(cDim)
        clear.textSize = 13f
        clear.background = ContextCompat.getDrawable(this, R.drawable.bg_chip)
        clear.setPadding(dp(12), dp(6), dp(12), dp(6))
        clear.isClickable = true
        clear.isFocusable = true
        clear.setOnClickListener { etInstr.setText(""); etSeed.setText("") }
        llChips.addView(clear)
        Skin.apply(llChips, Skin.colors(this))
        lastChipTheme = store.themeId
    }

    // ---------------------------------------------------------------- 语言选择
    private fun openLangPicker() {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(10), dp(20), dp(4))

        val etSearch = EditText(this)
        etSearch.hint = getString(R.string.lang_search_hint)
        etSearch.inputType = InputType.TYPE_CLASS_TEXT
        etSearch.setTextColor(cTxt)
        etSearch.setHintTextColor(cDim)
        etSearch.textSize = 14f
        box.addView(etSearch)

        val listBox = LinearLayout(this)
        listBox.orientation = LinearLayout.VERTICAL
        box.addView(listBox)

        // 草稿：点「取消」不应改动已选语言（原来直接改 langSel —— 取消也生效、且和标签不一致）
        val draft = LinkedHashSet(langSel)
        etSearch.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                renderLangList(listBox, etSearch, draft)
            }

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
        renderLangList(listBox, etSearch, draft)

        val sc = ScrollView(this)
        sc.addView(box)

        val dlg = AlertDialog.Builder(this)
            .setTitle(getString(R.string.lang_pick_title))
            .setView(sc)
            .setPositiveButton(getString(R.string.common_ok)) { _, _ ->
                langSel.clear(); langSel.addAll(draft)   // 只有“确定”才落盘
                applyLangSel()
            }
            .setNeutralButton(getString(R.string.clear_ok)) { _, _ ->
                langSel.clear()
                applyLangSel()
            }
            .setNegativeButton(getString(R.string.common_cancel), null)
            .create()
        dlg.setOnShowListener { skinDialog(dlg) }
        dlg.show()
    }

    private fun renderLangList(listBox: LinearLayout, etSearch: EditText, sel: MutableSet<String>) {
        listBox.removeAllViews()
        val f = etSearch.text.toString().trim().lowercase(Locale.US)
        val items = langPresets.filter {
            f.isEmpty() || it.first.contains(f) || it.second.lowercase(Locale.US).contains(f)
        }
        if (items.isEmpty()) {
            val tv = TextView(this)
            tv.text = getString(R.string.lang_no_match)
            tv.setTextColor(cDim)
            tv.textSize = 13f
            tv.setPadding(0, dp(10), 0, dp(6))
            listBox.addView(tv)
            return
        }
        for ((code, name) in items) {
            val row = TextView(this)
            val on = code in sel
            row.text = (if (on) "✓ " else "　 ") + name + "（" + code + "）"
            row.setTextColor(if (on) cTxt else cDim)
            row.textSize = 14f
            row.setPadding(dp(4), dp(10), dp(4), dp(10))
            row.isClickable = true
            row.isFocusable = true
            fx(row)
            row.setOnClickListener {
                if (code in sel) sel.remove(code) else sel.add(code)
                renderLangList(listBox, etSearch, sel)
            }
            listBox.addView(row)
        }
    }

    private fun applyLangSel() {
        val names = langSel.map { code -> langPresets.firstOrNull { it.first == code }?.second ?: code }
        etLangHints.text = names.joinToString("、")
    }

    /** 弹窗统一换肤：面板 / 标题 / 正文 / 按钮 */
    private fun skinDialog(dlg: AlertDialog) {
        // 遮罩再显式压浅一次（主题里也设了 0.28，这里兜底）
        dlg.window?.setDimAmount(0.28f)
        val c = Skin.colors(this)
        Skin.apply(dlg.window!!.decorView, c)
        dlg.window?.setBackgroundDrawable(Skin.dialogPanel(this, c))
        val titleId = resources.getIdentifier("alertTitle", "id", "android")
        if (titleId != 0) dlg.findViewById<TextView>(titleId)?.setTextColor(c.txt)
        dlg.findViewById<TextView>(android.R.id.message)?.setTextColor(c.dim)
        dlg.getButton(DialogInterface.BUTTON_POSITIVE)?.setTextColor(c.acc)
        dlg.getButton(DialogInterface.BUTTON_NEGATIVE)?.setTextColor(c.dim)
        dlg.getButton(DialogInterface.BUTTON_NEUTRAL)?.setTextColor(c.dim)
        // 弹窗按钮也装"跟随主题"的水波（系统默认水波吃系统色，不跟主题——用户 2026-10-05 反馈）
        listOf(
            DialogInterface.BUTTON_POSITIVE,
            DialogInterface.BUTTON_NEGATIVE,
            DialogInterface.BUTTON_NEUTRAL
        ).forEach { b -> dlg.getButton(b)?.let { fx(it) } }
    }

    // ---------------------------------------------------------------- 生成
    /** 「生成」入口：若文本框里是「多版本译文」（每行一版）→ **逐个生成**；否则照常生成整段 */
    private fun startGenerateAll() {
        val original = etText.text.toString().trim()
        genQueue.clear()
        if (transVersions.size >= 2 && original == transVersions.joinToString("\n").trim()) {
            genQueue.addAll(transVersions)
            toast(getString(R.string.will_gen, genQueue.size))
            nextGenerate()
            return
        }
        transVersions.clear()
        genTextOverride = null
        generate(null)
    }

    /** 从队列取下一条来生成；队列空则收工 */
    private fun nextGenerate() {
        if (genQueue.isEmpty()) {
            genTextOverride = null
            return
        }
        genTextOverride = genQueue.removeFirst()
        generate(null)
    }

    private fun generate(seedOverride: Int?) {
        if (busy) {
            toast(getString(R.string.toast_busy))
            return
        }
        val key = effectiveKey()
        if (key.isEmpty()) {
            // 主页不再放密钥框 → 引导去设置页（同时展开高级参数，能看到「TTS 厂商」）
            toast(getString(R.string.toast_need_key))
            revealApiKeyField()
            return
        }
        // 「生成＝全部生成」：多版本时逐个跑；文本来自队列（译版在上、原文在下）
        val text = TextSanitizer.clean(genTextOverride ?: etText.text.toString()).trim()
        if (text.isEmpty()) {
            toast(getString(R.string.toast_need_text))
            return
        }
        if (text.length > 5000) {
            toast(getString(R.string.toast_too_long, text.length))
            return
        } else if (text.length > 2000) {
            toast(getString(R.string.toast_long, text.length))
        }
        val voiceId = selectedVoiceId()
        if (voiceId.isEmpty()) {
            toast(getString(R.string.toast_need_voice))
            return
        }
        // 音色 ID 跨厂商不通用：生成前先校验，别等 API 报错/超时
        val voiceProv = VoiceProviders.of(voiceId, customVoices)
        if (voiceProv != null && voiceProv != store.providerId) {
            val want = TtsProviders.byId(voiceProv)?.name ?: voiceProv
            val cur = TtsProviders.byId(store.providerId)?.name ?: store.providerId
            toast(getString(R.string.voice_provider_mismatch, want, cur))
            return
        }

        val hotFix: JSONObject? = try {
            optionalJson(etHotfix, "hot_fix")
        } catch (e: BadJsonException) {
            toast(getString(R.string.invalid_json, e.label))
            return
        }
        val extra: JSONObject? = try {
            optionalJson(etExtra, getString(R.string.extra_label))
        } catch (e: BadJsonException) {
            toast(getString(R.string.invalid_json, e.label))
            return
        }

        val seedRange = currentSeedRange()
        val seed = if (seedRange != null) {
            (seedOverride?.toLong() ?: etSeed.text.toString().trim().toLongOrNull() ?: seedRange.random()).coerceIn(seedRange)
        } else {
            // 不支持种子的模型不把随机值当成有效种子发给 TTS
            0L
        }
        // 骰子栏**不在生成前写**（否则数字会"飞快"提前跳出来）；等**生成完成**后再回填实际种子 —— 见 onTakeReady()

        val fmt = fmtList[spFormat.selectedItemPosition.coerceIn(0, fmtList.size - 1)]
        val model = TtsProviders.modelIdOf(etModel.text.toString().trim()).ifEmpty { "cosyvoice-v3.5-plus" }
        store.lastModel = model
        modelTouched = false
        // 当前模型不吃风格指令时，绝不能把指令字段传给 TTS；若有残留内容要明确提示用户，不能静默丢弃
        val rawInstr = etInstr.text.toString().trim()
        val instrOk = TtsModels.supports(store.providerId, model, "instruction")
        if (!instrOk && rawInstr.isNotEmpty()) {
            toast(getString(R.string.toast_instr_unsupported, model))
        }
        val instr = if (instrOk) rawInstr.take(128) else ""
        val hints = langSel.toList().ifEmpty { null }

        val req = SynthRequest(
            apiKey = key,
            workspace = store.workspace.trim().ifEmpty { "ws-9y8n1gp7w6pg23tv" },
            model = model,
            voice = voiceId,
            text = text,
            instruction = instr.ifEmpty { null },
            rate = 0.5 + sbRate.progress * 0.01,
            pitch = 0.5 + sbPitch.progress * 0.01,
            volume = sbVol.progress,
            seed = seed,
            format = fmt.format,
            sampleRate = fmt.sampleRate,
            bitRate = fmt.bitRate,
            languageHints = hints,
            hotFixJson = hotFix,
            extraJson = extra,
            ssml = cbSsml.isChecked
        )

        busy = true
        ivVoiceInd.startBusy()          // 生成期间：指示符持续摆动
        KeepAliveService.start(this, getString(R.string.keepalive_synth))
        btnGenerate.isEnabled = false
        btnGenerate.alpha = 0.55f
        btnCancel.visibility = View.GONE
        svRoot.smoothScrollTo(0, 0)
        tvStatus.text = getString(R.string.st_connecting)

        var lastTick = 0L
        // P1：按厂商形态分派 —— 百炼内部再按模型分 ws/http；OpenAI 系走 OpenAI 兼容客户端
        val prov0 = TtsProviders.byId(store.providerId) ?: TtsProviders.all.first()
        // 用过的密钥进该厂商的历史下拉
        store.addProviderKeyToHistory(prov0.id, store.providerKey(prov0.id).ifBlank { if (prov0.id == "aliyun-bailian") store.apiKey else "" })
        val synthCall = { cb: SynthCallback -> Synth.dispatch(this, store, req, extra, fmt.format, DashScopeClient(), cb) }
        generateCall = synthCall(object : SynthCallback {
            override fun onConnected() {
                ui { tvStatus.text = getString(R.string.st_connected) }
            }

            override fun onStarted() {
                ui { tvStatus.text = getString(R.string.st_synthesizing) }
            }

            override fun onProgress(receivedBytes: Int) {
                val now = System.currentTimeMillis()
                if (now - lastTick < 80) return
                lastTick = now
                val s = if (fmt.format == "wav") {
                    String.format(Locale.US, getString(R.string.st_synth_sec), receivedBytes / (2.0 * fmt.sampleRate))
                } else {
                    String.format(Locale.US, getString(R.string.st_synth_kb), receivedBytes / 1024.0)
                }
                ui { tvStatus.text = s }
            }

            override fun onFinished(audio: ByteArray) {
                try {
                    // 2026-10-17 修：**后台线程只写文件**；内存列表 + 索引的改动一律回主线程做。
                    // （以前 saveTake 在合成回调线程里 `takes.add(0,…)` + `saveTakes(…)`，与主线程的
                    //  `reloadFromStore()`（clear+addAll）/`renderHistory()` 抢同一份列表
                    //  → 新记录可能"没进列表"——用户报的"本次结果不再出现在本地记录第 1 条"）
                    val take = saveTakeFile(req, fmt, audio)
                    ui {
                        addTakeAndPersist(take)
                        onTakeReady(take)
                    }
                } catch (e: Exception) {
                    ui {
                        finishBusy()
                        tvStatus.text = getString(R.string.st_failed, getString(R.string.save_failed))
                        toast(getString(R.string.toast_save_fail, e.message))
                    }
                }
            }

            override fun onError(message: String) {
                val friendly = Err.friendly("${prov0.name} · 模型 ${req.model}\n$message")
                ui {
                    finishBusy()
                    tvStatus.text = getString(R.string.st_failed, friendly)
                    toast(getString(R.string.toast_fail, friendly.take(120)))
                }
            }
        })
    }

    private fun optionalJson(et: EditText, label: String): JSONObject? {
        val t = et.text.toString().trim()
        if (t.isEmpty()) return null
        return try {
            JSONObject(t)
        } catch (e: JSONException) {
            throw BadJsonException(label)
        }
    }

    /** **只写文件 + 造 Take**（可在后台线程跑）。**不要**在这里改内存列表 / 存索引。 */
    private fun saveTakeFile(req: SynthRequest, fmt: Fmt, audio: ByteArray): Take {
        // 扩展名/格式按"真实字节"来（有的厂商返回 mp3，别叫成 .wav）
        val isWav = audio.size > 12 && audio[0] == 0x52.toByte() && audio[1] == 0x49.toByte()
        // 记录格式：WAV 按 WAV 档位 key；本来就是 mp3 档位的保留 mp3_256/mp3_128（否则回填会丢档位）
        val realFormat = when {
            isWav -> fmt.key
            fmt.format == "mp3" -> fmt.key
            else -> "mp3"
        }
        val file = store.newAudioFile(if (isWav) fmt.ext else "mp3")
        file.writeBytes(audio)
        fixWavHeader(file)
        val take = Take(
            id = file.nameWithoutExtension,
            fileName = file.name,
            voiceName = voiceNameOf(req.voice),
            voiceId = req.voice,
            text = req.text,
            instruction = req.instruction ?: "",
            rate = req.rate,
            pitch = req.pitch,
            volume = req.volume,
            seed = req.seed,
            // 按真实字节记格式（realFormat 在上方算好）
            format = realFormat,
            model = req.model,
            durationMs = probeDurationMs(file),
            createdAt = System.currentTimeMillis(),
            translations = pendingTranslations.toList()
        )
        return take
    }

    /** **主线程**：新记录插到列表头 + 裁到 100 条 + 存索引（与 UI 同线程，避免跨线程改同一份列表） */
    private fun addTakeAndPersist(take: Take) {
        takes.add(0, take)
        diagLastTakeId = take.id
        // 2026-10-17 用户明确定调：**不许设置任何上限**——"用户磁盘爆了，那是用户的事情"。
        // （以前这里 while (takes.size > 100) 会**自动删最旧一条并删音频文件**；已移除。
        //   现在只有用户自己点 ✕ 或「清空」才会删。）
        store.saveTakes(takes)
    }

    companion object {
        /** 诊断用（只读事实）：主页面当前的角色筛选 / 最近一次落库的记录 id */
        @Volatile var diagFilterVoiceId: String? = null
        @Volatile var diagLastTakeId: String? = null
    }

    /** 生成完成提示：显示绿色对号，但只当“刚刚生成完”短暂有效 */
    private fun showDoneStatus() {
        doneStatusAt = android.os.SystemClock.uptimeMillis()
        tvStatus.text = getString(R.string.st_done)
        mainHandler.postDelayed({
            clearDoneStatusIfStale()
        }, 6000L)
    }

    /** 文本框为空、被编辑过、离开太久或已不在生成完成时刻 → 收掉「✅ 完成」 */
    private fun clearDoneStatusIfStale(edited: Boolean = false) {
        if (!::tvStatus.isInitialized || busy) return
        if (tvStatus.text != getString(R.string.st_done)) return
        val empty = !::etText.isInitialized || etText.text.isNullOrEmpty()
        val old = android.os.SystemClock.uptimeMillis() - doneStatusAt > 6000L
        if (edited || empty || old) tvStatus.text = ""
    }

    private fun onTakeReady(take: Take) {
        finishBusy()
        showDoneStatus()
        // 骰子：**生成完毕后才**写上实际用的种子（只在该 厂商+模型 支持 seed 时；别的引擎不写，免得误导）
        if (TtsModels.supports(store.providerId, store.lastModel, "seed")) {
            etSeed.setText(take.seed.toString())
        }
        currentTake = take
        cardResult.visibility = View.VISIBLE
        tvResultInfo.text = getString(R.string.result_info, take.voiceName, take.format, fmtNum(take.rate), fmtNum(take.pitch), take.volume, take.seed, fmtDur(take.durationMs))
        tvResultInfo.post { positionResultDiceButton() }
        renderHistory()
        // 多版本：一条生成完 → 接着生成下一条（最后一条才自动播放，避免互相打断）
        if (genQueue.isNotEmpty()) nextGenerate() else startPlayback(take)
    }

    /** 把「本次结果」里 🎲 图标的 44dp 透明热区对齐到文字实际位置（音色字数/换行变化后重新计算） */
    private fun positionResultDiceButton() {
        if (!::tvResultInfo.isInitialized || !::btnResultSeed.isInitialized) return
        if (cardResult.visibility != View.VISIBLE) {
            btnResultSeed.visibility = View.GONE
            return
        }
        val text = tvResultInfo.text?.toString().orEmpty()
        val idx = text.indexOf("🎲")
        val lay = tvResultInfo.layout
        val seedOk = currentSeedRange() != null
        if (idx < 0 || lay == null || idx >= lay.text.length || !seedOk) {
            btnResultSeed.visibility = View.GONE
            return
        }
        val line = lay.getLineForOffset(idx)
        val emojiW = tvResultInfo.paint.measureText("🎲")
        val x = lay.getPrimaryHorizontal(idx) + tvResultInfo.compoundPaddingLeft
        val centerY = tvResultInfo.compoundPaddingTop + (lay.getLineTop(line) + lay.getLineBottom(line)) / 2f
        val hit = dp(44)
        val lp = btnResultSeed.layoutParams as? android.widget.FrameLayout.LayoutParams ?: return
        lp.width = hit
        lp.height = hit
        lp.leftMargin = (tvResultInfo.left + x + emojiW / 2f - hit / 2f).toInt()
        lp.topMargin = (tvResultInfo.top + centerY - hit / 2f).toInt()
        btnResultSeed.layoutParams = lp
        if (btnResultSeed.visibility != View.VISIBLE) btnResultSeed.visibility = View.VISIBLE
    }

    private fun finishBusy() {
        busy = false
        generateCall = null
        // 生成结束 = 进入播放阶段 → 不再动，直接"变灰 → 消失"
        ivVoiceInd.stopBusy()
        ivVoiceInd.playOut()
        KeepAliveService.stop(this)
        btnGenerate.isEnabled = true
        btnGenerate.alpha = 1f
        btnCancel.visibility = View.GONE
    }

    // ---------------------------------------------------------------- 播放
    private fun toggleTake(take: Take) {
        val mp = player
        if (mp != null && playingId == take.id) {
            if (mp.isPlaying) mp.pause() else mp.start()
            refreshPlayButtons()
        } else {
            startPlayback(take)
        }
    }

    private fun startPlayback(take: Take) {
        stopPlayback()
        // 申请音频焦点：音乐/播客会先暂停，我们放完它们自动续播
        // ——"新的生成好了自动播放"就能打断正在响的声音，而不是两个声音叠着
        playerFocusToken = AudioFocus.request(this) { stopPlayback(); refreshPlayButtons() }
        val file = store.fileOf(take)
        if (!file.exists()) {
            toast(getString(R.string.file_missing))
            return
        }
        try {
            val mp = MediaPlayer()
            // 声明成"媒体/语音"用途，配合上面的焦点申请
            mp.setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setWakeMode(applicationContext, android.os.PowerManager.PARTIAL_WAKE_LOCK)
            mp.setDataSource(file.absolutePath)
            mp.setOnCompletionListener {
                if (player === mp) {
                    stopPlayback()
                    refreshPlayButtons()
                }
            }
            mp.setOnErrorListener { _, what, extra ->
                if (player === mp) {
                    stopPlayback()
                    refreshPlayButtons()
                }
                toast(getString(R.string.play_err, what, extra))
                true
            }
            mp.prepare()
            mp.start()
            player = mp
            playingId = take.id
            playingProgress = rowRefs.firstOrNull { it.take.id == take.id }?.prog?.apply {
                setFraction(0f)
            }
            mainHandler.removeCallbacks(progTick)
            mainHandler.post(progTick)
        } catch (e: Exception) {
            stopPlayback()
            toast(getString(R.string.play_fail, e.message ?: ""))
        }
        refreshPlayButtons()
    }

    private fun stopPlayback() {
        try {
            player?.stop()
        } catch (e: Exception) {
            // ignore
        }
        try {
            player?.release()
        } catch (e: Exception) {
            // ignore
        }
        player = null
        playingId = null
        playingProgress = null
        mainHandler.removeCallbacks(progTick)
        if (playerFocusToken != 0) {
            AudioFocus.abandon(this, playerFocusToken)  // 交还焦点 → 刚才暂停的音乐自动续播
            playerFocusToken = 0
        }
    }

    private fun refreshPlayButtons() {
        val cur = currentTake
        // 判据**必须统一**：顶卡与记录行都看「同一个 player 真的在播」。
        // 旧代码记录行只判 playingId —— **暂停后 playingId 还在**，于是记录行仍显示「暂停」、
        // 顶卡已显示「播放」，两个按钮状态对不上（用户 2026-10-10 报的 bug）。
        val playing = runCatching { player?.isPlaying == true }.getOrDefault(false)
        btnPlay.text = if (cur != null && playingId == cur.id && playing)
            (if (k5PlateMode) "暂停" else getString(R.string.st_pause))
        else (if (k5PlateMode) "播放" else getString(R.string.rec_play))
        setPauseBadge(btnPlay, cur != null && playingId == cur.id && playing, 0.27f, 0.42f)
        playingProgress = playingId?.let { id -> rowRefs.firstOrNull { it.take.id == id }?.prog }
        val mp = player
        for (r in rowRefs) {
            val isCurrent = mp != null && playingId == r.take.id
            val on = playing && playingId == r.take.id
            // K6 卡里的播放按钮已经画了三角/暂停图标，原生文字不再带 ▶ / ⏸
            r.playBtn.text = if (on)
                (if (k5PlateMode) "暂停" else getString(R.string.st_pause))
            else (if (k5PlateMode) "播放" else getString(R.string.rec_play))
            setPauseBadge(r.playBtn, on, 0.36f, 0.5f)
            r.prog.visibility = if (isCurrent) View.VISIBLE
                else if (k5PlateMode) View.INVISIBLE else View.GONE
            if (isCurrent && !r.prog.dragging) {
                val dur = runCatching { mp!!.duration }.getOrDefault(-1)
                if (dur > 0) r.prog.setFraction(mp!!.currentPosition.toFloat() / dur)
            }
        }
    }

    // ---------------------------------------------------------------- 音色试听（长按删除卡片）
    /**
     * 试听某个音色：用**该音色所属厂商**的 Key/模型合成一句很短的样本，缓存到 cacheDir 后播放。
     *
     * 为什么要“所属厂商”：音色 ID 跨厂商不通用（cosyvoice-* 属百炼；自建音色记了 providerId）。
     * 百炼的 cosyvoice-* 还必须用 cosyvoice 模型（当前若选了 qwen-tts 会失败）→ 这里强制 v3.5-plus。
     */
    private fun previewVoice(voiceId: String, onBusy: (Boolean) -> Unit) {
        // 该音色导入过自定义试听模板 → 直接播本地文件，不发 TTS 请求（也不依赖 API Key）
        val custom = store.previewTemplate(voiceId)
        if (custom != null) {
            stopPlayback()
            refreshPlayButtons()
            stopVoicePreview()
            onBusy(true)
            playPreviewFile(custom, onBusy)
            return
        }
        // 主生成正在进行 → 不再并发发一条 TTS 试听请求（本地模板已在上面的分支直接播）
        if (busy) {
            toast(getString(R.string.toast_busy))
            return
        }

        val pid = VoiceProviders.of(voiceId, customVoices) ?: store.providerId
        val prov = TtsProviders.byId(pid)
        val key = store.providerKey(pid).ifBlank { if (pid == "aliyun-bailian") store.apiKey else "" }
        if (prov?.shape != "system" && key.isBlank()) {
            toast(getString(R.string.toast_need_key))
            return
        }
        val currentModel = TtsProviders.modelIdOf(etModel.text.toString().trim())
        val firstModel = TtsProviders.modelsOf(pid, store.customModels(pid)).firstOrNull().orEmpty()
        var model = when {
            pid == VoiceProviders.BAILIAN && voiceId.startsWith("cosyvoice-") &&
                currentModel.startsWith("cosyvoice-") -> currentModel
            pid == VoiceProviders.BAILIAN && voiceId.startsWith("cosyvoice-") -> "cosyvoice-v3.5-plus"
            pid == store.providerId && currentModel.isNotBlank() -> currentModel
            firstModel.isNotBlank() -> firstModel
            else -> store.lastModel
        }
        if (model.isBlank()) model = firstModel
        if (model.isBlank() && prov?.shape != "system") {
            toast(getString(R.string.voice_preview_fail, getString(R.string.label_model)))
            return
        }

        stopPlayback()          // 试听前先停记录播放，避免两个声音叠在一起
        refreshPlayButtons()
        stopVoicePreview()
        val token = previewToken
        onBusy(true)

        val req = SynthRequest(
            apiKey = key, workspace = store.workspace.trim().ifEmpty { "ws-9y8n1gp7w6pg23tv" },
            model = model, voice = voiceId,
            text = getString(R.string.voice_preview_text), instruction = null,
            rate = 1.0, pitch = 1.0, volume = 50, seed = 0L,
            format = "wav", sampleRate = 24000, bitRate = null, languageHints = null,
            hotFixJson = null, extraJson = null, ssml = false
        )
        previewCall = Synth.dispatch(this, store, req, null, "wav", DashScopeClient(), object : SynthCallback {
            override fun onConnected() {}
            override fun onStarted() {}
            override fun onProgress(receivedBytes: Int) {}

            override fun onFinished(audio: ByteArray) {
                if (token != previewToken) return
                if (audio.isEmpty()) {
                    ui { if (token == previewToken) { onBusy(false); toast(getString(R.string.voice_preview_fail, "empty audio")) } }
                    return
                }
                val isWav = audio.size > 12 && audio[0] == 0x52.toByte() && audio[1] == 0x49.toByte()
                val f = File(cacheDir, "voice_preview_" + voiceId.hashCode().toUInt().toString(16) + if (isWav) ".wav" else ".mp3")
                val written = runCatching { f.writeBytes(audio) }.isSuccess
                ui {
                    if (token != previewToken) return@ui
                    if (!written) {
                        onBusy(false)
                        toast(getString(R.string.voice_preview_fail, getString(R.string.save_failed)))
                        return@ui
                    }
                    playPreviewFile(f, onBusy)
                }
            }

            override fun onError(message: String) {
                ui {
                    if (token == previewToken) {
                        onBusy(false)
                        toast(getString(R.string.voice_preview_fail, message))
                    }
                }
            }
        }, pid)
    }

    private fun playPreviewFile(file: File, onBusy: (Boolean) -> Unit) {
        try {
            previewFocusToken = AudioFocus.request(this) { stopVoicePreview() }
            val mp = MediaPlayer()
            previewPlayer = mp
            mp.setAudioAttributes(
                android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setDataSource(file.absolutePath)
            mp.setOnCompletionListener { stopVoicePreview() }
            mp.setOnErrorListener { _, what, extra ->
                stopVoicePreview()
                onBusy(false)
                toast(getString(R.string.play_err, what, extra))
                true
            }
            mp.prepare()
            mp.start()
            onBusy(false)
        } catch (e: Exception) {
            stopVoicePreview()
            onBusy(false)
            toast(getString(R.string.play_fail, e.message ?: ""))
        }
    }

    private fun stopVoicePreview() {
        previewToken++                    // 让还在合成的回调自然失效
        runCatching { previewCall?.cancel() }
        previewCall = null
        val mp = previewPlayer
        previewPlayer = null
        if (mp != null) {
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.release() }
        }
        if (previewFocusToken != 0) {
            AudioFocus.abandon(this, previewFocusToken)
            previewFocusToken = 0
        }
    }

    // ---------------------------------------------------------------- 音色试听模板（本地音频）
    private fun startVoiceTemplatePicker(voiceId: String) {
        pendingVoiceTemplateId = voiceId
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
        }
        try {
            startActivityForResult(i, REQ_VOICE_TEMPLATE)
        } catch (e: Exception) {
            toast(getString(R.string.toast_no_picker))
        }
    }

    private fun voiceTemplateExt(uri: Uri): String {
        val name = runCatching {
            contentResolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
            )?.use { c ->
                if (c.moveToFirst() && c.columnCount > 0) c.getString(0) else null
            }
        }.getOrNull().orEmpty()
        val byName = name.substringAfterLast('.', "").lowercase()
        if (byName in setOf("wav", "mp3", "m4a", "aac", "ogg", "opus", "flac")) return byName
        val mime = contentResolver.getType(uri).orEmpty().lowercase()
        return when {
            "mpeg" in mime || "mp3" in mime -> "mp3"
            "wav" in mime -> "wav"
            "mp4" in mime || "m4a" in mime || "aac" in mime -> "m4a"
            "opus" in mime -> "opus"
            "ogg" in mime -> "ogg"
            "flac" in mime -> "flac"
            else -> "wav"
        }
    }

    private fun importVoiceTemplate(voiceId: String, uri: Uri) {
        val ext = voiceTemplateExt(uri)
        toast(getString(R.string.preview_template_importing))
        Thread {
            val ok = runCatching {
                contentResolver.openInputStream(uri)?.use { input ->
                    store.savePreviewTemplate(voiceId, input, ext) != null
                } ?: false
            }.getOrDefault(false)
            ui {
                toast(
                    if (ok) getString(R.string.preview_template_imported)
                    else getString(R.string.preview_template_fail, getString(R.string.common_fail))
                )
            }
        }.start()
    }

    private fun confirmClearVoiceTemplate(voiceId: String) {
        if (store.previewTemplate(voiceId) == null) {
            toast(getString(R.string.preview_template_no_custom))
            return
        }
        val d = AlertDialog.Builder(this)
            .setTitle(getString(R.string.preview_template_clear_title))
            .setMessage(getString(R.string.preview_template_clear_msg))
            .setPositiveButton(getString(R.string.preview_template_clear_ok)) { _, _ ->
                store.clearPreviewTemplate(voiceId)
                toast(getString(R.string.preview_template_cleared))
            }
            .setNegativeButton(getString(R.string.common_cancel), null)
            .create()
        d.setOnShowListener { skinDialog(d) }
        d.show()
    }

    // ---------------------------------------------------------------- 分享 / 导出
    /** 分享前先把音频复制成"好名字"（对方收到的就是「音色·正文.wav」，而不是 vt_1759…_abc.wav） */
    private fun shareableOf(take: Take): File {
        val src = store.fileOf(take)
        return try {
            val dir = File(cacheDir, "share").apply { mkdirs() }
            val dst = File(dir, niceFileName(take))
            if (!dst.exists() || dst.length() != src.length()) src.copyTo(dst, overwrite = true)
            if (dst.exists()) dst else src
        } catch (e: Exception) {
            src
        }
    }

    private fun shareTake(take: Take) {
        val file = store.fileOf(take)
        if (!file.exists()) {
            toast(getString(R.string.file_missing))
            return
        }
        Thread {
            val out = shareableOf(take)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                try {
                    val uri: Uri = FileProvider.getUriForFile(this, packageName + ".fileprovider", out)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = mimeOf(out.name)
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_TITLE, out.name)
                        clipData = android.content.ClipData.newUri(contentResolver, "audio", uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(intent, getString(R.string.share_audio)))
                } catch (e: Exception) {
                    toast(getString(R.string.share_fail, e.message ?: ""))
                }
            }
        }.start()
    }

    /** 待下载的文件（用户选好名字/目录后再写入） */
    private var pendingSaveFile: java.io.File? = null
    private val REQ_SAVE = 9001

    /** 默认文件名 = 音色 + 正文一小段（去掉文件名非法字符、限长，空则回退） */

    /** 下载：自己命名 + 自己选目录（SAF）；默认名已按「音色·正文片段」预填好，可直接用 */
    private fun exportTake(take: Take) {
        val file = store.fileOf(take)
        if (!file.exists()) {
            toast(getString(R.string.file_missing))
            return
        }
        pendingSaveFile = file
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mimeOf(file.name)
            putExtra(Intent.EXTRA_TITLE, niceFileName(take))   // 建议名（认它的文件管理器会自动填上）
        }
        try {
            startActivityForResult(i, REQ_SAVE)
        } catch (e: Exception) {
            toast(getString(R.string.save_dlg_fail, e.message ?: ""))
        }
    }

    private fun mimeOf(fileName: String): String =
        when (fileName.substringAfterLast('.', "").lowercase(Locale.US)) {
            "wav" -> "audio/wav"
            "mp3" -> "audio/mpeg"
            "opus", "ogg" -> "audio/ogg"
            else -> "audio/*"
        }

    // ---------------------------------------------------------------- 历史
    /** 首页记录标题：筛选激活时显示「本地记录 · 音色名」，否则普通「本地记录」 */
    private fun updateHistoryTitle() {
        if (!::tvHistoryTitle.isInitialized) return
        val t = filterVoiceId?.let {
            getString(R.string.label_history_filter, voiceNameOf(it))
        } ?: getString(R.string.label_history)
        if (k5PlateMode) K5Calib.setDefaultText(this, tvHistoryTitle, "rec_title", t)
        else tvHistoryTitle.text = t
    }

    private fun renderHistory() {
        updateHistoryTitle()
        // 用户 2026-10-13：**保住"展开到第几屏"与当前滚动位置**。
        // 旧代码每次 renderHistory 都把 historyShown 打回 25 条 → 用户展开到几百条、往下滑很远时，
        // 只要 renderHistory 被触发一次（切后台回来就会），内容缩回 25 条 → 滚动位置被夹回上方
        // （症状："不断下滑看记录，屏幕莫名跳回顶部"）。
        val keepY = runCatching { svRoot.scrollY }.getOrDefault(0)
        llHistory.removeAllViews()
        rowRefs.clear()
        val list = filterVoiceId?.let { id -> takes.filter { it.voiceId == id } } ?: takes
        if (list.isEmpty()) {
            val tv = TextView(this)
            tv.text = getString(if (filterVoiceId == null) R.string.hist_empty else R.string.hist_empty_voice)
            tv.setTextColor(if (k5PlateMode) 0xFFCFC0AF.toInt() else cDim)
            tv.textSize = 13f
            tv.setPadding(0, dp(8), 0, 0)
            llHistory.addView(tv)
            refreshPlayButtons()
            return
        }
        // 首屏只建最近 25 条；之后每次「显示更多」**再追加 100 条**（增量，不重建已建行）——
        // 记录成百上千条时，避免一次建出上千个 View 造成卡顿
        historyShown = minOf(maxOf(historyShown, HISTORY_PREVIEW), list.size)
        // 2026-10-17：冷启动**先只建 8 张**让首帧尽快出来，**首帧之后自动补齐到 25**（不用她多点一下）。
        //   依据：实测"建 25 张卡"冷启动要 334ms，但第二遍只要 9ms → 贵在类加载/JIT，不在逻辑。
        val first = if (coldHistRender) minOf(COLD_FIRST_ROWS, historyShown) else historyShown
        appendHistoryRange(list, 0, first)
        mark("记录卡：首屏 $first 张（快）")
        if (first < historyShown) {
            llHistory.post {
                if (llHistory.childCount != first) return@post   // 期间又重建过 → 放弃这次补齐
                appendHistoryRange(list, first, historyShown)
                if (list.size > historyShown) llHistory.addView(buildHistoryMoreRow(list))
                Skin.apply(llHistory, Skin.colors(this))
                refreshK5CardConnections()
                mark("记录卡：首帧后补齐到 $historyShown 张")
            }
        } else if (list.size > historyShown) llHistory.addView(buildHistoryMoreRow(list))
        Skin.apply(llHistory, Skin.colors(this))
        llHistory.post { refreshK5CardConnections() }
        mark("记录卡：换肤完成")
        coldHistRender = false
        refreshPlayButtons()
        // 重建后把滚动位置放回去（post：等新布局完成再滚，ScrollView 自己会夹到合法范围）
        if (keepY > 0) runCatching { svRoot.post { svRoot.scrollTo(0, keepY) } }
    }

    /** 追加 [from, until) 区间的记录行（增量） */
    private fun appendHistoryRange(list: List<Take>, from: Int, until: Int) {
        for (i in from until until) llHistory.addView(buildRow(list[i]))
    }

    /** 底部「显示更多 / 收起」行：点一次**再展开 100 条**；到底再点＝收起 */
    private fun buildHistoryMoreRow(list: List<Take>): TextView {
        val more = TextView(this)
        fun refreshText() {
            more.text = if (historyShown >= list.size) getString(R.string.hist_collapse, HISTORY_PREVIEW)
                        else getString(R.string.hist_show_more, minOf(HISTORY_PAGE, list.size - historyShown), list.size)
        }
        refreshText()
        more.setTextColor(if (k5PlateMode) 0xFFCFC0AF.toInt() else cDim)
        more.textSize = 13f
        more.gravity = Gravity.CENTER
        more.setPadding(dp(12), dp(15), dp(12), dp(9))
        more.isClickable = true
        more.isFocusable = true
        fx(more, llHistory)
        more.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            if (k5PlateMode) topMargin = (14f * resources.displayMetrics.widthPixels / 1373f).toInt()
        }
        more.setOnClickListener {
            if (historyShown >= list.size) {
                historyShown = HISTORY_PREVIEW       // 「收起」→ 显式回到首屏 25 条（renderHistory 现在会保住展开数）
                renderHistory()
                return@setOnClickListener
            }
            val idx = llHistory.indexOfChild(more)
            val next = minOf(historyShown + HISTORY_PAGE, list.size)
            var at = idx
            for (i in historyShown until next) { llHistory.addView(buildRow(list[i]), at); at++ }
            historyShown = next
            refreshText()
            Skin.apply(llHistory, Skin.colors(this))   // 给新行上色
            refreshK5CardConnections()
        }
        return more
    }

    /**
     * 记录卡字号缩放：作用在**标题 / 信息 / 详情 / 情绪指令行**上（小按钮不动）。
     * 2026-12-14 用户：默认（标准档）字号偏小 → 卡片内容基础字号统一 +15%，
     * 同时依然按「设置 → 记录字号」档位缩放。
     */
    private fun recScale(base: Float): Float = base * store.recordFontPct / 100f
    private val REC_TITLE_BASE = 16.1f      // 14 × 1.15
    private val REC_META_BASE = 13.8f       // 12 × 1.15
    private val REC_DETAIL_BASE = 14.95f    // 13 × 1.15

    /**
     * K6 记录卡彼此独立（和参考图一致：每张都是完整圆角卡 + 卡片之间留一条间隙）。
     * 这里只负责给除首张外的卡片加 topMargin；保持方法名兼容既有调用点。
     */
    private fun refreshK5CardConnections() {
        if (!k5PlateMode || !::llHistory.isInitialized) return
        val scale = resources.displayMetrics.widthPixels / 1373f
        val gap = (12f * scale).toInt()
        var cardIdx = 0
        for (i in 0 until llHistory.childCount) {
            val v = llHistory.getChildAt(i)
            if (v.background !is K6CardDrawable) continue
            val lp = v.layoutParams as? LinearLayout.LayoutParams ?: continue
            val m = if (cardIdx == 0) 0 else gap
            if (lp.topMargin != m) {
                lp.topMargin = m
                v.layoutParams = lp
            }
            cardIdx++
        }
    }

    private fun setPauseBadge(v: TextView, on: Boolean, cxFrac: Float, wFrac: Float) {
        if (!k5PlateMode) return
        val old = v.background
        if (on) {
            if (old is PauseBadgeDrawable) return
            // 直接把徽标当 TextView 背景：绘制层级在 K6 卡片背景之上、文字之下，最稳妥
            v.background = PauseBadgeDrawable(this, cxFrac, wFrac)
        } else if (old is PauseBadgeDrawable) {
            v.background = null
        }
        v.invalidate()
    }

    private fun buildRow(take: Take): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.VERTICAL
        val rowColors = Skin.colors(this)          // 每行只取一次（原来一行要取 3~4 次）
        val k5 = k5PlateMode
        // K5 记录卡宽度按 K6 参考图缩为 1235src（左右各留 13.5px 露出外框缝线），
        // 卡内坐标/按钮宽度全部按同一比例缩放，保证和卡图里的烘焙槽位严丝合缝。
        val kScale = resources.displayMetrics.widthPixels / 1373f *
                (if (k5) 1235f / 1247f else 1f)
        fun ks(v: Float): Int = (v * kScale).toInt()
        val rlp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        if (k5) {
            // K6 整卡做背景（纵向九宫格可变高）；按钮/圆角/阴影都在卡里
            row.background = K6CardDrawable(this)
            row.tag = "bg:keep"
            row.clipChildren = false
            row.setPadding(ks(70f), ks(6f), ks(36f), (ks(58f) - dp(16)).coerceAtLeast(0))
            row.minimumHeight = ks(390f)
            rlp.topMargin = 0
        } else if (tsPlateMode) {
            row.background = TianshuiSliceDrawable(this, TianshuiTheme.Style.CARD, false, 100)
            row.tag = "bg:keep"
            row.clipChildren = false
            row.setPadding(ks(64f), ks(14f), ks(40f), ks(24f))
            row.minimumHeight = ks(420f)
            rlp.topMargin = if (::llHistory.isInitialized && llHistory.childCount > 0) ks(16f) else ks(8f)
        } else {
            row.background = ContextCompat.getDrawable(this, R.drawable.bg_row)
            Skin.setRole(row, "row")
            // 上/右不再留内边距 → ✕ 的判定方块才能真正贴住卡片那两条边
            row.setPadding(dp(12), 0, 0, dp(10))
            rlp.topMargin = dp(8)
        }
        row.layoutParams = rlp

        // 头部：文本（默认 4 行，点它就地展开/收起） ＋ 右上角删除 ✕
        // ✕：字形 9.5sp（≈2.6dp）；判定 42dp 正方形，上/右两边贴卡片内沿
        val head = android.widget.FrameLayout(this)

        val title = TextView(this)
        title.text = TextSanitizer.clean(take.text)
        title.setTextColor(cTxt)
        title.textSize = recScale(REC_TITLE_BASE)
        title.maxLines = 4
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        title.setPadding(0, dp(10), dp(20), 0)     // 顶部 10dp 移到标题上；右侧只让 20dp
        head.addView(title, android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        val x = TextView(this)
        x.text = "✕"
        x.textSize = 9f                             // 字形面积再 −10%
        x.setTextColor(Skin.Colors.mix(cDim, rowColors.bg, 0.15f))   // 比次文字再浅 15%
        x.gravity = android.view.Gravity.TOP or android.view.Gravity.END
        val xInset = (3.5f * resources.displayMetrics.density).toInt()   // 字形内距 3.5dp
        x.setPadding(0, xInset, xInset, 0)
        x.layoutParams = android.widget.FrameLayout.LayoutParams(
            dp(48), android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
            android.view.Gravity.TOP or android.view.Gravity.END   // 高度不再写死 48dp → 卡片高度随正文走
        )
        x.isClickable = true
        x.isFocusable = true
        x.setOnClickListener { confirmDelete(take) }
        if (k5) {
            // K6 卡里已经画了 ✕，这里只保留透明点击热区
            x.text = ""
            x.background = null
            x.setPadding(0, 0, 0, 0)
        }
        head.addView(x)
        row.addView(head)

        // ✕ 判定范围：宽固定 48dp；**高度 = 正文高度**（不再抬到 48dp——否则 1 行消息的卡片也会被撑出空行）
        row.post {
            val h = title.height
            if (h > 0) {
                (x.layoutParams as? android.widget.FrameLayout.LayoutParams)?.let { lp ->
                    lp.height = h
                    x.layoutParams = lp
                }
            }
        }

        // 常驻信息：时间 · 音色 · 格式 · 字数 · 时长（🎲 与语速/音调/音量/模型都收进「属性」）
        val meta = TextView(this)
        val time = TimeFmt.record(take.createdAt)
        meta.text = getString(R.string.rec_meta, time, take.voiceName, take.format, fmtDur(take.durationMs), charCount(take.text))        // 时长在左、字数最右
        meta.setTextColor(cDim)
        meta.textSize = recScale(REC_META_BASE)
        meta.setPadding(0, dp(3), dp(12), dp(6))
        row.addView(meta)

        // 生成时用的「情绪 / 风格指令」——记录卡常驻显示，不再藏起来
        val instrLine = if (take.instruction.isNotBlank()) {
            TextView(this).apply {
                text = getString(R.string.rec_instr, take.instruction)
                setTextColor(cDim)
                textSize = recScale(REC_META_BASE)
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, 0, dp(12), dp(4))
            }.also { row.addView(it) }
        } else null

        // 「属性」收起时隐藏：语速 / 音调 / 音量 / 模型 / 种子
        val detail = TextView(this)
        val modelShown = if (take.model.isBlank()) store.lastModel else take.model
        detail.text = getString(R.string.rec_detail, fmtNum(take.rate), fmtNum(take.pitch), take.volume, modelShown, take.seed)
        detail.setTextColor(cTxt)                  // 与正文一致（不再发灰"隐形"）
        detail.textSize = recScale(REC_DETAIL_BASE)
        detail.setPadding(0, 0, dp(12), dp(2))
        detail.visibility = View.GONE
        row.addView(detail)

        // 多版译文：只在记录展开时显示，不参与播放
        val otherVersions = take.translations.filter { it.trim() != take.text.trim() }
        val transLine: TextView? = if (otherVersions.isNotEmpty()) {
            TextView(this).apply {
                text = "其他译文：\n" + otherVersions.mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n")
                setTextColor(cDim)
                textSize = recScale(REC_META_BASE)
                setPadding(0, 0, dp(12), dp(4))
                visibility = View.GONE
            }.also { row.addView(it) }
        } else null

        if (k5) {
            // 卡片有最小高度时，把按钮行压在底部（对齐 K6 底帽里烘焙的按钮位）
            row.addView(android.widget.Space(this), LinearLayout.LayoutParams(1, 0, 1f))
        }

        val hs = HorizontalScrollView(this)
        hs.isHorizontalScrollBarEnabled = false
        hs.setPadding(0, 0, dp(12), 0)
        val btnRow = LinearLayout(this)
        btnRow.orientation = LinearLayout.HORIZONTAL
        hs.addView(btnRow)
        row.addView(hs)

        val bPlay = smallBtn(getString(R.string.rec_play))
        val bFill = smallBtn(getString(R.string.rec_fill))
        val bDown = smallBtn(getString(R.string.rec_download))
        // 收藏星：手绘矢量（不再用 ☆/★ 字形——字形太小、且会被系统字体染成杂色）
        val bStar = LinearLayout(this)
        bStar.orientation = LinearLayout.HORIZONTAL
        bStar.gravity = android.view.Gravity.CENTER_VERTICAL
        // 与同排按钮用同一套"玻璃底"（原来这里还是旧的 bg_btn，会被换肤刷成更深的一档，显得突兀）
        bStar.background = glassBg()
        bStar.tag = "bg:keep"
        bStar.setPadding(dp(12), dp(7), dp(12), dp(7))
        bStar.isClickable = true
        bStar.isFocusable = true
        bStar.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { rightMargin = dp(8) }
        val starIcon = StarView(this)          // 自绘：绕开 tint/ColorFilter 不生效的问题
        starIcon.layoutParams = LinearLayout.LayoutParams(dp(13), dp(13))   // 同比缩到 ~90%
        bStar.addView(starIcon)
        val starLabel = TextView(this)
        starLabel.textSize = 12f                       // 与旁边按钮同字号（同比 -10%）
        starLabel.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(2) }              // 星与文字贴近 → 缩短整个按钮长度
        bStar.addView(starLabel)
        val bShare = smallBtn(getString(R.string.rec_share))

        if (k5) {
            hs.setPadding(0, 0, 0, 0)
            hs.layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ks(104f))
            btnRow.setPadding(ks(2f), 0, 0, 0)
            val widths = floatArrayOf(214f, 181f, 180f, 215f, 166f)
            val gaps = floatArrayOf(30f, 30f, 23f, 34f, 0f)
            val views = listOf<View>(bPlay, bFill, bDown, bStar, bShare)
            val labels = listOf("播放", "回填", "下载", "收藏", "分享")
            for (i in views.indices) {
                val v = views[i]
                val lp = LinearLayout.LayoutParams(ks(widths[i]), ks(104f))
                lp.rightMargin = ks(gaps[i])
                v.layoutParams = lp
                v.background = null
                v.tag = "bg:keep"
                v.setPadding(0, 0, 0, 0)
                if (v is TextView) {
                    v.text = labels[i]
                    v.textSize = 11.5f
                    v.setTextColor(cTxt)
                    v.gravity = Gravity.CENTER
                    v.isSingleLine = true
                    v.minWidth = 0; v.minHeight = 0
                    if (i == 0) v.setPadding(ks(75f), 0, 0, 0)
                    if (i == 4) v.setPadding(ks(18f), 0, 0, 0)
                    K5Calib.bindText(this, v, "rec_btn_$i", labels[i])
                }
            }
            // 收藏：K6 按钮里已有星形图标，这里只留文字放在星形右侧
            bStar.gravity = Gravity.CENTER
            bStar.setPadding(ks(85f), 0, 0, 0)
            starIcon.visibility = View.GONE
            starLabel.text = "收藏"
            starLabel.textSize = 11.5f
            starLabel.setTextColor(cTxt)
            (starLabel.layoutParams as? LinearLayout.LayoutParams)?.let {
                it.marginStart = 0; it.width = ViewGroup.LayoutParams.WRAP_CONTENT
                starLabel.layoutParams = it
            }
            K5Calib.bindText(this, starLabel, "rec_btn_3", "收藏")
        }

        bPlay.setOnClickListener { toggleTake(take) }
        bFill.setOnClickListener {
            fillFrom(take)
            toast(getString(R.string.toast_backfill_done))
        }
        // 「属性」撤掉：正文 / 常驻信息 / 参数行 合成一个功能 —— 点哪边都展开（或收起）全文+参数
        fun toggleAll() {
            val ex = title.maxLines != Int.MAX_VALUE
            title.maxLines = if (ex) Int.MAX_VALUE else 4
            title.ellipsize = if (ex) null else android.text.TextUtils.TruncateAt.END
            instrLine?.let { il ->
                il.maxLines = if (ex) Int.MAX_VALUE else 2
                il.ellipsize = if (ex) null else android.text.TextUtils.TruncateAt.END
            }
            if (ex) {
                detail.visibility = View.VISIBLE
                detail.alpha = 0f
                detail.animate().alpha(1f).setDuration(150).start()
                transLine?.visibility = View.VISIBLE
            } else {
                detail.animate().alpha(0f).setDuration(120).withEndAction {
                    detail.visibility = View.GONE
                }.start()
                transLine?.visibility = View.GONE
            }
        }
        title.setOnClickListener { toggleAll() }
        meta.setOnClickListener { toggleAll() }
        instrLine?.setOnClickListener { toggleAll() }
        detail.setOnClickListener { toggleAll() }
        transLine?.setOnClickListener { toggleAll() }
        // 整张卡片都能点开/收起（原来点文字之间的空隙没反应）
        row.setOnClickListener { toggleAll() }
        bindLongPressEdit(row)

        // 这一格改成「下载」（与"本次结果"里那颗同功能：弹命名+选目录）
        bDown.setOnClickListener { exportTake(take) }
        val refreshStar = {
            val fav = take.id in store.favTakes
            // 文字跟旁边按钮**完全一致**（Skin 会按角色重着色）；只有星星描边略微收浅一点，别又厚又深
            val sc = Skin.colors(this)
            starIcon.colorSolid = Skin.Colors.mix(sc.txt, sc.card, 0.18f)
            starIcon.filled = fav         // 已收藏＝亮黄渐变（StarView 里直接画）
            // 星与文字都用与旁边按钮相同的颜色（不做"收藏专属色"）
            if (k5) K5Calib.setDefaultText(this, starLabel, "rec_btn_3", getString(R.string.rec_star))
            else starLabel.text = getString(R.string.rec_star)               // 恒定文字，只有星星上色/变实心
            starLabel.setTextColor(cTxt)                // 与「播放/回填/下载」同色（Skin 按角色统一重着色）
            if (k5) {
                // 未收藏：露出 K6 原图星星；已收藏：在原星外贴一圈暖白星形框
                bStar.background = if (fav) K5StarBadgeDrawable(this) else null
            }
        }
        refreshStar()
        bStar.setOnClickListener {
            val set = store.favTakes
            val nowFav = if (set.contains(take.id)) {
                set.remove(take.id); false
            } else {
                set.add(take.id); true
            }
            store.favTakes = set
            refreshStar()
            starIcon.animate().scaleX(1.28f).scaleY(1.28f).setDuration(90).withEndAction {
                starIcon.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
            }.start()
            toast(if (nowFav) getString(R.string.toast_faved) else getString(R.string.toast_unfaved))
        }
        bShare.setOnClickListener { shareTake(take) }

        btnRow.addView(bPlay)
        btnRow.addView(bFill)
        btnRow.addView(bDown)
        btnRow.addView(bStar)
        btnRow.addView(bShare)

        // 播放进度：一条 2dp 细线（保持蓝线、无圆球）；支持点击/拖拽定位
        val prog = SeekLineView(this)
        prog.applyTheme(rowColors)
        prog.layoutParams = if (k5) {
            // K5/K6：进度条固定占 16dp 高（下方只留 58src-16dp 的卡底内边距），
            // 平时 INVISIBLE 占位，播放时 VISIBLE 不改变行高；进度条位于按钮下方空隙。
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(16))
        } else {
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(20)).apply {
                bottomMargin = -dp(10)
            }
        }
        if (k5) prog.showTrack = false
        prog.visibility = if (k5) View.INVISIBLE else View.GONE
        prog.onSeek = { f ->
            val mp2 = player
            if (mp2 != null && playingId == take.id) {
                val dur = runCatching { mp2.duration }.getOrDefault(-1)
                if (dur > 0) mp2.seekTo((dur * f).toInt().coerceIn(0, dur))
            }
        }
        row.addView(prog)

        // 点按反馈：这些小按钮都在卡片里 → 带"留痕"
        listOf(bPlay, bFill, bDown, bStar, bShare).forEach { fx(it, row) }
        // 记录卡的删除 ✕ 刻意**不做**点按特效：字形小、判定大是它的设计取向，加反馈反而破坏极简

        rowRefs.add(RowRef(take, bPlay, prog))
        return row
    }

    private fun fillFrom(take: Take) {
        val all = allVoices()
        if (all.any { it.id == take.voiceId }) {
            setVoice(take.voiceId)
        } else {
            // 音色已从列表删掉了：直接把它的 ID 填进「自定义音色」并**设为当前选择** ——
            // 这样"回填后立刻生成"能用同一条音色；而且**不会**把它加回音色管理列表（记录只是历史事实）。
            // （旧实现漏了 voiceIsCustom=true，生成时用的还是上一个音色；而且还多弹了一个卡片，已去掉）
            voiceIsCustom = true
            etCustomVoice.setText(take.voiceId)
            syncVoiceUi()
        }
        transVersions.clear()          // 回填历史 = 退出多译版模式（否则会被"删字"逻辑拆行）
        etText.setText(TextSanitizer.clean(take.text))
        etInstr.setText(take.instruction)
        etSeed.setText(take.seed.toString())
        sbRate.progress = Math.round((take.rate - 0.5) * 100).toInt().coerceIn(0, 150)
        sbPitch.progress = Math.round((take.pitch - 0.5) * 100).toInt().coerceIn(0, 150)
        sbVol.progress = take.volume.coerceIn(0, 100)
        val fi = fmtList.indexOfFirst { it.key == take.format }
        if (fi >= 0) spFormat.setSelection(fi)
        onParamChanged()   // 程序化设置 progress 不触发 ratchet 的标签刷新 → 手动刷一次
    }

    /**
     * 长按进入编辑模式，但避开屏幕左右 40dp 的「边缘内滑召唤参数卡」手势区，
     * 防止从右/左边缘滑出参数卡时误触进入编辑模式。
     */
    private fun bindLongPressEdit(v: View) {
        var downX = -1f
        v.setOnTouchListener { _, ev ->
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) downX = ev.rawX
            false
        }
        v.setOnLongClickListener {
            val w = resources.displayMetrics.widthPixels
            val edge = dp(40)
            if (downX < 0f || downX <= edge || downX >= w - edge) return@setOnLongClickListener false
            startScopeEdit()
            true
        }
    }

    /** 进入「狙击镜」自由选取模式：移动到任意控件上确认后改字/删字/拖动 */
    private fun startScopeEdit() {
        if (scopeEditSession != null) return
        val content = findViewById<ViewGroup>(android.R.id.content) ?: return
        removeK5EditBall()
        val ball = K5EditBall(this)
        ball.contentDescription = "显示/隐藏编辑工具条"
        ball.tag = "k5_edit_ball"
        ball.onTap = { scopeEditSession?.toggleChrome() }
        val size = dp(44)
        content.addView(ball, FrameLayout.LayoutParams(size, size))
        k5EditBall = ball
        val s = ScopeEditSession(this, content) {
            scopeEditSession = null
            removeK5EditBall()
        }
        scopeEditSession = s
        s.start()
        ball.post { ball.restorePosition() }
    }

    /**
     * K5 画面校准面板：长按「本地记录」标题呼出。
     * 选中元素后用方向键按设计像素微调；每点一次立即写入 K5Calib 并刷新页面上的绑定控件。
     */
    private fun openK5Calibration(initialId: String? = null) {
        if (!k5PlateMode) return
        val c = Skin.colors(this)
        val dlg = android.app.Dialog(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(12))
            background = Skin.shapeDp(this@MainActivity, c.card, c.line, 18f, 100, 1.5f)
        }
        val tvTitle = TextView(this).apply {
            text = "K5 画面校准"
            textSize = 17f
            setTextColor(c.txt)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        root.addView(tvTitle)
        root.addView(TextView(this).apply {
            text = "先选元素：可以改显示文字（留空 = 隐藏）、方向键微调，或到页面上直接拖动。单位 = K5 设计像素，改动实时生效并自动保存。"
            textSize = 11.5f
            setTextColor(c.hint)
            setLineSpacing(0f, 1.2f)
            setPadding(0, dp(4), 0, dp(10))
        })

        // 元素选择：横向滑动胶囊
        val chipScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        chipScroll.addView(chipRow)
        root.addView(chipScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val info = TextView(this).apply {
            textSize = 13f
            setTextColor(c.txt)
            setPadding(0, dp(12), 0, dp(4))
        }
        root.addView(info)

        var sel = K5Calib.items.indexOfFirst { it.id == initialId }.let { if (it >= 0) it else 0 }
        var lastTextSel = -1
        var step = 1
        var updateUi: () -> Unit = {}

        val chipViews = ArrayList<TextView>()
        for ((i, item) in K5Calib.items.withIndex()) {
            val chip = TextView(this).apply {
                text = item.label
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(dp(11), dp(7), dp(11), dp(7))
                isClickable = true
                isFocusable = true
                setOnClickListener { sel = i; updateUi() }
            }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.rightMargin = dp(6)
            chipRow.addView(chip, lp)
            chipViews.add(chip)
        }

        fun addDelta(ddx: Int, ddy: Int) {
            val id = K5Calib.items[sel].id
            K5Calib.setOffset(this, id, K5Calib.dx(this, id) + ddx, K5Calib.dy(this, id) + ddy)
            updateUi()
        }

        fun makeBtn(label: String, sizeSp: Float, onClick: () -> Unit): TextView =
            TextView(this).apply {
                text = label
                textSize = sizeSp
                gravity = Gravity.CENTER
                setTextColor(c.txt)
                background = Skin.shapeDp(this@MainActivity, c.card2, c.line, 12f, 100, 1f)
                isClickable = true
                isFocusable = true
                setOnClickListener { fx(this); onClick() }
            }

        // 改文字区（仅 canText 的元素可见）
        val textWrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        textWrap.addView(TextView(this).apply {
            text = "显示文字（清空 = 隐藏该文字）"
            textSize = 11.5f
            setTextColor(c.hint)
            setPadding(0, 0, 0, dp(4))
        })
        val etCustom = EditText(this).apply {
            textSize = 13f
            setTextColor(c.txt)
            setHintTextColor(c.hint)
            hint = "输入要显示的文字"
            isSingleLine = true
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = Skin.shapeDp(this@MainActivity, c.card2, c.line, 10f, 100, 1f)
            importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
        }
        textWrap.addView(etCustom, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(42)
        ).apply { topMargin = dp(2) })
        val textBtns = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(4))
        }
        val bApplyText = makeBtn("应用文字", 12f) {
            val id = K5Calib.items[sel].id
            K5Calib.setCustomText(this, id, etCustom.text.toString())
            updateUi()
        }
        val bDefaultText = makeBtn("恢复默认文字", 12f) {
            val id = K5Calib.items[sel].id
            K5Calib.setCustomText(this, id, null)
            updateUi()
        }
        textBtns.addView(bApplyText, LinearLayout.LayoutParams(dp(96), dp(36)).apply { rightMargin = dp(8) })
        textBtns.addView(bDefaultText, LinearLayout.LayoutParams(dp(116), dp(36)))
        textWrap.addView(textBtns)
        root.addView(textWrap)

        // 在页面上直接拖动
        val bDrag = makeBtn("在页面上拖动定位", 13f) {
            val item = K5Calib.items[sel]
            dlg.dismiss()
            startK5CalibDrag(item.id, item.label)
        }
        root.addView(bDrag, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(40)
        ).apply { topMargin = dp(4); bottomMargin = dp(2) })

        // 方向九宫
        val grid = android.widget.GridLayout(this).apply {
            columnCount = 3
            rowCount = 3
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        }
        fun gridCell(v: View, r: Int, col: Int) {
            val lp = android.widget.GridLayout.LayoutParams(
                android.widget.GridLayout.spec(r), android.widget.GridLayout.spec(col)
            )
            lp.width = dp(62); lp.height = dp(46)
            lp.setMargins(dp(4), dp(4), dp(4), dp(4))
            grid.addView(v, lp)
        }
        gridCell(makeBtn("↑", 19f) { addDelta(0, -step) }, 0, 1)
        gridCell(makeBtn("←", 19f) { addDelta(-step, 0) }, 1, 0)
        gridCell(makeBtn("归零", 13f) {
            val id = K5Calib.items[sel].id
            K5Calib.reset(this, id); updateUi()
        }, 1, 1)
        gridCell(makeBtn("→", 19f) { addDelta(step, 0) }, 1, 2)
        gridCell(makeBtn("↓", 19f) { addDelta(0, step) }, 2, 1)
        root.addView(grid)

        // 步进选择 1 / 5 / 10
        val stepRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(4), 0, dp(8))
        }
        val steps = intArrayOf(1, 5, 10)
        val stepViews = ArrayList<TextView>()
        for (s in steps) {
            val b = TextView(this).apply {
                text = "${s}px"
                textSize = 11.5f
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(5), dp(12), dp(5))
                isClickable = true
                isFocusable = true
                setOnClickListener { step = s; updateUi() }
            }
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.leftMargin = dp(4); lp.rightMargin = dp(4)
            stepRow.addView(b, lp)
            stepViews.add(b)
        }
        root.addView(stepRow)

        // 底部：重置全部 / 完成
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val bResetAll = makeBtn("重置全部", 12.5f) {
            K5Calib.resetAll(this)
            lastTextSel = -1
            updateUi()
        }
        val bDone = makeBtn("完成", 14f) { dlg.dismiss() }
        bDone.setTextColor(0xFFF5EEE2.toInt())
        bDone.background = Skin.shapeDp(this@MainActivity, c.card2, c.acc, 12f, 100, 2f)
        actions.addView(bResetAll, LinearLayout.LayoutParams(dp(100), dp(42)).apply { rightMargin = dp(10) })
        actions.addView(bDone, LinearLayout.LayoutParams(dp(100), dp(42)))
        root.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        updateUi = {
            val item = K5Calib.items[sel]
            val dx = K5Calib.dx(this, item.id)
            val dy = K5Calib.dy(this, item.id)
            fun sv(v: Int) = if (v > 0) "+$v" else "$v"
            info.text = "${item.label}     X ${sv(dx)}   Y ${sv(dy)}"
            textWrap.visibility = if (item.canText) View.VISIBLE else View.GONE
            if (item.canText && lastTextSel != sel) {
                etCustom.setText(K5Calib.editableText(this, item.id))
            }
            lastTextSel = sel
            chipViews.forEachIndexed { i, chip ->
                val on = i == sel
                chip.setTextColor(if (on) 0xFFF5EEE2.toInt() else 0xFFCFC0AF.toInt())
                chip.background = Skin.shapeDp(
                    this@MainActivity, c.card2, if (on) c.acc else c.line,
                    100f, 100, if (on) 2f else 1f
                )
            }
            stepViews.forEachIndexed { i, b ->
                val on = steps[i] == step
                b.setTextColor(if (on) 0xFFF5EEE2.toInt() else 0xFFCFC0AF.toInt())
                b.background = Skin.shapeDp(
                    this@MainActivity, c.card2, if (on) c.acc else c.line,
                    100f, 100, if (on) 2f else 1f
                )
            }
        }
        updateUi()

        val sc = ScrollView(this).apply { addView(root) }
        dlg.setContentView(sc)
        dlg.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
        dlg.window?.setDimAmount(0.36f)
        dlg.window?.setWindowAnimations(R.style.VtDialogNoAnim)
        dlg.setOnShowListener {
            val w = (resources.displayMetrics.widthPixels * 0.92f).toInt()
            val h = (resources.displayMetrics.heightPixels * 0.86f).toInt()
            dlg.window?.setLayout(w, h)
        }
        dlg.show()
    }

    private var k5CalibBanner: TextView? = null

    /** 关闭校准面板后，在当前页面上直接拖动选中的元素；点底部提示条结束并回到面板 */
    private fun startK5CalibDrag(id: String, label: String) {
        K5Calib.startDragMode(this, id)
        k5CalibBanner?.let { old -> (old.parent as? ViewGroup)?.removeView(old) }
        val c = Skin.colors(this)
        val banner = TextView(this).apply {
            text = "拖动「$label」到任意位置\n拖好后点这里完成"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(0xFFF5EEE2.toInt())
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = Skin.shapeDp(this@MainActivity, c.card2, c.acc, 14f, 100, 2f)
            elevation = dp(6).toFloat()
            isClickable = true
            setOnClickListener {
                K5Calib.stopDragMode()
                (this.parent as? ViewGroup)?.removeView(this)
                k5CalibBanner = null
                openK5Calibration(id)
            }
            this@MainActivity.fx(this)
        }
        val content = findViewById<ViewGroup>(android.R.id.content) ?: return
        val lp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.BOTTOM
            leftMargin = dp(22); rightMargin = dp(22); bottomMargin = dp(34)
        }
        content.addView(banner, lp)
        k5CalibBanner = banner
    }

    private fun confirmDelete(take: Take) {
        val c = Skin.colors(this)
        val tv = TextView(this).apply {
            text = TextSanitizer.clean(take.text)
            textSize = recScale(REC_TITLE_BASE)
            setTextColor(c.txt)
            setLineSpacing(0f, 1.25f)
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        val sc = ScrollView(this).apply {
            addView(tv)
            isVerticalScrollBarEnabled = true
        }
        val dlg = AlertDialog.Builder(this)
            .setTitle(getString(R.string.rec_del_title))
            .setView(sc)
            .setPositiveButton(getString(R.string.common_delete)) { _, _ ->
                if (playingId == take.id) stopPlayback()
                takes.remove(take)
                store.deleteFile(take)
                store.saveTakes(takes)
                if (currentTake?.id == take.id) {
                    currentTake = null
                    if (!k5PlateMode) cardResult.visibility = View.GONE else if (::tvResultInfo.isInitialized) tvResultInfo.text = ""
                }
                renderHistory()
                refreshPlayButtons()
                toast(getString(R.string.common_deleted))
            }
            .setNeutralButton(getString(R.string.common_copy)) { _, _ ->
                Clip.copy(this, TextSanitizer.clean(take.text), "take", showToast = false)
            }
            .setNegativeButton(getString(R.string.common_cancel), null)
            .create()
        // 变暗在 show 之前就设好，并去掉系统弹窗动画（系统遮罩动画会慢半拍）
        dlg.window?.setDimAmount(0.36f)
        dlg.window?.setWindowAnimations(R.style.VtDialogNoAnim)
        dlg.setOnShowListener {
            skinDialog(dlg)
            // 「删除这条记录？」标题略小一点、位置略微上移
            val titleId = resources.getIdentifier("alertTitle", "id", "android")
            (if (titleId != 0) dlg.findViewById<TextView>(titleId) else null)?.let { t ->
                t.textSize = 17.5f
                t.translationY = -dp(3).toFloat()
            }
            sc.layoutParams = android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(220)
            )
        }
        dlg.show()
    }

    private fun confirmClearHistory() {
        // 2026-10-17 用户：本地记录选了某个音色后点「清空」→ **只清这个音色**；
        // 只有筛选是「全部音色」时才清全部。
        val target = filterVoiceId?.let { id -> takes.filter { it.voiceId == id } } ?: takes
        if (target.isEmpty()) {
            toast(getString(R.string.toast_no_records))
            return
        }
        val voiceName = filterVoiceId?.let { voiceNameOf(it) }
        val dlg = AlertDialog.Builder(this)
            .setTitle(
                if (voiceName != null) getString(R.string.clear_voice_title, voiceName)
                else getString(R.string.clear_title)
            )
            .setMessage(
                if (voiceName != null) getString(R.string.clear_voice_msg, target.size)
                else getString(R.string.clear_msg, target.size)
            )
            .setPositiveButton(getString(R.string.clear_ok)) { _, _ ->
                stopPlayback()
                val ids = target.map { it.id }.toSet()
                Thread { target.forEach { store.deleteFile(it) } }.start()
                takes.removeAll { it.id in ids }
                // 按音色清空 → 保留当前筛选（让用户看到「该音色暂无记录」）；
                // 全部清空 → 筛选本来就是空的，无需改。
                store.saveTakes(takes)
                if (currentTake?.id?.let { it in ids } == true) {
                    currentTake = null
                    if (!k5PlateMode) cardResult.visibility = View.GONE else if (::tvResultInfo.isInitialized) tvResultInfo.text = ""
                }
                renderHistory()
                refreshPlayButtons()
                toast(getString(R.string.toast_cleared))
            }
            .setNegativeButton(getString(R.string.common_cancel), null)
            .create()
        dlg.setOnShowListener { skinDialog(dlg) }
        dlg.show()
    }

    // ---------------------------------------------------------------- 音色选择器（自绘下拉）
    /** 音色下拉：内置 + 自建；当前音色行右端有心电指示符；底部有「管理音色…」 */
    private fun showVoicePickerPopup() {
        val c = Skin.colors(this)
        val all = allVoices()
        var pop: PopupWindow? = null

        val listBox = LinearLayout(this)
        listBox.orientation = LinearLayout.VERTICAL

        fun addRow(label: String, id: String?, tint: Int, onClick: () -> Unit) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(16), dp(11), dp(16), dp(11))
            val tv = TextView(this)
            tv.text = label
            tv.setTextColor(tint)
            tv.textSize = recScale(14.7f)      // 相对上一版 17.25 缩小 15%，保留内外层级；仍跟随记录字号设置
            row.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.isClickable = true
            row.isFocusable = true
            fx(row)
            row.setOnClickListener { onClick() }
            // 长按 = 快速删除（自建真删 / 内置隐藏，二者都能在「管理音色」里找回）
            row.setOnLongClickListener {
                if (id == null) return@setOnLongClickListener false
                val v = allVoices().firstOrNull { it.id == id }
                    ?: return@setOnLongClickListener false
                val cv = customVoices.firstOrNull { it.id == id }
                val c0 = Skin.colors(this)
                fun doDelete() {
                    if (cv != null) {
                        customVoices.removeAll { it.id == cv.id }
                        store.saveCustomVoices(customVoices)
                        store.clearPreviewTemplate(cv.id)
                        if (voiceIsCustom && currentVoiceId == cv.id) {
                            voiceIsCustom = false
                            allVoices().firstOrNull()?.let { setVoice(it.id) }
                        }
                    } else {
                        val h = store.hiddenVoices
                        h.add(v.id)
                        store.hiddenVoices = h
                        if (currentVoiceId == v.id) {
                            allVoices().firstOrNull { it.id != v.id }?.let { setVoice(it.id) }
                        }
                    }
                    pop?.dismiss()
                    syncVoiceUi()
                    toast(getString(R.string.common_deleted))
                }

                var dlg: AlertDialog? = null
                var listenBtn: TextView? = null
                fun action(label: String, color: Int, click: () -> Unit): TextView {
                    val tv = TextView(this)
                    tv.text = label
                    tv.textSize = 14f
                    tv.setTextColor(color)
                    tv.setPadding(dp(10), dp(10), dp(10), dp(10))
                    tv.isClickable = true
                    tv.isFocusable = true
                    fx(tv)
                    tv.setOnClickListener { click() }
                    return tv
                }

                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    // 左内距 50dp：试听累计右移 30dp；取消/删除位置不变
                    setPadding(dp(50), dp(8), dp(8), dp(6))
                }
                listenBtn = action(getString(R.string.voice_preview), c0.acc) {
                    previewVoice(v.id) { busy ->
                        // 不改文字，避免按钮变宽后行内重新排版
                        listenBtn?.isEnabled = !busy
                        listenBtn?.alpha = if (busy) 0.45f else 1f
                    }
                }
                val cancelBtn = action(getString(R.string.common_cancel), c0.dim) { dlg?.dismiss() }
                val delBtn = action(getString(R.string.common_delete), c0.acc) {
                    doDelete(); dlg?.dismiss()
                }
                val spacer = android.widget.Space(this)     // 把取消/删除推到中间偏右
                val midGap = android.widget.Space(this)     // 取消 ↔ 删除 的间距
                val endGap = android.widget.Space(this)     // 右侧留白，别贴边
                row.addView(listenBtn)
                row.addView(spacer, LinearLayout.LayoutParams(0, 1, 1f))
                row.addView(cancelBtn)
                row.addView(midGap, LinearLayout.LayoutParams(dp(44), 1))
                row.addView(delBtn)
                row.addView(endGap, LinearLayout.LayoutParams(dp(40), 1))

                dlg = AlertDialog.Builder(this)
                    .setTitle(getString(R.string.vc_del_title))
                    .setMessage(getString(R.string.vc_del_msg, v.name))   // 中性文案：不提"内置/隐藏/恢复"这类内部信息
                    .setView(row)
                    .create()
                dlg?.setOnShowListener {
                    val d = dlg ?: return@setOnShowListener
                    skinDialog(d)
                    // Skin 会按角色重刷文字色，这里再显式上一次
                    listenBtn?.setTextColor(c0.acc)
                    cancelBtn.setTextColor(c0.dim)
                    delBtn.setTextColor(c0.acc)
                }
                dlg?.setOnDismissListener { stopVoicePreview() }
                dlg?.show()
                true
            }
            listBox.addView(row)
        }

        fun switchTo(id: String) {
            setVoice(id)            // 走统一入口：内部会处理"换音色 → 清空骰子"，别直接改 currentVoiceId（那会绕过）
            pop?.dismiss()          // 指示符已搬到首页 → 这里立即收起（不再等 790ms）
        }

        if (all.isEmpty()) {
            val hint = TextView(this)
            hint.text = getString(R.string.vc_empty)
            hint.setTextColor(c.hint)
            hint.textSize = 12.5f
            hint.setPadding(dp(16), dp(10), dp(16), dp(10))
            listBox.addView(hint)
        }
        // 当前音色用主题主色标出（指示符搬去首页后，这里留个静态标记）
        for (v in all) addRow(v.name, v.id, if (!voiceIsCustom && v.id == currentVoiceId) c.acc else c.txt) { switchTo(v.id) }
        addRow(customLabel, null, emphasizeColor(c)) {
            openCustomIdDialog()   // 弹卡片：填 ID + 起名字（原来是回主页显示输入框）
            syncVoiceUi()
            pop?.dismiss()
        }
        addRow(getString(R.string.vc_manage), null, c.acc) {
            pop?.dismiss()
            manageVoices()
        }

        val sc = ScrollView(this)
        sc.isVerticalScrollBarEnabled = false
        sc.addView(listBox)
        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        panel.background = Skin.shapeDp(this, c.bg, c.line, 12f)
        panel.setPadding(dp(6), dp(6), dp(6), dp(6))
        panel.addView(sc)

        val w = minOf(dp(310), resources.displayMetrics.widthPixels - dp(32))
        // 高度**贴合内容**：原来按"每行 48dp"估算，行矮时下方会留一大块空白
        listBox.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        val h = minOf(listBox.measuredHeight + dp(12),
            (resources.displayMetrics.heightPixels * 0.6f).toInt())
        // 获焦 = 返回键能关；INPUT_METHOD_NOT_NEEDED 防它把键盘带出来
        pop = PopupWindow(panel, w, h, true)
        pop.inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
        pop.isOutsideTouchable = true
        pop.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        pop.elevation = dp(8).toFloat()
        pop.showAsDropDown(llVoice, 0, dp(2))
    }

    // ---------------------------------------------------------------- 管理音色（自建真删 / 内置隐藏）
    private fun manageVoices() {
        val all = allVoices()
        if (all.isEmpty() && hiddenVoices.isEmpty()) {
            toast(getString(R.string.mgr_empty))
            return
        }
        val c = Skin.colors(this)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        // 用户 2026-10-10：名字 / 标题 / 删除按钮一律**向卡片中心挪 2dp**（20 → 22dp）
        box.setPadding(dp(22), dp(4), dp(22), dp(4))
        var dlg: AlertDialog? = null

        fun section(text: String) {
            val tv = TextView(this)
            tv.text = text
            tv.setTextColor(c.dim)
            tv.textSize = 12f
            tv.setPadding(0, dp(14), 0, dp(2))
            box.addView(tv)
        }

        fun row(
            name: String, note: String, action: String, actionColor: Int,
            rename: (() -> Unit)? = null, onTap: () -> Unit
        ) {
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = Gravity.CENTER_VERTICAL
            r.setPadding(0, dp(10), 0, dp(10))
            val tv = TextView(this)
            tv.text = name + if (note.isEmpty()) "" else "    " + note
            tv.setTextColor(c.txt)
            tv.textSize = recScale(14.7f)      // 相对上一版 17.25 缩小 15%，保留内外层级；仍跟随记录字号设置
            r.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val act = TextView(this)
            act.text = action
            act.setTextColor(actionColor)
            act.textSize = 14f
            act.setPadding(dp(14), dp(8), dp(4), dp(8))
            act.isClickable = true
            act.isFocusable = true
            fx(act)
            act.setOnClickListener {
                dlg?.dismiss()
                onTap()
            }
            if (rename != null) {
                val rn = TextView(this)
                rn.text = getString(R.string.common_rename)
                rn.setTextColor(c.acc)
                rn.textSize = 14f
                rn.setPadding(dp(12), dp(8), dp(4), dp(8))
                rn.isClickable = true
                rn.isFocusable = true
                fx(rn)
                rn.setOnClickListener {
                    dlg?.dismiss()
                    rename()
                }
                r.addView(rn)
            }
            r.addView(act)
            box.addView(r)
        }

        fun renameVoice(cv: CustomVoice) {
            val et = EditText(this)
            et.setText(cv.name)
            et.setSelection(cv.name.length)
            val d = AlertDialog.Builder(this)
                .setTitle(getString(R.string.mgr_rename_title))
                .setView(et)
                .setPositiveButton(getString(R.string.common_save)) { _, _ ->
                    val nn = et.text.toString().trim()
                    if (nn.isEmpty()) {
                        toast(getString(R.string.mgr_name_empty))
                    } else {
                        val idx = customVoices.indexOfFirst { it.id == cv.id }
                        if (idx >= 0) {
                            customVoices[idx] = customVoices[idx].copy(name = nn)
                            store.saveCustomVoices(customVoices)
                            fitVoiceWidth()
                            syncVoiceUi()
                            toast(getString(R.string.mgr_renamed, nn))
                        }
                    }
                }
                .setNegativeButton(getString(R.string.common_cancel), null)
                .create()
            d.setOnShowListener { skinDialog(d) }
            d.show()
        }

        if (all.isNotEmpty()) {
            section(getString(R.string.mgr_section_available))
            for (v in all) {
                val custom = customVoices.firstOrNull { it.id == v.id }
                row(v.name, "", getString(R.string.common_delete), deleteRed()) {
                    if (custom != null) confirmDeleteVoice(custom) else hideVoice(v)
                }
            }
        }

        val sc = ScrollView(this)
        sc.addView(box)
        val d = AlertDialog.Builder(this)
            .setTitle(getString(R.string.mgr_title))
            .setView(sc)
            .setPositiveButton(getString(R.string.common_done), null)
            .create()
        dlg = d
        d.setOnShowListener {
            skinDialog(d)
            // 用户 2026-10-10：标题也向卡片中心挪 2dp（与音色名 / 删除按钮一致）
            runCatching {
                val id = resources.getIdentifier("alertTitle", "id", "android")
                d.findViewById<TextView>(id)?.let { t ->
                    t.setPadding(t.paddingStart + dp(2), t.paddingTop, t.paddingEnd + dp(2), t.paddingBottom)
                }
            }
        }
        d.show()
    }

    /** 删除内置音色 = 从列表移除（记进本机隐藏表）。想找回：用「自定义音色 ID」粘贴它的 ID。 */
    private fun hideVoice(v: Voice) {
        val d = AlertDialog.Builder(this)
            .setTitle(getString(R.string.mgr_del_title))
            .setMessage(getString(R.string.mgr_del_msg, v.name))
            .setPositiveButton(getString(R.string.common_delete)) { _, _ ->
                hiddenVoices.add(v.id)
                store.hiddenVoices = hiddenVoices
                if (!voiceIsCustom && currentVoiceId == v.id) {
                    setVoice(null)          // 走统一入口 → 顺带清空骰子
                }
                fitVoiceWidth()
                syncVoiceUi()
                toast(getString(R.string.mgr_deleted, v.name))
            }
            .setNegativeButton(getString(R.string.common_cancel), null)
            .create()
        d.window?.setWindowAnimations(R.style.VtDialogNoAnim)
        d.setOnShowListener {
            skinDialog(d)
            d.getButton(DialogInterface.BUTTON_POSITIVE)?.setTextColor(deleteRed())
        }
        d.show()
    }

    private fun confirmDeleteVoice(v: CustomVoice) {
        val d = AlertDialog.Builder(this)
            .setTitle(getString(R.string.mgr_del_title))
            .setMessage(getString(R.string.mgr_del_msg2, v.name))
            .setPositiveButton(getString(R.string.common_delete)) { _, _ ->
                customVoices.removeAll { it.id == v.id }
                store.saveCustomVoices(customVoices)
                store.clearPreviewTemplate(v.id)
                if (!voiceIsCustom && currentVoiceId == v.id) {
                    setVoice(null)          // 走统一入口 → 顺带清空骰子
                }
                fitVoiceWidth()
                syncVoiceUi()
                toast(getString(R.string.mgr_deleted, v.name))
            }
            .setNegativeButton(getString(R.string.common_cancel), null)
            .create()
        d.window?.setWindowAnimations(R.style.VtDialogNoAnim)
        d.setOnShowListener {
            skinDialog(d)
            d.getButton(DialogInterface.BUTTON_POSITIVE)?.setTextColor(deleteRed())
        }
        d.show()
    }

    // ---------------------------------------------------------------- 音色筛选（本地记录）
    /** 点 ▼ 弹下拉：列出记录里出现过的音色 ID，选一个 → 只显示该 ID 的记录 */
    private fun showVoiceFilterPopup() {
        val c = Skin.colors(this)
        // 用户 2026-10-20：首页记录筛选项要和音色管理页同步，且删掉音色后旧记录仍要能筛到。
        // 先以 Store 为准重载一次，避免首页内存缓存停在旧数据。
        reloadFromStore()
        // 顺序按"音色目录"走（内置的原有顺序 + 自建）；不再按"有没有记录"过滤
        val ids = LinkedHashSet<String>()
        for (v in allVoices()) ids.add(v.id)
        // 已从音色管理删除、但记录还在的音色 ID（旧记录必须还能按它筛）
        for (t in takes) if (t.voiceId.isNotBlank()) ids.add(t.voiceId)

        var pop: PopupWindow? = null
        val listBox = LinearLayout(this)
        listBox.orientation = LinearLayout.VERTICAL

        fun addRow(label: String, tail: String, id: String?) {
            val on = id == filterVoiceId
            val tv = TextView(this)
            // 2026-10-17 用户：对号从名字左边移到**名字右边**；不再用全角空格占位，
            // 整列文字因此自然左移（再配合下面略收左内距 = "适度往左"）。
            val text = label + if (tail.isEmpty()) "" else "  ·  " + tail + if (on) "  ✓" else ""
            val ss = android.text.SpannableString(text)
            if (tail.isNotEmpty()) {
                ss.setSpan(
                    android.text.style.ForegroundColorSpan(c.dim),
                    label.length + 5, label.length + 5 + tail.length, 0
                )
            }
            if (on) {
                ss.setSpan(
                    android.text.style.ForegroundColorSpan(c.acc),
                    text.length - 1, text.length, 0
                )
            }
            tv.text = ss
            tv.setTextColor(c.txt)
            tv.textSize = recScale(15.0f)       // 13sp × 1.15 ≈ 15sp，并跟随记录字号设置
            tv.isSingleLine = true
            tv.ellipsize = android.text.TextUtils.TruncateAt.END
            tv.setPadding(dp(10), dp(12), dp(12), dp(12))
            tv.isClickable = true
            tv.isFocusable = true
            fx(tv)
            tv.setOnClickListener {
                filterVoiceId = id
                diagFilterVoiceId = id
                renderHistory()
                pop?.dismiss()
            }
            listBox.addView(tv)
        }

        addRow(getString(R.string.filter_all), "", null)
        // 只显示音色名（ID 尾巴去掉——要看 ID 去设置页的「音色管理」）
        for (id in ids) addRow(voiceNameOf(id), "", id)

        val sc = ScrollView(this)
        sc.isVerticalScrollBarEnabled = false
        sc.addView(listBox)
        val panel = LinearLayout(this)
        panel.orientation = LinearLayout.VERTICAL
        panel.background = Skin.shapeDp(this, c.bg, c.line, 12f)
        panel.setPadding(dp(4), dp(6), dp(4), dp(6))
        panel.addView(sc)

        val rowCount = ids.size + 1
        val h = minOf(dp(320), dp(12) + dp(45) * rowCount)
        val w = minOf(dp(290), resources.displayMetrics.widthPixels - dp(32))
        pop = PopupWindow(panel, w, h, true)
        pop.inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
        pop.isOutsideTouchable = true
        pop.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        pop.elevation = dp(8).toFloat()
        pop.showAsDropDown(llHistoryTitle, 0, dp(2))
    }

    // ---------------------------------------------------------------- 设置（v0.3：独立设置页）
    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java))
    }

    // ---------------------------------------------------------------- 建音色（声音复刻）
    /** 建音色用的 Key：百炼用 apiKey，其它支持复刻的厂商用该厂商自己的 Key */
    private fun cloneKey(): String {
        val prov = TtsProviders.byId(store.providerId)
        return if (prov == null || prov.shape == "dashscope") store.apiKey.trim()
        else store.providerKey(store.providerId).ifBlank { store.apiKey.trim() }
    }

    private fun openCreateVoice() {
        if (cloneKey().isBlank()) {
            toast(getString(R.string.need_key_setup))
            openSettings()
            return
        }
        pendingSample = null
        pendingSampleDurMs = 0L
        pendingSampleMime = "audio/wav"

        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(20), dp(8), dp(20), dp(4))

        val tvTip = TextView(this)
        tvTip.text = getString(R.string.sample_tip)
        tvTip.setTextColor(cDim)
        tvTip.textSize = 12f
        box.addView(tvTip)

        val btnPick = smallBtn(getString(R.string.pick_audio))   // 文案缩短（"可多选"上面提示里已写），好让一行放得下
        fx(btnPick)
        btnPick.setOnClickListener { pickAudioFile() }
        // [5] 不想复刻时，也可以直接导入厂商已有的音色 ID
        val btnImportId = smallBtn(getString(R.string.import_voice_id))
        fx(btnImportId)
        val rowPick = LinearLayout(this)
        rowPick.orientation = LinearLayout.HORIZONTAL
        rowPick.setPadding(0, dp(8), 0, 0)
        // 等宽平分一行、都单行不换行、居中 —— 原来右边那个被挤成两行，很难看
        listOf(btnPick, btnImportId).forEach { b ->
            b.setSingleLine(true)
            b.ellipsize = android.text.TextUtils.TruncateAt.END
            b.gravity = android.view.Gravity.CENTER
        }
        btnPick.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            .apply { rightMargin = dp(8) }
        btnImportId.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        rowPick.addView(btnPick)
        rowPick.addView(btnImportId)
        box.addView(rowPick)

        val tvFile = TextView(this)
        tvFile.text = getString(R.string.no_sample)
        tvFile.setTextColor(cDim)
        tvFile.textSize = 12f
        tvFile.setPadding(0, dp(4), 0, 0)
        box.addView(tvFile)

        box.addView(labelView(getString(R.string.prefix_label)))
        val etPrefix = EditText(this)
        etPrefix.hint = getString(R.string.prefix_hint)
        etPrefix.inputType = InputType.TYPE_CLASS_TEXT
        etPrefix.setTextColor(cTxt)
        etPrefix.setHintTextColor(cDim)
        etPrefix.textSize = 14f
        etPrefix.filters = arrayOf(InputFilter.LengthFilter(10))
        box.addView(etPrefix)

        box.addView(labelView(getString(R.string.name_label)))
        val etName = EditText(this)
        etName.hint = getString(R.string.name_hint)
        etName.inputType = InputType.TYPE_CLASS_TEXT
        etName.setTextColor(cTxt)
        etName.setHintTextColor(cDim)
        etName.textSize = 14f
        box.addView(etName)

        val tvSt = TextView(this)
        tvSt.setTextColor(cDim)
        tvSt.textSize = 12f
        tvSt.setPadding(0, dp(8), 0, 0)
        box.addView(tvSt)

        val sc = ScrollView(this)
        sc.addView(box)

        val dlg = AlertDialog.Builder(this)
            .setTitle(getString(R.string.create_voice_title))
            .setView(sc)
            .setPositiveButton(getString(R.string.common_create), null)
            .setNegativeButton(getString(R.string.common_cancel), null)
            .create()

        createDlg = dlg
        createFileTv = tvFile
        createStatus = tvSt
        createPrefixEt = etPrefix
        createNameEt = etName

        dlg.setOnShowListener {
            dlg.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener { doCreateVoice() }
            skinDialog(dlg)
        }
        // 导入音色 ID：关掉本弹窗，改走「自定义音色 ID」那张卡（按 ID 直接加一个音色）
        btnImportId.setOnClickListener {
            createDlg?.dismiss()
            openCustomIdDialog()
        }
        dlg.setOnDismissListener {
            createDlg = null
            createFileTv = null
            createStatus = null
            createPrefixEt = null
            createNameEt = null
        }
        dlg.show()
    }

    private fun pickAudioFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "audio/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        try {
            startActivityForResult(intent, REQ_PICK_AUDIO)
        } catch (e: Exception) {
            toast(getString(R.string.toast_no_picker))
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SAVE && resultCode == RESULT_OK) {
            val uri = data?.data
            val f = pendingSaveFile
            pendingSaveFile = null
            if (uri != null && f != null) {
                Thread {
                    val err: String? = try {
                        contentResolver.openOutputStream(uri)?.use { out ->
                            f.inputStream().use { input -> input.copyTo(out) }
                        } ?: "无法写入"
                        null
                    } catch (e: Exception) {
                        e.message ?: e.javaClass.simpleName
                    }
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        if (err == null) toast(getString(R.string.saved_file, f.name))
                        else toast(getString(R.string.toast_save_fail, err))
                    }
                }.start()
            }
            return
        }

        if (requestCode == REQ_VOICE_TEMPLATE && resultCode == RESULT_OK) {
            val uri = data?.data
            val vid = pendingVoiceTemplateId
            pendingVoiceTemplateId = null
            if (uri != null && !vid.isNullOrBlank()) importVoiceTemplate(vid, uri)
            return
        }

        if (requestCode == REQ_PICK_AUDIO && resultCode == RESULT_OK) {
            val list = ArrayList<Uri>()
            val clip = data?.clipData
            if (clip != null) {
                for (i in 0 until clip.itemCount) list.add(clip.getItemAt(i).uri)
            } else {
                data?.data?.let { list.add(it) }
            }
            if (list.isNotEmpty()) importSamples(list)
        }
    }

    /** 多选入口：单个→原流程直传；多个→本地合并为一个 WAV 再走原流程（数量不限） */
    private fun importSamples(uris: List<Uri>) {
        if (uris.size == 1) {
            importSample(uris[0])
            return
        }
        createStatus?.text = getString(R.string.merging_n, uris.size)
        Thread {
            try {
                val dst = File(cacheDir, "voice_merged_" + System.currentTimeMillis() + ".wav")
                val r = AudioMerge.merge(this, uris, dst) { i, n ->
                    ui { createStatus?.text = getString(R.string.merging, i, n) }
                }
                if (r == null || r.ok == 0) {
                    dst.delete()
                    ui { createStatus?.text = getString(R.string.merge_fail_none) }
                } else {
                    pendingSample = dst
                    pendingSampleDurMs = r.durMs
                    pendingSampleMime = "audio/wav"
                    // 逐条时长放后台算（原来在主线程里对每个文件解一次，文件多会卡）
                    val durs = LongArray(uris.size) { probeUriDuration(uris[it]) }
                    ui {
                        val failNote = if (r.fail > 0) getString(R.string.skipped_note, r.fail) else ""
                        val each = StringBuilder()
                        for (i in uris.indices) {
                            val d = durs[i]
                            if (i > 0) each.append("   ")
                            each.append("[").append(i + 1).append("] ").append(if (d > 0) fmtDur(d) else "?")
                        }
                        createFileTv?.text = getString(R.string.merged_summary, r.ok, failNote, fmtDur(r.durMs), dst.length() / 1024) + "\n" + each
                        createStatus?.text = getString(R.string.material_ready)
                        if ((createPrefixEt?.text?.toString() ?: "").isBlank()) {
                            createPrefixEt?.setText(suggestPrefix(displayNameOf(uris[0]) ?: "merged"))
                        }
                    }
                }
            } catch (e: Exception) {
                ui { createStatus?.text = getString(R.string.merge_fail, e.message ?: "") }
            }
        }.start()
    }

    private fun importSample(uri: Uri) {
        createStatus?.text = getString(R.string.reading_sample)
        Thread {
            var tmp: File? = null
            try {
                val dn = displayNameOf(uri) ?: "sample"
                var mime = contentResolver.getType(uri) ?: ""
                var ext = dn.substringAfterLast('.', "").lowercase(Locale.US)
                if (ext !in setOf("wav", "mp3", "m4a", "aac", "ogg", "flac", "opus")) {
                    ext = when {
                        mime.startsWith("audio/wav") -> "wav"
                        mime.startsWith("audio/mpeg") -> "mp3"
                        mime.startsWith("audio/mp4") -> "m4a"
                        mime.startsWith("audio/aac") -> "aac"
                        else -> "wav"
                    }
                }
                mime = when (ext) {
                    "wav" -> "audio/wav"
                    "mp3" -> "audio/mpeg"
                    "m4a" -> "audio/mp4"
                    "aac" -> "audio/aac"
                    "ogg", "opus" -> "audio/ogg"
                    "flac" -> "audio/flac"
                    else -> if (mime.startsWith("audio/")) mime else "audio/wav"
                }
                val dst = File(cacheDir, "voice_sample_" + System.currentTimeMillis() + "." + ext)
                tmp = dst
                val ins = contentResolver.openInputStream(uri) ?: throw Exception(getString(R.string.open_file_fail))
                ins.use { input ->
                    dst.outputStream().use { out ->
                        val buf = ByteArray(256 * 1024)
                        var total = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > MAX_SAMPLE_BYTES) {
                                throw Exception(getString(R.string.file_too_big, MAX_SAMPLE_BYTES / 1024 / 1024))
                            }
                            out.write(buf, 0, n)
                        }
                    }
                }
                val durMs = probeDurationMs(dst)
                pendingSample = dst
                pendingSampleDurMs = durMs
                pendingSampleMime = mime
                ui {
                    createFileTv?.text = dn + " · " + (if (durMs > 0) fmtDur(durMs) else getString(R.string.dur_unknown)) +
                            " · " + (dst.length() / 1024) + " KB"
                    createStatus?.text = getString(R.string.material_ready)
                    if ((createPrefixEt?.text?.toString() ?: "").isBlank()) {
                        createPrefixEt?.setText(suggestPrefix(dn))
                    }
                }
            } catch (e: Exception) {
                tmp?.delete()
                pendingSample = null
                ui { createStatus?.text = getString(R.string.read_fail, e.message ?: "") }
            }
        }.start()
    }

    private fun displayNameOf(uri: Uri): String? {
        return try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (i >= 0) c.getString(i) else null
                } else {
                    null
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun suggestPrefix(name: String): String {
        var base = name.substringBeforeLast('.', name).lowercase(Locale.US)
            .filter { it in 'a'..'z' || it in '0'..'9' }
            .take(10)
        if (base.isNotEmpty() && base[0] in '0'..'9') base = "v" + base.take(9)
        return base.ifEmpty { "v" + System.currentTimeMillis().toString().takeLast(5) }
    }

    private fun doCreateVoice() {
        val sample = pendingSample ?: run {
            createStatus?.text = getString(R.string.fail_no_sample)
            return
        }
        if (!sample.exists()) {
            createStatus?.text = getString(R.string.fail_sample_missing)
            return
        }
        if (pendingSampleDurMs > 300000) {
            createStatus?.text = getString(R.string.fail_sample_long)
            return
        }
        val prefix = (createPrefixEt?.text?.toString() ?: "").trim().lowercase(Locale.US)
        val nonBailian = TtsProviders.byId(store.providerId)?.id != "aliyun-bailian"
        if (!nonBailian && !Regex("^[a-z0-9]{1,10}$").matches(prefix)) {
            createStatus?.text = getString(R.string.fail_prefix)
            return
        }
        val name = (createNameEt?.text?.toString() ?: "").trim().ifEmpty { prefix }
        val key = cloneKey()
        if (key.isEmpty()) {
            createStatus?.text = getString(R.string.fail_need_key_create)
            return
        }
        val ws = store.workspace.trim().ifEmpty { "ws-9y8n1gp7w6pg23tv" }
        val model = store.lastModel.trim().ifEmpty { "cosyvoice-v3.5-plus" }
        val posBtn = createDlg?.getButton(DialogInterface.BUTTON_POSITIVE)
        posBtn?.isEnabled = false
        createStatus?.text = getString(R.string.encoding_sample)

        // 复刻可能要好几十秒：前台服务把进程钉住，切后台也不断
        KeepAliveService.start(this, getString(R.string.keepalive_clone))

        Thread {
            try {
                // 非百炼：目前只有 Fish Audio 支持复刻（multipart 上传参考音频；不用前缀）
                if (nonBailian) {
                    val vid = ExtraTts.fishCreateVoice(
                        store.providerBaseUrl(store.providerId),
                        store.providerKey(store.providerId).ifBlank { store.apiKey },
                        sample.readBytes(),
                        name.ifBlank { getString(R.string.voice_self) },
                        "private"
                    )
                    ui {
                        customVoices.add(CustomVoice(vid, name, "", System.currentTimeMillis(), store.providerId))
                        store.saveCustomVoices(customVoices)
                        setVoice(vid)
                        syncVoiceUi()
                        if (createDlg?.isShowing == true) createDlg?.dismiss()
                        KeepAliveService.stop(this)
                        toast(getString(R.string.fish_created))
                    }
                    return@Thread
                }

                val b64 = Base64.encodeToString(sample.readBytes(), Base64.NO_WRAP)
                val dataUri = "data:" + pendingSampleMime + ";base64," + b64
                ui { createStatus?.text = getString(R.string.uploading_create) }
                client.createVoice(key, ws, model, prefix, dataUri, onResult = { vid ->
                    ui {
                        customVoices.add(CustomVoice(vid, name, prefix, System.currentTimeMillis(), store.providerId))
                        store.saveCustomVoices(customVoices)
                        setVoice(vid)
                        syncVoiceUi()
                        if (createDlg?.isShowing == true) createDlg?.dismiss()
                        KeepAliveService.stop(this)
                        toast(getString(R.string.created_ok, name))
                        tvStatus.text = getString(R.string.created_selected, name)
                    }
                }, onError = { msg ->
                    ui {
                        KeepAliveService.stop(this)
                        createStatus?.text = "❌ " + msg
                        posBtn?.isEnabled = true
                    }
                })
            } catch (e: Exception) {
                ui {
                    KeepAliveService.stop(this)
                    createStatus?.text = "❌ " + (e.message ?: getString(R.string.create_failed))
                    posBtn?.isEnabled = true
                }
            }
        }.start()
    }

    // ---------------------------------------------------------------- 小工具
    /**
     * 玻璃按键底（候选 B，与「保存」同语言）：accent 面 16% + accent 描边 42% + 主题 btnRadius。
     * 半径取 11dp 而不是 bg_btn 的 10dp —— 刻意避开 Skin 的"圆角猜角色"，免得换肤把它重绘掉。
     */
    /**
     * ⑭「生成」按钮底：提亮提纯实色 + **顶内光**（规范 14.1 质感：只允许"受光"，
     * 顶边 ~7% 高度一条 `rgba(255,252,244,.60)` 渐隐高光），让按键像"被光照到"。
     */
    private fun genButtonBg(color: Int, radiusDp: Float): android.graphics.drawable.Drawable {
        // 用户 2026-10-13：「生成」按钮也要跟「卡片浓度」——只让**填充**随浓度变淡（描边/字照旧）。
        val base = Skin.cardFillDp(this, color, null, radiusDp, Skin.colors(this).cardAlphaPct, 0f)
        val light = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = radiusDp * resources.displayMetrics.density
            setColors(
                intArrayOf(0x99FFFCF4.toInt(), 0x00FFFCF4.toInt(), 0x00FFFCF4.toInt()),
                floatArrayOf(0f, 0.07f, 1f)
            )
        }
        return android.graphics.drawable.LayerDrawable(arrayOf(base, light))
    }

    private fun glassBg(): android.graphics.drawable.Drawable {        val c = Skin.colors(this)
        val r = (Palettes.byId(store.themeId)?.btnRadius ?: 11).toFloat()
        val face = (c.acc and 0x00FFFFFF) or (0x29 shl 24)     // ~16%
        val stroke = (c.acc and 0x00FFFFFF) or (0x6B shl 24)   // ~42%
        return Skin.shapeDp(this, face, stroke, r, 100, 1.5f)
    }

    private fun smallBtn(label: String): TextView {
        val tv = TextView(this)
        tv.text = label
        tv.setTextColor(cTxt)
        tv.textSize = 12f                 // 等比缩小 10%（原 13sp）
        tv.background = glassBg()
        tv.tag = "bg:keep"          // 玻璃底的圆角 == 主题 btnRadius，会撞上 Skin 的魔法半径 → 明确声明别动
        val k5 = store.themeId == LeatherTheme.ID
        if (k5) tv.setPadding(dp(14), dp(9), dp(14), dp(9))
        else tv.setPadding(dp(12), dp(7), dp(12), dp(7))
        tv.isClickable = true
        tv.isFocusable = true
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.rightMargin = dp(8)
        tv.layoutParams = lp
        return tv
    }

    private fun labelView(text: String): TextView {
        val tv = TextView(this)
        tv.text = text
        tv.setTextColor(cDim)
        tv.textSize = 13f
        tv.setPadding(0, dp(12), 0, dp(2))
        return tv
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun ui(block: () -> Unit) {
        if (isFinishing || isDestroyed) return
        mainHandler.post {
            if (!isFinishing && !isDestroyed) block()
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun fmtNum(v: Double): String = String.format(Locale.US, "%.2f", v)

    private fun fmtDur(ms: Long): String =
        if (ms <= 0) getString(R.string.rec_unknown) else String.format(Locale.US, getString(R.string.dur_fmt), ms / 1000.0)

    /** 崩溃兜底：把未捕获异常写到本机，下次进来自动提示"可复制" */
    private fun installCrashGuard() {
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                java.io.File(filesDir, "crash.txt").writeText(
                    getString(R.string.crash_time, java.util.Date().toString()) + "\n" + android.util.Log.getStackTraceString(e)
                )
            } catch (x: Exception) {
                // ignore
            }
            prev?.uncaughtException(t, e)
        }
    }

    /** 上次若崩过：提示一次，可一键复制错误信息 */
    private fun showCrashIfAny() {
        val f = java.io.File(filesDir, "crash.txt")
        if (!f.exists()) return
        val text = try {
            f.readText()
        } catch (e: Exception) {
            ""
        }
        f.delete()
        if (text.isBlank()) return
        val dlg = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(getString(R.string.crash_title))
            .setMessage(text.take(600))
            .setPositiveButton(getString(R.string.crash_copy)) { _, _ ->
                Clip.copy(this, text, "crash")
            }
            .setNegativeButton(getString(R.string.common_got_it), null)
            .create()
        dlg.setOnShowListener { skinDialog(dlg) }
        dlg.show()
    }

    /** 单个 Uri 的时长（音频/视频通用；失败返回 0）—— 给"逐个列出样本时长"用 */
    private fun probeUriDuration(uri: Uri): Long = try {
        val r = MediaMetadataRetriever()
        r.setDataSource(this, uri)
        val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        r.release()
        d
    } catch (e: Exception) {
        0L
    }

    private fun probeDurationMs(file: File): Long {
        // WAV 按文件实际长度自己算：服务端头里的 size 是 ≈2GB 流式占位值，
        // 系统解析会得出 "44739.2 秒" 这种离谱数字（2147483547 ÷ 48000）
        if (file.name.endsWith(".wav", ignoreCase = true)) {
            wavDurationMs(file)?.let { return it }
        }
        return try {
            val r = MediaMetadataRetriever()
            r.setDataSource(file.absolutePath)
            val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            r.release()
            d
        } catch (e: Exception) {
            0L
        }
    }

    /** 解析 WAV 头求时长（data 块按文件实际剩余长度截断）；失败返回 null 交给系统兜底 */
    private fun wavDurationMs(file: File): Long? {
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val len = raf.length()
                if (len < 44) return null
                val head = ByteArray(minOf(len, 4096L).toInt())
                raf.readFully(head)
                if (String(head, 0, 4, Charsets.US_ASCII) != "RIFF" ||
                    String(head, 8, 4, Charsets.US_ASCII) != "WAVE") return null
                var byteRate = 0L
                var dataOffset = -1L
                var p = 12
                while (p + 8 <= head.size) {
                    val id = String(head, p, 4, Charsets.US_ASCII)
                    val sz = u32(head, p + 4)
                    if (id == "fmt ") {
                        if (sz >= 16 && p + 20 <= head.size) byteRate = u32(head, p + 16)
                    } else if (id == "data") {
                        dataOffset = (p + 8).toLong()
                        break
                    }
                    if (sz > head.size.toLong()) break
                    p += 8 + sz.toInt() + (sz.toInt() and 1)
                }
                if (byteRate <= 0 || dataOffset < 0 || dataOffset >= len) return null
                (len - dataOffset) * 1000 / byteRate
            }
        } catch (e: Exception) {
            null
        }
    }

    /** 把 WAV 头里的流式占位大小改写为真实大小（导出/分享后其他播放器也能显示正确时长） */
    private fun fixWavHeader(file: File) {
        try {
            RandomAccessFile(file, "rw").use { raf ->
                val len = raf.length()
                if (len < 44) return
                val head = ByteArray(minOf(len, 4096L).toInt())
                raf.readFully(head)
                if (String(head, 0, 4, Charsets.US_ASCII) != "RIFF" ||
                    String(head, 8, 4, Charsets.US_ASCII) != "WAVE") return
                if (u32(head, 4) != len - 8) writeU32(raf, 4L, len - 8)
                var p = 12
                while (p + 8 <= head.size) {
                    val id = String(head, p, 4, Charsets.US_ASCII)
                    val sz = u32(head, p + 4)
                    if (id == "data") {
                        val actual = len - (p + 8)
                        // 仅在 data 大小明显是流式占位（0 / 0xFFFFFFFF / 超出文件）时按文件尾修正；
                        // 有 LIST/fact 等尾部块时保留原始 data 大小，避免把尾块算进音频
                        if (sz == 0xFFFFFFFFL || sz == 0L || sz > actual) writeU32(raf, (p + 4).toLong(), actual)
                        break
                    }
                    if (sz > head.size.toLong()) break
                    p += 8 + sz.toInt() + (sz.toInt() and 1)
                }
            }
        } catch (e: Exception) {
            // ignore
        }
    }

    /** 修正旧记录里离谱的时长：重算 + 修头（一次性）。后台线程跑，避免启动时主线程做大量 I/O */
    private fun migrateDurationsAsync() {
        // ⚠️ 2026-10-17 重写（用户报"收藏 15 条只显示五六条"）：
        //  旧实现＝「拿 onCreate 的内存快照 → 后台线程晚点再整体 saveTakes」——
        //  这期间**新生成的记录会被旧快照覆盖掉**（索引里消失，音频还在），而且只在"某条时长对不上"时触发
        //  → 症状正是"时有时无"。现在：① 以**磁盘**为准；② 只改**要改的那几条**；③ 只做一次。
        val stamp = java.io.File(filesDir, "durations_fixed.flag")
        if (stamp.exists()) return
        Thread {
            runCatching {
                val fixed = HashMap<String, Take>()
                for (t in store.loadTakes()) {
                    if (!t.format.startsWith("wav")) continue
                    val f = store.fileOf(t)
                    if (!f.exists()) continue
                    fixWavHeader(f)
                    val d = probeDurationMs(f)
                    if (d > 0 && d != t.durationMs) fixed[t.id] = t.copy(durationMs = d)
                }
                if (fixed.isNotEmpty()) {
                    store.patchTakes { list ->
                        for (i in list.indices) fixed[list[i].id]?.let { list[i] = it }
                    }
                    ui {
                        // 只更新对应条目，**不整体替换**（否则又会抹掉期间新增的记录）
                        for (i in takes.indices) fixed[takes[i].id]?.let { takes[i] = it }
                        renderHistory()
                    }
                }
                stamp.writeText("ok")
            }
        }.start()
    }

    private fun u32(b: ByteArray, off: Int): Long =
        (b[off].toLong() and 0xFF) or ((b[off + 1].toLong() and 0xFF) shl 8) or
            ((b[off + 2].toLong() and 0xFF) shl 16) or ((b[off + 3].toLong() and 0xFF) shl 24)

    private fun writeU32(raf: RandomAccessFile, off: Long, v: Long) {
        raf.seek(off)
        raf.write(
            byteArrayOf(
                (v and 0xFF).toByte(),
                ((v shr 8) and 0xFF).toByte(),
                ((v shr 16) and 0xFF).toByte(),
                ((v shr 24) and 0xFF).toByte()
            )
        )
    }

    /** 离开 App / 切到别的软件时收起键盘并清掉输入框焦点：
     *  否则返回时系统会把键盘自动重新弹出来（用户 2026-12-14 反馈很烦躁）。 */
    private fun hideImeAndClearFocus() {
        runCatching {
            val im = getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            im.hideSoftInputFromWindow(window.decorView.windowToken, 0)
        }
        currentFocus?.clearFocus()
    }

    override fun onPause() {
        super.onPause()
        hideParamsCardInstant()
        hideImeAndClearFocus()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingSaveFile?.let { outState.putString("pendingSaveFile", it.absolutePath) }
        pendingVoiceTemplateId?.let { outState.putString("pendingVoiceTemplateId", it) }
    }

    override fun onDestroy() {
        super.onDestroy()
        generateCall?.cancel()
        generateCall = null
        KeepAliveService.stop(this)
        stopPlayback()
        stopVoicePreview()
    }
}
