package com.sideroca.xiting.ui.core.codec

import com.sideroca.xiting.ui.core.model.AnchorSpec
import com.sideroca.xiting.ui.core.model.BackgroundSpec
import com.sideroca.xiting.ui.core.model.FillSpec
import com.sideroca.xiting.ui.core.model.FitMode
import com.sideroca.xiting.ui.core.model.HorizontalAnchor
import com.sideroca.xiting.ui.core.model.IconOverride
import com.sideroca.xiting.ui.core.model.IconSpec
import com.sideroca.xiting.ui.core.model.ImageFit
import com.sideroca.xiting.ui.core.model.LabelOverride
import com.sideroca.xiting.ui.core.model.LabelSpec
import com.sideroca.xiting.ui.core.model.LayoutProfile
import com.sideroca.xiting.ui.core.model.Layer
import com.sideroca.xiting.ui.core.model.NodeDef
import com.sideroca.xiting.ui.core.model.NodeOverride
import com.sideroca.xiting.ui.core.model.NodeType
import com.sideroca.xiting.ui.core.model.PackFileEntry
import com.sideroca.xiting.ui.core.model.PaintSpec
import com.sideroca.xiting.ui.core.model.ShadowSpec
import com.sideroca.xiting.ui.core.model.ShapeDefaults
import com.sideroca.xiting.ui.core.model.ShapeSpec
import com.sideroca.xiting.ui.core.model.StrokeSpec
import com.sideroca.xiting.ui.core.model.TextAlign
import com.sideroca.xiting.ui.core.model.ThemePackKind
import com.sideroca.xiting.ui.core.model.ThemePackManifest
import com.sideroca.xiting.ui.core.model.ThemeTokens
import com.sideroca.xiting.ui.core.model.TransformSpec
import com.sideroca.xiting.ui.core.model.UiPoint
import com.sideroca.xiting.ui.core.model.UiRect
import com.sideroca.xiting.ui.core.model.VerticalAnchor
import java.util.Locale

object ThemePackCodec {

    const val ENGINE_VERSION = "0.1.0"
    const val SUPPORTED_SCHEMA_VERSION = 1

    // ---------------------------------------------------------------- colors

    fun colorToHex(c: Int): String {
        val a = (c ushr 24) and 0xFF
        val r = (c ushr 16) and 0xFF
        val g = (c ushr 8) and 0xFF
        val b = c and 0xFF
        return if (a == 0xFF) {
            String.format(Locale.US, "#%02X%02X%02X", r, g, b)
        } else {
            String.format(Locale.US, "#%02X%02X%02X%02X", a, r, g, b)
        }
    }

    fun parseColor(s: String): Int {
        val t = s.trim()
        if (!t.startsWith("#")) throw JsonException("bad color '$s'")
        val h = t.substring(1)
        return try {
            when (h.length) {
                6 -> (0xFF000000L or h.toLong(16)).toInt()
                8 -> h.toLong(16).toInt()
                else -> throw JsonException("bad color '$s'")
            }
        } catch (_: NumberFormatException) {
            throw JsonException("bad color '$s'")
        }
    }

    // ---------------------------------------------------------------- manifest

    fun encodeManifest(m: ThemePackManifest): JsonValue.Obj = jsonObject(
        "schemaVersion" to jsonNumber(m.schemaVersion),
        "engineVersion" to jsonString(m.engineVersion),
        "minEngineVersion" to jsonString(m.minEngineVersion),
        "id" to jsonString(m.id),
        "name" to jsonString(m.name),
        "version" to jsonString(m.version),
        "kind" to jsonString(m.kind.name.lowercase(Locale.US)),
        "pages" to jsonStrings(m.pages),
        "files" to jsonArray(m.files.map {
            jsonObject(
                "path" to jsonString(it.path),
                "sha256" to jsonString(it.sha256),
                "bytes" to jsonNumber(it.bytes),
            )
        }),
        "createdAt" to m.createdAt?.let { jsonString(it) },
    )

    fun decodeManifest(v: JsonValue): ThemePackManifest {
        val o = v as? JsonValue.Obj ?: throw JsonException("manifest must be object")
        val schema = o.optInt("schemaVersion") ?: throw JsonException("manifest.schemaVersion missing")
        if (schema > SUPPORTED_SCHEMA_VERSION) {
            throw JsonException("unsupported schemaVersion $schema (engine supports $SUPPORTED_SCHEMA_VERSION)")
        }
        if (schema < 1) throw JsonException("invalid schemaVersion $schema")
        val kind = try {
            ThemePackKind.valueOf((o.optString("kind") ?: "full").uppercase(Locale.US))
        } catch (_: IllegalArgumentException) {
            throw JsonException("invalid kind '${o.optString("kind")}'")
        }
        val files = o.optArr("files")?.items?.map { fv ->
            val fo = fv as? JsonValue.Obj ?: throw JsonException("manifest.files entry must be object")
            PackFileEntry(
                path = fo.optString("path") ?: throw JsonException("manifest file path missing"),
                sha256 = fo.optString("sha256") ?: throw JsonException("manifest file sha256 missing"),
                bytes = fo.optLong("bytes") ?: throw JsonException("manifest file bytes missing"),
            )
        }.orEmpty()
        return ThemePackManifest(
            schemaVersion = schema,
            engineVersion = o.optString("engineVersion") ?: throw JsonException("manifest.engineVersion missing"),
            minEngineVersion = o.optString("minEngineVersion") ?: "0.1.0",
            id = o.optString("id") ?: throw JsonException("manifest.id missing"),
            name = o.optString("name") ?: throw JsonException("manifest.name missing"),
            version = o.optString("version") ?: "1.0.0",
            kind = kind,
            pages = o.optArr("pages")?.items?.map { it.asStringOrNull() ?: throw JsonException("pages entry must string") }.orEmpty(),
            files = files,
            createdAt = o.optString("createdAt"),
        )
    }

    // ---------------------------------------------------------------- theme

    fun encodeTheme(t: ThemeTokens): JsonValue.Obj = jsonObject(
        "paletteRef" to t.paletteRef?.let { jsonString(it) },
        "colors" to jsonObject(t.colors.entries.map { it.key to jsonString(colorToHex(it.value)) }.toTypedArray()),
        "derived" to jsonObject(t.derived.entries.map { it.key to jsonString(colorToHex(it.value)) }.toTypedArray()),
        "shapeDefaults" to jsonObject(
            "cardRadius" to t.shapeDefaults.cardRadius?.let { jsonNumber(it) },
            "btnRadius" to t.shapeDefaults.btnRadius?.let { jsonNumber(it) },
            "elev" to t.shapeDefaults.elev?.let { jsonNumber(it) },
            "solidBtn" to t.shapeDefaults.solidBtn?.let { jsonBool(it) },
        ),
        "fontFamily" to t.fontFamily?.let { jsonString(it) },
        "animationDefaults" to jsonObject(
            t.animationDefaults.entries.map { it.key to jsonNumber(it.value) }.toTypedArray()
        ),
    )

    fun decodeTheme(v: JsonValue): ThemeTokens {
        val o = v as? JsonValue.Obj ?: throw JsonException("theme must be object")
        val colors = o.optObj("colors")?.fields?.mapValues { parseColor(it.value.asStringOrNull() ?: throw JsonException("color must be string")) }.orEmpty()
        val derived = o.optObj("derived")?.fields?.mapValues { parseColor(it.value.asStringOrNull() ?: throw JsonException("derived color must be string")) }.orEmpty()
        val sd = o.optObj("shapeDefaults")
        val anim = o.optObj("animationDefaults")?.fields?.mapValues { it.value.asFloatOrNull() ?: throw JsonException("animation value must number") }.orEmpty()
        return ThemeTokens(
            paletteRef = o.optString("paletteRef"),
            colors = colors,
            derived = derived,
            shapeDefaults = ShapeDefaults(
                cardRadius = sd?.optFloat("cardRadius"),
                btnRadius = sd?.optFloat("btnRadius"),
                elev = sd?.optFloat("elev"),
                solidBtn = sd?.optBool("solidBtn"),
            ),
            fontFamily = o.optString("fontFamily"),
            animationDefaults = anim,
        )
    }

    // ---------------------------------------------------------------- layout

    fun encodeLayout(p: LayoutProfile): JsonValue.Obj = jsonObject(
        "id" to jsonString(p.id),
        "name" to jsonString(p.name),
        "extends" to p.extends?.let { jsonString(it) },
        "background" to p.background?.let { encodeBackground(it) },
        "overrides" to jsonObject(p.overrides.entries.map { it.key to encodeNodeOverride(it.value) }.toTypedArray()),
        "extraDecorNodes" to jsonArray(p.extraDecorNodes.map { encodeNodeDef(it) }),
        "hidden" to jsonStrings(p.hidden),
    )

    fun decodeLayout(v: JsonValue): LayoutProfile {
        val o = v as? JsonValue.Obj ?: throw JsonException("layout must be object")
        val overrides = LinkedHashMap<String, NodeOverride>()
        o.optObj("overrides")?.fields?.forEach { (k, ov) -> overrides[k] = decodeNodeOverride(ov) }
        val extras = o.optArr("extraDecorNodes")?.items?.map { decodeNodeDef(it) }.orEmpty()
        val hidden = o.optArr("hidden")?.items?.map { it.asStringOrNull() ?: throw JsonException("hidden entry must string") }?.toSet().orEmpty()
        return LayoutProfile(
            id = o.optString("id") ?: throw JsonException("layout.id missing"),
            name = o.optString("name") ?: throw JsonException("layout.name missing"),
            extends = o.optString("extends"),
            background = o.fields["background"]?.let { decodeBackground(it) },
            overrides = overrides,
            extraDecorNodes = extras,
            hidden = hidden,
        )
    }

    private fun encodeBackground(b: BackgroundSpec): JsonValue.Obj = jsonObject(
        "color" to b.color?.let { jsonString(colorToHex(it)) },
        "asset" to b.asset?.let { jsonString(it) },
        "fit" to jsonString(b.fit.name.lowercase(Locale.US)),
    )

    private fun decodeBackground(v: JsonValue): BackgroundSpec {
        val o = v as? JsonValue.Obj ?: throw JsonException("background must be object")
        return BackgroundSpec(
            color = o.optString("color")?.let { parseColor(it) },
            asset = o.optString("asset"),
            fit = enumOr(o.optString("fit"), ImageFit.COVER) { ImageFit.valueOf(it.uppercase(Locale.US)) },
        )
    }

    private fun encodeNodeOverride(o: NodeOverride): JsonValue.Obj = jsonObject(
        "rect" to o.rect?.let { encodeRect(it) },
        "transform" to o.transform?.let { encodeTransform(it) },
        "shape" to o.shape?.let { encodeShape(it) },
        "paint" to o.paint?.let { encodePaint(it) },
        "label" to o.label?.let { encodeLabelOverride(it) },
        "icon" to o.icon?.let { encodeIconOverride(it) },
        "visible" to o.visible?.let { jsonBool(it) },
        "locked" to o.locked?.let { jsonBool(it) },
        "hit" to o.hit?.let { encodeHit(it) },
        "anchor" to o.anchor?.let { encodeAnchor(it) },
    )

    private fun decodeNodeOverride(v: JsonValue): NodeOverride {
        val o = v as? JsonValue.Obj ?: throw JsonException("node override must be object")
        return NodeOverride(
            rect = o.optObj("rect")?.let { decodeRect(it) },
            transform = o.optObj("transform")?.let { decodeTransform(it) },
            shape = o.optObj("shape")?.let { decodeShape(it) },
            paint = o.optObj("paint")?.let { decodePaint(it) },
            label = o.optObj("label")?.let { decodeLabelOverride(it) },
            icon = o.optObj("icon")?.let { decodeIconOverride(it) },
            visible = o.optBool("visible"),
            locked = o.optBool("locked"),
            hit = o.optObj("hit")?.let { decodeHit(it) },
            anchor = o.optObj("anchor")?.let { decodeAnchor(it) },
        )
    }

    private fun encodeLabelOverride(l: LabelOverride): JsonValue.Obj = jsonObject(
        "text" to l.text?.let { jsonString(it) },
        "offsetX" to l.offsetX?.let { jsonNumber(it) },
        "offsetY" to l.offsetY?.let { jsonNumber(it) },
        "fontSize" to l.fontSize?.let { jsonNumber(it) },
        "color" to l.color?.let { jsonString(colorToHex(it)) },
        "align" to l.align?.let { jsonString(it.name.lowercase(Locale.US)) },
        "maxLines" to l.maxLines?.let { jsonNumber(it) },
        "autoShrink" to l.autoShrink?.let { jsonBool(it) },
        "visible" to l.visible?.let { jsonBool(it) },
    )

    private fun decodeLabelOverride(v: JsonValue): LabelOverride {
        val o = v as? JsonValue.Obj ?: throw JsonException("label override must be object")
        return LabelOverride(
            text = o.optString("text"),
            offsetX = o.optFloat("offsetX"),
            offsetY = o.optFloat("offsetY"),
            fontSize = o.optFloat("fontSize"),
            color = o.optString("color")?.let { parseColor(it) },
            align = o.optString("align")?.let { enumOr(null, null) { TextAlign.valueOf(it.uppercase(Locale.US)) } },
            maxLines = o.optInt("maxLines"),
            autoShrink = o.optBool("autoShrink"),
            visible = o.optBool("visible"),
        )
    }

    private fun encodeIconOverride(i: IconOverride): JsonValue.Obj = jsonObject(
        "asset" to i.asset?.let { jsonString(it) },
        "offsetX" to i.offsetX?.let { jsonNumber(it) },
        "offsetY" to i.offsetY?.let { jsonNumber(it) },
        "width" to i.width?.let { jsonNumber(it) },
        "height" to i.height?.let { jsonNumber(it) },
        "tint" to if (i.tintProvided) (i.tint?.let { jsonString(colorToHex(it)) } ?: JsonValue.Null) else null,
        "visible" to i.visible?.let { jsonBool(it) },
    )

    private fun decodeIconOverride(v: JsonValue): IconOverride {
        val o = v as? JsonValue.Obj ?: throw JsonException("icon override must be object")
        val tintProvided = o.fields.containsKey("tint")
        return IconOverride(
            asset = o.optString("asset"),
            offsetX = o.optFloat("offsetX"),
            offsetY = o.optFloat("offsetY"),
            width = o.optFloat("width"),
            height = o.optFloat("height"),
            tint = o.optString("tint")?.let { parseColor(it) },
            tintProvided = tintProvided,
            visible = o.optBool("visible"),
        )
    }

    private fun encodeLabel(l: LabelSpec): JsonValue.Obj = jsonObject(
        "text" to jsonString(l.text),
        "offsetX" to jsonNumber(l.offsetX),
        "offsetY" to jsonNumber(l.offsetY),
        "fontSize" to jsonNumber(l.fontSize),
        "color" to jsonString(colorToHex(l.color)),
        "align" to jsonString(l.align.name.lowercase(Locale.US)),
        "maxLines" to jsonNumber(l.maxLines),
        "autoShrink" to jsonBool(l.autoShrink),
        "visible" to jsonBool(l.visible),
    )

    private fun decodeLabel(v: JsonValue): LabelSpec {
        val o = v as? JsonValue.Obj ?: throw JsonException("label must be object")
        return LabelSpec(
            text = o.optString("text") ?: "",
            offsetX = o.optFloat("offsetX") ?: 0f,
            offsetY = o.optFloat("offsetY") ?: 0f,
            fontSize = o.optFloat("fontSize") ?: 14f,
            color = o.optString("color")?.let { parseColor(it) } ?: 0xFF1F2329.toInt(),
            align = enumOr(o.optString("align"), TextAlign.CENTER) { TextAlign.valueOf(it.uppercase(Locale.US)) },
            maxLines = o.optInt("maxLines") ?: 1,
            autoShrink = o.optBool("autoShrink") ?: false,
            visible = o.optBool("visible") ?: true,
        )
    }

    private fun encodeIcon(i: IconSpec): JsonValue.Obj = jsonObject(
        "asset" to jsonString(i.asset),
        "offsetX" to jsonNumber(i.offsetX),
        "offsetY" to jsonNumber(i.offsetY),
        "width" to jsonNumber(i.width),
        "height" to jsonNumber(i.height),
        "tint" to i.tint?.let { jsonString(colorToHex(it)) },
        "visible" to jsonBool(i.visible),
    )

    private fun decodeIcon(v: JsonValue): IconSpec {
        val o = v as? JsonValue.Obj ?: throw JsonException("icon must be object")
        return IconSpec(
            asset = o.optString("asset") ?: "",
            offsetX = o.optFloat("offsetX") ?: 0f,
            offsetY = o.optFloat("offsetY") ?: 0f,
            width = o.optFloat("width") ?: 24f,
            height = o.optFloat("height") ?: 24f,
            tint = o.optString("tint")?.let { parseColor(it) },
            visible = o.optBool("visible") ?: true,
        )
    }

    private fun encodeNodeDef(n: NodeDef): JsonValue.Obj = jsonObject(
        "id" to jsonString(n.id),
        "type" to jsonString(n.type.name.lowercase(Locale.US)),
        "layer" to jsonString(n.layer.name.lowercase(Locale.US)),
        "parentId" to n.parentId?.let { jsonString(it) },
        "behaviorId" to n.behaviorId?.let { jsonString(it) },
        "geometry" to encodeRect(n.defaultGeometry),
        "transform" to encodeTransform(n.defaultTransform),
        "shape" to n.defaultShape?.let { encodeShape(it) },
        "paint" to n.defaultPaint?.let { encodePaint(it) },
        "label" to n.label?.let { encodeLabel(it) },
        "icon" to n.icon?.let { encodeIcon(it) },
        "visibleDefault" to jsonBool(n.visibleDefault),
        "lockedDefault" to jsonBool(n.lockedDefault),
        "selectable" to jsonBool(n.selectable),
        "editable" to jsonBool(n.editable),
        "hostKind" to n.hostKind?.let { jsonString(it.name.lowercase(Locale.US)) },
        "hit" to encodeHit(n.hit),
        "templateId" to n.templateId?.let { jsonString(it) },
        "childIds" to jsonStrings(n.childIds),
        "anchor" to n.anchor?.let { encodeAnchor(it) },
    )

    private fun decodeNodeDef(v: JsonValue): NodeDef {
        val o = v as? JsonValue.Obj ?: throw JsonException("node def must be object")
        return NodeDef(
            id = o.optString("id") ?: throw JsonException("node.id missing"),
            type = enumOr(o.optString("type"), null) { NodeType.valueOf(it.uppercase(Locale.US)) }
                ?: throw JsonException("node.type missing"),
            layer = enumOr(o.optString("layer"), Layer.CONTENT) { Layer.valueOf(it.uppercase(Locale.US)) },
            parentId = o.optString("parentId"),
            behaviorId = o.optString("behaviorId"),
            defaultGeometry = o.optObj("geometry")?.let { decodeRect(it) } ?: throw JsonException("node.geometry missing"),
            defaultTransform = o.optObj("transform")?.let { decodeTransform(it) } ?: TransformSpec(),
            defaultShape = o.optObj("shape")?.let { decodeShape(it) },
            defaultPaint = o.optObj("paint")?.let { decodePaint(it) },
            label = o.optObj("label")?.let { decodeLabel(it) },
            icon = o.optObj("icon")?.let { decodeIcon(it) },
            visibleDefault = o.optBool("visibleDefault") ?: true,
            lockedDefault = o.optBool("lockedDefault") ?: false,
            selectable = o.optBool("selectable") ?: false,
            editable = o.optBool("editable") ?: false,
            hostKind = o.optString("hostKind")?.let { enumOr(it, null) { HostKindCodec.valueOf(it.uppercase(Locale.US)) } },
            hit = o.optObj("hit")?.let { decodeHit(it) } ?: HitSpecCodec.default,
            templateId = o.optString("templateId"),
            childIds = o.optArr("childIds")?.items?.map { it.asStringOrNull() ?: throw JsonException("childId must string") }.orEmpty(),
            anchor = o.optObj("anchor")?.let { decodeAnchor(it) },
        )
    }

    // aliases to keep NodeDef decoder readable without extra imports
    private object HostKindCodec {
        fun valueOf(s: String) = com.sideroca.xiting.ui.core.model.HostKind.valueOf(s)
    }

    private object HitSpecCodec {
        val default = com.sideroca.xiting.ui.core.model.HitSpec()
    }

    private fun encodeRect(r: UiRect): JsonValue.Obj = jsonObject(
        "x" to jsonNumber(r.x), "y" to jsonNumber(r.y),
        "width" to jsonNumber(r.width), "height" to jsonNumber(r.height),
    )

    private fun decodeRect(v: JsonValue): UiRect {
        val o = v as? JsonValue.Obj ?: throw JsonException("rect must be object")
        return UiRect(
            x = o.optFloat("x") ?: throw JsonException("rect.x missing"),
            y = o.optFloat("y") ?: throw JsonException("rect.y missing"),
            width = o.optFloat("width") ?: throw JsonException("rect.width missing"),
            height = o.optFloat("height") ?: throw JsonException("rect.height missing"),
        )
    }

    private fun encodeTransform(t: TransformSpec): JsonValue.Obj = jsonObject(
        "scaleX" to jsonNumber(t.scaleX), "scaleY" to jsonNumber(t.scaleY),
        "rotationDeg" to jsonNumber(t.rotationDeg),
        "translationX" to jsonNumber(t.translationX), "translationY" to jsonNumber(t.translationY),
        "z" to jsonNumber(t.z),
    )

    private fun decodeTransform(v: JsonValue): TransformSpec {
        val o = v as? JsonValue.Obj ?: throw JsonException("transform must be object")
        return TransformSpec(
            scaleX = o.optFloat("scaleX") ?: 1f,
            scaleY = o.optFloat("scaleY") ?: 1f,
            rotationDeg = o.optFloat("rotationDeg") ?: 0f,
            translationX = o.optFloat("translationX") ?: 0f,
            translationY = o.optFloat("translationY") ?: 0f,
            z = o.optFloat("z") ?: 0f,
        )
    }

    private fun encodeShape(s: ShapeSpec): JsonValue.Obj = when (s) {
        ShapeSpec.Rect -> jsonObject("type" to jsonString("rect"))
        is ShapeSpec.RoundRect -> jsonObject("type" to jsonString("roundrect"), "radius" to jsonNumber(s.radius))
        ShapeSpec.Circle -> jsonObject("type" to jsonString("circle"))
        ShapeSpec.Capsule -> jsonObject("type" to jsonString("capsule"))
        is ShapeSpec.Polygon -> jsonObject(
            "type" to jsonString("polygon"),
            "points" to jsonArray(s.points.map { jsonObject("x" to jsonNumber(it.x), "y" to jsonNumber(it.y)) }),
        )
        is ShapeSpec.PathData -> jsonObject("type" to jsonString("path"), "d" to jsonString(s.d))
        is ShapeSpec.Mask -> jsonObject("type" to jsonString("mask"), "asset" to jsonString(s.asset))
    }

    private fun decodeShape(v: JsonValue): ShapeSpec {
        val o = v as? JsonValue.Obj ?: throw JsonException("shape must be object")
        return when (val t = o.optString("type")) {
            "rect" -> ShapeSpec.Rect
            "roundrect" -> ShapeSpec.RoundRect(o.optFloat("radius") ?: throw JsonException("roundrect.radius missing"))
            "circle" -> ShapeSpec.Circle
            "capsule" -> ShapeSpec.Capsule
            "polygon" -> ShapeSpec.Polygon(
                o.optArr("points")?.items?.map { pv ->
                    val po = pv as? JsonValue.Obj ?: throw JsonException("polygon point must object")
                    UiPoint(po.optFloat("x") ?: throw JsonException("point.x missing"), po.optFloat("y") ?: throw JsonException("point.y missing"))
                } ?: throw JsonException("polygon.points missing")
            )
            "path" -> ShapeSpec.PathData(o.optString("d") ?: throw JsonException("path.d missing"))
            "mask" -> ShapeSpec.Mask(o.optString("asset") ?: throw JsonException("mask.asset missing"))
            else -> throw JsonException("unknown shape type '$t'")
        }
    }

    private fun encodePaint(p: PaintSpec): JsonValue.Obj = jsonObject(
        "fill" to p.fill?.let { encodeFill(it) },
        "stroke" to p.stroke?.let { encodeStroke(it) },
        "shadow" to p.shadow?.let { encodeShadow(it) },
        "alpha" to jsonNumber(p.alpha),
    )

    private fun decodePaint(v: JsonValue): PaintSpec {
        val o = v as? JsonValue.Obj ?: throw JsonException("paint must be object")
        return PaintSpec(
            fill = o.optObj("fill")?.let { decodeFill(it) },
            stroke = o.optObj("stroke")?.let { decodeStroke(it) },
            shadow = o.optObj("shadow")?.let { decodeShadow(it) },
            alpha = o.optFloat("alpha") ?: 1f,
        )
    }

    private fun encodeFill(f: FillSpec): JsonValue.Obj = when (f) {
        is FillSpec.Solid -> jsonObject("type" to jsonString("solid"), "color" to jsonString(colorToHex(f.color)))
        is FillSpec.LinearGradient -> jsonObject(
            "type" to jsonString("linearGradient"),
            "colors" to jsonArray(f.colors.map { jsonString(colorToHex(it)) }),
            "angleDeg" to jsonNumber(f.angleDeg),
        )
        is FillSpec.Image -> jsonObject(
            "type" to jsonString("image"),
            "asset" to jsonString(f.asset),
            "fit" to jsonString(f.fit.name.lowercase(Locale.US)),
        )
    }

    private fun decodeFill(v: JsonValue): FillSpec {
        val o = v as? JsonValue.Obj ?: throw JsonException("fill must be object")
        return when (val t = o.optString("type")) {
            "solid" -> FillSpec.Solid(parseColor(o.optString("color") ?: throw JsonException("solid.color missing")))
            "linearGradient" -> FillSpec.LinearGradient(
                colors = o.optArr("colors")?.items?.map { parseColor(it.asStringOrNull() ?: throw JsonException("gradient color must string")) }
                    ?: throw JsonException("gradient.colors missing"),
                angleDeg = o.optFloat("angleDeg") ?: 0f,
            )
            "image" -> FillSpec.Image(
                asset = o.optString("asset") ?: throw JsonException("image.asset missing"),
                fit = enumOr(o.optString("fit"), ImageFit.COVER) { ImageFit.valueOf(it.uppercase(Locale.US)) },
            )
            else -> throw JsonException("unknown fill type '$t'")
        }
    }

    private fun encodeStroke(s: StrokeSpec): JsonValue.Obj = jsonObject(
        "color" to jsonString(colorToHex(s.color)), "width" to jsonNumber(s.width), "alpha" to jsonNumber(s.alpha),
    )

    private fun decodeStroke(v: JsonValue): StrokeSpec {
        val o = v as? JsonValue.Obj ?: throw JsonException("stroke must be object")
        return StrokeSpec(
            color = parseColor(o.optString("color") ?: throw JsonException("stroke.color missing")),
            width = o.optFloat("width") ?: throw JsonException("stroke.width missing"),
            alpha = o.optFloat("alpha") ?: 1f,
        )
    }

    private fun encodeShadow(s: ShadowSpec): JsonValue.Obj = jsonObject(
        "color" to jsonString(colorToHex(s.color)), "radius" to jsonNumber(s.radius),
        "dx" to jsonNumber(s.dx), "dy" to jsonNumber(s.dy),
    )

    private fun decodeShadow(v: JsonValue): ShadowSpec {
        val o = v as? JsonValue.Obj ?: throw JsonException("shadow must be object")
        return ShadowSpec(
            color = parseColor(o.optString("color") ?: throw JsonException("shadow.color missing")),
            radius = o.optFloat("radius") ?: 8f,
            dx = o.optFloat("dx") ?: 0f,
            dy = o.optFloat("dy") ?: 2f,
        )
    }

    private fun encodeHit(h: com.sideroca.xiting.ui.core.model.HitSpec): JsonValue.Obj = jsonObject(
        "padding" to jsonNumber(h.padding), "minSize" to jsonNumber(h.minSize), "followShape" to jsonBool(h.followShape),
    )

    private fun decodeHit(v: JsonValue): com.sideroca.xiting.ui.core.model.HitSpec {
        val o = v as? JsonValue.Obj ?: throw JsonException("hit must be object")
        return com.sideroca.xiting.ui.core.model.HitSpec(
            padding = o.optFloat("padding") ?: 0f,
            minSize = o.optFloat("minSize") ?: 44f,
            followShape = o.optBool("followShape") ?: true,
        )
    }

    private fun encodeAnchor(a: AnchorSpec): JsonValue.Obj = jsonObject(
        "horizontal" to jsonString(a.horizontal.name.lowercase(Locale.US)),
        "vertical" to jsonString(a.vertical.name.lowercase(Locale.US)),
        "marginLeft" to jsonNumber(a.marginLeft), "marginTop" to jsonNumber(a.marginTop),
        "marginRight" to jsonNumber(a.marginRight), "marginBottom" to jsonNumber(a.marginBottom),
    )

    private fun decodeAnchor(v: JsonValue): AnchorSpec {
        val o = v as? JsonValue.Obj ?: throw JsonException("anchor must be object")
        return AnchorSpec(
            horizontal = enumOr(o.optString("horizontal"), HorizontalAnchor.LEFT) { HorizontalAnchor.valueOf(it.uppercase(Locale.US)) },
            vertical = enumOr(o.optString("vertical"), VerticalAnchor.TOP) { VerticalAnchor.valueOf(it.uppercase(Locale.US)) },
            marginLeft = o.optFloat("marginLeft") ?: 0f,
            marginTop = o.optFloat("marginTop") ?: 0f,
            marginRight = o.optFloat("marginRight") ?: 0f,
            marginBottom = o.optFloat("marginBottom") ?: 0f,
        )
    }

    private fun <T> enumOr(raw: String?, fallback: T?, parse: (String) -> T): T? {
        if (raw == null) return fallback
        return try {
            parse(raw)
        } catch (_: IllegalArgumentException) {
            fallback
        }
    }
}
