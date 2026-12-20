package com.sideroca.voicetuner

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * 自由 UI 编辑：作用在“没有被 K5Calib 专门登记的任意原生控件”上。
 *
 * 以控件在视图树里的稳定路径（有 id 用 id，否则用 父id/类名:索引）作为 key，
 * 持久化它的文字覆盖和自由拖动偏移。这样狙击镜可以选到屏幕上任意一个
 * TextView / 可点击控件，而不是只能选预先列举的那些。
 */
object FreeUiEdit {
    private const val PREFS = "free_ui_edit"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun keyFor(v: View): String? {
        val parts = ArrayList<String>()
        var cur: View? = v
        var guard = 0
        while (cur != null && guard++ < 20) {
            val id = cur.id
            if (id != View.NO_ID) {
                val name = try {
                    cur.resources.getResourceEntryName(id)
                } catch (_: Throwable) {
                    null
                }
                if (!name.isNullOrEmpty()) {
                    parts.add("id:$name")
                    break
                }
            }
            val p = cur.parent
            if (p is ViewGroup) {
                parts.add("${cur.javaClass.simpleName}:${p.indexOfChild(cur)}")
                cur = p
            } else break
        }
        if (parts.isEmpty()) return null
        parts.reverse()
        return parts.joinToString("/")
    }

    fun hasText(ctx: Context, key: String): Boolean = prefs(ctx).contains("txt_$key")
    fun text(ctx: Context, key: String): String? =
        if (prefs(ctx).contains("txt_$key")) prefs(ctx).getString("txt_$key", "") else null

    fun dx(ctx: Context, key: String): Int = prefs(ctx).getInt("dx_$key", 0)
    fun dy(ctx: Context, key: String): Int = prefs(ctx).getInt("dy_$key", 0)

    fun setCustomText(ctx: Context, v: TextView, value: String) {
        if (v is android.widget.EditText) return   // 输入框的文字归业务表单管，自由编辑只动标签
        val key = keyFor(v) ?: return
        val p = prefs(ctx)
        val e = p.edit()
        if (!p.contains("def_$key")) e.putString("def_$key", v.text?.toString() ?: "")
        e.putString("txt_$key", value)
        e.apply()
        applyView(ctx, v)
    }

    fun clearCustomText(ctx: Context, v: TextView) {
        val key = keyFor(v) ?: return
        val p = prefs(ctx)
        val def = if (p.contains("def_$key")) p.getString("def_$key", "") else null
        val e = p.edit().remove("txt_$key").remove("def_$key")
        e.apply()
        v.text = def ?: ""
    }

    fun setOffset(ctx: Context, key: String, dx: Int, dy: Int) {
        val p = prefs(ctx)
        if (p.getInt("dx_$key", 0) == dx && p.getInt("dy_$key", 0) == dy) return
        p.edit().putInt("dx_$key", dx).putInt("dy_$key", dy).apply()
    }

    fun resetView(ctx: Context, v: View) {
        val key = keyFor(v) ?: return
        val p = prefs(ctx)
        val def = if (p.contains("def_$key")) p.getString("def_$key", "") else null
        p.edit().remove("dx_$key").remove("dy_$key").remove("txt_$key").remove("def_$key").apply()
        v.translationX = 0f
        v.translationY = 0f
        if (v is TextView && def != null) v.text = def
    }

    fun applyView(ctx: Context, v: View) {
        val key = keyFor(v) ?: return
        val p = prefs(ctx)
        val scale = v.resources.displayMetrics.widthPixels / 1373f
        v.translationX = p.getInt("dx_$key", 0) * scale
        v.translationY = p.getInt("dy_$key", 0) * scale
        if (v is TextView && v !is android.widget.EditText && p.contains("txt_$key")) {
            v.text = p.getString("txt_$key", "")
        }
    }

    fun applyAll(root: View) {
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) applyAll(root.getChildAt(i))
        }
        val ctx = root.context
        val key = keyFor(root) ?: return
        val p = prefs(ctx)
        val scale = root.resources.displayMetrics.widthPixels / 1373f
        val dx = p.getInt("dx_$key", 0)
        val dy = p.getInt("dy_$key", 0)
        if (dx != 0 || dy != 0) {
            root.translationX = dx * scale
            root.translationY = dy * scale
        }
        if (root is TextView && root !is android.widget.EditText && p.contains("txt_$key")) {
            root.text = p.getString("txt_$key", "")
        }
    }

    fun offsetDeltaToSrc(view: View, dxPx: Float, dyPx: Float): Pair<Int, Int> {
        val scale = view.resources.displayMetrics.widthPixels / 1373f
        return Pair((dxPx / scale).roundToInt(), (dyPx / scale).roundToInt())
    }
}
