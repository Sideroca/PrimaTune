package com.sideroca.voicetuner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.DashPathEffect

/**
 * K5 皮革主题专用：
 *  - 上半页直接用 K5 整张原图当背景（不切控件）；
 *  - 本地记录卡直接抠 K6 的整张记录卡，用纵向九宫格让它随内容变高变矮：
 *    顶帽/底帽固定，中间皮革与两侧缝线平铺。按钮在下帽里，永远贴底、不被拉伸。
 */
object K6Spec {
    const val SRC_W = 1247f
    const val SRC_H = 790f
    const val TOP_CAP = 140f
    const val BOTTOM_CAP = 230f
    const val MID_H = SRC_H - TOP_CAP - BOTTOM_CAP   // 420
    const val BTN_HEIGHT = 104f
    const val BOTTOM_MARGIN = 58f
    const val BTN_PAD_START_FROM_CONTENT = 36f
    val BTN_WIDTHS = floatArrayOf(214f, 181f, 180f, 215f, 166f)
    val BTN_MARGINS = floatArrayOf(30f, 30f, 23f, 34f, 0f)
}

/** 整页 K5 底板：上面画 K5 原图（已清掉第 6 颗胶囊和底部图标），下面不足处用皮革纹理续接。 */
class K5PageBgDrawable(context: Context) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val plate = LeatherTheme.tile(context.resources, R.drawable.k5_page_plate)
    private val tileBitmap = LeatherTheme.tile(context.resources, R.drawable.k5_bg_tile)
    private val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var alphaMul = 255
    private val dst = Rect()

    init {
        if (tileBitmap != null) {
            tilePaint.shader = BitmapShader(tileBitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        if (w <= 0f || h <= 0f) return
        canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())
        canvas.clipRect(0f, 0f, w, h)
        // 先把皮革纹理铺满整页（K5 底板底部带透明渐隐，叠在上面自然融合，没有折痕）
        if (tileBitmap != null) {
            val k = w / 1373f
            (tilePaint.shader as? BitmapShader)?.setLocalMatrix(Matrix().apply { setScale(k, k) })
            tilePaint.alpha = alphaMul
            canvas.drawRect(0f, 0f, w, h, tilePaint)
        }
        val p = plate
        if (p != null) {
            val plateH = w * p.height / p.width
            paint.alpha = alphaMul
            dst.set(0, 0, w.toInt(), plateH.toInt())
            canvas.drawBitmap(p, null, dst, paint)
        }
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) { alphaMul = alpha.coerceIn(0, 255); invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** K6 记录卡：每张记录都是独立的整卡（顶帽+可拉伸中段+底帽，底帽带 5 个按钮烘焙底）。 */
class K6CardDrawable(context: Context) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bm = LeatherTheme.tile(context.resources, R.drawable.k6_record_card)
    private var alphaMul = 255
    private val src = Rect()
    private val dst = Rect()

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        if (w <= 0f || h <= 0f) return
        val p = bm
        if (p == null) return
        paint.alpha = alphaMul
        val s = w / p.width
        val wI = w.toInt().coerceAtLeast(1)
        val hI = h.toInt().coerceAtLeast(1)
        val topH = (K6Spec.TOP_CAP * s).toInt().coerceAtLeast(1)
        val botH = (K6Spec.BOTTOM_CAP * s).toInt().coerceAtLeast(1)
        canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())
        if (hI <= topH + 2) {
            dst.set(0, 0, wI, hI)
            canvas.drawBitmap(p, null, dst, paint)
            canvas.restore()
            return
        }
        val midTop = topH
        val midBot = (hI - botH).coerceAtLeast(midTop)
        // 中间皮革 + 两侧竖边：整数像素平铺，避免接缝漏白
        if (midBot > midTop) {
            canvas.save()
            canvas.clipRect(0, midTop, wI, midBot)
            var y = midTop
            val tileH = (K6Spec.MID_H * s).toInt().coerceAtLeast(1)
            val srcTop = K6Spec.TOP_CAP.toInt()
            val srcMax = (K6Spec.TOP_CAP + K6Spec.MID_H).toInt()
            while (y < midBot) {
                val dh = minOf(tileH, midBot - y)
                val sh = (dh / s).toInt().coerceIn(1, srcMax - srcTop - 1)
                src.set(0, srcTop, p.width, srcTop + sh)
                dst.set(0, y, wI, y + dh)
                canvas.drawBitmap(p, src, dst, paint)
                y += dh
            }
            canvas.restore()
        }
        // 顶部圆角帽（含顶部压线+缝线）
        src.set(0, 0, p.width, K6Spec.TOP_CAP.toInt())
        dst.set(0, 0, wI, minOf(hI, topH + 1))
        canvas.drawBitmap(p, src, dst, paint)
        // 底部圆角帽（含 5 个按钮 + 底边缝线）
        val capTop = (hI - botH).coerceAtLeast(0)
        src.set(0, (p.height - K6Spec.BOTTOM_CAP).toInt(), p.width, p.height)
        dst.set(0, capTop, wI, hI)
        canvas.drawBitmap(p, src, dst, paint)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) { alphaMul = alpha.coerceIn(0, 255); invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** 播放中覆盖在烘焙三角上的暂停徽标：两竖杠 + 皮革底遮住原三角 */
class PauseBadgeDrawable(
    context: Context, private val cxFrac: Float, private val wFrac: Float
) : Drawable() {
    private val density = context.resources.displayMetrics.density
    private val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    init {
        val bmp = LeatherTheme.tile(context.resources, R.drawable.k5_btn_tile)
        if (bmp != null) {
            val sh = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            val scale = density / 3.494f
            sh.setLocalMatrix(Matrix().apply { setScale(scale, scale) })
            tilePaint.shader = sh
        } else tilePaint.color = LeatherTheme.CARD
    }
    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat(); val h = b.height().toFloat()
        if (w <= 0 || h <= 0) return
        val cx = b.left + w * cxFrac
        val cy = b.top + h * 0.5f
        val pw = w * wFrac
        val ph = h * 0.64f
        val l = cx - pw / 2f; val t = cy - ph / 2f; val r = cx + pw / 2f; val bt = cy + ph / 2f
        val rad = minOf(pw, ph) * 0.34f
        // 只用皮革纹理盖住烘焙三角，不再叠加整块黑色阴影
        canvas.drawRoundRect(l, t, r, bt, rad, rad, tilePaint)
        barPaint.color = 0xFFF3E7C9.toInt()
        val barW = pw * 0.125f
        val gap = barW * 0.42f
        val barH = ph * 0.62f
        val bl = cy - barH / 2f
        val x1 = cx - gap / 2f - barW
        val x2 = cx + gap / 2f
        val br = barW * 0.32f
        // 轻微投影，别让两竖杠像扁平贴纸
        shadePaint.color = 0x66000000
        canvas.drawRoundRect(x1 + 1.2f, bl + 1.6f, x1 + barW + 1.2f, bl + barH + 1.6f, br, br, shadePaint)
        canvas.drawRoundRect(x2 + 1.2f, bl + 1.6f, x2 + barW + 1.2f, bl + barH + 1.6f, br, br, shadePaint)
        canvas.drawRoundRect(x1, bl, x1 + barW, bl + barH, br, br, barPaint)
        canvas.drawRoundRect(x2, bl, x2 + barW, bl + barH, br, br, barPaint)
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}


/** 纯皮革平铺背景（设置页滚动内容用，随内容一起滚） */
class K5TileDrawable(context: Context) : Drawable() {
    private val density = context.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var alphaMul = 255
    private var scrollShift = 0f
    init {
        val bmp = LeatherTheme.tile(context.resources, R.drawable.k5_bg_tile)
        if (bmp != null) {
            val sh = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            val k = density / 3.494f
            sh.setLocalMatrix(Matrix().apply { setScale(k, k) })
            paint.shader = sh
        } else paint.color = LeatherTheme.BG_FALLBACK
    }

    /** 让平铺底纹随页面滚动上移 [px] 像素（用于设置页顶栏/状态栏区域与内容底纹同步） */
    fun setScrollShift(px: Float) {
        if (scrollShift == px) return
        scrollShift = px
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        paint.alpha = alphaMul
        if (scrollShift == 0f) {
            canvas.drawRect(bounds, paint)
            return
        }
        canvas.save()
        canvas.translate(0f, -scrollShift)
        canvas.drawRect(
            bounds.left.toFloat(), bounds.top.toFloat() + scrollShift,
            bounds.right.toFloat(), bounds.bottom.toFloat() + scrollShift, paint
        )
        canvas.restore()
    }
    override fun setAlpha(alpha: Int) { alphaMul = alpha.coerceIn(0, 255); invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}


/**
 * 收藏态③：白框直接由 K6 卡里烘焙星形的**真实像素轮廓**生成（k5_star_fav.png，4x 超采样），
 * 不再是参数化五角星 —— 所以白线严丝合缝贴在星形边缘上，没有几何误差造成的空隙。
 * 坐标系与 K6 卡的星按钮槽 (x 730..945, y 628..732 in card src) 完全一一对应。
 */
class K5StarBadgeDrawable(context: Context) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val bmp = LeatherTheme.tile(context.resources, R.drawable.k5_star_fav)
    private var alphaMul = 255
    private val dst = Rect()
    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        val bm = bmp ?: return
        paint.alpha = alphaMul
        dst.set(b)
        canvas.drawBitmap(bm, null, dst, paint)
    }
    override fun setAlpha(alpha: Int) { alphaMul = alpha.coerceIn(0, 255); invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** K6 本地记录外层面板：顶部标题栏帽 + 可拉伸中段（两侧缝线 + 皮革底）+ 底部圆角帽。 */
class K6FrameDrawable(context: Context) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val midPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val top = LeatherTheme.tile(context.resources, R.drawable.k6_header)
    private val bot = LeatherTheme.tile(context.resources, R.drawable.k6_frame_bot)
    private val midBmp = LeatherTheme.tile(context.resources, R.drawable.k6_frame_mid)
    private val shader: BitmapShader? = midBmp?.let {
        BitmapShader(it, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }
    private var alphaMul = 255
    private val src = Rect()
    private val dst = Rect()
    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        if (w <= 0f || h <= 0f) return
        val s = w / 1262f
        val topH = (147f * s).toInt().coerceAtLeast(1)
        val botH = (46f * s).toInt().coerceAtLeast(1)
        val wI = w.toInt()
        val hI = h.toInt()
        canvas.save()
        canvas.translate(b.left.toFloat(), b.top.toFloat())
        // 中段：皮革底纹 + 外框左右缝线（直接取自 K6 原图）
        val y0 = topH
        val y1 = (hI - botH).coerceAtLeast(y0)
        if (y1 > y0) {
            val sh = shader
            if (sh != null) {
                sh.setLocalMatrix(Matrix().apply { setScale(s, s) })
                midPaint.shader = sh
            } else {
                midPaint.shader = null
                midPaint.color = 0xFF3E393D.toInt()
            }
            midPaint.alpha = alphaMul
            canvas.drawRect(0f, y0.toFloat(), w, y1.toFloat(), midPaint)
        }
        paint.alpha = alphaMul
        // 顶部标题栏帽（含清空按钮槽）
        val t = top
        if (t != null) {
            src.set(0, 0, t.width, t.height)
            dst.set(0, 0, wI, minOf(hI, topH))
            canvas.drawBitmap(t, src, dst, paint)
        }
        // 底部圆角帽
        val btm = bot
        if (btm != null) {
            src.set(0, 0, btm.width, btm.height)
            dst.set(0, (hI - botH).coerceAtLeast(0), wI, hI)
            canvas.drawBitmap(btm, src, dst, paint)
        }
        canvas.restore()
    }
    override fun setAlpha(alpha: Int) { alphaMul = alpha.coerceIn(0, 255); invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
