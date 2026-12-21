package com.sideroca.xiting.ui.renderer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Region
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.core.graphics.PathParser
import com.sideroca.xiting.ui.core.layout.LayoutResolver
import com.sideroca.xiting.ui.core.model.FillSpec
import com.sideroca.xiting.ui.core.model.FitMode
import com.sideroca.xiting.ui.core.model.HitSpec
import com.sideroca.xiting.ui.core.model.LabelSpec
import com.sideroca.xiting.ui.core.model.ResolvedNode
import com.sideroca.xiting.ui.core.model.ResolvedPage
import com.sideroca.xiting.ui.core.model.ShapeSpec
import com.sideroca.xiting.ui.core.model.UiPoint
import com.sideroca.xiting.ui.core.model.UiRect
import com.sideroca.xiting.ui.core.model.Viewport
import com.sideroca.xiting.ui.core.model.ViewportTransform
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * M0 minimal Canvas scene renderer.
 * Draws resolved nodes (shapes/text/images/icons) and performs shape-aware hit testing.
 * Native Host layer and editor overlay are intentionally not implemented in M0.
 */
class UiSceneView @JvmOverloads constructor(
    context: Context,
    attrs: android.util.AttributeSet? = null,
) : View(context, attrs) {

    private var page: ResolvedPage? = null
    private var fitMode: FitMode = FitMode.WIDTH
    private var assetResolver: AssetResolver = AssetResolver { null }
    private var onNodeClick: ((ResolvedNode) -> Unit)? = null
    private val textOverrides = HashMap<String, String>()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val tmpRect = RectF()
    private val dstRect = Rect()
    private val srcRect = Rect()

    private var downX = 0f
    private var downY = 0f
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    init {
        isClickable = true
    }

    fun setAssetResolver(resolver: AssetResolver) {
        assetResolver = resolver
        invalidate()
    }

    fun setPage(page: ResolvedPage?, fitMode: FitMode = FitMode.WIDTH) {
        this.page = page
        this.fitMode = fitMode
        invalidate()
    }

    fun setOnNodeClickListener(listener: ((ResolvedNode) -> Unit)?) {
        onNodeClick = listener
    }

    /** Runtime-only text change; never mutates the document or layout profile. */
    fun setNodeText(nodeId: String, text: String) {
        textOverrides[nodeId] = text
        invalidate()
    }

    private fun viewportTransform(p: ResolvedPage): ViewportTransform =
        ViewportTransform(p.canvas, Viewport(max(1, width).toFloat(), max(1, height).toFloat(), fitMode))

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val p = page ?: return
        val vt = viewportTransform(p)
        canvas.drawColor(Color.WHITE)
        // page background
        p.background?.let { bg ->
            bg.color?.let { canvas.drawColor(it) }
            bg.asset?.let { asset ->
                assetResolver.loadBitmap(asset)?.let { bmp ->
                    drawBitmapFit(canvas, bmp, RectF(0f, 0f, width.toFloat(), height.toFloat()), bg.fit, bitmapPaint)
                }
            }
        }
        for (node in p.nodes) {
            if (!node.visible) continue
            drawNode(canvas, node, vt)
        }
    }

    private fun drawNode(canvas: Canvas, node: ResolvedNode, vt: ViewportTransform) {
        val dr = vt.mapRect(node.rect)
        if (dr.width <= 0f || dr.height <= 0f) return
        val r = RectF(dr.x, dr.y, dr.right, dr.bottom)
        val t = node.transform
        val cx = r.centerX() + t.translationX * vt.scale
        val cy = r.centerY() + t.translationY * vt.scale
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(t.rotationDeg)
        canvas.scale(t.scaleX, t.scaleY)
        canvas.translate(-r.centerX(), -r.centerY())

        val shape = node.shape
        val path: Path? = when {
            shape != null -> buildShapePath(shape, r, vt.scale)
            node.paint?.fill is FillSpec.Image -> Path().apply { addRect(r.left, r.top, r.right, r.bottom, Path.Direction.CW) }
            else -> null
        }
        val paintSpec = node.paint
        if (path != null && paintSpec != null) {
            drawShapeFill(canvas, path, paintSpec.fill, paintSpec.alpha)
            paintSpec.stroke?.let { stroke ->
                strokePaint.color = stroke.color
                strokePaint.alpha = ((stroke.alpha.coerceIn(0f, 1f)) * 255).toInt()
                strokePaint.strokeWidth = max(1f, stroke.width * vt.scale)
                canvas.drawPath(path, strokePaint)
            }
        }

        // Icon part (can be independently positioned inside the node).
        val icon = node.icon
        if (icon != null && icon.visible && icon.asset.isNotBlank()) {
            val bmp = assetResolver.loadBitmap(icon.asset)
            if (bmp != null) {
                val iw = icon.width * vt.scale
                val ih = icon.height * vt.scale
                val left = r.centerX() + icon.offsetX * vt.scale - iw / 2f
                val top = r.centerY() + icon.offsetY * vt.scale - ih / 2f
                dstRect.set(left.toInt(), top.toInt(), (left + iw).toInt(), (top + ih).toInt())
                iconPaint.colorFilter = icon.tint?.let { PorterDuffColorFilter(it, PorterDuff.Mode.SRC_IN) }
                canvas.drawBitmap(bmp, null, dstRect, iconPaint)
                iconPaint.colorFilter = null
            }
        }

        // Label part: text is live, drawn with StaticLayout; offset is independent from the node.
        val label = node.label
        if (label != null && label.visible) {
            val text = textOverrides[node.id] ?: label.text
            if (text.isNotEmpty()) drawLabel(canvas, text, label, r, vt.scale)
        }
        canvas.restore()
    }

    private fun drawShapeFill(canvas: Canvas, path: Path, fill: FillSpec?, alpha: Float) {
        val a = (alpha.coerceIn(0f, 1f) * 255).toInt()
        when (fill) {
            null -> {}
            is FillSpec.Solid -> {
                fillPaint.shader = null
                fillPaint.style = Paint.Style.FILL
                fillPaint.color = fill.color
                fillPaint.alpha = a
                canvas.drawPath(path, fillPaint)
            }
            is FillSpec.LinearGradient -> {
                path.computeBounds(tmpRect, true)
                val angle = Math.toRadians(fill.angleDeg.toDouble())
                val cx = tmpRect.centerX()
                val cy = tmpRect.centerY()
                val half = max(tmpRect.width(), tmpRect.height()) / 2f
                val dx = (cos(angle) * half).toFloat()
                val dy = (sin(angle) * half).toFloat()
                val colors = fill.colors.toIntArray()
                if (colors.isNotEmpty()) {
                    fillPaint.shader = if (colors.size == 1) null else LinearGradient(
                        cx - dx, cy - dy, cx + dx, cy + dy, colors,
                        if (colors.size == 2) floatArrayOf(0f, 1f) else null, Shader.TileMode.CLAMP
                    )
                    if (colors.size == 1) {
                        fillPaint.color = colors[0]
                        fillPaint.alpha = a
                    } else {
                        fillPaint.alpha = a
                    }
                    fillPaint.style = Paint.Style.FILL
                    canvas.drawPath(path, fillPaint)
                    fillPaint.shader = null
                }
            }
            is FillSpec.Image -> {
                val bmp = assetResolver.loadBitmap(fill.asset) ?: return
                canvas.save()
                canvas.clipPath(path)
                path.computeBounds(tmpRect, true)
                drawBitmapFit(canvas, bmp, tmpRect, fill.fit, bitmapPaint)
                canvas.restore()
            }
        }
    }

    private fun drawBitmapFit(canvas: Canvas, bmp: Bitmap, dst: RectF, fit: com.sideroca.xiting.ui.core.model.ImageFit, paint: Paint) {
        val bw = bmp.width.toFloat()
        val bh = bmp.height.toFloat()
        if (bw <= 0f || bh <= 0f) return
        when (fit) {
            com.sideroca.xiting.ui.core.model.ImageFit.STRETCH -> {
                srcRect.set(0, 0, bmp.width, bmp.height)
                dstRect.set(dst.left.toInt(), dst.top.toInt(), dst.right.toInt(), dst.bottom.toInt())
                canvas.drawBitmap(bmp, srcRect, dstRect, paint)
            }
            com.sideroca.xiting.ui.core.model.ImageFit.CONTAIN -> {
                val s = min(dst.width() / bw, dst.height() / bh)
                val w = bw * s
                val h = bh * s
                val l = dst.left + (dst.width() - w) / 2f
                val t = dst.top + (dst.height() - h) / 2f
                srcRect.set(0, 0, bmp.width, bmp.height)
                dstRect.set(l.toInt(), t.toInt(), (l + w).toInt(), (t + h).toInt())
                canvas.drawBitmap(bmp, srcRect, dstRect, paint)
            }
            com.sideroca.xiting.ui.core.model.ImageFit.COVER -> {
                val s = max(dst.width() / bw, dst.height() / bh)
                val sw = min(bw, dst.width() / s)
                val sh = min(bh, dst.height() / s)
                val sx = ((bw - sw) / 2f).toInt()
                val sy = ((bh - sh) / 2f).toInt()
                srcRect.set(sx, sy, sx + sw.toInt(), sy + sh.toInt())
                dstRect.set(dst.left.toInt(), dst.top.toInt(), dst.right.toInt(), dst.bottom.toInt())
                canvas.drawBitmap(bmp, srcRect, dstRect, paint)
            }
        }
    }

    private fun drawLabel(canvas: Canvas, text: String, label: LabelSpec, r: RectF, scale: Float) {
        textPaint.textSize = max(1f, label.fontSize * scale)
        textPaint.color = label.color
        textPaint.isAntiAlias = true
        val alignment = when (label.align) {
            com.sideroca.xiting.ui.core.model.TextAlign.LEFT -> Layout.Alignment.ALIGN_NORMAL
            com.sideroca.xiting.ui.core.model.TextAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
            com.sideroca.xiting.ui.core.model.TextAlign.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
        }
        val layoutWidth = max(1, r.width().toInt())
        val builder = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, layoutWidth)
            .setAlignment(alignment)
            .setMaxLines(max(1, label.maxLines))
            .setEllipsize(TextUtils.TruncateAt.END)
            .setIncludePad(false)
        val layout = builder.build()
        val x = r.left + label.offsetX * scale
        val y = r.centerY() - layout.height / 2f + label.offsetY * scale
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }

    // ------------------------------------------------------------ geometry

    private fun buildShapePath(shape: ShapeSpec, r: RectF, scale: Float): Path {
        val p = Path()
        when (shape) {
            ShapeSpec.Rect -> p.addRect(r.left, r.top, r.right, r.bottom, Path.Direction.CW)
            is ShapeSpec.RoundRect -> {
                val rad = min(shape.radius * scale, min(r.width(), r.height()) / 2f)
                p.addRoundRect(r.left, r.top, r.right, r.bottom, rad, rad, Path.Direction.CW)
            }
            ShapeSpec.Circle -> p.addOval(r, Path.Direction.CW)
            ShapeSpec.Capsule -> {
                val rad = min(r.width(), r.height()) / 2f
                p.addRoundRect(r.left, r.top, r.right, r.bottom, rad, rad, Path.Direction.CW)
            }
            is ShapeSpec.Polygon -> {
                if (shape.points.size >= 3) {
                    val first = shape.points[0]
                    p.moveTo(r.left + first.x * r.width(), r.top + first.y * r.height())
                    for (i in 1 until shape.points.size) {
                        val pt = shape.points[i]
                        p.lineTo(r.left + pt.x * r.width(), r.top + pt.y * r.height())
                    }
                    p.close()
                }
            }
            is ShapeSpec.PathData -> {
                val parsed = PathParser.createPathFromPathData(shape.d)
                if (parsed != null) {
                    val m = Matrix()
                    m.setScale(scale, scale)
                    m.postTranslate(r.left, r.top)
                    parsed.transform(m)
                    p.set(parsed)
                }
            }
            is ShapeSpec.Mask -> p.addRect(r.left, r.top, r.right, r.bottom, Path.Direction.CW)
        }
        return p
    }

    // ------------------------------------------------------------ hit test + click

    private fun inverseTransformPoint(node: ResolvedNode, r: RectF, scale: Float, px: Float, py: Float): UiPoint? {
        val t = node.transform
        if (t.scaleX == 0f || t.scaleY == 0f) return null
        val cx = r.centerX() + t.translationX * scale
        val cy = r.centerY() + t.translationY * scale
        var dx = px - cx
        var dy = py - cy
        val rad = Math.toRadians(-t.rotationDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val rx = dx * c - dy * s
        val ry = dx * s + dy * c
        dx = rx / t.scaleX
        dy = ry / t.scaleY
        return UiPoint(dx + r.centerX(), dy + r.centerY())
    }

    private fun hitRect(rect: UiRect, hit: HitSpec, scale: Float): UiRect {
        var r = rect
        val minSize = hit.minSize
        if (r.width < minSize) r = UiRect(r.centerX - minSize / 2f, r.y, minSize, r.height)
        if (r.height < minSize) r = UiRect(r.x, r.centerY - minSize / 2f, r.width, minSize)
        val pad = hit.padding
        return if (pad != 0f) r.inset(-pad) else r
    }

    private fun hitShape(node: ResolvedNode, designRect: UiRect, local: UiPoint): Boolean {
        val shape = node.shape
        if (shape == null || !node.definition.hit.followShape) return true
        val r = RectF(designRect.x, designRect.y, designRect.right, designRect.bottom)
        val path = buildShapePath(shape, r, 1f)
        val bounds = RectF()
        path.computeBounds(bounds, true)
        val clip = Region(
            floor(bounds.left).toInt() - 1,
            floor(bounds.top).toInt() - 1,
            ceil(bounds.right).toInt() + 1,
            ceil(bounds.bottom).toInt() + 1,
        )
        val region = Region()
        region.setPath(path, clip)
        return region.contains(local.x.toInt(), local.y.toInt())
    }

    fun findNodeAt(viewX: Float, viewY: Float): ResolvedNode? {
        val p = page ?: return null
        val vt = viewportTransform(p)
        for (node in p.nodes.asReversed()) {
            if (!node.visible) continue
            val dr = vt.mapRect(node.rect)
            if (dr.width <= 0f || dr.height <= 0f) continue
            val r = RectF(dr.x, dr.y, dr.right, dr.bottom)
            val local = inverseTransformPoint(node, r, vt.scale, viewX, viewY) ?: continue
            val hr = hitRect(node.rect, node.definition.hit, vt.scale)
            if (!hr.contains(local.x, local.y)) continue
            if (hitShape(node, node.rect, local)) return node
        }
        return null
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                isPressed = true
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (kotlin.math.abs(event.x - downX) > touchSlop || kotlin.math.abs(event.y - downY) > touchSlop) {
                    isPressed = false
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                isPressed = false
                val moved = kotlin.math.abs(event.x - downX) > touchSlop || kotlin.math.abs(event.y - downY) > touchSlop
                if (!moved) {
                    val node = findNodeAt(event.x, event.y)
                    if (node != null) {
                        performClick()
                        onNodeClick?.invoke(node)
                        return true
                    }
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                isPressed = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
