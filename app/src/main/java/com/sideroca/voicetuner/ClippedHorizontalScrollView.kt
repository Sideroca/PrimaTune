package com.sideroca.voicetuner

import android.content.Context
import android.util.AttributeSet
import android.widget.HorizontalScrollView

/**
 * 横向滚动容器：使用系统默认裁剪（clipChildren/clipToPadding），
 * 不再在 dispatchDraw 里手动画布裁剪，避免横向滚动后右侧芯片整块变空白。
 */
class ClippedHorizontalScrollView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : HorizontalScrollView(context, attrs) {

    init {
        clipChildren = true
        clipToPadding = true
        isHorizontalScrollBarEnabled = false
    }
}
