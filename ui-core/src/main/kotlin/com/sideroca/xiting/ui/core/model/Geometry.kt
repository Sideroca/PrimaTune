package com.sideroca.xiting.ui.core.model

/** Page design canvas. All node coordinates are in these design units. */
data class CanvasSpec(
    val width: Float,
    val height: Float,
    val baselineDensity: Float = 3.495f,
) {
    init {
        require(width > 0f && height > 0f) { "canvas must be positive" }
    }
}

data class UiPoint(val x: Float, val y: Float)

data class UiRect(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
) {
    val right: Float get() = x + width
    val bottom: Float get() = y + height
    val centerX: Float get() = x + width / 2f
    val centerY: Float get() = y + height / 2f

    fun contains(px: Float, py: Float): Boolean =
        px >= x && px <= right && py >= y && py <= bottom

    fun translate(dx: Float, dy: Float): UiRect = copy(x = x + dx, y = y + dy)
    fun inset(d: Float): UiRect = copy(x = x + d, y = y + d, width = width - 2 * d, height = height - 2 * d)
}

data class TransformSpec(
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val rotationDeg: Float = 0f,
    val translationX: Float = 0f,
    val translationY: Float = 0f,
    val z: Float = 0f,
)

enum class HorizontalAnchor { LEFT, CENTER, RIGHT }
enum class VerticalAnchor { TOP, CENTER, BOTTOM }

/** Optional responsive anchor; v1 resolver maps design canvas to viewport (see ViewportTransform). */
data class AnchorSpec(
    val horizontal: HorizontalAnchor = HorizontalAnchor.LEFT,
    val vertical: VerticalAnchor = VerticalAnchor.TOP,
    val marginLeft: Float = 0f,
    val marginTop: Float = 0f,
    val marginRight: Float = 0f,
    val marginBottom: Float = 0f,
)

enum class FitMode { WIDTH, CONTAIN }

data class Viewport(val width: Float, val height: Float, val fitMode: FitMode = FitMode.WIDTH) {
    init {
        require(width > 0f && height > 0f) { "viewport must be positive" }
    }
}

data class Transform2D(val scaleX: Float, val scaleY: Float, val rotationDeg: Float, val tx: Float, val ty: Float) {
    companion object {
        val IDENTITY = Transform2D(1f, 1f, 0f, 0f, 0f)
    }
}

class ViewportTransform(
    val canvas: CanvasSpec,
    val viewport: Viewport,
) {
    val scale: Float
    val offsetX: Float
    val offsetY: Float

    init {
        val sx = viewport.width / canvas.width
        val sy = viewport.height / canvas.height
        when (viewport.fitMode) {
            FitMode.WIDTH -> {
                scale = sx
                offsetX = 0f
                offsetY = 0f
            }
            FitMode.CONTAIN -> {
                scale = minOf(sx, sy)
                offsetX = (viewport.width - canvas.width * scale) / 2f
                offsetY = (viewport.height - canvas.height * scale) / 2f
            }
        }
    }

    fun mapX(x: Float): Float = offsetX + x * scale
    fun mapY(y: Float): Float = offsetY + y * scale
    fun mapPoint(p: UiPoint): UiPoint = UiPoint(mapX(p.x), mapY(p.y))
    fun mapRect(r: UiRect): UiRect = UiRect(mapX(r.x), mapY(r.y), r.width * scale, r.height * scale)

    fun unmapX(x: Float): Float = (x - offsetX) / scale
    fun unmapY(y: Float): Float = (y - offsetY) / scale
    fun unmapPoint(x: Float, y: Float): UiPoint = UiPoint(unmapX(x), unmapY(y))
}
