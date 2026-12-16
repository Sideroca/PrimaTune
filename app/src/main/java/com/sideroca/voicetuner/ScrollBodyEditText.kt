package com.sideroca.voicetuner

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.InputMethodManager
import android.widget.OverScroller
import androidx.appcompat.widget.AppCompatEditText
import kotlin.math.abs

/**
 * 正文输入框（限高 + 框内滚动）：
 *  - 轻点：聚焦光标并召唤键盘（不让系统在获得焦点时自动弹键盘，避免滑动误触）；
 *  - 上下滑动：不召唤键盘；先在文本框内部滚动文字，到顶/底还有余量时带动外层页面滚动；带惯性滑动。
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
    private var scrollTarget: View? = null

    init {
        showSoftInputOnFocus = false
    }

    fun bindScrollTarget(v: View?) {
        scrollTarget = v
    }

    private fun maxContentScroll(): Int {
        val l = layout ?: return 0
        return (l.height + paddingTop + paddingBottom - height).coerceAtLeast(0)
    }

    /** 先滚文本框自身；返回滚不动的剩余位移，交给外层页面 */
    private fun scrollTextBy(dy: Int): Int {
        val range = maxContentScroll()
        if (range <= 0) return dy
        val old = scrollY
        val target = (old + dy).coerceIn(0, range)
        if (target != old) scrollTo(scrollX, target)
        return dy - (target - old)
    }

    private fun scrollPageBy(dy: Int) {
        val target = scrollTarget ?: (parent as? View) ?: return
        target.scrollBy(0, dy)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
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
                if (!dragging && abs(event.y - downY) > slop) {
                    dragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (dragging) {
                    val dy = (lastY - event.y).toInt()
                    if (dy != 0) {
                        val rest = scrollTextBy(dy)
                        if (rest != 0) scrollPageBy(rest)
                    }
                    lastY = event.y
                    return true
                }
            }
            MotionEvent.ACTION_UP -> {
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
                val handled = super.onTouchEvent(event)
                requestFocus()
                post {
                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
                }
                return handled
            }
            MotionEvent.ACTION_CANCEL -> {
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
