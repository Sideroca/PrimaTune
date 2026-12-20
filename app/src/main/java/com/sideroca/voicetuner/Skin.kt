package com.sideroca.voicetuner

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.AutoCompleteTextView
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.abs

/**
 * 换肤引擎 v1：按「角色」重绘视图树，不改布局。
 * 识别：文字按 v0.1 原色常量（E8EEF8 / 8D99AD / 6B7689 / FFFFFF），形状按几何（圆角半径 / 描边）。
 * 重绘保持几何不变 → 可重复执行；角色缓存于**内部表**（`setRole` 显式登记），第二次起按缓存上色。
 */
object Skin {

    class Colors(
        val bg: Int, val card: Int, val card2: Int, val line: Int, val row: Int,
        val txt: Int, val dim: Int, val hint: Int, val acc: Int, val acc2: Int,
        val light: Boolean, val cardAlphaPct: Int, val isOriginal: Boolean,
        // ⑭ 色彩派生：主行动按钮（bg_btn_primary 角色）用的"提亮提纯"实色；其余派生量见下
        val gen: Int = acc,
        /** "选取色"：选取类控件（芯片/页签）的选中填充。
         *  依据伊顿面积比——**大面积宜降彩度**，故取"中间调"：色相不动、彩度夹在 0.55~0.92、明度 0.44。
         *  只对《规范》⑭ 列入的 26 套浅色传统色生效；其余配色沿用 accent。 */
        val sel: Int = acc,
        val ball: Int = acc, val spark: Int = acc, val sparkBg: Int = 0,
        /** 非空表示该主题带独立材质渲染（目前仅 K5 皮革主题） */
        val art: String? = null
    ) {
        /** 按钮上的文字颜色（亮底自动切深字；K5 皮革主题的按钮是深色底，固定浅字） */
        val onAcc: Int =
            if (art == LeatherTheme.ID) 0xFFF5EEE2.toInt()
            else if (art == TianshuiTheme.ID) 0xFFF8FDFD.toInt()
            else if (0.299f * Color.red(acc) + 0.587f * Color.green(acc) + 0.114f * Color.blue(acc) > 160f) 0xFF11151C.toInt()
            else Color.WHITE

        companion object {
            /** 本机原色（v0.1 深蓝） */
            fun original(cardAlphaPct: Int): Colors = Colors(
                0xFF0E1116.toInt(), 0xFF151A22.toInt(), 0xFF1B2230.toInt(), 0xFF26303F.toInt(), 0xFF171D27.toInt(),
                0xFFE8EEF8.toInt(), 0xFF8D99AD.toInt(), 0xFF6B7689.toInt(),
                0xFF4F8CFF.toInt(), 0xFF7A5CFF.toInt(), false, cardAlphaPct, true
            )

            /** 由一套配色推导本应用的角色色 */
            fun of(p: Pal, cardAlphaPct: Int): Colors {
                val c2 = if (p.panelBg == p.card) mix(p.card, p.text, 0.06f) else p.panelBg
                return Colors(
                    bg = p.bg,
                    card = p.card,
                    card2 = c2,
                    line = if (p.stroke != 0) p.stroke else mix(p.bg, p.text, 0.18f),
                    row = mix(p.card, c2, 0.55f),
                    txt = p.text,
                    dim = p.subText,
                    hint = mix(p.subText, p.bg, 0.5f),
                    acc = p.accent,
                    acc2 = if (p.barBg != 0) p.barBg else mix(p.accent, p.text, 0.25f),
                    light = !p.dark,
                    cardAlphaPct = cardAlphaPct,
                    isOriginal = false,
                    gen = Palettes.derivOf(p.id)?.gen ?: p.accent,
                    sel = selOf(p),
                    ball = Palettes.derivOf(p.id)?.ball ?: p.accent,
                    spark = Palettes.derivOf(p.id)?.spark ?: p.accent,
                    sparkBg = Palettes.derivOf(p.id)?.sparkBg ?: 0
                )
            }

            /** "选取色"＝中间调（色相不动、彩度夹 0.55~0.92、明度 0.44）；仅 26 套浅色传统色启用。 */
            private fun selOf(p: Pal): Int {
                if (Palettes.derivOf(p.id) == null) return p.accent
                val hsl = FloatArray(3)
                androidx.core.graphics.ColorUtils.colorToHSL(p.accent, hsl)
                hsl[1] = hsl[1].coerceIn(0.55f, 0.92f)
                hsl[2] = 0.44f
                return androidx.core.graphics.ColorUtils.HSLToColor(hsl)
            }

            fun mix(a: Int, b: Int, t: Float): Int {
                val k = t.coerceIn(0f, 1f)
                fun ch(x: Int, y: Int): Int = (x * (1 - k) + y * k).toInt().coerceIn(0, 255)
                return Color.rgb(
                    ch(Color.red(a), Color.red(b)),
                    ch(Color.green(a), Color.green(b)),
                    ch(Color.blue(a), Color.blue(b))
                )
            }
        }
    }

    /**
     * 当前生效的角色色。
     * `mainPage`：**卡片浓度主界面 / 设置页各自独立**（用户 2026-10-13）——
     * 默认按"调用方是谁"自动判断（主界面 → 用主界面的值，设置页 → 用设置页的值），
     * 所以**不需要改任何调用点**；需要显式指定时可传第二个参数。
     */
    fun colors(ctx: Context, mainPage: Boolean = ctx is MainActivity): Colors {
        val store = Store(ctx)
        val pct = if (mainPage) store.cardAlphaMain else store.cardAlphaPage
        if (store.themeId == LeatherTheme.ID) return LeatherTheme.colors(pct)
        if (store.themeId == TianshuiTheme.ID) return TianshuiTheme.colors(pct)
        val p = Palettes.byId(store.themeId)
        return if (p == null) Colors.original(pct) else Colors.of(p, pct)
    }

    /** 窗口级：底色 + 系统栏（含状态栏图标明暗） */
    fun applyWindow(a: Activity, c: Colors) {
        if (c.art == LeatherTheme.ID) {
            a.window.setBackgroundDrawable(
                LeatherDrawable(a, LeatherTheme.Style.BG, 0f, 100, false, 0)
            )
            @Suppress("DEPRECATION")
            run {
                a.window.statusBarColor = Color.TRANSPARENT
                a.window.navigationBarColor = LeatherTheme.BG_FALLBACK
            }
            val ic = WindowInsetsControllerCompat(a.window, a.window.decorView)
            ic.isAppearanceLightStatusBars = false
            ic.isAppearanceLightNavigationBars = false
            return
        }
        if (c.art == TianshuiTheme.ID) {
            // 状态栏/导航栏后面也要露出天水碧水墨壁纸（不是纯色）
            a.window.setBackgroundDrawable(TianshuiTheme.pageBgDrawable(a))
            @Suppress("DEPRECATION")
            run {
                a.window.statusBarColor = Color.TRANSPARENT
                a.window.navigationBarColor = Color.TRANSPARENT
            }
            val ic = WindowInsetsControllerCompat(a.window, a.window.decorView)
            ic.isAppearanceLightStatusBars = true
            ic.isAppearanceLightNavigationBars = true
            return
        }
        a.window.setBackgroundDrawable(ColorDrawable(c.bg))
        @Suppress("DEPRECATION")
        run {
            a.window.statusBarColor = c.bg
            a.window.navigationBarColor = c.bg
        }
        val ic = WindowInsetsControllerCompat(a.window, a.window.decorView)
        ic.isAppearanceLightStatusBars = c.light
        ic.isAppearanceLightNavigationBars = c.light
    }

    /** 视图树重绘（幂等） */
    fun apply(root: View, c: Colors) {
        visit(root, c, root.resources.displayMetrics.density)
    }

    /**
     * 角色缓存 —— 把"某控件是什么角色"**显式**记住。
     * 以前借用 `View.tag`（"r:xxx"）存它，会**覆盖**页面代码打的 `bg:keep`
     * → 于是"声明别动"的底色被换肤误伤。现在独立缓存；`tag` 只留给页面代码用。
     */
    private val roleCache = java.util.WeakHashMap<View, String>()

    /** 显式声明某控件的主题角色（页面代码用；替代原来的 `tag = "r:xxx"`）。 */
    fun setRole(v: View, role: String) { roleCache[v] = role }

    // v0.1 原色常量（用于角色识别）
    private val T_TXT = 0xFFE8EEF8.toInt()
    private val T_DIM = 0xFF8D99AD.toInt()
    private val T_HINT = 0xFF6B7689.toInt()
    private val T_WHITE = 0xFFFFFFFF.toInt()

    private fun visit(v: View, c: Colors, d: Float) {
        // 跳过整棵自管配色的子树（例如首页固定白底的参数浮卡：内部颜色由页面自己刷）
        if (v.tag == "skin:skip") return
        // 水波（点按特效）颜色跟主题：TapFx 装的时候写死了当时的 accent → 每次换肤重装一遍
        if (v.foreground is android.graphics.drawable.RippleDrawable) TapFx.retintRipple(v, c.acc)
        if (v is Themed) {
            // 自建控件：**显式**上色（实现 Themed 的控件自己决定怎么用这套色），跳过下面的"猜角色"
            v.applyTheme(c)
            if (v is ViewGroup) {
                var i = 0
                while (i < v.childCount) { visit(v.getChildAt(i), c, d); i++ }
            }
            return
        }
        when (v) {
            is SeekBar -> {
                v.progressTintList = ColorStateList.valueOf(c.acc)
                v.progressBackgroundTintList = ColorStateList.valueOf(c.line)
                // 自绘实心圆滑块：默认 thumb 在部分 ROM/新系统上会渲染成中空环
                val dd = v.resources.displayMetrics.density
                v.thumb = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(c.ball)      // ⑭：球＝同色相明度 +12（未列入的配色 = accent）
                    // 尺寸比默认小 15%（16dp → 13.6dp）
                    setSize((13.6f * dd).toInt(), (13.6f * dd).toInt())
                }
                v.thumbTintList = null
            }
            is EditText -> {
                textRole(v)?.let { paintText(v, it, c) }
                v.setHintTextColor(c.hint)
            }
            is TextView -> {
                textRole(v)?.let { paintText(v, it, c) }
                if (v.hint != null) v.setHintTextColor(c.hint)
            }
        }
        if (v is CompoundButton) v.buttonTintList = ColorStateList.valueOf(c.acc)
        repaintBg(v, c, d)
        // 下拉浮层底色：**在换肤遍历里统一刷**（2026-10-15 根因修复）
        //   主题的 popupBackground 来自 Theme.AppCompat 的暗色变体 → 没手动刷底的
        //   下拉/浮层一律深灰（"黑卡"）。以前是哪个 view 报了就补哪个（治标），
        //   下次新增 AutoCompleteTextView/Spinner 必复发 → 改在这里一次性覆盖。
        when (v) {
            is AutoCompleteTextView ->
                v.setDropDownBackgroundDrawable(shapeDp(v.context, c.card, c.line, 12f, 100, 1f))
            is Spinner ->
                v.setPopupBackgroundDrawable(shapeDp(v.context, c.card, c.line, 12f, 100, 1f))
        }
        if (v is ViewGroup) {
            var i = 0
            while (i < v.childCount) {
                visit(v.getChildAt(i), c, d)
                i++
            }
        }
    }

    private fun textRole(v: TextView): String? {
        roleCache[v]?.let { return it }
        val r = when (v.currentTextColor) {
            T_TXT -> "txt"
            T_DIM -> "dim"
            T_HINT -> "hint"
            T_WHITE -> "white"
            else -> null
        }
        if (r != null) roleCache[v] = r
        return r
    }

    private fun paintText(v: TextView, role: String, c: Colors) {
        when (role) {
            "txt" -> v.setTextColor(c.txt)
            "dim" -> v.setTextColor(c.dim)
            "hint" -> v.setTextColor(c.hint)
            "white" -> v.setTextColor(c.onAcc)
        }
    }

    private val BG_RES = intArrayOf(
        R.drawable.bg_card, R.drawable.bg_input, R.drawable.bg_btn,
        R.drawable.bg_chip, R.drawable.bg_row, R.drawable.bg_btn_primary
    )

    private fun repaintBg(v: View, c: Colors, d: Float) {
        // 自绘/自带底色的按钮：打 tag「bg:keep」让换肤别碰它（文本仍按角色着色）
        val leather = v.background as? K5Drawable
        if (v.tag == "bg:keep" && leather == null) return
        var role = 0
        if (leather != null) {
            role = leather.srcRole
        } else {
            val gd = v.background as? GradientDrawable ?: return
            // 按「圆角半径」识别角色（不依赖渐变方向——纯色形状的渐变方向字段也可能非空）
            val r = gd.cornerRadius
            when {
                near(r, 12f * d) -> role = R.drawable.bg_btn_primary
                near(r, 14f * d) -> role = R.drawable.bg_card
                near(r, 100f * d) -> role = R.drawable.bg_chip
                near(r, 10f * d) -> role = if (roleCache[v] == "row") R.drawable.bg_row else R.drawable.bg_btn
            }
            if (role == 0) role = matchByConstantState(v, gd)
        }
        if (role == 0) return
        if (c.art == LeatherTheme.ID || c.art == TianshuiTheme.ID) {
            val art = if (c.art == LeatherTheme.ID)
                LeatherTheme.fromRole(v.context, role, v.isSelected, c.cardAlphaPct)
            else
                TianshuiTheme.fromRole(v.context, role, v.isSelected, c.cardAlphaPct)
            if (art != null) {
                v.background = art
                return
            }
        }
        val sel = v.isSelected
        when (role) {
            R.drawable.bg_btn_primary -> v.background =
                // ⑭：主行动按钮统一用"提亮提纯"的派生色（raw accent 只在未列入的配色 / 本机原色时用）
                if (c.isOriginal) grad(c.acc, c.acc2, 12f * d) else shape(c.gen, null, 12f * d, 100, 0f)
            R.drawable.bg_card -> v.background = cardShape(c.card, c.line, 14f * d, c.cardAlphaPct, d)
            R.drawable.bg_chip -> if (!sel) v.background = shape(c.card2, c.line, 100f * d, 100, d)
            R.drawable.bg_row -> v.background = cardShape(c.row, null, 10f * d, c.cardAlphaPct, 0f)
            R.drawable.bg_input, R.drawable.bg_btn ->
                v.background = shape(c.card2, if (sel) c.acc else c.line, 10f * d, 100, if (sel) 3f else d)
        }
    }

    /**
     * 备用识别：与同资源新加载的 drawable 比对 ConstantState。
     *
     * ⚠️ 2026-10-17 提速：原来是**每次调用都现加载 6 个 drawable** 再逐个比 ——
     * 记录页 25 张卡、每卡十几个视图，一次换肤就是上百次 XML inflate，白吃一两百毫秒。
     * 现在**每个 Context 只建一次**「ConstantState → 资源 id」表，之后纯查表。
     */
    private val bgStateCache =
        java.util.WeakHashMap<Context, HashMap<android.graphics.drawable.Drawable.ConstantState, Int>>()

    private fun matchByConstantState(v: View, gd: GradientDrawable): Int {
        val cs = gd.constantState ?: return 0
        val map = bgStateCache.getOrPut(v.context) {
            val m = HashMap<android.graphics.drawable.Drawable.ConstantState, Int>()
            for (id in BG_RES) {
                androidx.core.content.ContextCompat.getDrawable(v.context, id)
                    ?.constantState?.let { m[it] = id }
            }
            m
        }
        return map[cs] ?: 0
    }

    private fun near(a: Float, b: Float): Boolean = a > 0f && abs(a - b) <= 2.5f

    /** 供页面代码复用的形状（radiusDp / strokeDp 以 dp 计） */
    fun shapeDp(ctx: Context, fill: Int, stroke: Int?, radiusDp: Float, alphaPct: Int = 100, strokeDp: Float = 1f): Drawable {
        LeatherTheme.shapeFromColors(ctx, fill, stroke, radiusDp, alphaPct, strokeDp)?.let { return it }
        TianshuiTheme.shapeFromColors(ctx, fill, stroke, radiusDp, alphaPct, strokeDp)?.let { return it }
        val d = ctx.resources.displayMetrics.density
        return shape(fill, stroke, radiusDp * d, alphaPct, strokeDp * d)
    }

    /** 卡片式填充（**只让填充随浓度变淡、描边保持**）—— 供页面代码复用（例：主页「生成」按钮跟「卡片浓度」） */
    fun cardFillDp(ctx: Context, fill: Int, stroke: Int?, radiusDp: Float, alphaPct: Int, strokeDp: Float): Drawable {
        LeatherTheme.shapeFromColors(ctx, fill, stroke, radiusDp, alphaPct, strokeDp)?.let { return it }
        TianshuiTheme.shapeFromColors(ctx, fill, stroke, radiusDp, alphaPct, strokeDp)?.let { return it }
        val d = ctx.resources.displayMetrics.density
        return cardShape(fill, stroke, radiusDp * d, alphaPct, strokeDp * d)
    }

    /** 弹窗面板：卡片色圆角底板 + 轻描边，四周留外距（窗口内容按同样边距内缩） */
    fun dialogPanel(ctx: Context, c: Colors): Drawable {
        if (c.art == LeatherTheme.ID) return LeatherTheme.dialogPanel(ctx, c)
        if (c.art == TianshuiTheme.ID) return TianshuiTheme.dialogPanel(ctx, c)
        val d = ctx.resources.displayMetrics.density
        val panel = shape(c.card, c.line, 18f * d, 100, d)
        return InsetDrawable(panel, (24 * d).toInt(), (20 * d).toInt(), (24 * d).toInt(), (20 * d).toInt())
    }

    /**
     * **卡片**底：浓度只作用在**填充**上，**描边保持不透明**
     * —— 《夕汀前端规范》B15「卡片浓度 0–100…**0% = 只剩描边**」。
     * （旧实现用 `shape(...)` 的整体 alpha，连描边一起淡掉 → 0% 时卡片整个消失，与规范不符。）
     */
    private fun cardShape(fill: Int, stroke: Int?, radiusPx: Float, alphaPct: Int, strokePx: Float): GradientDrawable {
        val a = (alphaPct.coerceIn(0, 100) * 255 / 100)
        val g = GradientDrawable()
        g.setColor((fill and 0x00FFFFFF) or (a shl 24))
        g.cornerRadius = radiusPx
        if (stroke != null) g.setStroke(strokePx.toInt().coerceAtLeast(2), stroke)
        return g
    }

    fun shape(fill: Int, stroke: Int?, radiusPx: Float, alphaPct: Int, strokePx: Float): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(fill)
        g.cornerRadius = radiusPx
        if (stroke != null) g.setStroke(strokePx.toInt().coerceAtLeast(2), stroke)
        if (alphaPct < 100) g.alpha = (alphaPct * 255 / 100).coerceIn(0, 255)
        return g
    }

    fun grad(a: Int, b: Int, radiusPx: Float): GradientDrawable {
        val g = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(a, b))
        g.cornerRadius = radiusPx
        return g
    }
}


/**
 * 自建控件实现它 → 换肤时由 [Skin] 直接调用（**显式上色**，替代"猜角色"）。
 * 约定：`applyTheme` 只负责上色，不改布局；内部子控件若需特殊上色也在这里处理。
 * （以后凡是"代码建的控件"，都应实现它，而不是靠打 tag 让 Skin 猜。）
 */
interface Themed {
    fun applyTheme(c: Skin.Colors)
}
