package com.sideroca.voicetuner

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/**
 * 记录卡播放进度条：一条主题 accent 色的实心细线（保持原蓝色进度条观感，**不画圆球**）。
 * 支持点击 / 拖拽定位：把 0..1 的进度回调给页面，由页面调用 MediaPlayer.seekTo()。
 *
 * 高度 20dp、底部负 margin 10dp —— 视觉位置仍是「内容下方 8dp 处一条 2dp 细线」，
 * 但触摸判定区被放大到 20dp，手指好按。
 */
class SeekLineView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs), Themed {

    private val density = resources.displayMetrics.density
    private val barHeight = 2f * density
    private val barTop = 8f * density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private var barColor = 0xFF2E8FFF.toInt()
    private var fraction = 0f
    /** K5/K6：即使进度为 0 也画一条淡轨道，避免播放键按下后看不到进度条 */
    var showTrack = false

    var onSeek: ((Float) -> Unit)? = null
    /** 用户正在按住/拖动：此时音乐进度回调不要覆盖手指位置 */
    var dragging = false
        private set

    init {
        isClickable = true
        isFocusable = true
    }

    fun setFraction(f: Float) {
        val v = f.coerceIn(0f, 1f)
        if (v != fraction) {
            fraction = v
            invalidate()
        }
    }

    fun getFraction(): Float = fraction

    override fun applyTheme(c: Skin.Colors) {
        barColor = c.acc
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        val top = barTop.coerceAtMost((height - barHeight).coerceAtLeast(0f))
        if (showTrack) {
            paint.color = barColor
            paint.alpha = 70
            canvas.drawRect(0f, top, width.toFloat(), top + barHeight, paint)
            paint.alpha = 255
        }
        val w = width * fraction
        if (w <= 0f) return
        paint.color = barColor
        canvas.drawRect(0f, top, w, top + barHeight, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
                updateFromTouch(event.x)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragging) updateFromTouch(event.x)
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) updateFromTouch(event.x)
                dragging = false
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun updateFromTouch(x: Float) {
        if (width <= 0) return
        val f = (x / width).coerceIn(0f, 1f)
        fraction = f
        invalidate()
        onSeek?.invoke(f)
    }
}
