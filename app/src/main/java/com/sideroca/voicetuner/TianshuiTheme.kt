package com.sideroca.voicetuner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import kotlin.math.min

/**
 * 天水碧 · 水墨玻璃独立主题（宋代天水碧配色）。
 * 与 K5 皮革一样不进 64 套，但走浅色玻璃路线：
 *  - 背景：K23 整页水墨底图（已擦除烘焙文字）；
 *  - 面板/按钮：AI 玻璃纹理平铺 + Canvas 画圆角/描边/顶部高光，随控件实际尺寸伸缩。
 */
object TianshuiTheme {
    const val ID = "tianshui"

    const val BG = 0xFFDCECEF.toInt()
    const val CARD = 0xFFF7FCFC.toInt()
    const val CARD2 = 0xFFEAF6F7.toInt()
    const val LINE = 0xFF9FBFBF.toInt()
    const val ROW = 0xFFF1FAFA.toInt()
    const val TXT = 0xFF33454F.toInt()
    const val DIM = 0xFF5E7585.toInt()
    const val HINT = 0xFF8CA5AE.toInt()
    const val ACC = 0xFF5AA4AE.toInt()
    const val ACC2 = 0xFF86CBD5.toInt()
    const val GEN = 0xFF86CBD5.toInt()
    const val SEL = 0xFF4E9BA5.toInt()
    const val BALL = 0xFFB4DFE4.toInt()

    val PAL: Pal = Pal(
        ID, "天水碧 · 水墨玻璃", "art", false,
        BG, CARD, ACC, TXT, DIM,
        0xFFF7FCFC.toInt(), TXT, DIM,
        ACC2, TXT, LINE,
        16, 12, 0, true
    )

    fun colors(pct: Int): Skin.Colors = Skin.Colors(
        bg = BG, card = CARD, card2 = CARD2, line = LINE, row = ROW,
        txt = TXT, dim = DIM, hint = HINT, acc = ACC, acc2 = ACC2,
        light = true, cardAlphaPct = pct, isOriginal = false,
        gen = GEN, sel = SEL, ball = BALL, spark = ACC, sparkBg = 0,
        art = ID
    )

    fun isActive(ctx: Context): Boolean = Store(ctx).themeId == ID

    enum class Style { BG, CARD, ROW, INPUT, BTN, CHIP, PRIMARY }

    fun fromRole(
        ctx: Context, roleRes: Int, selected: Boolean, cardAlphaPct: Int
    ): Drawable? {
        val style = when (roleRes) {
            R.drawable.bg_card -> Style.CARD
            R.drawable.bg_row -> Style.ROW
            R.drawable.bg_input -> Style.INPUT
            R.drawable.bg_btn -> Style.BTN
            R.drawable.bg_chip -> Style.CHIP
            R.drawable.bg_btn_primary -> Style.PRIMARY
            else -> return null
        }
        val radius = when (style) {
            Style.CARD -> 16f
            Style.ROW -> 12f
            Style.INPUT -> 14f
            Style.BTN -> 13f
            Style.CHIP -> 100f
            Style.PRIMARY -> 14f
            Style.BG -> 0f
        }
        return TianshuiSliceDrawable(ctx, style, selected, cardAlphaPct, roleRes)
    }

    /** shapeDp 分流：只接管属于天水碧语义色的填充，调色板色块保持原色 */
    fun shapeFromColors(
        ctx: Context, fill: Int, stroke: Int?, radiusDp: Float,
        alphaPct: Int, strokeDp: Float, selected: Boolean = false
    ): Drawable? {
        if (Store(ctx).themeId != ID) return null
        val base = fill and 0x00FFFFFF
        val c = colors(100)
        val palette = intArrayOf(c.bg, c.card, c.card2, c.line, c.row, c.acc, c.acc2, c.sel, c.gen)
        if (palette.none { (it and 0x00FFFFFF) == base }) return null
        if (alphaPct <= 0) return null
        // 只把 sel 填充视为选中；普通的 accent 半透明玻璃按钮不能误判成选中
        val selFill = base == (c.sel and 0x00FFFFFF)
        val isSel = selected || selFill
        val style = when {
            radiusDp >= 60f -> Style.CHIP
            radiusDp >= 13f -> Style.CARD
            base == (c.gen and 0x00FFFFFF) && radiusDp >= 10f -> Style.PRIMARY
            else -> Style.BTN
        }
        return TianshuiSliceDrawable(ctx, style, isSel, alphaPct, 0)
    }

    fun dialogPanel(ctx: Context, c: Skin.Colors): Drawable {
        val d = ctx.resources.displayMetrics.density
        val panel = TianshuiSliceDrawable(ctx, Style.CARD, false, 100, 0)
        return InsetDrawable(panel, (24 * d).toInt(), (20 * d).toInt(), (24 * d).toInt(), (20 * d).toInt())
    }

    /** 整页背景：K23 无字底图 + 下方独立的记录页水墨背景（只铺一次，不循环） */
    fun pageBgDrawable(ctx: Context): Drawable = TianshuiPageBgDrawable(ctx)

    /** 可随内容滚动的 K23 UI 透明层（玻璃面板/按钮/胶囊；不含水墨背景） */
    fun uiOverlayDrawable(ctx: Context): Drawable = TianshuiUiOverlayDrawable(ctx)

    /** 设置页固定壁纸（取参考图合成的水墨纸底，居中裁满，不循环） */
    fun settingsBgDrawable(ctx: Context): Drawable = TianshuiSettingsBgDrawable(ctx)
}

/** 天水碧首页固定壁纸：只用 K23 这一张，铺在视口里不随内容滚动、不接第二张图 */
class TianshuiPageBgDrawable(context: Context) : Drawable() {
    private val bmp: Bitmap? = LeatherTheme.tile(context.resources, R.drawable.ts_pure_bg)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bgPaint = Paint().apply { color = TianshuiTheme.BG }
    private val src = android.graphics.Rect()
    private val dst = android.graphics.RectF()

    override fun draw(canvas: Canvas) {
        val b = bounds
        canvas.drawRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), bgPaint)
        val bm = bmp ?: return
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        // cover：铺满视口（K23 近似屏幕比例），多余部分上下裁掉一点
        val scale = maxOf(w / bm.width, h / bm.height)
        val sw = (w / scale).toInt().coerceAtMost(bm.width)
        val sh = (h / scale).toInt().coerceAtMost(bm.height)
        val sx = ((bm.width - sw) / 2)
        val sy = 0
        src.set(sx, sy, sx + sw, sy + sh)
        dst.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        canvas.drawBitmap(bm, src, dst, paint)
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

class TianshuiGlassDrawable(
    context: Context,
    private val style: TianshuiTheme.Style,
    radiusDp: Float,
    fillAlphaPct: Int = 100,
    private var selected: Boolean = false,
    override val srcRole: Int = 0
) : Drawable(), K5Drawable {

    private val density = context.resources.displayMetrics.density
    private val radiusPx = radiusDp * density
    private val alphaPct = fillAlphaPct.coerceIn(0, 100)
    private val rect = RectF()
    private val path = Path()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val texPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private var gradH = -1f
    private var alphaMul = 255

    init {
        val bmp = LeatherTheme.tile(context.resources, R.drawable.ts_glass_tile)
        if (bmp != null) {
            val sh = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            val sc = (density / 3.494f).coerceIn(0.3f, 2.5f)
            sh.setLocalMatrix(Matrix().apply { setScale(sc, sc) })
            texPaint.shader = sh
        }
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        if (w <= 0f || h <= 0f) return
        val inset = 0.6f * density
        rect.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset)
        val rad = min(radiusPx, min(w, h) / 2f)
        path.reset()
        path.addRoundRect(rect, rad, rad, Path.Direction.CW)
        val a = (alphaPct * 255 / 100f * (alphaMul / 255f)).toInt().coerceIn(0, 255)

        canvas.save()
        canvas.clipPath(path)

        when (style) {
            TianshuiTheme.Style.PRIMARY -> {
                fillPaint.shader = LinearGradient(
                    rect.left, rect.top, rect.left, rect.bottom,
                    intArrayOf(0xFFA5DFE3.toInt(), 0xFF6FB5BE.toInt(), 0xFF559EA9.toInt()),
                    floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
                )
                fillPaint.alpha = a
                canvas.drawRect(rect, fillPaint)
                texPaint.alpha = (a * 0.35f).toInt()
                canvas.drawRect(rect, texPaint)
            }
            TianshuiTheme.Style.CHIP -> {
                if (selected) {
                    fillPaint.shader = LinearGradient(
                        rect.left, rect.top, rect.left, rect.bottom,
                        intArrayOf(0xFF86CBD5.toInt(), 0xFF5AA4AE.toInt()),
                        null, Shader.TileMode.CLAMP
                    )
                    fillPaint.alpha = a
                    canvas.drawRect(rect, fillPaint)
                    texPaint.alpha = (a * 0.3f).toInt()
                    canvas.drawRect(rect, texPaint)
                } else {
                    fillPaint.shader = null
                    fillPaint.color = 0xFFEFF9F9.toInt()
                    fillPaint.alpha = (a * 0.78f).toInt()
                    canvas.drawRect(rect, fillPaint)
                    texPaint.alpha = (a * 0.45f).toInt()
                    canvas.drawRect(rect, texPaint)
                }
            }
            TianshuiTheme.Style.BTN -> {
                fillPaint.shader = null
                fillPaint.color = if (selected) 0xFF63ADB6.toInt() else 0xFFE9F5F5.toInt()
                fillPaint.alpha = if (selected) a else (a * 0.82f).toInt()
                canvas.drawRect(rect, fillPaint)
                texPaint.alpha = (a * 0.46f).toInt()
                canvas.drawRect(rect, texPaint)
            }
            TianshuiTheme.Style.INPUT -> {
                fillPaint.shader = null
                fillPaint.color = 0xFFF4FBFB.toInt()
                fillPaint.alpha = (a * 0.9f).toInt()
                canvas.drawRect(rect, fillPaint)
                texPaint.alpha = (a * 0.5f).toInt()
                canvas.drawRect(rect, texPaint)
            }
            else -> { // CARD / ROW / BG
                fillPaint.shader = null
                fillPaint.color = if (style == TianshuiTheme.Style.ROW) 0xFFF0FAFA.toInt() else 0xFFF7FCFC.toInt()
                fillPaint.alpha = (a * 0.9f).toInt()
                canvas.drawRect(rect, fillPaint)
                texPaint.alpha = (a * 0.52f).toInt()
                canvas.drawRect(rect, texPaint)
            }
        }

        // 顶部内高光（只在顶部一段，避免拉伸时出现横纹）
        if (gradH != h) {
            gradH = h
            highlightPaint.shader = LinearGradient(
                0f, rect.top, 0f, rect.top + h * 0.42f,
                intArrayOf(0x55FFFFFF, 0x00FFFFFF), null, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(rect, highlightPaint)
        canvas.restore()

        // 描边
        val selectedStroke = selected || style == TianshuiTheme.Style.PRIMARY
        strokePaint.color = if (selectedStroke) 0xCCFFFFFF.toInt() else 0x99FFFFFF.toInt()
        strokePaint.strokeWidth = if (selectedStroke) 2.0f * density else 1.2f * density
        canvas.drawPath(path, strokePaint)
        strokePaint.color = if (selected) 0xFF5AA4AE.toInt() else 0x669FBFBF.toInt()
        strokePaint.strokeWidth = if (selected) 2.2f * density else 0.9f * density
        canvas.drawPath(path, strokePaint)
    }

    override fun setAlpha(alpha: Int) { alphaMul = alpha.coerceIn(0, 255); invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}


/** 拿参考图里真实裁出来的玻璃按钮/输入框/卡片做九宫格拉伸（不再用代码画渐变玻璃） */
class TianshuiSliceDrawable(
    context: Context,
    private val style: TianshuiTheme.Style,
    private val selected: Boolean,
    fillAlphaPct: Int = 100,
    override val srcRole: Int = 0,
    resOverride: Int = 0
) : Drawable(), K5Drawable {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bmp: Bitmap?
    private val caps: FloatArray // l,t,r,b in src px
    private var alphaMul = fillAlphaPct.coerceIn(0, 100) * 255 / 100

    init {
        val resId: Int
        val c: FloatArray
        when (style) {
            TianshuiTheme.Style.PRIMARY -> { resId = R.drawable.ts_btn_primary; c = floatArrayOf(72f, 36f, 72f, 36f) }
            TianshuiTheme.Style.INPUT, TianshuiTheme.Style.CARD, TianshuiTheme.Style.ROW, TianshuiTheme.Style.BG ->
                { resId = R.drawable.ts_input; c = floatArrayOf(64f, 42f, 64f, 42f) }
            TianshuiTheme.Style.BTN, TianshuiTheme.Style.CHIP -> {
                if (selected) { resId = R.drawable.ts_btn_primary; c = floatArrayOf(72f, 36f, 72f, 36f) }
                else { resId = R.drawable.ts_btn_small; c = floatArrayOf(52f, 38f, 52f, 38f) }
            }
        }
        bmp = LeatherTheme.tile(context.resources, if (resOverride != 0) resOverride else resId)
        caps = c
    }

    override fun draw(canvas: Canvas) {
        val bm = bmp ?: return
        val b = bounds
        val w = b.width(); val h = b.height()
        if (w <= 0 || h <= 0) return
        val sw = bm.width.toFloat(); val sh = bm.height.toFloat()
        val cl = caps[0].coerceAtMost(sw * 0.45f)
        val ct = caps[1].coerceAtMost(sh * 0.45f)
        val cr = caps[2].coerceAtMost(sw * 0.45f)
        val cb = caps[3].coerceAtMost(sh * 0.45f)
        // 目标端九宫格按比例缩放到边界内，避免小控件时四角重叠
        val scaleCap = minOf(1f, w / (cl + cr), h / (ct + cb))
        val dl = cl * scaleCap; val dr = cr * scaleCap
        val dt = ct * scaleCap; val db = cb * scaleCap
        val xsSrc = floatArrayOf(0f, cl, sw - cr, sw)
        val ysSrc = floatArrayOf(0f, ct, sh - cb, sh)
        val xsDst = floatArrayOf(b.left.toFloat(), b.left + dl, b.right - dr, b.right.toFloat())
        val ysDst = floatArrayOf(b.top.toFloat(), b.top + dt, b.bottom - db, b.bottom.toFloat())
        paint.alpha = alphaMul
        val src = android.graphics.Rect()
        val dst = android.graphics.RectF()
        for (iy in 0..2) for (ix in 0..2) {
            val l = xsSrc[ix].toInt(); val r = xsSrc[ix + 1].toInt()
            val t = ysSrc[iy].toInt(); val bt = ysSrc[iy + 1].toInt()
            if (r <= l || bt <= t) continue
            src.set(l, t, r, bt)
            dst.set(xsDst[ix], ysDst[iy], xsDst[ix + 1], ysDst[iy + 1])
            if (dst.width() <= 0 || dst.height() <= 0) continue
            canvas.drawBitmap(bm, src, dst, paint)
        }
    }

    override fun setAlpha(alpha: Int) { alphaMul = alpha.coerceIn(0, 255); invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}


class TianshuiSettingsBgDrawable(context: Context) : Drawable() {
    private val bmp: Bitmap? = LeatherTheme.tile(context.resources, R.drawable.ts_records_bg)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val src = android.graphics.Rect()
    private val dst = android.graphics.RectF()

    override fun draw(canvas: Canvas) {
        val b = bounds
        val bm = bmp ?: return
        val bw = b.width().toFloat(); val bh = b.height().toFloat()
        if (bw <= 0 || bh <= 0) return
        // center-crop 填满
        val scale = maxOf(bw / bm.width, bh / bm.height)
        val cw = (bw / scale).toInt().coerceAtMost(bm.width)
        val ch = (bh / scale).toInt().coerceAtMost(bm.height)
        val sx = (bm.width - cw) / 2; val sy = (bm.height - ch) / 2
        src.set(sx, sy, sx + cw, sy + ch)
        dst.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
        canvas.drawBitmap(bm, src, dst, paint)
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}


class TianshuiUiOverlayDrawable(context: Context) : Drawable() {
    private val bmp: Bitmap? = LeatherTheme.tile(context.resources, R.drawable.ts_ui_overlay)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val src = android.graphics.Rect()
    private val dst = android.graphics.RectF()

    override fun draw(canvas: Canvas) {
        val b = bounds
        val bm = bmp ?: return
        val w = b.width().toFloat()
        if (w <= 0f) return
        val scale = w / bm.width
        src.set(0, 0, bm.width, bm.height)
        dst.set(b.left.toFloat(), b.top.toFloat(), b.left + w, b.top + bm.height * scale)
        canvas.drawBitmap(bm, src, dst, paint)
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
