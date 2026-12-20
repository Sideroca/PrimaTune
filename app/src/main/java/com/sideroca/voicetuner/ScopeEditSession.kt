package com.sideroca.voicetuner

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.roundToInt

/**
 * 「狙击镜」非模态实时编辑模式（K5 试点）。
 *
 * 设计原则（《夕汀前端规范》〇-4 / 〇-12 / 〇-13）：
 *  - 不压暗、不弹窗：页面保持真实观感，边改边看；
 *  - 狙击镜移动选任意 TextView / 可点击控件，确认后进入编辑；
 *  - 文字输入框逐字实时生效；方向键可 1/5/10 设计px 步进（支持按住连发）；
 *  - 同时支持在页面上直接拖动目标；
 *  - 非破坏：单元素「还原」＋每次进入自动恢复上次结果，改动立即持久化。
 *
 * 已登记的 K5 元素走 K5Calib（全 App 共用、持久化）；
 * 其余任意控件走 FreeUiEdit（按视图树路径持久化）。
 */
class ScopeEditSession(
    private val act: Activity,
    private val content: ViewGroup,
    private val onFinish: () -> Unit
) {
    private companion object {
        const val MODE_SCAN = 0
        const val MODE_LOCKED = 1
        const val MODE_DRAG = 2
    }

    private val colors = Skin.colors(act)
    private val container = FrameLayout(act)
    private val scopeView = ScopeView(act)
    private val topHint = TextView(act)
    private val bottomPanel = LinearLayout(act)

    private var mode = MODE_SCAN
    private var cx = 0f
    private var cy = 0f
    private var candidate: View? = null
    private var target: View? = null
    private val hi = RectF()
    private var hiValid = false

    private var step = 1
    private var dragDownRawX = 0f
    private var dragDownRawY = 0f
    private var dragStartDx = 0
    private var dragStartDy = 0
    private var dragBoundId: String? = null
    private var dragKey: String? = null
    private var applyingText = false
    private var etLive: EditText? = null
    private var chromeVisible = true
    private var touchMode = 0   // SCAN：1=拖准星 2=滚页面
    private var lastTouchY = 0f
    private var touchDownY = 0f
    private var touchMoved = false
    private val touchSlop by lazy { android.view.ViewConfiguration.get(act).scaledTouchSlop }

    /** 点击编辑球：隐藏/显示顶部提示和底部工具条，方便整页预览 */
    fun toggleChrome() {
        chromeVisible = !chromeVisible
        topHint.visibility = if (chromeVisible) View.VISIBLE else View.GONE
        bottomPanel.visibility = if (chromeVisible) View.VISIBLE else View.GONE
    }

    private fun dp(v: Float): Int = (v * act.resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(act, s, Toast.LENGTH_SHORT).show()

    fun start() {
        FreeUiEdit.applyAll(content)

        container.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )
        container.addView(scopeView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        val ins = ViewCompat.getRootWindowInsets(content)
        val topInset = ins?.getInsets(WindowInsetsCompat.Type.systemBars())?.top ?: 0
        val bottomInset = ins?.getInsets(WindowInsetsCompat.Type.systemBars())?.bottom ?: 0
        topHint.apply {
            textSize = 12f
            setTextColor(0xFFF2E9DD.toInt())
            gravity = Gravity.CENTER
            setPadding(dp(14f), dp(6f), dp(14f), dp(6f))
            background = Skin.shapeDp(act, 0xCC231F20.toInt(), colors.line, 100f, 100, 1f)
        }
        container.addView(topHint, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ).apply { topMargin = dp(10f) + topInset })

        bottomPanel.orientation = LinearLayout.VERTICAL
        bottomPanel.setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
        bottomPanel.background = Skin.shapeDp(act, 0xD8221E20.toInt(), colors.line, 16f, 100, 1f)
        container.addView(bottomPanel, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        ).apply {
            leftMargin = dp(8f); rightMargin = dp(8f); bottomMargin = dp(44f) + bottomInset
        })

        content.addView(container)
        content.post {
            cx = content.width / 2f
            cy = content.height * 0.45f
            refreshHighlight()
            updateHint()
            rebuildBar()
            scopeView.invalidate()
        }
        rebuildBar()
        updateHint()
    }

    fun finish() {
        val imm = act.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
        etLive?.let { imm?.hideSoftInputFromWindow(it.windowToken, 0) }
        (container.parent as? ViewGroup)?.removeView(container)
        onFinish()
    }

    // -------------------------------------------------------------- 目标查找

    private fun findCandidate(rawX: Int, rawY: Int): View? {
        var best: View? = null
        var bestScore = Long.MIN_VALUE
        val r = Rect()
        fun visit(v: View, depth: Int) {
            if (v === container) return
            if (v.tag == "k5_edit_ball") return
            if (v.visibility != View.VISIBLE) return
            if (v.getGlobalVisibleRect(r)) {
                val boundId = K5Calib.bindingId(v)
                val tv = v as? TextView
                val isText = tv != null && !tv.text.isNullOrBlank()
                val isIcon = v is ImageView
                // 小图标/已登记元素放宽判定范围，减少“准星明明在上面却选不中”
                val pad = if (isIcon || boundId != null) dp(10f) else 0
                val hit = Rect(r).apply { if (pad > 0) inset(-pad, -pad) }
                if (hit.contains(rawX, rawY) && v !== content) {
                    if (isText || isIcon || v.isClickable || boundId != null) {
                        val area = r.width().coerceAtLeast(1).toLong() *
                                r.height().coerceAtLeast(1).toLong()
                        val score = depth * 1_000_000L - area / 50L +
                                (if (isText) 10_000_000L else 0L) +
                                (if (boundId != null) 20_000_000L else 0L)
                        if (score > bestScore) {
                            bestScore = score
                            best = v
                        }
                    }
                }
            }
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) visit(v.getChildAt(i), depth + 1)
            }
        }
        visit(content, 0)
        return best
    }

    private fun refreshHighlight() {
        val v = if (mode == MODE_SCAN) candidate else target
        if (v == null) {
            hiValid = false
            return
        }
        val r = Rect()
        if (!v.getGlobalVisibleRect(r)) {
            hiValid = false
            return
        }
        val loc = IntArray(2)
        scopeView.getLocationInWindow(loc)
        hi.set(
            (r.left - loc[0]).toFloat(), (r.top - loc[1]).toFloat(),
            (r.right - loc[0]).toFloat(), (r.bottom - loc[1]).toFloat()
        )
        hiValid = true
    }

    private fun describe(v: View?): String {
        if (v == null) return "无"
        val text = (v as? TextView)?.text?.toString().orEmpty()
        if (text.isNotBlank()) {
            val t = if (text.length > 14) text.take(14) + "…" else text
            return "「$t」"
        }
        return "可点击控件"
    }

    private fun updateHint() {
        topHint.text = when (mode) {
            MODE_SCAN -> if (candidate == null)
                "拖准星移动（或点一下定位）；在别处上下滑可滚页面"
            else "目标：${describe(candidate)} · 点下方「确认选取」"
            MODE_LOCKED -> "已选中：${describe(target)} · 改字/方向键/拖动 实时生效"
            else -> "拖动中：在屏幕上滑动移动${describe(target)}"
        }
    }

    // -------------------------------------------------------------- 统一改值

    private fun applyText(t: TextView, text: String) {
        if (t is EditText) return
        val id = K5Calib.textBindingId(t)
        if (id != null) K5Calib.setCustomText(act, id, text)
        else FreeUiEdit.setCustomText(act, t, text)
    }

    private fun resetText(t: TextView) {
        if (t is EditText) return
        val id = K5Calib.textBindingId(t)
        if (id != null) K5Calib.setCustomText(act, id, null)
        else FreeUiEdit.clearCustomText(act, t)
    }

    private fun nudge(t: View, ddx: Int, ddy: Int) {
        val bid = K5Calib.bindingId(t)
        if (bid != null) {
            K5Calib.setOffset(act, bid, K5Calib.dx(act, bid) + ddx, K5Calib.dy(act, bid) + ddy)
        } else {
            val key = FreeUiEdit.keyFor(t) ?: return
            val nx = FreeUiEdit.dx(act, key) + ddx
            val ny = FreeUiEdit.dy(act, key) + ddy
            FreeUiEdit.setOffset(act, key, nx, ny)
            FreeUiEdit.applyView(act, t)
        }
        refreshHighlight()
        scopeView.invalidate()
    }

    private fun zeroOffset(t: View) {
        val bid = K5Calib.bindingId(t)
        if (bid != null) {
            K5Calib.reset(act, bid)
        } else {
            val key = FreeUiEdit.keyFor(t) ?: return
            FreeUiEdit.setOffset(act, key, 0, 0)
            FreeUiEdit.applyView(act, t)
        }
        refreshHighlight()
        scopeView.invalidate()
    }

    private fun resetTarget(t: View) {
        val id = K5Calib.bindingId(t)
        if (id != null) K5Calib.reset(act, id)
        val textId = K5Calib.textBindingId(t)
        if (textId != null) K5Calib.setCustomText(act, textId, null)
        else FreeUiEdit.resetView(act, t)
        if (t is TextView) {
            applyingText = true
            etLive?.setText(t.text?.toString() ?: "")
            applyingText = false
        }
        refreshHighlight()
        updateHint()
        scopeView.invalidate()
    }

    // -------------------------------------------------------------- 底部面板

    private fun makeBtn(label: String, sizeSp: Float = 13f, accent: Boolean = false): TextView =
        TextView(act).apply {
            text = label
            textSize = sizeSp
            gravity = Gravity.CENTER
            setTextColor(if (accent) 0xFFF5EEE2.toInt() else colors.txt)
            background = Skin.shapeDp(
                act, colors.card2, if (accent) colors.acc else colors.line, 100f, 100,
                if (accent) 2f else 1f
            )
            setPadding(dp(13f), dp(8f), dp(13f), dp(8f))
            isClickable = true
            isFocusable = true
        }

    private fun addPill(row: LinearLayout, label: String, sizeSp: Float = 12.5f, accent: Boolean = false, onClick: () -> Unit): TextView {
        val b = makeBtn(label, sizeSp, accent)
        b.setOnClickListener { onClick() }
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.leftMargin = dp(4f); lp.rightMargin = dp(4f)
        row.addView(b, lp)
        return b
    }

    /** 支持按住连发的按钮（方向键用） */
    private fun setRepeatClick(v: View, action: () -> Unit) {
        val handler = Handler(Looper.getMainLooper())
        var repeater: Runnable? = null
        v.setOnClickListener { }
        v.setOnTouchListener { view, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view.isPressed = true
                    action()
                    val r = object : Runnable {
                        override fun run() {
                            action()
                            handler.postDelayed(this, 55)
                        }
                    }
                    repeater = r
                    handler.postDelayed(r, 360)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false
                    repeater?.let { handler.removeCallbacks(it) }
                    repeater = null
                    true
                }
                else -> true
            }
        }
    }

    private fun rebuildBar() {
        bottomPanel.removeAllViews()
        bottomPanel.visibility = if (chromeVisible) View.VISIBLE else View.GONE
        etLive = null
        when (mode) {
            MODE_SCAN -> {
                val row = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                }
                addPill(row, "确认选取", 14f, true) {
                    val c = candidate
                    if (c == null) toast("把准星移到要修改的文字/按钮上")
                    else {
                        target = c
                        mode = MODE_LOCKED
                        refreshHighlight()
                        updateHint()
                        rebuildBar()
                        scopeView.invalidate()
                    }
                }
                addPill(row, "退出") { finish() }
                bottomPanel.addView(row, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ))
            }

            MODE_LOCKED -> {
                val t = target
                if (t is TextView && t !is EditText) {
                    // 实时文字输入：边输入边更新页面
                    val textRow = LinearLayout(act).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    val et = EditText(act).apply {
                        setText(t.text?.toString() ?: "")
                        setSelection(length())
                        setSelection(length())
                        textSize = 13.5f
                        setTextColor(colors.txt)
                        setHintTextColor(colors.hint)
                        hint = "输入文字（留空 = 删除）"
                        inputType = InputType.TYPE_CLASS_TEXT
                        setSingleLine(true)
                        setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
                        background = Skin.shapeDp(act, colors.card2, colors.line, 10f, 100, 1f)
                    }
                    et.addTextChangedListener(object : TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                        override fun afterTextChanged(s: Editable?) {
                            if (applyingText) return
                            applyText(t, s?.toString() ?: "")
                            refreshHighlight()
                            scopeView.invalidate()
                        }
                    })
                    etLive = et
                    textRow.addView(et, LinearLayout.LayoutParams(
                        0, dp(40f), 1f
                    ).apply { rightMargin = dp(6f) })
                    addPill(textRow, "默认", 12.5f) {
                        resetText(t)
                        applyingText = true
                        et.setText((t as TextView).text?.toString() ?: "")
                        applyingText = false
                        refreshHighlight()
                        scopeView.invalidate()
                    }
                    bottomPanel.addView(textRow, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(6f) })
                }

                // 方向键 + 步进（按住可连发）
                val arrowRow = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                fun arrowBtn(label: String, ddx: Int, ddy: Int): View {
                    val b = makeBtn(label, 17f)
                    b.layoutParams = LinearLayout.LayoutParams(dp(44f), dp(38f))
                    setRepeatClick(b) { t?.let { nudge(it, ddx * step, ddy * step) } }
                    return b
                }
                val lpBtn = { LinearLayout.LayoutParams(dp(44f), dp(38f)).apply {
                    leftMargin = dp(3f); rightMargin = dp(3f)
                } }
                arrowRow.addView(arrowBtn("←", -1, 0), lpBtn())
                arrowRow.addView(arrowBtn("↑", 0, -1), lpBtn())
                arrowRow.addView(arrowBtn("↓", 0, 1), lpBtn())
                arrowRow.addView(arrowBtn("→", 1, 0), lpBtn())
                arrowRow.addView(View(act), LinearLayout.LayoutParams(0, 1, 1f))
                val stepText = TextView(act).apply {
                    text = "${step}px"
                    textSize = 12.5f
                    setTextColor(colors.txt)
                    gravity = Gravity.CENTER
                    background = Skin.shapeDp(act, colors.card2, colors.line, 8f, 100, 1f)
                }
                val presetViews = ArrayList<Pair<Int, TextView>>()
                fun refreshStepUi() {
                    stepText.text = "${step}px"
                    for ((sv, v) in presetViews) {
                        val on = sv == step
                        v.setTextColor(if (on) 0xFFF5EEE2.toInt() else 0xFFCFC0AF.toInt())
                        v.background = Skin.shapeDp(
                            act, colors.card2, if (on) colors.acc else colors.line,
                            100f, 100, if (on) 2f else 1f
                        )
                    }
                }
                val minus = makeBtn("−", 16f)
                minus.layoutParams = LinearLayout.LayoutParams(dp(30f), dp(34f))
                minus.setOnClickListener { if (step > 1) { step--; refreshStepUi() } }
                val plus = makeBtn("+", 16f)
                plus.layoutParams = LinearLayout.LayoutParams(dp(30f), dp(34f))
                plus.setOnClickListener { if (step < 999) { step++; refreshStepUi() } }
                arrowRow.addView(minus, LinearLayout.LayoutParams(dp(30f), dp(34f)).apply { rightMargin = dp(3f) })
                arrowRow.addView(stepText, LinearLayout.LayoutParams(dp(42f), dp(34f)).apply {
                    rightMargin = dp(3f)
                })
                arrowRow.addView(plus, LinearLayout.LayoutParams(dp(30f), dp(34f)))
                bottomPanel.addView(arrowRow, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(4f) })

                // 快捷步长（1 / 5 / 10），也可用上方 − / + 每次增减 1
                val presetRow = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL or Gravity.END
                }
                presetRow.addView(TextView(act).apply {
                    text = "快捷步长"
                    textSize = 10.5f
                    setTextColor(0xFFBFB09F.toInt())
                }, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = dp(6f) })
                for (pv in intArrayOf(1, 5, 10)) {
                    val b = makeBtn("${pv}px", 11f)
                    b.setPadding(dp(9f), dp(4f), dp(9f), dp(4f))
                    b.setOnClickListener { step = pv; refreshStepUi() }
                    presetRow.addView(b, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { leftMargin = dp(3f); rightMargin = dp(3f) })
                    presetViews.add(Pair(pv, b))
                }
                refreshStepUi()
                bottomPanel.addView(presetRow, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(6f) })

                // 操作行（横向可滚）
                val scroll = HorizontalScrollView(act).apply { isHorizontalScrollBarEnabled = false }
                val actRow = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                scroll.addView(actRow)
                addPill(actRow, "拖动位置") {
                    target?.let { startDrag() }
                }
                if (t is TextView && t !is EditText) {
                    addPill(actRow, "清空文字") {
                        applyText(t, "")
                        applyingText = true
                        etLive?.setText("")
                        applyingText = false
                        refreshHighlight()
                        scopeView.invalidate()
                    }
                }
                addPill(actRow, "位置归零") { target?.let { zeroOffset(it) } }
                addPill(actRow, "还原") {
                    target?.let { resetTarget(it) }
                    toast("已还原该元素")
                }
                addPill(actRow, "重新选") {
                    target = null
                    mode = MODE_SCAN
                    refreshHighlight()
                    updateHint()
                    rebuildBar()
                    scopeView.invalidate()
                }
                addPill(actRow, "退出") { finish() }
                addPill(actRow, "确认", 12.5f, true) { finish() }
                bottomPanel.addView(scroll, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ))
            }

            MODE_DRAG -> {
                val row = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                }
                addPill(row, "完成拖动", 14f, true) {
                    mode = MODE_LOCKED
                    refreshHighlight()
                    updateHint()
                    rebuildBar()
                    scopeView.invalidate()
                }
                bottomPanel.addView(row, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ))
            }
        }
    }

    // -------------------------------------------------------------- 拖动

    private fun startDrag() {
        val t = target ?: return
        mode = MODE_DRAG
        dragBoundId = K5Calib.bindingId(t)
        if (dragBoundId != null) {
            dragStartDx = K5Calib.dx(act, dragBoundId!!)
            dragStartDy = K5Calib.dy(act, dragBoundId!!)
            dragKey = null
        } else {
            val key = FreeUiEdit.keyFor(t)
            dragKey = key
            dragStartDx = if (key != null) FreeUiEdit.dx(act, key) else 0
            dragStartDy = if (key != null) FreeUiEdit.dy(act, key) else 0
        }
        updateHint()
        rebuildBar()
    }

    private fun applyDragDelta(dx: Int, dy: Int) {
        val t = target ?: return
        val bid = dragBoundId
        if (bid != null) {
            K5Calib.setOffset(act, bid, dx, dy)
        } else {
            val key = dragKey ?: return
            FreeUiEdit.setOffset(act, key, dx, dy)
            FreeUiEdit.applyView(act, t)
        }
    }

    // -------------------------------------------------------------- 页面滚动

    private fun findPageScrollView(): android.widget.ScrollView? {
        val ids = intArrayOf(
            R.id.svRoot, R.id.pageModel, R.id.pageVoice, R.id.pageTheme,
            R.id.pageRecords, R.id.pageAbout
        )
        for (id in ids) {
            val sv = act.findViewById<android.widget.ScrollView>(id)
            if (sv != null && sv.isShown) return sv
        }
        return null
    }

    private fun scrollPageBy(dy: Float) {
        val sv = findPageScrollView() ?: return
        sv.scrollBy(0, dy.toInt())
        if (mode == MODE_SCAN) updateCandidateAtReticle()
        else { refreshHighlight(); scopeView.invalidate() }
    }

    private fun updateCandidateAtReticle() {
        val loc = IntArray(2)
        scopeView.getLocationInWindow(loc)
        val rx = (loc[0] + cx).toInt()
        val ry = (loc[1] + cy).toInt()
        val c = findCandidate(rx, ry)
        if (c !== candidate) {
            candidate = c
            updateHint()
        }
        refreshHighlight()
        scopeView.invalidate()
    }

    // -------------------------------------------------------------- 触摸

    private fun onScopeTouch(ev: MotionEvent): Boolean {
        when (mode) {
            MODE_SCAN -> when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastTouchY = ev.y
                    touchDownY = ev.y
                    touchMoved = false
                    val hitR = 44f * act.resources.displayMetrics.density
                    val dx = ev.x - cx
                    val dy = ev.y - cy
                    touchMode = if (dx * dx + dy * dy <= hitR * hitR) 1 else 2
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (touchMode == 1) {
                        cx = ev.x.coerceIn(0f, scopeView.width.toFloat())
                        cy = ev.y.coerceIn(0f, scopeView.height.toFloat())
                        updateCandidateAtReticle()
                    } else {
                        if (kotlin.math.abs(ev.y - touchDownY) > touchSlop) touchMoved = true
                        val dy = lastTouchY - ev.y
                        if (dy != 0f) {
                            scrollPageBy(dy)
                            lastTouchY = ev.y
                        }
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    if (touchMode == 2 && !touchMoved) {
                        cx = ev.x.coerceIn(0f, scopeView.width.toFloat())
                        cy = ev.y.coerceIn(0f, scopeView.height.toFloat())
                        updateCandidateAtReticle()
                    }
                    touchMode = 0
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    touchMode = 0
                    return true
                }
            }

            MODE_LOCKED -> when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastTouchY = ev.y
                    touchDownY = ev.y
                    touchMoved = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (kotlin.math.abs(ev.y - touchDownY) > touchSlop) touchMoved = true
                    val dy = lastTouchY - ev.y
                    if (dy != 0f) {
                        scrollPageBy(dy)
                        lastTouchY = ev.y
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> return true
            }

            MODE_DRAG -> when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragDownRawX = ev.rawX
                    dragDownRawY = ev.rawY
                    val bid = dragBoundId
                    if (bid != null) {
                        dragStartDx = K5Calib.dx(act, bid)
                        dragStartDy = K5Calib.dy(act, bid)
                    } else {
                        val key = dragKey
                        if (key != null) {
                            dragStartDx = FreeUiEdit.dx(act, key)
                            dragStartDy = FreeUiEdit.dy(act, key)
                        }
                    }
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val t = target ?: return true
                    val scale = t.resources.displayMetrics.widthPixels / 1373f
                    val ddx = ((ev.rawX - dragDownRawX) / scale).roundToInt()
                    val ddy = ((ev.rawY - dragDownRawY) / scale).roundToInt()
                    applyDragDelta(dragStartDx + ddx, dragStartDy + ddy)
                    refreshHighlight()
                    scopeView.invalidate()
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> return true
            }
            else -> return true
        }
        return false
    }

    private inner class ScopeView(ctx: Context) : View(ctx) {
        private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = 0x99000000.toInt()
        }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = 0xFFF2E9DD.toInt()
        }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFE2C186.toInt()
        }
        private val hiFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0x22E2C186
        }
        private val hiStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = 0xFFE2C186.toInt()
        }

        override fun onDraw(canvas: Canvas) {
            val d = resources.displayMetrics.density
            val w = width.toFloat()
            val h = height.toFloat()

            // 不铺暗色遮罩：页面保持真实亮度，所见即所得
            if (hiValid) {
                val r = hi
                if (r.width() > 0 && r.height() > 0) {
                    hiFill.alpha = 0x2A
                    canvas.drawRoundRect(r, 8f * d, 8f * d, hiFill)
                    hiStroke.strokeWidth = 2.2f * d
                    canvas.drawRoundRect(r, 8f * d, 8f * d, hiStroke)
                }
            }

            val R = 30f * d
            if (cx <= 0f && cy <= 0f) return
            // 暗底描边让准星在浅色/深色页面上都可见
            shadow.strokeWidth = 5f * d
            canvas.drawCircle(cx, cy, R, shadow)
            ringPaint.strokeWidth = 2f * d
            canvas.drawCircle(cx, cy, R, ringPaint)
            shadow.strokeWidth = 3.4f * d
            val gap = 5f * d
            val lines = floatArrayOf(
                cx - R - gap, cy, 0f, cy,
                cx + R + gap, cy, w, cy,
                cx, cy - R - gap, cx, 0f,
                cx, cy + R + gap, cx, h
            )
            canvas.drawLines(lines, shadow)
            ringPaint.strokeWidth = 1.3f * d
            canvas.drawLines(lines, ringPaint)
            canvas.drawCircle(cx, cy, 2.2f * d, dotPaint)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean = onScopeTouch(event)
    }
}
