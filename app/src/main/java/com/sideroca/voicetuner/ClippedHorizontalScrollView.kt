package com.sideroca.voicetuner

import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.widget.HorizontalScrollView

/**
 * 横向滚动容器：每帧显式把画布裁剪到自身边界，
 * 防止边界处的芯片在滚动/停止瞬间偶尔整颗闪现（超出卡片后被裁掉一帧的闪烁）。
 */
class ClippedHorizontalScrollView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : HorizontalScrollView(context, attrs) {

    init {
        clipChildren = true
        clipToPadding = true
        isHorizontalScrollBarEnabled = false
    }

    override fun dispatchDraw(canvas: Canvas) {
        val save = canvas.save()
        canvas.clipRect(0, 0, width, height)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(save)
    }
}
