package com.sideroca.xiting.ui.core.layout

import com.sideroca.xiting.ui.core.model.CanvasSpec
import com.sideroca.xiting.ui.core.model.DocumentMetadata
import com.sideroca.xiting.ui.core.model.FillSpec
import com.sideroca.xiting.ui.core.model.FitMode
import com.sideroca.xiting.ui.core.model.LabelOverride
import com.sideroca.xiting.ui.core.model.LabelSpec
import com.sideroca.xiting.ui.core.model.LayoutProfile
import com.sideroca.xiting.ui.core.model.Layer
import com.sideroca.xiting.ui.core.model.NodeDef
import com.sideroca.xiting.ui.core.model.NodeOverride
import com.sideroca.xiting.ui.core.model.NodeType
import com.sideroca.xiting.ui.core.model.PaintSpec
import com.sideroca.xiting.ui.core.model.ShapeSpec
import com.sideroca.xiting.ui.core.model.TransformSpec
import com.sideroca.xiting.ui.core.model.UiDocument
import com.sideroca.xiting.ui.core.model.UiRect
import com.sideroca.xiting.ui.core.model.Viewport
import com.sideroca.xiting.ui.core.model.ViewportTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutResolverTest {

    private val canvas = CanvasSpec(1373f, 3053f)

    private fun node(
        id: String,
        type: NodeType = NodeType.COMPONENT,
        rect: UiRect = UiRect(0f, 0f, 100f, 100f),
        behaviorId: String? = null,
        label: LabelSpec? = null,
        shape: ShapeSpec? = null,
        layer: Layer = Layer.CONTENT,
    ) = NodeDef(
        id = id,
        type = type,
        layer = layer,
        behaviorId = behaviorId,
        defaultGeometry = rect,
        defaultShape = shape,
        defaultPaint = PaintSpec(FillSpec.Solid(0xFF00AA88.toInt())),
        label = label,
    )

    private fun baseDoc(
        defaultOverrides: Map<String, NodeOverride> = emptyMap(),
        profilesExtra: Map<String, LayoutProfile> = emptyMap(),
        extraNodes: Map<String, NodeDef> = emptyMap(),
    ): UiDocument {
        val nodes = linkedMapOf(
            "card" to node("card", NodeType.SHAPE, UiRect(60f, 180f, 1253f, 900f), shape = ShapeSpec.RoundRect(48f)),
            "title" to node(
                "title", NodeType.TEXT, UiRect(120f, 260f, 900f, 120f),
                label = LabelSpec("标题", fontSize = 64f)
            ),
            "button" to node(
                "button", NodeType.COMPONENT, UiRect(120f, 1180f, 600f, 180f),
                behaviorId = "demo.click", shape = ShapeSpec.Capsule,
                label = LabelSpec("点我", fontSize = 48f, color = 0xFFFFFFFF.toInt()),
            ),
            "hidden" to node("hidden", NodeType.COMPONENT, UiRect(1f, 2f, 3f, 4f)),
        )
        nodes.putAll(extraNodes)
        val defaultProfile = LayoutProfile(
            id = "default",
            name = "原生布局",
            extends = null,
            overrides = defaultOverrides,
        )
        val profiles = linkedMapOf("default" to defaultProfile)
        profiles.putAll(profilesExtra)
        return UiDocument(
            metadata = DocumentMetadata(pageId = "demo", title = "Demo", canvas = canvas),
            nodes = nodes,
            profiles = profiles,
        )
    }

    @Test
    fun resolvesDefaultsAndAppliesDefaultProfileOverrides() {
        val doc = baseDoc(
            defaultOverrides = mapOf(
                "card" to NodeOverride(rect = UiRect(10f, 20f, 300f, 400f))
            )
        )
        val page = LayoutResolver.resolve(doc)
        assertEquals("default", page.profileId)
        assertEquals(UiRect(10f, 20f, 300f, 400f), page.node("card")!!.rect)
        assertEquals(UiRect(120f, 1180f, 600f, 180f), page.node("button")!!.rect)
        assertEquals("demo.click", page.node("button")!!.behaviorId)
        assertNull(page.background)
    }

    @Test
    fun inheritsDefaultProfileAndAppliesSparseOverride() {
        val ai = LayoutProfile(
            id = "ai",
            name = "AI 布局",
            extends = "default",
            background = com.sideroca.xiting.ui.core.model.BackgroundSpec(color = 0xFFFFFFFF.toInt()),
            overrides = mapOf(
                "button" to NodeOverride(
                    rect = UiRect(500f, 1900f, 500f, 500f),
                    transform = TransformSpec(rotationDeg = 12f, z = 5f),
                    shape = ShapeSpec.Circle,
                    label = LabelOverride(text = "AI 按钮", offsetX = 24f, offsetY = -10f, fontSize = 42f),
                )
            ),
            extraDecorNodes = listOf(
                NodeDef(
                    id = "star", type = NodeType.SHAPE, layer = Layer.DECOR,
                    defaultGeometry = UiRect(1000f, 100f, 120f, 120f),
                    defaultShape = ShapeSpec.Circle,
                    defaultPaint = PaintSpec(FillSpec.Solid(0xFFFFCC00.toInt())),
                )
            ),
            hidden = setOf("title"),
        )
        val doc = baseDoc(
            defaultOverrides = mapOf(
                "card" to NodeOverride(rect = UiRect(10f, 20f, 300f, 400f))
            ),
            profilesExtra = mapOf("ai" to ai),
        )
        val page = LayoutResolver.resolve(doc, "ai")
        // inherited from default profile
        assertEquals(UiRect(10f, 20f, 300f, 400f), page.node("card")!!.rect)
        // overridden by ai
        val button = page.node("button")!!
        assertEquals(UiRect(500f, 1900f, 500f, 500f), button.rect)
        assertEquals(12f, button.transform.rotationDeg)
        assertEquals(ShapeSpec.Circle, button.shape)
        assertEquals("AI 按钮", button.label!!.text)
        assertEquals(24f, button.label!!.offsetX)
        assertEquals(42f, button.label!!.fontSize)
        assertEquals("demo.click", button.behaviorId)
        // hidden explicitly
        assertFalse(page.node("title")!!.visible)
        // extra decor exists and has no behavior
        val star = page.node("star")
        assertNotNull(star)
        assertNull(star!!.behaviorId)
        // background from leaf
        assertEquals(0xFFFFFFFF.toInt(), page.background!!.color)
        // sorted ascending by layer then z
        assertTrue(page.nodes.indexOfFirst { it.id == "star" } < page.nodes.indexOfFirst { it.id == "card" })
    }

    @Test
    fun standaloneProfileDoesNotInheritDefaultOverridesButKeepsAllBusinessNodes() {
        val standalone = LayoutProfile(
            id = "standalone",
            name = "完全独立",
            extends = null,
            overrides = mapOf("button" to NodeOverride(rect = UiRect(5f, 6f, 7f, 8f)))
        )
        val doc = baseDoc(
            defaultOverrides = mapOf("card" to NodeOverride(rect = UiRect(10f, 20f, 300f, 400f))),
            profilesExtra = mapOf("standalone" to standalone),
        )
        val page = LayoutResolver.resolve(doc, "standalone")
        // default profile override is NOT inherited
        assertEquals(UiRect(60f, 180f, 1253f, 900f), page.node("card")!!.rect)
        // every business node still exists
        assertEquals(setOf("card", "title", "button", "hidden"), page.nodes.map { it.id }.toSet())
        assertEquals(UiRect(5f, 6f, 7f, 8f), page.node("button")!!.rect)
        assertTrue(page.node("hidden")!!.visible)
    }

    @Test
    fun newBusinessNodeAppearsAtDefaultPositionInOldProfile() {
        val ai = LayoutProfile(id = "ai", name = "旧档案", extends = "default")
        val doc = baseDoc(profilesExtra = mapOf("ai" to ai)).let { d ->
            val nodes = LinkedHashMap(d.nodes)
            nodes["newNode"] = node("newNode", NodeType.SHAPE, UiRect(333f, 444f, 55f, 66f))
            d.copy(nodes = nodes)
        }
        val page = LayoutResolver.resolve(doc, "ai")
        assertEquals(UiRect(333f, 444f, 55f, 66f), page.node("newNode")!!.rect)
        assertTrue(page.node("newNode")!!.visible)
    }

    @Test
    fun hiddenNodeCanBeUnhiddenByProfileVisibleOverride() {
        val doc = baseDoc(
            defaultOverrides = mapOf("hidden" to NodeOverride(visible = false)),
            profilesExtra = mapOf(
                "shown" to LayoutProfile(
                    id = "shown", name = "显示", extends = "default",
                    overrides = mapOf("hidden" to NodeOverride(visible = true))
                )
            )
        )
        assertFalse(LayoutResolver.resolve(doc, "default").node("hidden")!!.visible)
        assertTrue(LayoutResolver.resolve(doc, "shown").node("hidden")!!.visible)
    }

    @Test
    fun extraDecorNodeWithBehaviorIsRejected() {
        val bad = LayoutProfile(
            id = "bad", name = "bad", extends = "default",
            extraDecorNodes = listOf(
                node("ghost", NodeType.COMPONENT, behaviorId = "evil.action")
            )
        )
        val doc = baseDoc(profilesExtra = mapOf("bad" to bad))
        try {
            LayoutResolver.resolve(doc, "bad")
            throw AssertionError("expected LayoutResolutionException")
        } catch (e: LayoutResolutionException) {
            assertTrue(e.message!!.contains("behaviorId"))
        }
    }

    @Test
    fun extraDecorNodeCollidingWithBusinessNodeIsRejected() {
        val bad = LayoutProfile(
            id = "bad", name = "bad", extends = "default",
            extraDecorNodes = listOf(node("card", NodeType.SHAPE))
        )
        val doc = baseDoc(profilesExtra = mapOf("bad" to bad))
        try {
            LayoutResolver.resolve(doc, "bad")
            throw AssertionError("expected LayoutResolutionException")
        } catch (e: LayoutResolutionException) {
            assertTrue(e.message!!.contains("collides"))
        }
    }

    @Test
    fun inheritanceCycleIsRejected() {
        val doc = baseDoc(
            profilesExtra = mapOf(
                "a" to LayoutProfile("a", "A", extends = "b"),
                "b" to LayoutProfile("b", "B", extends = "a"),
            )
        )
        try {
            LayoutResolver.resolve(doc, "a")
            throw AssertionError("expected LayoutResolutionException")
        } catch (e: LayoutResolutionException) {
            assertTrue(e.message!!.contains("cycle"))
        }
    }

    @Test
    fun missingProfileIsRejected() {
        val doc = baseDoc()
        try {
            LayoutResolver.resolve(doc, "nope")
            throw AssertionError("expected LayoutResolutionException")
        } catch (e: LayoutResolutionException) {
            assertTrue(e.message!!.contains("not found"))
        }
    }

    @Test
    fun viewportTransformSupportsWidthAndContain() {
        val widthTransform = ViewportTransform(canvas, Viewport(1373f, 3053f, FitMode.WIDTH))
        assertEquals(1f, widthTransform.scale)
        assertEquals(UiRect(60f, 180f, 1253f, 900f), widthTransform.mapRect(UiRect(60f, 180f, 1253f, 900f)))

        val half = ViewportTransform(canvas, Viewport(686.5f, 2000f, FitMode.WIDTH))
        assertEquals(0.5f, half.scale)
        assertEquals(30f, half.mapX(60f))
        assertEquals(90f, half.mapY(180f))
        val p = half.unmapPoint(30f, 90f)
        assertEquals(60f, p.x)
        assertEquals(180f, p.y)

        val contain = ViewportTransform(canvas, Viewport(1000f, 1000f, FitMode.CONTAIN))
        val expectedScale = minOf(1000f / 1373f, 1000f / 3053f)
        assertEquals(expectedScale, contain.scale, 0.0001f)
        assertEquals((1000f - 1373f * expectedScale) / 2f, contain.offsetX, 0.001f)
        assertEquals(0f, contain.offsetY, 0.001f)
    }
}
