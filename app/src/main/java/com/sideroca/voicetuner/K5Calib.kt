package com.sideroca.voicetuner

import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import java.lang.ref.WeakReference
import kotlin.math.roundToInt

/**
 * K5 主题的「画面自定义 / 校准」系统。
 *
 * 长按主页「本地记录」标题进入后，可对若干原生叠加控件：
 *  - 改显示文字（任意文字；留空 = 隐藏该文字）
 *  - 用方向键按设计像素微调位置
 *  - 在页面上直接拖动到任意位置
 * 所有改动存入 SharedPreferences，实时应用到已绑定控件，重启依然保留。
 */
object K5Calib {
    data class Item(val id: String, val label: String, val canText: Boolean)

    val items = listOf(
        Item("rec_clear", "记录 · 清空", true),
        Item("rec_title", "记录 · 本地记录标题", true),
        Item("chips_clear", "情绪风格 · 清空", true),
        Item("voice_arrow", "音色 · 灰色三角", false),
        Item("chip_0", "情绪 · 温柔", true),
        Item("chip_1", "情绪 · 开心", true),
        Item("chip_2", "情绪 · 悲伤", true),
        Item("chip_3", "情绪 · 平静", true),
        Item("chip_4", "情绪 · 战斗", true),
        Item("gen_btn", "主页 · 生成", true),
        Item("smartfill", "主页 · 智能填参", true),
        Item("res_label", "本次结果 · 标题", true),
        Item("res_btn_play", "结果 · 播放", true),
        Item("res_btn_share", "结果 · 分享", true),
        Item("res_btn_down", "结果 · 下载", true),
        Item("rec_btn_0", "记录按钮 · 播放", true),
        Item("rec_btn_1", "记录按钮 · 回填", true),
        Item("rec_btn_2", "记录按钮 · 下载", true),
        Item("rec_btn_3", "记录按钮 · 收藏", true),
        Item("rec_btn_4", "记录按钮 · 分享", true),
        Item("status", "主页 · 状态文字", false),
        Item("res_info", "本次结果 · 信息", false)
    )

    private const val PREFS = "k5_calib"
    private class Bound(
        val ref: WeakReference<View>,
        val id: String,
        val baseX: Float,
        val baseY: Float,
        var textDefault: String?
    )

    private val bound = ArrayList<Bound>()

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun dx(ctx: Context, id: String): Int = prefs(ctx).getInt("dx_$id", 0)
    fun dy(ctx: Context, id: String): Int = prefs(ctx).getInt("dy_$id", 0)

    private fun textKey(id: String) = "txt_$id"

    /** 是否被用户自定义过文字（包括故意设为空串 = 隐藏） */
    fun hasCustomText(ctx: Context, id: String): Boolean = prefs(ctx).contains(textKey(id))

    /** 用户自定义的文字；没设置过返回 null */
    fun customText(ctx: Context, id: String): String? =
        if (prefs(ctx).contains(textKey(id))) prefs(ctx).getString(textKey(id), "") else null

    /** 供编辑框使用：自定义值优先，否则取该元素第一个绑定控件的原始默认文字 */
    fun editableText(ctx: Context, id: String): String {
        customText(ctx, id)?.let { return it }
        bound.firstOrNull { it.id == id && it.textDefault != null }?.let { b ->
            return b.textDefault ?: ""
        }
        return ""
    }

    fun setOffset(ctx: Context, id: String, dx: Int, dy: Int) {
        val p = prefs(ctx)
        if (p.getInt("dx_$id", 0) == dx && p.getInt("dy_$id", 0) == dy) return
        p.edit().putInt("dx_$id", dx).putInt("dy_$id", dy).apply()
        refresh(ctx)
    }

    fun reset(ctx: Context, id: String) = setOffset(ctx, id, 0, 0)

    /** 设置自定义文字；null = 恢复原默认文字 */
    fun setCustomText(ctx: Context, id: String, text: String?) {
        val e = prefs(ctx).edit()
        if (text == null) e.remove(textKey(id)) else e.putString(textKey(id), text)
        e.apply()
        refresh(ctx)
    }

    fun resetAll(ctx: Context) {
        val e = prefs(ctx).edit()
        for (it in items) {
            e.remove("dx_${it.id}").remove("dy_${it.id}").remove(textKey(it.id))
        }
        e.apply()
        refresh(ctx)
    }

    /** 只调位置、不动文字的绑定（例如动态状态文字） */
    fun bind(ctx: Context, v: View, id: String, baseX: Float = 0f, baseY: Float = 0f) {
        attach(ctx, v, id, baseX, baseY, null)
    }

    /** 带可自定义文字的绑定 */
    fun bindText(
        ctx: Context, v: TextView, id: String, defaultText: String,
        baseX: Float = 0f, baseY: Float = 0f
    ) {
        attach(ctx, v, id, baseX, baseY, defaultText)
    }

    private fun attach(
        ctx: Context, v: View, id: String, baseX: Float, baseY: Float, defaultText: String?
    ) {
        bound.removeAll { it.ref.get() === v }
        val b = Bound(WeakReference(v), id, baseX, baseY, defaultText)
        bound.add(b)
        applyTo(ctx, b)
        if (dragId == id) installDrag(v, id)
    }

    /** 动态更新默认文字（例如筛选题名变化），仍尊重用户自定义文字 */
    fun setDefaultText(ctx: Context, v: TextView, id: String, defaultText: String) {
        val b = bound.firstOrNull { it.ref.get() === v && it.id == id }
        if (b != null) {
            b.textDefault = defaultText
            applyTo(ctx, b)
        } else {
            bindText(ctx, v, id, defaultText)
        }
    }

    /** 这个控件绑定的校准 id（不区分是否可改文字） */
    fun bindingId(v: View): String? = bound.firstOrNull { it.ref.get() === v }?.id

    /** 这个控件绑定的、支持自定义文字的校准 id */
    fun textBindingId(v: View): String? =
        bound.firstOrNull { it.ref.get() === v && it.textDefault != null }?.id

    /** 清除所有绑定（仅用于测试/极端情况） */
    fun clearBindings() = bound.clear()

    private fun applyTo(ctx: Context, b: Bound) {
        val v = b.ref.get() ?: return
        val scale = v.resources.displayMetrics.widthPixels / 1373f
        v.translationX = (b.baseX + dx(ctx, b.id)) * scale
        v.translationY = (b.baseY + dy(ctx, b.id)) * scale
        val def = b.textDefault
        if (def != null && v is TextView) {
            val custom = customText(ctx, b.id)
            v.text = custom ?: def
        }
    }

    /** 偏移/文字变化后刷新所有还活着的绑定控件 */
    fun refresh(ctx: Context) {
        val it = bound.iterator()
        while (it.hasNext()) {
            val b = it.next()
            if (b.ref.get() == null) {
                it.remove()
                continue
            }
            applyTo(ctx, b)
        }
    }

    // ------------------------------------------------------------ 页面直接拖动

    private var dragId: String? = null

    /** 进入拖动模式：所有绑定到该 id 的控件都会响应拖动，实时改偏移量 */
    fun startDragMode(ctx: Context, id: String) {
        stopDragMode()
        dragId = id
        for (b in bound) {
            if (b.id == id) b.ref.get()?.let { installDrag(it, id) }
        }
    }

    fun stopDragMode() {
        dragId = null
        for (b in bound) {
            val v = b.ref.get() ?: continue
            v.setOnTouchListener(null)
        }
    }

    private fun installDrag(v: View, id: String) {
        v.setOnTouchListener(object : View.OnTouchListener {
            private var downRawX = 0f
            private var downRawY = 0f
            private var startDx = 0
            private var startDy = 0

            override fun onTouch(view: View, ev: MotionEvent): Boolean {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downRawX = ev.rawX
                        downRawY = ev.rawY
                        startDx = dx(view.context, id)
                        startDy = dy(view.context, id)
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val scale = view.resources.displayMetrics.widthPixels / 1373f
                        val ddx = ((ev.rawX - downRawX) / scale).roundToInt()
                        val ddy = ((ev.rawY - downRawY) / scale).roundToInt()
                        setOffset(view.context, id, startDx + ddx, startDy + ddy)
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> return true
                }
                return false
            }
        })
    }
}
