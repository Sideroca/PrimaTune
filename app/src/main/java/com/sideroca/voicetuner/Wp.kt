package com.sideroca.voicetuner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.view.View
import android.widget.ImageView
import java.io.File
import kotlin.math.max

/**
 * 页面壁纸 v1：主界面 / 设置页 各自独立。
 * 导入（SAF）→ 采样解码（≤3000px，EXIF 摆正）→ 垫底 + 遮罩浓度；同文件不重复解码。
 * 取景（裁剪对位）留到下一轮。
 */
object Wp {

    fun file(ctx: Context, slot: String): File = File(ctx.filesDir, "wp_$slot.jpg")

    /**
     * 取景「原图」：为"可随时重裁"永久保留的源图（不随裁剪结果改变）。
     * 用户在壁纸上点「重新取景」时，从这里带图 + 归一化参数回到 CropActivity。
     */
    fun sourceFile(ctx: Context, slot: String): File = File(ctx.filesDir, "wp_${slot}_src.jpg")

    fun saveSource(ctx: Context, slot: String, bmp: Bitmap): Boolean = try {
        sourceFile(ctx, slot).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        true
    } catch (_: Exception) {
        false
    }

    fun clearSource(ctx: Context, slot: String) {
        try {
            sourceFile(ctx, slot).delete()
        } catch (_: Exception) {
        }
    }

    fun import(ctx: Context, uri: Uri, slot: String): Boolean = try {
        val input = ctx.contentResolver.openInputStream(uri) ?: return false
        input.use { ins -> file(ctx, slot).outputStream().use { out -> ins.copyTo(out) } }
        true
    } catch (_: Exception) {
        false
    }

    fun clear(ctx: Context, slot: String) {
        try {
            file(ctx, slot).delete()
        } catch (_: Exception) {
        }
        clearSource(ctx, slot)
    }

    fun decode(path: String, maxEdge: Int = 3000): Bitmap? = try {
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, b)
        val longEdge = max(b.outWidth, b.outHeight)
        var s = 1
        while (longEdge / (s * 2) >= maxEdge) s *= 2
        while (longEdge / s > maxEdge) s *= 2
        // 保留 3000px 分辨率与 4 张缓存；仅低内存设备（堆上限 < 256MB）用 RGB_565 减半内存，正常设备仍 ARGB_8888
        val lowMem = Runtime.getRuntime().maxMemory() < 256L * 1024 * 1024
        val opt = BitmapFactory.Options().apply {
            inSampleSize = s
            inPreferredConfig = if (lowMem) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
        }
        val bmp = BitmapFactory.decodeFile(path, opt)
        if (bmp == null) null else applyExif(bmp, path)
    } catch (_: OutOfMemoryError) {
        synchronized(mem) { mem.clear() }
        null
    } catch (_: Exception) {
        null
    }

    private fun applyExif(bmp: Bitmap, path: String): Bitmap {
        return try {
            @Suppress("DEPRECATION")
            val o = ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            val deg = when (o) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (deg == 0f) {
                bmp
            } else {
                val m = Matrix()
                m.postRotate(deg)
                val r = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                if (r !== bmp) bmp.recycle()
                r
            }
        } catch (_: Exception) {
            bmp
        }
    }

    /** 应用到一个槽位：img 垫底、scrim 遮罩（主题底色 + 浓度 0~100） */
    /** 解码结果在内存里存最近几张（key = path@mtime）——避免每次冷启动/重进都在主线程解码 */
    private val mem = HashMap<String, Bitmap>()

    /** 顶部区域（叠加遮罩后）是亮色还是暗色——用于自动切换状态栏图标明暗 */
    private val topLumCache = HashMap<String, Boolean>()

    fun topIsLight(path: String?, scrimPct: Int, baseColor: Int, cb: (Boolean) -> Unit) {
        if (path.isNullOrEmpty()) {
            cb(false)
            return
        }
        val key = path + "@" + File(path).lastModified() + "@" + scrimPct + "@" + baseColor
        synchronized(topLumCache) {
            topLumCache[key]?.let { hit ->
                android.os.Handler(android.os.Looper.getMainLooper()).post { cb(hit) }
                return
            }
        }
        Thread {
            var light = false
            try {
                val bmp = decode(path, 160)
                if (bmp != null) {
                    val w = bmp.width
                    val h = bmp.height
                    val rows = (h * 0.28f).toInt().coerceAtLeast(1)
                    val a = scrimPct.coerceIn(0, 100) / 100.0
                    val br = Color.red(baseColor); val bg = Color.green(baseColor); val bb = Color.blue(baseColor)
                    val stepX = (w / 36).coerceAtLeast(1)
                    val stepY = (rows / 18).coerceAtLeast(1)
                    var sum = 0.0
                    var n = 0
                    var y = 0
                    while (y < rows) {
                        var x = 0
                        while (x < w) {
                            val p = bmp.getPixel(x, y)
                            val r = Color.red(p) * (1 - a) + br * a
                            val g = Color.green(p) * (1 - a) + bg * a
                            val b = Color.blue(p) * (1 - a) + bb * a
                            sum += (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
                            n++
                            x += stepX
                        }
                        y += stepY
                    }
                    if (n > 0) light = (sum / n) > 0.58
                }
            } catch (_: Exception) {
            }
            synchronized(topLumCache) {
                if (topLumCache.size > 8) topLumCache.clear()
                topLumCache[key] = light
            }
            android.os.Handler(android.os.Looper.getMainLooper()).post { cb(light) }
        }.start()
    }

    /**
     * 铺壁纸 + 遮罩。
     *
     * ⚠️ 2026-10-15：**解码不再在主线程**。以前这里同步 `decode(path)`（≤3000px JPEG，两次
     * BitmapFactory 扫描 + EXIF 摆正），冷启动时就在首帧之前跑 → 白屏 2~3s。
     * 现在：遮罩/可见性立刻生效，解码丢后台线程，解完再 `post` 回 UI 贴图。
     */
    fun applySlot(ctx: Context, img: ImageView?, scrim: View?, path: String?, scrimPct: Int, baseColor: Int) {
        if (img == null || scrim == null) return
        if (path.isNullOrEmpty() || !File(path).exists()) {
            img.setImageDrawable(null)
            img.tag = null
            img.visibility = View.GONE
            scrim.visibility = View.GONE
            return
        }
        val key = path + "@" + File(path).lastModified()
        // 遮罩与可见性不依赖解码，先做（不阻塞首帧）
        val a = scrimPct.coerceIn(0, 100) * 255 / 100
        scrim.setBackgroundColor(Color.argb(a, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor)))
        scrim.visibility = if (a == 0) View.GONE else View.VISIBLE
        if (img.tag == key && img.drawable != null) return
        synchronized(mem) {
            val hit = mem[key]
            if (hit != null && !hit.isRecycled) {
                img.setImageBitmap(hit)
                img.tag = key
                img.visibility = View.VISIBLE
                return
            }
        }
        img.tag = key
        img.visibility = View.VISIBLE
        Thread {
            val bmp = decode(path)
            if (bmp == null) {
                img.post {
                    if (img.tag == key) {
                        img.setImageDrawable(null)
                        img.visibility = View.GONE
                    }
                }
                return@Thread
            }
            try {
                synchronized(mem) {
                    if (mem.size >= 4 && !mem.containsKey(key)) mem.clear()   // 保持最多 4 张
                    mem[key] = bmp
                }
                img.post { if (img.tag == key) img.setImageBitmap(bmp) }
            } catch (_: OutOfMemoryError) {
                synchronized(mem) { mem.clear() }
                runCatching { bmp.recycle() }
            }
        }.start()
    }
}
