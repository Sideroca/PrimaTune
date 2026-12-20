package com.sideroca.voicetuner

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.InputMethodManager
import android.widget.OverScroller
import android.widget.TextView
import androidx.appcompat.widget.AppCompatEditText
import kotlin.math.abs

/**
 * 正文输入框（限高 + 框内滚动）：
 *  - 轻点：聚焦光标并召唤键盘（不让系统在获得焦点时自动弹键盘，避免滑动误触）；
 *  - 上下滑动：不召唤键盘；只滚动文本框内部文字（带惯性），不带动外层页面。
 */
class ScrollBodyEditText @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.editTextStyle
) : AppCompatEditText(context, attrs, defStyleAttr) {

    private val vc = ViewConfiguration.get(context)
    private val slop = vc.scaledTouchSlop
    private val minFling = vc.scaledMinimumFlingVelocity
    private val maxFling = vc.scaledMaximumFlingVelocity
    private val scroller = OverScroller(context)
    private val velocity = VelocityTracker.obtain()

    private var downY = 0f
    private var lastY = 0f
    private var dragging = false
    private var pageMode = false
    private var scrollTarget: View? = null

    init {
        showSoftInputOnFocus = false
        isHapticFeedbackEnabled = false
    }

    /** 文本框自身永远不触发震动（包括长按/选字迟滞反馈） */
    override fun performHapticFeedback(feedbackConstant: Int): Boolean = false
    override fun performHapticFeedback(feedbackConstant: Int, flags: Int): Boolean = false

    fun bindScrollTarget(v: View?) {
        scrollTarget = v
    }

    /** 程序写入/粘贴大段文字后：停留在文本最上方（如 123…），不自动滚到末尾 */
    override fun setText(text: CharSequence?, type: TextView.BufferType?) {
        super.setText(text, type)
        if (!text.isNullOrEmpty() && text.length > 40) {
            post { scrollTo(0, 0) }
            postDelayed({ scrollTo(0, 0) }, 80)
        }
    }

    private fun maxContentScroll(): Int {
        val l = layout ?: return 0
        return (l.height + paddingTop + paddingBottom - height).coerceAtLeast(0)
    }

    /** 只滚文本框自身（起始点落在文本框内时，绝不带动外层页面滚动） */
    private fun scrollTextBy(dy: Int) {
        val range = maxContentScroll()
        if (range <= 0) return
        val old = scrollY
        val target = (old + dy).coerceIn(0, range)
        if (target != old) scrollTo(scrollX, target)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // 灵活判断：文本框内容没有超出可视高度（无需内部滚动）→ 滑动手势交给外层页面滚动；
                // 只有内容超出、确实需要翻看框内文字时，才进入框内滚动模式。
                pageMode = maxContentScroll() <= 0
                if (pageMode) {
                    parent?.requestDisallowInterceptTouchEvent(false)
                    downY = event.y
                    lastY = event.y
                    dragging = false
                    scroller.forceFinished(true)
                    velocity.clear()
                    velocity.addMovement(event)
                    // 空框也要把 DOWN 交给 TextView：否则长按无法触发选区/粘贴菜单
                    super.onTouchEvent(event)
                    return true
                }
                // 有内容：手指起点在文本框内 → 立即禁止外层页面拦截，滑动只翻文本框
                parent?.requestDisallowInterceptTouchEvent(true)
                downY = event.y
                lastY = event.y
                dragging = false
                scroller.forceFinished(true)
                velocity.clear()
                velocity.addMovement(event)
                return super.onTouchEvent(event)
            }
            MotionEvent.ACTION_MOVE -> {
                velocity.addMovement(event)
                if (pageMode) {
                    if (abs(event.y - downY) > slop) dragging = true
                    if (!dragging) {
                        // 未滑动时把 MOVE 继续交给 TextView，保持长按计时不中断
                        super.onTouchEvent(event)
                    }
                    // 不拦截父级：ScrollView 会在超过阈值后接管并滚动整页
                    return true
                }
                if (!dragging && abs(event.y - downY) > slop) {
                    dragging = true
                    // 开始滚动文字前先给 TextView 发 CANCEL：结束可能还在进行的选字/光标拖拽，
                    // 避免系统文字放大镜（Magnifier）被卡住留在屏幕上。
                    val cancel = MotionEvent.obtain(event)
                    cancel.action = MotionEvent.ACTION_CANCEL
                    super.onTouchEvent(cancel)
                    cancel.recycle()
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (dragging) {
                    val dy = (lastY - event.y).toInt()
                    if (dy != 0) scrollTextBy(dy)
                    lastY = event.y
                    return true
                }
            }
            MotionEvent.ACTION_UP -> {
                if (pageMode) {
                    pageMode = false
                    val tap = !dragging && abs(event.y - downY) <= slop
                    dragging = false
                    velocity.clear()
                    // 交给 TextView 完成点击/长按（选区、粘贴菜单）
                    super.onTouchEvent(event)
                    if (tap) {
                        requestFocus()
                        post {
                            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                            imm?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
                        }
                    }
                    return true
                }
                if (dragging) {
                    dragging = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    velocity.computeCurrentVelocity(1000, maxFling.toFloat())
                    val vy = velocity.yVelocity
                    val range = maxContentScroll()
                    if (abs(vy) >= minFling && range > 0) {
                        scroller.forceFinished(true)
                        scroller.fling(0, scrollY, 0, (-vy).toInt(), 0, 0, 0, range)
                        postInvalidateOnAnimation()
                    }
                    velocity.clear()
                    return true
                }
                velocity.clear()
                parent?.requestDisallowInterceptTouchEvent(false)
                val handled = super.onTouchEvent(event)
                requestFocus()
                post {
                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
                }
                return handled
            }
            MotionEvent.ACTION_CANCEL -> {
                super.onTouchEvent(event)
                pageMode = false
                dragging = false
                parent?.requestDisallowInterceptTouchEvent(false)
                velocity.clear()
            }
        }
        return super.onTouchEvent(event)
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            val y = scroller.currY
            if (y != scrollY) scrollTo(scrollX, y)
            postInvalidateOnAnimation()
        }
    }
}
