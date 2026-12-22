package com.sideroca.xiting.ui.renderer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.sideroca.xiting.ui.core.model.ResolvedNode
import com.sideroca.xiting.ui.core.model.UiRect
import kotlin.math.max
import kotlin.math.min

/**
 * M1 basic editor overlay for UiPageView:
 * - touch a node to select; drag to move (NODE mode) or move its label (LABEL mode)
 * - drag bottom-right handle to resize (NODE mode)
 * - empty-space touches pass through to the parent ScrollView
 */
class UiPageEditorOverlay(context: Context, private val pageView: UiPageView) : View(context) {

    enum class Mode { NODE, LABEL }

    var mode: Mode = Mode.NODE
        set(value) { field = value; invalidate() }
    var selectedId: String? = null
        set(value) { field = value; invalidate() }
    var onNodeRectChanged: ((String, UiRect) -> Unit)? = null
    var onLabelOffsetChanged: ((String, Float, Float) -> Unit)? = null

    private val density = context.resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x223CE0C8
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.5f)
        color = 0xFF20B8A6.toInt()
    }
    private val handleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF20B8A6.toInt()
    }
    private val handleStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
        color = Color.WHITE
    }

    private var active = false
    private var resizing = false
    private var downX = 0f
    private var downY = 0f
    private var startRect = UiRect(0f, 0f, 1f, 1f)
    private var startLabelDx = 0f
    private var startLabelDy = 0f
    private var scale = 1f

    private fun selectedNode(): ResolvedNode? {
        val id = selectedId ?: return null
        return pageView.getPage()?.node(id)
    }

    private fun screenRect(node: ResolvedNode): RectF? {
        val page = pageView.getPage() ?: return null
        val vt = pageView.viewportTransform() ?: return null
        val r = vt.mapRect(node.rect)
        return RectF(r.x, r.y, r.right, r.bottom)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val node = selectedNode() ?: return
        val r = screenRect(node) ?: return
        canvas.drawRoundRect(r, dp(8f), dp(8f), fillPaint)
        canvas.drawRoundRect(r, dp(8f), dp(8f), linePaint)
        // bottom-right resize handle
        val h = dp(18f)
        val hs = RectF(r.right - h, r.bottom - h, r.right + h, r.bottom + h)
        canvas.drawRoundRect(hs, dp(5f), dp(5f), handleFill)
        canvas.drawRoundRect(hs, dp(5f), dp(5f), handleStroke)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val page = pageView.getPage() ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val node = pageView.scene.findNodeAt(event.x, event.y)
                if (node == null) {
                    selectedId = null
                    return false
                }
                selectedId = node.id
                val r = screenRect(node) ?: return false
                val h = dp(26f)
                resizing = mode == Mode.NODE && event.x >= r.right - h && event.x <= r.right + h &&
                        event.y >= r.bottom - h && event.y <= r.bottom + h
                downX = event.x
                downY = event.y
                startRect = node.rect
                startLabelDx = node.label?.offsetX ?: 0f
                startLabelDy = node.label?.offsetY ?: 0f
                scale = pageView.viewportTransform()?.scale ?: 1f
                active = true
                parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!active) return false
                val dx = (event.x - downX) / scale
                val dy = (event.y - downY) / scale
                val id = selectedId ?: return true
                if (resizing) {
                    val w = max(24f, startRect.width + dx)
                    val h = max(24f, startRect.height + dy)
                    onNodeRectChanged?.invoke(id, startRect.copy(width = w, height = h))
                } else if (mode == Mode.LABEL) {
                    onLabelOffsetChanged?.invoke(id, startLabelDx + dx, startLabelDy + dy)
                } else {
                    onNodeRectChanged?.invoke(id, startRect.translate(dx, dy))
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (active) {
                    active = false
                    resizing = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    return true
                }
            }
        }
        return false
    }
}
