package com.sideroca.xiting.ui.demo

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.sideroca.xiting.ui.core.layout.LayoutResolver
import com.sideroca.xiting.ui.core.model.BackgroundSpec
import com.sideroca.xiting.ui.core.model.CanvasSpec
import com.sideroca.xiting.ui.core.model.DocumentMetadata
import com.sideroca.xiting.ui.core.model.FillSpec
import com.sideroca.xiting.ui.core.model.IconSpec
import com.sideroca.xiting.ui.core.model.LabelOverride
import com.sideroca.xiting.ui.core.model.LabelSpec
import com.sideroca.xiting.ui.core.model.LayoutProfile
import com.sideroca.xiting.ui.core.model.Layer
import com.sideroca.xiting.ui.core.model.NodeDef
import com.sideroca.xiting.ui.core.model.NodeOverride
import com.sideroca.xiting.ui.core.model.NodeType
import com.sideroca.xiting.ui.core.model.PaintSpec
import com.sideroca.xiting.ui.core.model.ShapeSpec
import com.sideroca.xiting.ui.core.model.StrokeSpec
import com.sideroca.xiting.ui.core.model.TextAlign
import com.sideroca.xiting.ui.core.model.TransformSpec
import com.sideroca.xiting.ui.core.model.UiDocument
import com.sideroca.xiting.ui.core.model.UiPoint
import com.sideroca.xiting.ui.core.model.UiRect
import com.sideroca.xiting.ui.renderer.MapAssetResolver
import com.sideroca.xiting.ui.renderer.UiSceneView
import kotlin.math.cos
import kotlin.math.sin

/** M0 dev-only demo page: proves data model -> resolver -> Canvas renderer -> click -> profile switch. */
class UiDemoActivity : Activity() {

    private lateinit var scene: UiSceneView
    private lateinit var status: TextView
    private var clicks = 0
    private var currentProfile = "default"
    private val document: UiDocument by lazy { buildDemoDocument() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this)
        root.setBackgroundColor(Color.rgb(242, 237, 230))
        scene = UiSceneView(this)
        scene.setAssetResolver(MapAssetResolver(demoAssets()))
        root.addView(
            scene,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(0xCC111111.toInt())
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        status = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            text = "default · 点击 +0"
        }
        bar.addView(status, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dp(8); rightMargin = dp(4)
        })
        bar.addView(Button(this).apply {
            text = "默认布局"
            setOnClickListener { showProfile("default") }
        }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { rightMargin = dp(4) })
        bar.addView(Button(this).apply {
            text = "AI 布局"
            setOnClickListener { showProfile("ai") }
        }, LinearLayout.LayoutParams(0, dp(44), 1f))
        root.addView(bar, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ).apply { bottomMargin = dp(24) })

        scene.setOnNodeClickListener { node ->
            if (node.behaviorId == "demo.click") {
                clicks++
                scene.setNodeText("demo.button", "点击 $clicks")
                updateStatus()
            }
        }
        setContentView(root)
        showProfile("default")
    }

    private fun showProfile(profileId: String) {
        currentProfile = profileId
        scene.setPage(LayoutResolver.resolve(document, profileId))
        updateStatus()
    }

    private fun updateStatus() {
        status.text = "$currentProfile · 点击 $clicks"
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

    private fun buildDemoDocument(): UiDocument {
        val canvas = CanvasSpec(1373f, 3053f)
        val teal = 0xFF5AA4AE.toInt()
        val teal2 = 0xFF86CBD5.toInt()
        val ink = 0xFF33454F.toInt()
        val dim = 0xFF5E7585.toInt()
        val cardBg = 0xFFF7FCFC.toInt()
        val line = 0xFF9FBFBF.toInt()

        val nodes = linkedMapOf(
            "demo.card" to NodeDef(
                id = "demo.card", type = NodeType.SHAPE, layer = Layer.CONTENT,
                defaultGeometry = UiRect(60f, 180f, 1253f, 900f),
                defaultShape = ShapeSpec.RoundRect(64f),
                defaultPaint = PaintSpec(
                    fill = FillSpec.Solid(cardBg),
                    stroke = StrokeSpec(line, 4f)
                ),
            ),
            "demo.heading" to NodeDef(
                id = "demo.heading", type = NodeType.TEXT, layer = Layer.CONTENT,
                defaultGeometry = UiRect(130f, 270f, 1000f, 170f),
                label = LabelSpec("夕汀 UI 引擎 · M0", fontSize = 72f, color = ink, align = TextAlign.LEFT),
            ),
            "demo.sub" to NodeDef(
                id = "demo.sub", type = NodeType.TEXT, layer = Layer.CONTENT,
                defaultGeometry = UiRect(130f, 470f, 1000f, 100f),
                label = LabelSpec("同一业务节点 · 两套布局", fontSize = 40f, color = dim, align = TextAlign.LEFT),
            ),
            "demo.hero" to NodeDef(
                id = "demo.hero", type = NodeType.SHAPE, layer = Layer.CONTENT,
                defaultGeometry = UiRect(930f, 260f, 260f, 260f),
                defaultShape = ShapeSpec.Circle,
                defaultPaint = PaintSpec(fill = FillSpec.LinearGradient(listOf(teal, teal2), 45f)),
                defaultTransform = TransformSpec(z = 1f),
            ),
            "demo.image" to NodeDef(
                id = "demo.image", type = NodeType.IMAGE, layer = Layer.CONTENT,
                defaultGeometry = UiRect(920f, 1170f, 300f, 300f),
                defaultShape = ShapeSpec.RoundRect(48f),
                defaultPaint = PaintSpec(fill = FillSpec.Image("assets/images/demo.png", com.sideroca.xiting.ui.core.model.ImageFit.COVER)),
            ),
            "demo.button" to NodeDef(
                id = "demo.button", type = NodeType.COMPONENT, layer = Layer.CONTENT,
                behaviorId = "demo.click",
                defaultGeometry = UiRect(130f, 1220f, 700f, 190f),
                defaultShape = ShapeSpec.Capsule,
                defaultPaint = PaintSpec(fill = FillSpec.Solid(teal)),
                label = LabelSpec("点我 +0", fontSize = 52f, color = Color.WHITE, align = TextAlign.CENTER),
                icon = IconSpec("assets/icons/plus.png", offsetX = -260f, offsetY = 0f, width = 64f, height = 64f),
                defaultTransform = TransformSpec(z = 2f),
            ),
        )

        val defaultProfile = LayoutProfile(
            id = "default", name = "原生布局", extends = null,
            background = BackgroundSpec(color = 0xFFF2EDE6.toInt()),
        )

        val starPoints = (0 until 10).map { i ->
            val angle = Math.toRadians(-90.0 + i * 36.0)
            val radius = if (i % 2 == 0) 0.5f else 0.22f
            UiPoint(0.5f + (cos(angle) * radius).toFloat(), 0.5f + (sin(angle) * radius).toFloat())
        }
        val aiProfile = LayoutProfile(
            id = "ai", name = "AI 布局", extends = "default",
            background = BackgroundSpec(color = 0xFFDCEFF2.toInt()),
            overrides = mapOf(
                "demo.card" to NodeOverride(
                    rect = UiRect(120f, 330f, 620f, 1400f),
                    shape = ShapeSpec.RoundRect(120f),
                    paint = PaintSpec(fill = FillSpec.LinearGradient(listOf(0xFFF7FCFC.toInt(), 0xFFD6ECF0.toInt()), 90f)),
                ),
                "demo.heading" to NodeOverride(
                    rect = UiRect(200f, 460f, 780f, 180f),
                    transform = TransformSpec(rotationDeg = -6f),
                    label = LabelOverride(text = "AI 主题布局", fontSize = 76f),
                ),
                "demo.sub" to NodeOverride(
                    rect = UiRect(220f, 690f, 760f, 110f),
                    label = LabelOverride(text = "完全不同的位置与形状", offsetX = 18f, offsetY = 10f),
                ),
                "demo.hero" to NodeOverride(
                    rect = UiRect(760f, 420f, 220f, 220f),
                    shape = ShapeSpec.Polygon(starPoints),
                    paint = PaintSpec(fill = FillSpec.Solid(0xFFFFCC66.toInt())),
                ),
                "demo.image" to NodeOverride(
                    rect = UiRect(240f, 1900f, 260f, 260f),
                    shape = ShapeSpec.Circle,
                ),
                "demo.button" to NodeOverride(
                    rect = UiRect(560f, 1880f, 560f, 560f),
                    shape = ShapeSpec.Circle,
                    paint = PaintSpec(fill = FillSpec.LinearGradient(listOf(teal, teal2), 90f)),
                    label = LabelOverride(text = "AI 按钮", offsetX = 0f, offsetY = 130f, fontSize = 48f),
                    icon = com.sideroca.xiting.ui.core.model.IconOverride(offsetX = 0f, offsetY = -100f),
                ),
            ),
            extraDecorNodes = listOf(
                NodeDef(
                    id = "decor.star", type = NodeType.SHAPE, layer = Layer.DECOR,
                    defaultGeometry = UiRect(1000f, 600f, 180f, 180f),
                    defaultShape = ShapeSpec.Polygon(starPoints),
                    defaultPaint = PaintSpec(fill = FillSpec.Solid(0xFFFFD27A.toInt())),
                )
            ),
        )

        return UiDocument(
            metadata = DocumentMetadata(pageId = "demo", title = "UI Engine M0 Demo", canvas = canvas),
            nodes = nodes,
            profiles = linkedMapOf("default" to defaultProfile, "ai" to aiProfile),
            defaultProfileId = "default",
        )
    }

    private fun demoAssets(): Map<String, Bitmap> {
        val plus = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        Canvas(plus).apply {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; strokeWidth = 14f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
            drawLine(64f, 24f, 64f, 104f, p)
            drawLine(24f, 64f, 104f, 64f, p)
        }
        val img = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        Canvas(img).apply {
            drawColor(0xFF2E59A7.toInt())
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD6ECF0.toInt() }
            drawCircle(128f, 128f, 70f, p)
            p.color = 0xFFFFCC66.toInt()
            drawCircle(128f, 128f, 34f, p)
            p.color = Color.WHITE
            p.textSize = 42f
            p.typeface = Typeface.DEFAULT_BOLD
            p.textAlign = Paint.Align.CENTER
            drawText("UI", 128f, 145f, p)
        }
        return mapOf(
            "assets/icons/plus.png" to plus,
            "assets/images/demo.png" to img,
        )
    }
}
