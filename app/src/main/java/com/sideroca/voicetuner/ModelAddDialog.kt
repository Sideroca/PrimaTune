package com.sideroca.voicetuner

import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/**
 * 「添加模型」弹窗（2026-12-15 用户需求）：
 * 各 TTS 公司出了新模型时，用户可手动把模型 ID 加进当前厂商的模型下拉列表，
 * 不用等 App 发版。按厂商保存在 Store.customModels(providerId) 里。
 *
 * 弹窗里同时列出已手动添加的模型，可逐个移除；添加成功后回调 onChanged(added, removed)，
 * 调用方刷新下拉 adapter（并可把新模型设为当前选中）。
 */
object ModelAddDialog {

    fun show(
        act: AppCompatActivity,
        store: Store,
        onChanged: (added: String?, removed: String?) -> Unit
    ) {
        val pid = store.providerId
        val p = TtsProviders.byId(pid)
        val c = Skin.colors(act)
        val d = act.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * d).toInt()
        fun toast(s: String) = Toast.makeText(act, s, Toast.LENGTH_SHORT).show()

        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(4), dp(20), dp(4))
        }
        box.addView(TextView(act).apply {
            text = act.getString(R.string.model_add_note, p?.name ?: pid)
            setTextColor(c.dim)
            textSize = 12f
            setPadding(0, dp(2), 0, dp(8))
        })
        val et = EditText(act).apply {
            hint = act.getString(R.string.model_add_hint)
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            textSize = 14f
            setTextColor(c.txt)
            setHintTextColor(c.hint)
            background = Skin.shapeDp(act, c.card2, c.line, 10f, 100, 1f)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        box.addView(et)

        val listWrap = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        box.addView(listWrap)
        fun rebuildList() {
            listWrap.removeAllViews()
            val customs = store.customModels(pid)
            if (customs.isEmpty()) return
            listWrap.addView(TextView(act).apply {
                text = act.getString(R.string.model_add_custom_section)
                setTextColor(c.dim)
                textSize = 12f
                setPadding(0, dp(14), 0, dp(2))
            })
            for (m in customs) {
                val row = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(7), 0, dp(7))
                }
                row.addView(TextView(act).apply {
                    text = m
                    textSize = 14f
                    setTextColor(c.txt)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(TextView(act).apply {
                    text = act.getString(R.string.common_delete)
                    textSize = 13f
                    setTextColor(c.acc)
                    setPadding(dp(12), dp(4), dp(4), dp(4))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        store.removeCustomModel(pid, m)
                        rebuildList()
                        onChanged(null, m)
                        toast(act.getString(R.string.model_add_removed, m))
                    }
                })
                listWrap.addView(row)
            }
        }
        rebuildList()

        val sc = ScrollView(act).apply {
            addView(box)
            isVerticalScrollBarEnabled = true
        }
        val dlg = AlertDialog.Builder(act)
            .setTitle(act.getString(R.string.model_add_title, p?.name ?: pid))
            .setView(sc)
            .setPositiveButton(act.getString(R.string.model_add_btn), null)
            .setNegativeButton(act.getString(R.string.common_cancel), null)
            .create()
        dlg.setOnShowListener {
            val c2 = Skin.colors(act)
            dlg.window?.setDimAmount(0.28f)
            Skin.apply(dlg.window!!.decorView, c2)
            dlg.window?.setBackgroundDrawable(Skin.dialogPanel(act, c2))
            val titleId = act.resources.getIdentifier("alertTitle", "id", "android")
            if (titleId != 0) dlg.findViewById<TextView>(titleId)?.setTextColor(c2.txt)
            dlg.getButton(android.content.DialogInterface.BUTTON_NEGATIVE)?.setTextColor(c2.dim)
            val pos = dlg.getButton(android.content.DialogInterface.BUTTON_POSITIVE)
            pos?.setTextColor(c2.acc)
            pos?.setOnClickListener {
                val m = et.text.toString().trim()
                when {
                    m.isEmpty() -> toast(act.getString(R.string.model_add_empty))
                    m.any { it.isWhitespace() } -> toast(act.getString(R.string.model_add_space))
                    store.addCustomModel(pid, m) -> {
                        onChanged(m, null)
                        toast(act.getString(R.string.model_add_success, m))
                        dlg.dismiss()
                    }
                    else -> toast(act.getString(R.string.model_add_exists))
                }
            }
            // 模型很多时限制高度，内部可滚动
            sc.post {
                val maxH = minOf(dp(340), (act.resources.displayMetrics.heightPixels * 0.5f).toInt())
                if (sc.height > maxH) {
                    sc.layoutParams = android.widget.FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, maxH
                    )
                }
            }
        }
        dlg.show()
    }
}
