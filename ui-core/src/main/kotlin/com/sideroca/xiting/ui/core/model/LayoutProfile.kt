package com.sideroca.xiting.ui.core.model

data class LabelOverride(
    val text: String? = null,
    val offsetX: Float? = null,
    val offsetY: Float? = null,
    val fontSize: Float? = null,
    val color: Int? = null,
    val align: TextAlign? = null,
    val maxLines: Int? = null,
    val autoShrink: Boolean? = null,
    val visible: Boolean? = null,
)

data class IconOverride(
    val asset: String? = null,
    val offsetX: Float? = null,
    val offsetY: Float? = null,
    val width: Float? = null,
    val height: Float? = null,
    val tint: Int? = null,
    val tintProvided: Boolean = false,
    val visible: Boolean? = null,
)

data class NodeOverride(
    val rect: UiRect? = null,
    val transform: TransformSpec? = null,
    val shape: ShapeSpec? = null,
    val paint: PaintSpec? = null,
    val label: LabelOverride? = null,
    val icon: IconOverride? = null,
    val visible: Boolean? = null,
    val locked: Boolean? = null,
    val hit: HitSpec? = null,
    val anchor: AnchorSpec? = null,
)

/**
 * A visual layout of one page.
 * - `extends` controls property inheritance only.
 * - Business nodes always exist from UiDocument.nodes; missing overrides fall back to NodeDef defaults.
 * - `hidden` explicitly hides a business node in this profile.
 * - `extraDecorNodes` may only add non-behavioral decoration (SHAPE/TEXT/IMAGE, behaviorId == null).
 */
data class LayoutProfile(
    val id: ProfileId,
    val name: String,
    val extends: ProfileId? = "default",
    val background: BackgroundSpec? = null,
    val overrides: Map<NodeId, NodeOverride> = emptyMap(),
    val extraDecorNodes: List<NodeDef> = emptyList(),
    val hidden: Set<NodeId> = emptySet(),
)
