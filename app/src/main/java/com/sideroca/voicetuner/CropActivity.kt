package com.sideroca.voicetuner

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.io.FileOutputStream

/**
 * 二次截取页（移植闪译 CropActivity 的极简版）：
 * 由壁纸"选择图片"进来，带 EXTRA_SLOT 区分主界面/设置页；
 * 取景框比例 = 屏幕比例；确定后把裁好的 PNG 路径回传。
 *
 * 壁纸槽位（main / page）额外提供「遮罩」「卡片浓度」实时滑杆：
 * 与框内预览联动；确认取景时写入 Store，取消则不修改。
 */
class CropActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_SLOT = "slot"       // "main" | "page" | "icon"
        const val EXTRA_URI = "uri"
        const val EXTRA_PATH = "path"       // 结果：裁好的文件绝对路径
        const val EXTRA_STYLE = "style"     // 用内置图标样式当素材（此时不需要 uri）
        const val EXTRA_NAME = "name"       // 桌面入口名字（原样回传）
        const val EXTRA_SRC = "src"         // 直接给"原图"文件路径（重裁用；优先于 uri）
        const val EXTRA_NX = "nx"           // 带入上次归一化状态（重裁：可随时重裁）
        const val EXTRA_NY = "ny"
        const val EXTRA_NZ = "nz"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Loc.apply(this)          // 界面语言（per-app locale）
        val slot = intent.getStringExtra(EXTRA_SLOT) ?: "main"
        val uriStr = intent.getStringExtra(EXTRA_URI).orEmpty()
        val style = intent.getStringExtra(EXTRA_STYLE).orEmpty()
        val srcPath = intent.getStringExtra(EXTRA_SRC).orEmpty()

        // 先显示加载页；大图 3000px 解码 + EXIF 摆正放后台线程，避免主线程卡顿/ANR
        val loading = FrameLayout(this).apply {
            setBackgroundColor(0xFF101418.toInt())
            addView(ProgressBar(this@CropActivity).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            })
        }
        setContentView(loading)

        Thread {
            val src: Bitmap? = try {
                if (style.isNotEmpty()) {
                    IconStyles.compose(this, style, 1024)
                } else if (srcPath.isNotEmpty()) {
                    Wp.decode(srcPath, 3000)
                } else if (uriStr.isNotEmpty()) {
                    val uri = Uri.parse(uriStr)
                    val tmp = File(cacheDir, "crop_src_${System.currentTimeMillis()}.img")
                    contentResolver.openInputStream(uri)?.use { ins ->
                        tmp.outputStream().use { out -> ins.copyTo(out) }
                    }
                    val bmp = if (tmp.exists() && tmp.length() > 0) Wp.decode(tmp.absolutePath, 3000) else null
                    tmp.delete()
                    bmp
                } else null
            } catch (e: Exception) {
                null
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (src == null) {
                    Toast.makeText(this, getString(R.string.toast_image_fail), Toast.LENGTH_SHORT).show()
                    setResult(Activity.RESULT_CANCELED)
                    finish()
                    return@runOnUiThread
                }
                buildCropUi(slot, src)
            }
        }.start()
    }

    /** 解码完成后在 UI 线程搭建取景界面 */
    private fun buildCropUi(slot: String, src: Bitmap) {
        val store = Store(this)
        val isIcon = slot == "icon"
        val isMain = slot == "main"
        val isPage = slot == "page"
        var curScrim = when {
            isMain -> store.scrimMain
            isPage -> store.scrimPage
            else -> 35
        }
        var curCard = when {
            isMain -> store.cardAlphaMain
            isPage -> store.cardAlphaPage
            else -> 100
        }

        val d = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * d).toInt()
        val root = FrameLayout(this)
        root.setBackgroundColor(0xFF101418.toInt())

        val crop = CropView(this)
        root.addView(
            crop,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        fun refreshPreview() {
            if (isIcon) return
            val c = Skin.colors(this)
            crop.setMapping(
                true, 0.6f, curScrim,
                cardAlpha = curCard, page = isPage, scrimColor = c.bg
            )
        }

        fun mkBtn(label: String, onTap: () -> Unit): TextView {
            val tv = TextView(this)
            tv.text = label
            tv.textSize = 15f
            tv.setTextColor(0xFFFFFFFF.toInt())
            tv.setPadding(dp(24), dp(12), dp(24), dp(12))
            tv.isClickable = true
            tv.isFocusable = true
            tv.setOnClickListener { onTap() }
            return tv
        }

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER
        bar.addView(mkBtn(getString(R.string.common_cancel)) {
            setResult(Activity.RESULT_CANCELED)
            finish()
        })
        val scrW = resources.displayMetrics.widthPixels
        val scrH = resources.displayMetrics.heightPixels
        bar.addView(mkBtn(if (isIcon) getString(R.string.crop_confirm_icon) else getString(R.string.crop_confirm_wall)) {
            // 只在确认时落盘遮罩 / 浓度（取消不改用户原设置）
            if (!isIcon) {
                if (isMain) {
                    store.scrimMain = curScrim
                    store.cardAlphaMain = curCard
                } else {
                    store.scrimPage = curScrim
                    store.cardAlphaPage = curCard
                }
            }
            val n = crop.normalized()
            val name = intent.getStringExtra(EXTRA_NAME).orEmpty()
            val f = if (isIcon) File(filesDir, "icon_custom.png") else Wp.file(this, slot)
            // 裁剪 + 缩放 + 压缩 + 保存原图都放后台线程，避免主线程卡顿
            Thread {
                val out0 = crop.cropped()
                if (out0 == null) {
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) {
                            setResult(Activity.RESULT_CANCELED)
                            finish()
                        }
                    }
                    return@Thread
                }
                try {
                    val out = if (isIcon) Bitmap.createScaledBitmap(out0, 512, 512, true)
                              else Bitmap.createScaledBitmap(out0, scrW, scrH, true)   // 壁纸按屏幕分辨率
                    FileOutputStream(f).use {
                        out.compress(if (isIcon) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,
                                     if (isIcon) 100 else 92, it)
                    }
                    if (!isIcon) Wp.saveSource(this, slot, src)   // 永久保留原图（供重新取景）
                    if (out !== out0) out.recycle()
                    if (out0 !== src) out0.recycle()
                } catch (e: Exception) {
                    // ignore
                }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    setResult(
                        Activity.RESULT_OK,
                        Intent().putExtra(EXTRA_PATH, f.absolutePath)
                            .putExtra(EXTRA_NAME, name)
                            .putExtra(EXTRA_NX, n[0])
                            .putExtra(EXTRA_NY, n[1])
                            .putExtra(EXTRA_NZ, n[2])
                    )
                    finish()
                }
            }.start()
        })
        val blp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        blp.gravity = Gravity.BOTTOM
        blp.bottomMargin = dp(30)
        root.addView(bar, blp)

        // 壁纸取景：遮罩 & 卡片浓度 实时预览调节（图标槽不显示）
        if (!isIcon) {
            val panel = LinearLayout(this)
            panel.orientation = LinearLayout.VERTICAL
            panel.setPadding(dp(14), dp(10), dp(14), dp(10))
            panel.background = GradientDrawable().apply {
                setColor(0xCC101418.toInt())
                cornerRadius = 14f * d
            }
            val labelCol = 0xFFE8EEF8.toInt()
            val valCol = 0xFFB0B7C3.toInt()
            val acc = Skin.colors(this).acc
            fun addSlider(label: String, initial: Int, onChange: (Int) -> Unit) {
                val row = LinearLayout(this)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                val lbl = TextView(this).apply {
                    text = label
                    textSize = 13f
                    setTextColor(labelCol)
                    layoutParams = LinearLayout.LayoutParams(dp(78), ViewGroup.LayoutParams.WRAP_CONTENT)
                }
                val sb = SeekBar(this).apply {
                    max = 100
                    min = 0
                    progress = initial
                    progressTintList = ColorStateList.valueOf(acc)
                    progressBackgroundTintList = ColorStateList.valueOf(0x556B7689)
                    thumbTintList = ColorStateList.valueOf(acc)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                val valTv = TextView(this).apply {
                    text = "$initial%"
                    textSize = 13f
                    setTextColor(valCol)
                    gravity = Gravity.END
                    layoutParams = LinearLayout.LayoutParams(dp(48), ViewGroup.LayoutParams.WRAP_CONTENT)
                }
                sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        valTv.text = "$progress%"
                        onChange(progress)
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {}
                })
                row.addView(lbl)
                row.addView(sb)
                row.addView(valTv)
                panel.addView(row)
            }
            addSlider(getString(R.string.label_scrim), curScrim) { v ->
                curScrim = v
                refreshPreview()
            }
            addSlider(getString(R.string.label_card), curCard) { v ->
                curCard = v
                refreshPreview()
            }
            val plp = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            plp.gravity = Gravity.BOTTOM
            plp.bottomMargin = dp(88)
            plp.leftMargin = dp(14)
            plp.rightMargin = dp(14)
            root.addView(panel, plp)
        }

        setContentView(root)

        // 取景框比例：图标 = 1:1；壁纸 = 屏幕比例
        // 取景框：图标=1:1；壁纸=跟随屏幕比例（0 = 跟随视图比例，由 CropView 自己算）
        crop.setImage(src, if (isIcon) 1f else 0f)
        // 重裁：带入上次的归一化状态（"可随时重裁"），在图片布局前设入 → 布局时按此还原
        val inNx = intent.getFloatExtra(EXTRA_NX, Float.NaN)
        val inNy = intent.getFloatExtra(EXTRA_NY, Float.NaN)
        val inNz = intent.getFloatExtra(EXTRA_NZ, Float.NaN)
        if (!inNx.isNaN() && !inNy.isNaN() && !inNz.isNaN()) {
            crop.setInitialState(inNx, inNy, inNz)
        }
        refreshPreview()
    }
}
