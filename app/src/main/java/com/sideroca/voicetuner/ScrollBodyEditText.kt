package com.sideroca.voicetuner

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.widget.AppCompatEditText
import kotlin.math.abs

/**
 * 正文输入框：
 *  - 点按（不滑动）：聚焦到光标并主动召唤键盘（XML 里 showSoftInputOnFocus=false，防止滑动时误弹键盘）；
 *  - 上下滑动：不召唤键盘，直接带动外层滚动容器滚动——长文本在文本区/页面里自然向下延伸并查看。
 */
class ScrollBodyEditText @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.editTextStyle
) : AppCompatEditText(context, attrs, defStyleAttr) {

    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    init {
        // 不让系统在获得焦点时自动弹键盘；只有明确点按（非滑动）才弹
        showSoftInputOnFocus = false
    }
    private var downY = 0f
    private var lastY = 0f
    private var dragging = false
    private var scrollTarget: View? = null

    fun bindScrollTarget(v: View?) {
        scrollTarget = v
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downY = event.y
                lastY = event.y
                dragging = false
                return super.onTouchEvent(event)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(event.y - downY) > slop) {
                    dragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (dragging) {
                    val dy = (lastY - event.y).toInt()
                    if (dy != 0) {
                        val target = scrollTarget ?: (parent as? View)
                        target?.scrollBy(0, dy)
                    }
                    lastY = event.y
                    return true
                }
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    dragging = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    return true
                }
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
            }
        }
        return super.onTouchEvent(event)
    }
}
