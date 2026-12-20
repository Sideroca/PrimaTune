package com.sideroca.voicetuner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.content.res.Resources
import kotlin.math.min

/**
 * K5 · 皮革独立主题（不混入 64 套配色）。
 *
 * 思路：App 的真实布局/文字位置完全不动，K5 图只提供皮革纹理；
 * 圆角、压边、缝线、高光、阴影用 Canvas 按控件实际尺寸绘制，
 * 所以任何尺寸/任何系统字号下都不会出现“对不上 AI 图坐标”的问题。
 */
object LeatherTheme {
    const val ID = "k5"
    const val BG_FALLBACK = 0xFF8F827A.toInt()
    const val TXT = 0xFFF2E9DD.toInt()
    const val DIM = 0xFFCFC0AF.toInt()
    const val HINT = 0xFF9C8E80.toInt()
    const val ACC = 0xFFE2C186.toInt()
    const val ACC2 = 0xFFC59C64.toInt()
    const val CARD = 0xFF322D30.toInt()
    const val CARD2 = 0xFF2B272A.toInt()
    const val ROW = 0xFF2E2A2D.toInt()
    const val LINE = 0xFF7A6D62.toInt()
    const val PANEL = 0xFF2B2829.toInt()

    /** 主题页里展示用的色板（不进入 Palettes.all 的 64 套） */
    val PAL: Pal = Pal(
        "k5", "K5 · 皮革", "art", true,
        0xFF948684.toInt(), 0xFF322D30.toInt(), 0xFFE2C186.toInt(),
        0xFFF2E9DD.toInt(), 0xFFCFC0AF.toInt(),
        0xFF2B2829.toInt(), 0xFFF2E9DD.toInt(), 0xFFCFC0AF.toInt(),
        0xFFE2C186.toInt(), 0xFF2B2829.toInt(), 0xFF7A6D62.toInt(),
        16, 12, 4, false
    )

    fun colors(pct: Int): Skin.Colors = Skin.Colors(
        bg = PANEL, card = CARD, card2 = CARD2, line = LINE, row = ROW,
        txt = TXT, dim = DIM, hint = HINT, acc = ACC, acc2 = ACC2,
        light = false, cardAlphaPct = pct, isOriginal = false,
        gen = 0xFFD8B27A.toInt(), sel = 0xFFD8B27A.toInt(),
        ball = ACC, spark = 0xFFEBCF97.toInt(), sparkBg = 0,
        art = ID
    )

    fun isActive(ctx: Context): Boolean = Store(ctx).themeId == ID

    enum class Style { BG, CARD, ROW, INPUT, BTN, CHIP, PRIMARY }

    private val tileCache = HashMap<Int, Bitmap>()

    @Synchronized
    fun tile(res: Resources, resId: Int): Bitmap? {
        tileCache[resId]?.let { if (!it.isRecycled) return it }
        val bmp = try {
            BitmapFactory.decodeResource(res, resId, BitmapFactory.Options().apply { inScaled = false })
        } catch (_: Throwable) { null }
        if (bmp != null) tileCache[resId] = bmp
        return bmp
    }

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
        val alpha = if (style == Style.CARD || style == Style.ROW) cardAlphaPct else 100
        return LeatherDrawable(ctx, style, radius, alpha, selected, roleRes)
    }

    /** shapeDp 的 K5 分流：只接管颜色属于本主题语义色的形状，调色板色块等保持原色块。 */
    fun shapeFromColors(
        ctx: Context, fill: Int, stroke: Int?, radiusDp: Float,
        alphaPct: Int, strokeDp: Float, selected: Boolean = false
    ): Drawable? {
        val store = Store(ctx)
        if (store.themeId != ID) return null
        val base = fill and 0x00FFFFFF
        val c = colors(if (ctx is MainActivity) store.cardAlphaMain else store.cardAlphaPage)
        val palette = intArrayOf(c.bg, c.card, c.card2, c.line, c.row, c.acc, c.acc2, c.sel)
        if (palette.none { (it and 0x00FFFFFF) == base }) return null
        if (alphaPct <= 0) return null
        val selFill = base == (c.sel and 0x00FFFFFF)
        // 选中态统一识别：fill 用 sel 色，或 stroke 用了 accent / acc2 / sel（各页面选中控件常用写法）
        val strokeBase = stroke?.let { it and 0x00FFFFFF }
        val selStroke = strokeBase != null && (
            strokeBase == (c.acc and 0x00FFFFFF) ||
            strokeBase == (c.acc2 and 0x00FFFFFF) ||
            strokeBase == (c.sel and 0x00FFFFFF)
        )
        val isSel = selected || selFill || selStroke
        return when {
            radiusDp >= 60f ->
                LeatherDrawable(ctx, Style.CHIP, 100f, alphaPct, isSel, R.drawable.bg_chip)
            radiusDp >= 13f ->
                LeatherDrawable(ctx, Style.CARD, radiusDp, alphaPct, isSel, R.drawable.bg_card)
            base == (c.gen and 0x00FFFFFF) && radiusDp >= 10f ->
                LeatherDrawable(ctx, Style.PRIMARY, 14f, alphaPct, isSel, R.drawable.bg_btn_primary)
            else ->
                LeatherDrawable(ctx, Style.BTN, radiusDp.coerceIn(8f, 14f), alphaPct, isSel, R.drawable.bg_btn)
        }
    }

    fun dialogPanel(ctx: Context, c: Skin.Colors): Drawable {
        val d = ctx.resources.displayMetrics.density
        val panel = LeatherDrawable(ctx, Style.CARD, 18f, 100, false, R.drawable.bg_card)
        return InsetDrawable(panel, (24 * d).toInt(), (20 * d).toInt(), (24 * d).toInt(), (20 * d).toInt())
    }
}

interface K5Drawable {
    val srcRole: Int
}

class LeatherDrawable(
    context: Context,
    private val style: LeatherTheme.Style,
    radiusDp: Float,
    fillAlphaPct: Int = 100,
    private var selected: Boolean = false,
    override val srcRole: Int = 0
) : Drawable(), K5Drawable {

    private val density = context.resources.displayMetrics.density
    private val radiusPx = radiusDp * density
    private val fillAlpha = fillAlphaPct.coerceIn(0, 100) * 255 / 100
    private var alphaMul = 255

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val stitchPath = Path()
    private val stitchRect = RectF()
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val threadDash = DashPathEffect(floatArrayOf(3.4f * density, 2.8f * density), 0f)
    private var stitchW = -1
    private var stitchH = -1
    private var gradH = -1f
    private var gradShader: Shader? = null
    private var bevelH = -1f
    private var bevelShader: Shader? = null
    private var bevelTop = 0
    private var bevelBottom = 0

    init {
        val resId = when (style) {
            LeatherTheme.Style.BG -> R.drawable.k5_bg_tile
            LeatherTheme.Style.CARD -> R.drawable.k5_card_tile
            LeatherTheme.Style.ROW, LeatherTheme.Style.BTN,
            LeatherTheme.Style.CHIP, LeatherTheme.Style.PRIMARY -> R.drawable.k5_btn_tile
            LeatherTheme.Style.INPUT -> R.drawable.k5_input_tile
        }
        val bmp = LeatherTheme.tile(context.resources, resId)
        if (bmp != null) {
            val sh = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            // K5 原图约 3.494px/dp；按当前屏幕密度缩放，保持皮革颗粒的视觉大小一致
            val scale = (density / 3.494f).coerceIn(0.2f, 3f)
            sh.setLocalMatrix(Matrix().apply { setScale(scale, scale) })
            fillPaint.shader = sh
        } else {
            fillPaint.color = when (style) {
                LeatherTheme.Style.BG -> LeatherTheme.BG_FALLBACK
                else -> LeatherTheme.CARD
            }
        }
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        if (w <= 0f || h <= 0f) return

        if (style == LeatherTheme.Style.BG) {
            fillPaint.alpha = alphaMul
            canvas.drawRect(b, fillPaint)
            return
        }

        val d = density
        canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())

        val raised = style == LeatherTheme.Style.BTN || style == LeatherTheme.Style.CHIP ||
                style == LeatherTheme.Style.PRIMARY
        val l: Float
        val t: Float
        val r: Float
        val bt: Float
        if (raised) {
            l = 1.6f * d; t = 1.2f * d
            r = w - 1.6f * d; bt = h - 2.4f * d
        } else {
            l = 0f; t = 0f; r = w; bt = h
        }
        val fh = (bt - t).coerceAtLeast(1f)
        val fw = (r - l).coerceAtLeast(1f)
        val rad = when (style) {
            LeatherTheme.Style.CHIP -> fh / 2f
            else -> radiusPx.coerceAtMost(min(fw, fh) / 2f)
        }
        rect.set(l, t, r, bt)

        // 悬浮投影：画在键面下方，露出底部一圈深色，制造"凸起"
        if (raised) {
            val sr = (h * 0.5f).coerceAtMost(fh * 0.5f)
            shadowPaint.color = 0x66000000
            shadowPaint.alpha = (0x66 * alphaMul / 255).coerceIn(0, 255)
            canvas.drawRoundRect(0.1f * d, 1.0f * d, w - 0.1f * d, h, sr, sr, shadowPaint)
            shadowPaint.color = 0xAA000000.toInt()
            shadowPaint.alpha = (0xAA * alphaMul / 255).coerceIn(0, 255)
            canvas.drawRoundRect(0.7f * d, 1.6f * d, w - 0.7f * d, h - 0.15f * d, sr, sr, shadowPaint)
        }

        val fa = (fillAlpha * alphaMul / 255).coerceIn(0, 255)
        fillPaint.alpha = fa
        canvas.drawRoundRect(rect, rad, rad, fillPaint)

        // 体积感：上亮下暗，输入框则是内凹阴影
        overlayPaint.alpha = alphaMul
        overlayPaint.shader = overlayShader(h)
        canvas.drawRoundRect(rect, rad, rad, overlayPaint)

        when (style) {
            LeatherTheme.Style.CARD -> {
                stroke(canvas, 0xFF120E0E.toInt(), 1.4f, l, t, r, bt, rad)
                bevel(canvas, l, t, r, bt, rad, 0x50F5E7D6.toInt(), 0x99000000.toInt())
                stitch(canvas, l, t, r, bt, rad, 5f * d, 1.05f, 0x77EADAC4.toInt())
            }
            LeatherTheme.Style.ROW -> {
                stroke(canvas, 0xFF130F10.toInt(), 1.3f, l, t, r, bt, rad)
                bevel(canvas, l, t, r, bt, rad, 0x40F5E7D6.toInt(), 0x88000000.toInt())
                stitch(canvas, l, t, r, bt, rad, 4.2f * d, 0.95f, 0x66EADAC4.toInt())
            }
            LeatherTheme.Style.INPUT -> {
                stroke(canvas, 0xB8000000.toInt(), 1.8f, l, t, r, bt, rad)
                val x = 1.6f * d
                stroke(canvas, 0x22FFF2E1, 1f, l + x, t + x, r - x, bt - x, (rad - x).coerceAtLeast(0f))
            }
            LeatherTheme.Style.BTN -> {
                stroke(canvas, 0xFF110D0E.toInt(), 1.4f, l, t, r, bt, rad)
                bevel(canvas, l, t, r, bt, rad, 0x66F5E8D8.toInt(), 0xB0000000.toInt())
                if (selected) {
                    val x = 1.2f * d
                    stroke(canvas, LeatherTheme.ACC, 2f, l + x, t + x, r - x, bt - x, (rad - x).coerceAtLeast(0f))
                } else if (fh > 22f * d) {
                    stitch(canvas, l, t, r, bt, rad, 3.6f * d, 1f, 0x88EADAC4.toInt())
                }
            }
            LeatherTheme.Style.CHIP -> {
                stroke(canvas, 0xFF110D0E.toInt(), 1.4f, l, t, r, bt, rad)
                bevel(canvas, l, t, r, bt, rad, 0x66F5E8D8.toInt(), 0xB0000000.toInt())
                if (selected) {
                    val x = 1.2f * d
                    stroke(canvas, LeatherTheme.ACC, 2f, l + x, t + x, r - x, bt - x, (rad - x).coerceAtLeast(0f))
                } else if (fh >= 22f * d) {
                    stitch(canvas, l, t, r, bt, rad, 3.4f * d, 1f, 0x80EADAC4.toInt())
                }
            }
            LeatherTheme.Style.PRIMARY -> {
                if (fh < 40f * d) {
                    // 小号主按钮（如 语音/润色 页签选中态）：只保留奶白黄边，不画粗内槽，避免视觉上“缩水”
                    stroke(canvas, 0xFF110D0E.toInt(), 1.2f, l, t, r, bt, rad)
                    val x = 1.2f * d
                    strokeVertGrad(
                        canvas, 0xFFFBF3E6.toInt(), 0xFFF5ECDD.toInt(), 0xFFD3C4AF.toInt(),
                        2.4f, l + x, t + x, r - x, bt - x, (rad - x).coerceAtLeast(0f)
                    )
                } else {
                    stroke(canvas, 0xFF110D0E.toInt(), 1.8f, l, t, r, bt, rad)
                    bevel(canvas, l, t, r, bt, rad, 0x40F5E8D8.toInt(), 0xAA000000.toInt())
                    // K5 生成键：厚奶白外环（上亮下暗）+ 内侧深黑压槽
                    val x1 = 2.2f * d
                    strokeVertGrad(
                        canvas, 0xFFFBF3E6.toInt(), 0xFFF5ECDD.toInt(), 0xFFD3C4AF.toInt(),
                        3.6f, l + x1, t + x1, r - x1, bt - x1, (rad - x1).coerceAtLeast(0f)
                    )
                    val x2 = 6.4f * d
                    stroke(canvas, 0xB0181212.toInt(), 1.8f, l + x2, t + x2, r - x2, bt - x2, (rad - x2).coerceAtLeast(0f))
                    val x3 = 8.2f * d
                    stroke(canvas, 0x2EFFF2E1, 1f, l + x3, t + x3, r - x3, bt - x3, (rad - x3).coerceAtLeast(0f))
                }
            }
            else -> {}
        }
        canvas.restore()
    }

    /** 用纵向渐变描边做压模倒角：上亮下暗，中间平滑过渡，不会在中间切出一道横线 */
    private fun bevel(
        canvas: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float,
        topColor: Int, bottomColor: Int
    ) {
        val x = 1.8f * density
        val rr = (rad - x).coerceAtLeast(0f)
        val h = b - t
        if (bevelShader == null || bevelH != h || bevelTop != topColor || bevelBottom != bottomColor) {
            bevelH = h; bevelTop = topColor; bevelBottom = bottomColor
            bevelShader = LinearGradient(
                0f, t, 0f, b,
                intArrayOf(topColor, topColor and 0x00FFFFFF, bottomColor and 0x00FFFFFF, bottomColor),
                floatArrayOf(0f, 0.34f, 0.66f, 1f), Shader.TileMode.CLAMP
            )
        }
        linePaint.shader = bevelShader
        linePaint.alpha = alphaMul
        linePaint.strokeWidth = 2f * density
        linePaint.pathEffect = null
        canvas.drawRoundRect(l + x, t + x, r - x, b - x, rr, rr, linePaint)
        linePaint.shader = null
    }

    private fun strokeVertGrad(
        canvas: Canvas, topColor: Int, midColor: Int, bottomColor: Int, widthDp: Float,
        l: Float, t: Float, r: Float, b: Float, rad: Float
    ) {
        val g = LinearGradient(
            0f, t, 0f, b, intArrayOf(topColor, midColor, bottomColor),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        linePaint.shader = g
        linePaint.alpha = alphaMul
        linePaint.strokeWidth = widthDp * density
        linePaint.pathEffect = null
        canvas.drawRoundRect(l, t, r, b, rad, rad, linePaint)
        linePaint.shader = null
    }

    private fun overlayShader(h: Float): Shader {
        if (gradShader == null || gradH != h) {
            gradH = h
            val colors: IntArray = when (style) {
                LeatherTheme.Style.INPUT -> intArrayOf(0x90000000.toInt(), 0x00000000, 0x33000000)
                LeatherTheme.Style.PRIMARY -> intArrayOf(0x2EFFFFFF, 0x00000000, 0x66000000)
                else -> intArrayOf(0x38F2E0C6, 0x00000000, 0x78000000)
            }
            gradShader = LinearGradient(0f, 0f, 0f, h, colors, floatArrayOf(0f, 0.40f, 1f), Shader.TileMode.CLAMP)
        }
        return gradShader!!
    }

    private fun stroke(
        canvas: Canvas, color: Int, widthDp: Float,
        l: Float, t: Float, r: Float, b: Float, rad: Float
    ) {
        linePaint.shader = null
        linePaint.color = color
        linePaint.alpha = (android.graphics.Color.alpha(color) * alphaMul / 255).coerceIn(0, 255)
        linePaint.strokeWidth = widthDp * density
        linePaint.pathEffect = null
        canvas.drawRoundRect(l, t, r, b, rad, rad, linePaint)
    }

    private fun stitch(
        canvas: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float,
        inset: Float, widthDp: Float, color: Int
    ) {
        val l2 = l + inset; val t2 = t + inset
        val r2 = r - inset; val b2 = b - inset
        if (l2 >= r2 || t2 >= b2) return
        val wNow = (r2 - l2).toInt()
        val hNow = (b2 - t2).toInt()
        if (stitchW != wNow || stitchH != hNow) {
            val rr = (rad - inset).coerceAtLeast(0f)
            stitchRect.set(l2, t2, r2, b2)
            stitchPath.reset()
            stitchPath.addRoundRect(stitchRect, rr, rr, Path.Direction.CW)
            stitchW = wNow; stitchH = hNow
        }
        linePaint.shader = null
        linePaint.pathEffect = threadDash
        linePaint.color = 0x99000000.toInt()
        linePaint.alpha = (0x99 * alphaMul / 255).coerceIn(0, 255)
        linePaint.strokeWidth = widthDp * 2.0f * density
        canvas.drawPath(stitchPath, linePaint)
        linePaint.color = color
        linePaint.alpha = (android.graphics.Color.alpha(color) * alphaMul / 255).coerceIn(0, 255)
        linePaint.strokeWidth = widthDp * density
        canvas.drawPath(stitchPath, linePaint)
        linePaint.pathEffect = null
    }

    override fun setAlpha(alpha: Int) {
        alphaMul = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {}

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}


/** K5 原图胶囊按钮：左右圆角/缝线/倒影直接用原图像素，中间只做横向平铺，宽度随文字变。 */
class K5PillDrawable(
    context: Context, override val srcRole: Int
) : Drawable(), K5Drawable {
    private val ctx = context
    private val density = context.resources.displayMetrics.density
    private val bmp = LeatherTheme.tile(context.resources, R.drawable.k5_pill)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var alphaMul = 255
    private val cap = 56f
    private val fallback by lazy {
        K5NineDrawable(context, R.drawable.k5_card9, R.drawable.k5_card_tile, 90f, srcRole, 100)
    }
    private val dst = android.graphics.Rect()
    private val src = android.graphics.Rect()

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        if (w <= 0f || h <= 0f) return
        val bm = bmp
        if (bm == null) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = LeatherTheme.CARD
            canvas.drawRoundRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), h/2f, h/2f, p)
            return
        }
        // 大块面板不走胶囊（避免圆角跟着高度无限放大）
        if (h > 110f * density) {
            fallback.setBounds(b)
            fallback.alpha = alphaMul
            fallback.draw(canvas)
            return
        }
        val s = h / bm.height
        val capPx = (cap * s).coerceAtMost(w / 2f)
        paint.alpha = alphaMul

        canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())
        // 左/右圆角帽（原图像素）
        src.set(0, 0, cap.toInt(), bm.height); dst.set(0, 0, capPx.toInt(), h.toInt())
        canvas.drawBitmap(bm, src, dst, paint)
        src.set(bm.width - cap.toInt(), 0, bm.width, bm.height); dst.set(w.toInt() - capPx.toInt(), 0, w.toInt(), h.toInt())
        canvas.drawBitmap(bm, src, dst, paint)

        // 中间按原图纹理横向平铺
        val midL = capPx
        val midR = w - capPx
        if (midR > midL) {
            canvas.clipRect(midL, 0f, midR, h)
            val midSrcW = (bm.width - cap * 2f).coerceAtLeast(1f)
            val tileW = midSrcW * s
            var dx = midL
            while (dx < midR) {
                val remain = midR - dx
                val dw = if (tileW <= remain) tileW else remain
                val sw = (dw / s).coerceAtMost(midSrcW)
                src.set(cap.toInt(), 0, (cap + sw).toInt().coerceAtMost(bm.width - cap.toInt()), bm.height)
                dst.set(dx.toInt(), 0, (dx + dw).toInt().coerceAtMost(w.toInt()), h.toInt())
                canvas.drawBitmap(bm, src, dst, paint)
                dx += dw
            }
        }
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) { alphaMul = alpha.coerceIn(0, 255); invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** 整张 K5 原图素材（生成按钮）：直接缩放到控件大小。 */
class K5ImageDrawable(
    context: Context, resId: Int, override val srcRole: Int
) : Drawable(), K5Drawable {
    private val bmp = LeatherTheme.tile(context.resources, resId)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var alphaMul = 255
    private val dst = android.graphics.Rect()

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val bm = bmp
        if (bm == null) return
        paint.alpha = alphaMul
        dst.set(b)
        canvas.drawBitmap(bm, null, dst, paint)
    }
    override fun setAlpha(alpha: Int) { alphaMul = alpha.coerceIn(0, 255); invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** 原图九宫格：四角/四边直接用 K5 原图像素，中间用皮革纹理平铺；缝线不拉伸。 */
class K5NineDrawable(
    context: Context, private val frameRes: Int, private val tileRes: Int,
    private val insetSrc: Float, override val srcRole: Int, private val fillAlphaPct: Int = 100
) : Drawable(), K5Drawable {
    private val density = context.resources.displayMetrics.density
    private val k = density / 3.494f
    private val frame = LeatherTheme.tile(context.resources, frameRes)
    private val centerBmp = LeatherTheme.tile(context.resources, tileRes)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val centerShader: BitmapShader? = centerBmp?.let {
        BitmapShader(it, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).also { sh ->
            sh.setLocalMatrix(Matrix().apply { setScale(k, k) })
        }
    }
    private var alphaMul = 255
    private val src = android.graphics.Rect()
    private val dst = android.graphics.Rect()

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        if (w <= 0f || h <= 0f) return
        val bm = frame
        if (bm == null) return
        val useK = minOf(k, w / (2f * insetSrc).coerceAtLeast(1f), h / (2f * insetSrc).coerceAtLeast(1f))
        val c = insetSrc * useK
        if (w < 2f * c || h < 2f * c) {
            // 太小就整张缩进去
            paint.alpha = alphaMul
            dst.set(b)
            canvas.drawBitmap(bm, null, dst, paint)
            return
        }
        canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())

        // 中间皮革纹理平铺
        if (centerShader != null) {
            centerPaint.shader = centerShader
            centerPaint.alpha = (fillAlphaPct.coerceIn(0, 100) * 255 / 100) * alphaMul / 255
            canvas.drawRect(c, c, w - c, h - c, centerPaint)
        }

        paint.alpha = alphaMul
        val inS = insetSrc.toInt()
        // 四角
        drawPiece(canvas, bm, 0, 0, inS, inS, 0f, 0f, c, c)
        drawPiece(canvas, bm, bm.width - inS, 0, bm.width, inS, w - c, 0f, w, c)
        drawPiece(canvas, bm, 0, bm.height - inS, inS, bm.height, 0f, h - c, c, h)
        drawPiece(canvas, bm, bm.width - inS, bm.height - inS, bm.width, bm.height, w - c, h - c, w, h)

        // 上下边（横向平铺）
        val midW = bm.width - 2 * inS
        if (midW > 0) {
            var x = c
            val right = w - c
            val tileW = midW * useK
            canvas.save(); canvas.clipRect(c, 0f, right, c)
            while (x < right) {
                val remain = right - x
                val dw = if (tileW <= remain) tileW else remain
                val sw = (dw / useK).coerceAtMost(midW.toFloat())
                drawPiece(canvas, bm, inS, 0, (inS + sw).toInt(), inS, x, 0f, x + dw, c)
                x += dw
            }
            canvas.restore()
            canvas.save(); canvas.clipRect(c, h - c, right, h)
            x = c
            while (x < right) {
                val remain = right - x
                val dw = if (tileW <= remain) tileW else remain
                val sw = (dw / useK).coerceAtMost(midW.toFloat())
                drawPiece(canvas, bm, inS, bm.height - inS, (inS + sw).toInt(), bm.height, x, h - c, x + dw, h)
                x += dw
            }
            canvas.restore()
        }
        // 左右边（纵向平铺）
        val midH = bm.height - 2 * inS
        if (midH > 0) {
            val tileH = midH * useK
            val bottom = h - c
            canvas.save(); canvas.clipRect(0f, c, c, bottom)
            var y = c
            while (y < bottom) {
                val remain = bottom - y
                val dh = if (tileH <= remain) tileH else remain
                val sh = (dh / useK).coerceAtMost(midH.toFloat())
                drawPiece(canvas, bm, 0, inS, inS, (inS + sh).toInt(), 0f, y, c, y + dh)
                y += dh
            }
            canvas.restore()
            canvas.save(); canvas.clipRect(w - c, c, w, bottom)
            y = c
            while (y < bottom) {
                val remain = bottom - y
                val dh = if (tileH <= remain) tileH else remain
                val sh = (dh / useK).coerceAtMost(midH.toFloat())
                drawPiece(canvas, bm, bm.width - inS, inS, bm.width, (inS + sh).toInt(), w - c, y, w, y + dh)
                y += dh
            }
            canvas.restore()
        }
        canvas.restore()
    }

    private fun drawPiece(
        canvas: Canvas, bm: Bitmap,
        sx0: Int, sy0: Int, sx1: Int, sy1: Int,
        dx0: Float, dy0: Float, dx1: Float, dy1: Float
    ) {
        if (sx1 <= sx0 || sy1 <= sy0 || dx1 <= dx0 || dy1 <= dy0) return
        src.set(sx0, sy0, sx1, sy1)
        dst.set(dx0.toInt(), dy0.toInt(), dx1.toInt(), dy1.toInt())
        canvas.drawBitmap(bm, src, dst, paint)
    }

    override fun setAlpha(alpha: Int) { alphaMul = alpha.coerceIn(0, 255); invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
