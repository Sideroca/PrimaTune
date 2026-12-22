package com.sideroca.xiting.ui.renderer

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import com.sideroca.xiting.ui.core.model.FitMode
import com.sideroca.xiting.ui.core.model.ResolvedPage
import com.sideroca.xiting.ui.core.model.Viewport
import com.sideroca.xiting.ui.core.model.ViewportTransform

/**
 * M1 minimal page host: Canvas scene + native Host layer.
 * Host nodes are real Android Views placed over the Canvas at the resolved node rect.
 * Scroll is provided by wrapping this view in a native ScrollView; height follows canvas aspect ratio.
 */
class UiPageView @JvmOverloads constructor(
    context: Context,
    attrs: android.util.AttributeSet? = null,
) : FrameLayout(context, attrs) {

    val scene: UiSceneView = UiSceneView(context).also {
        addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }
    private val hostLayer: FrameLayout = FrameLayout(context).also {
        addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }
    private val hosts = LinkedHashMap<String, View>()
    private var page: ResolvedPage? = null
    private var fitMode: FitMode = FitMode.WIDTH

    fun setPage(page: ResolvedPage?, fitMode: FitMode = FitMode.WIDTH) {
        this.page = page
        this.fitMode = fitMode
        scene.setPage(page, fitMode)
        requestLayout()
        post { syncHosts() }
    }

    fun getPage(): ResolvedPage? = page

    fun viewportTransform(): ViewportTransform? {
        val p = page ?: return null
        if (width <= 0 || height <= 0) return null
        return ViewportTransform(
            p.canvas,
            Viewport(width.toFloat(), height.toFloat(), fitMode)
        )
    }

    fun setAssetResolver(resolver: AssetResolver) = scene.setAssetResolver(resolver)

    fun setOnNodeClickListener(listener: ((com.sideroca.xiting.ui.core.model.ResolvedNode) -> Unit)?) =
        scene.setOnNodeClickListener(listener)

    fun setNodeText(nodeId: String, text: String) = scene.setNodeText(nodeId, text)

    fun bindHost(nodeId: String, view: View) {
        hosts.remove(nodeId)?.let { old -> (old.parent as? android.view.ViewGroup)?.removeView(old) }
        hosts[nodeId] = view
        if (view.parent != null) (view.parent as? android.view.ViewGroup)?.removeView(view)
        hostLayer.addView(view)
        requestLayout()
        post { syncHosts() }
    }

    fun host(nodeId: String): View? = hosts[nodeId]

    fun clearHosts() {
        hostLayer.removeAllViews()
        hosts.clear()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val p = page
        val width = MeasureSpec.getSize(widthMeasureSpec)
        if (p != null && MeasureSpec.getMode(heightMeasureSpec) != MeasureSpec.EXACTLY && width > 0) {
            val h = (width.toFloat() * p.canvas.height / p.canvas.width).toInt().coerceAtLeast(1)
            setMeasuredDimension(width, h)
            // measure children at this size
            val ws = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY)
            val hs = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
            for (i in 0 until childCount) getChildAt(i).measure(ws, hs)
            return
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        syncHosts()
    }

    private fun syncHosts() {
        val p = page ?: return
        val vt = ViewportTransform(
            p.canvas,
            Viewport(width.coerceAtLeast(1).toFloat(), height.coerceAtLeast(1).toFloat(), fitMode)
        )
        for ((id, view) in hosts) {
            val node = p.node(id)
            if (node == null || !node.visible) {
                view.visibility = View.GONE
                continue
            }
            view.visibility = View.VISIBLE
            val r = vt.mapRect(node.rect)
            val l = r.x.toInt()
            val t = r.y.toInt()
            val w = r.width.toInt().coerceAtLeast(1)
            val h = r.height.toInt().coerceAtLeast(1)
            view.layout(l, t, l + w, t + h)
            // Host rotation is intentionally unsupported in v1 (engine capability rule).
            view.translationX = 0f
            view.translationY = 0f
        }
    }
}
