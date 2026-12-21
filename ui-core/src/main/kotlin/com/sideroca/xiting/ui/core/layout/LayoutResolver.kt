package com.sideroca.xiting.ui.core.layout

import com.sideroca.xiting.ui.core.model.IconOverride
import com.sideroca.xiting.ui.core.model.IconSpec
import com.sideroca.xiting.ui.core.model.LabelOverride
import com.sideroca.xiting.ui.core.model.LabelSpec
import com.sideroca.xiting.ui.core.model.LayoutProfile
import com.sideroca.xiting.ui.core.model.Layer
import com.sideroca.xiting.ui.core.model.NodeDef
import com.sideroca.xiting.ui.core.model.NodeOverride
import com.sideroca.xiting.ui.core.model.NodeType
import com.sideroca.xiting.ui.core.model.ProfileId
import com.sideroca.xiting.ui.core.model.ResolvedNode
import com.sideroca.xiting.ui.core.model.ResolvedPage
import com.sideroca.xiting.ui.core.model.UiDocument

class LayoutResolutionException(message: String) : IllegalArgumentException(message)

/**
 * Pure-JVM resolver: NodeDef defaults -> inherited profile chain (root to leaf) -> ResolvedPage.
 * Layout inheritance and business-node completeness are separate:
 * every business node always exists; omitted overrides fall back to NodeDef defaults.
 */
object LayoutResolver {

    fun resolve(
        document: UiDocument,
        profileId: ProfileId = document.defaultProfileId,
    ): ResolvedPage {
        val profile = document.profiles[profileId]
            ?: throw LayoutResolutionException("profile not found: $profileId")
        val chain = inheritanceChain(document, profile)
        val allNodes = LinkedHashMap(document.nodes)

        // Extra nodes are decoration only and cannot replace business nodes.
        for (p in chain) {
            for (extra in p.extraDecorNodes) {
                if (extra.behaviorId != null) {
                    throw LayoutResolutionException("extra decor node '${extra.id}' must not have behaviorId")
                }
                if (extra.type != NodeType.SHAPE && extra.type != NodeType.TEXT && extra.type != NodeType.IMAGE) {
                    throw LayoutResolutionException("extra decor node '${extra.id}' has unsupported type ${extra.type}")
                }
                if (document.nodes.containsKey(extra.id)) {
                    throw LayoutResolutionException("extra decor node '${extra.id}' collides with a business node")
                }
                allNodes[extra.id] = extra
            }
        }

        val resolved = ArrayList<ResolvedNode>(allNodes.size)
        for (def in allNodes.values) {
            var rect = def.defaultGeometry
            var transform = def.defaultTransform
            var shape = def.defaultShape
            var paint = def.defaultPaint
            var label = def.label
            var icon = def.icon
            var visible = def.visibleDefault
            var locked = def.lockedDefault
            var hit = def.hit
            var anchor = def.anchor

            for (p in chain) {
                val o = p.overrides[def.id] ?: continue
                rect = o.rect ?: rect
                transform = o.transform ?: transform
                shape = o.shape ?: shape
                paint = o.paint ?: paint
                label = applyLabelOverride(label, o.label)
                icon = applyIconOverride(icon, o.icon)
                visible = o.visible ?: visible
                locked = o.locked ?: locked
                hit = o.hit ?: hit
                anchor = o.anchor ?: anchor
            }
            if (chain.any { def.id in it.hidden }) visible = false

            // Anchor is recorded in the model; v1 viewport scaling is uniform canvas -> viewport.
            if (anchor != null && anchor.marginLeft < 0f) {
                throw LayoutResolutionException("negative margin on node ${def.id}")
            }

            resolved.add(
                ResolvedNode(
                    definition = def.copy(anchor = anchor),
                    rect = rect,
                    transform = transform,
                    shape = shape,
                    paint = paint,
                    label = label,
                    icon = icon,
                    visible = visible,
                    locked = locked,
                )
            )
        }

        val sorted = resolved.sortedWith(
            compareBy<ResolvedNode> { layerOrder(it.layer) }
                .thenBy { it.transform.z }
                .thenBy { it.id }
        )
        val background = chain.asReversed().firstNotNullOfOrNull { it.background }
        return ResolvedPage(
            pageId = document.metadata.pageId,
            title = document.metadata.title,
            canvas = document.metadata.canvas,
            profileId = profile.id,
            nodes = sorted,
            background = background,
        )
    }

    private fun inheritanceChain(document: UiDocument, start: LayoutProfile): List<LayoutProfile> {
        val out = ArrayList<LayoutProfile>()
        val visited = HashSet<String>()
        var current: LayoutProfile? = start
        while (current != null) {
            if (!visited.add(current.id)) {
                throw LayoutResolutionException("layout profile inheritance cycle at '${current.id}'")
            }
            out.add(current)
            val parentId = current.extends ?: break
            current = document.profiles[parentId]
                ?: throw LayoutResolutionException("profile '${current.id}' extends missing profile '$parentId'")
        }
        out.reverse()
        return out
    }

    private fun applyLabelOverride(base: LabelSpec?, o: LabelOverride?): LabelSpec? {
        if (o == null) return base
        val b = base ?: LabelSpec()
        return b.copy(
            text = o.text ?: b.text,
            offsetX = o.offsetX ?: b.offsetX,
            offsetY = o.offsetY ?: b.offsetY,
            fontSize = o.fontSize ?: b.fontSize,
            color = o.color ?: b.color,
            align = o.align ?: b.align,
            maxLines = o.maxLines ?: b.maxLines,
            autoShrink = o.autoShrink ?: b.autoShrink,
            visible = o.visible ?: b.visible,
        )
    }

    private fun applyIconOverride(base: IconSpec?, o: IconOverride?): IconSpec? {
        if (o == null) return base
        val b = base ?: IconSpec()
        return b.copy(
            asset = o.asset ?: b.asset,
            offsetX = o.offsetX ?: b.offsetX,
            offsetY = o.offsetY ?: b.offsetY,
            width = o.width ?: b.width,
            height = o.height ?: b.height,
            tint = if (o.tintProvided) o.tint else b.tint,
            visible = o.visible ?: b.visible,
        )
    }

    private fun layerOrder(layer: Layer): Int = when (layer) {
        Layer.BACKGROUND -> 0
        Layer.DECOR -> 1
        Layer.CONTENT -> 2
        Layer.OVERLAY -> 3
    }
}
