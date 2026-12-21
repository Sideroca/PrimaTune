package com.sideroca.xiting.ui.core.model

typealias NodeId = String
typealias ProfileId = String
typealias PageId = String

enum class NodeType { SHAPE, TEXT, IMAGE, COMPONENT, CONTAINER, HOST, LIST, EFFECT, SCENE }

enum class Layer { BACKGROUND, DECOR, CONTENT, OVERLAY }

enum class HostKind { INPUT, SELECTABLE_TEXT, LIST, WEBVIEW, CUSTOM }

enum class TextAlign { LEFT, CENTER, RIGHT }

enum class ImageFit { COVER, CONTAIN, STRETCH }

sealed interface ShapeSpec {
    data object Rect : ShapeSpec
    data class RoundRect(val radius: Float) : ShapeSpec
    data object Circle : ShapeSpec
    data object Capsule : ShapeSpec
    data class Polygon(val points: List<UiPoint>) : ShapeSpec
    data class PathData(val d: String) : ShapeSpec
    data class Mask(val asset: String) : ShapeSpec
}

sealed interface FillSpec {
    data class Solid(val color: Int) : FillSpec
    data class LinearGradient(val colors: List<Int>, val angleDeg: Float = 0f) : FillSpec
    data class Image(val asset: String, val fit: ImageFit = ImageFit.COVER) : FillSpec
}

data class StrokeSpec(val color: Int, val width: Float, val alpha: Float = 1f)

data class ShadowSpec(
    val color: Int,
    val radius: Float = 8f,
    val dx: Float = 0f,
    val dy: Float = 2f,
)

data class PaintSpec(
    val fill: FillSpec? = null,
    val stroke: StrokeSpec? = null,
    val shadow: ShadowSpec? = null,
    val alpha: Float = 1f,
)

data class LabelSpec(
    val text: String = "",
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val fontSize: Float = 14f,
    val color: Int = 0xFF1F2329.toInt(),
    val align: TextAlign = TextAlign.CENTER,
    val maxLines: Int = 1,
    val autoShrink: Boolean = false,
    val visible: Boolean = true,
)

data class IconSpec(
    val asset: String = "",
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val width: Float = 24f,
    val height: Float = 24f,
    val tint: Int? = null,
    val visible: Boolean = true,
)

data class HitSpec(
    val padding: Float = 0f,
    val minSize: Float = 44f,
    val followShape: Boolean = true,
)

data class NodeDef(
    val id: NodeId,
    val type: NodeType,
    val layer: Layer = Layer.CONTENT,
    val parentId: NodeId? = null,
    val behaviorId: String? = null,
    val defaultGeometry: UiRect,
    val defaultTransform: TransformSpec = TransformSpec(),
    val defaultShape: ShapeSpec? = null,
    val defaultPaint: PaintSpec? = null,
    val label: LabelSpec? = null,
    val icon: IconSpec? = null,
    val visibleDefault: Boolean = true,
    val lockedDefault: Boolean = false,
    val selectable: Boolean = false,
    val editable: Boolean = false,
    val hostKind: HostKind? = null,
    val hit: HitSpec = HitSpec(),
    val templateId: String? = null,
    val childIds: List<NodeId> = emptyList(),
    val anchor: AnchorSpec? = null,
)

/** Runtime-only state; never persisted in a layout profile. */
data class NodeState(
    val pressed: Boolean = false,
    val focused: Boolean = false,
    val enabled: Boolean = true,
    val textOverride: String? = null,
    val visibleOverride: Boolean? = null,
    val progress: Float = 0f,
)

data class ResolvedNode(
    val definition: NodeDef,
    val rect: UiRect,
    val transform: TransformSpec,
    val shape: ShapeSpec?,
    val paint: PaintSpec?,
    val label: LabelSpec?,
    val icon: IconSpec?,
    val visible: Boolean,
    val locked: Boolean,
) {
    val id: NodeId get() = definition.id
    val type: NodeType get() = definition.type
    val layer: Layer get() = definition.layer
    val behaviorId: String? get() = definition.behaviorId
    val z: Float get() = transform.z
}

data class ResolvedPage(
    val pageId: PageId,
    val title: String,
    val canvas: CanvasSpec,
    val profileId: ProfileId,
    val nodes: List<ResolvedNode>,
    val background: BackgroundSpec?,
) {
    fun node(id: NodeId): ResolvedNode? = nodes.firstOrNull { it.id == id }
}

data class BackgroundSpec(
    val color: Int? = null,
    val asset: String? = null,
    val fit: ImageFit = ImageFit.COVER,
)
