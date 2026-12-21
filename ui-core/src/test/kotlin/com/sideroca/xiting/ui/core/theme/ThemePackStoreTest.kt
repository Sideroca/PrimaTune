package com.sideroca.xiting.ui.core.theme

import com.sideroca.xiting.ui.core.model.FillSpec
import com.sideroca.xiting.ui.core.model.IconOverride
import com.sideroca.xiting.ui.core.model.LabelOverride
import com.sideroca.xiting.ui.core.model.LayoutProfile
import com.sideroca.xiting.ui.core.model.Layer
import com.sideroca.xiting.ui.core.model.NodeDef
import com.sideroca.xiting.ui.core.model.NodeOverride
import com.sideroca.xiting.ui.core.model.NodeType
import com.sideroca.xiting.ui.core.model.PaintSpec
import com.sideroca.xiting.ui.core.model.ShapeDefaults
import com.sideroca.xiting.ui.core.model.ShapeSpec
import com.sideroca.xiting.ui.core.model.TextAlign
import com.sideroca.xiting.ui.core.model.ThemePack
import com.sideroca.xiting.ui.core.model.ThemePackKind
import com.sideroca.xiting.ui.core.model.ThemePackManifest
import com.sideroca.xiting.ui.core.model.ThemeTokens
import com.sideroca.xiting.ui.core.model.TransformSpec
import com.sideroca.xiting.ui.core.model.UiPoint
import com.sideroca.xiting.ui.core.model.UiRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ThemePackStoreTest {

    private fun samplePack(id: String = "demo-pack", paletteRef: String = "tea"): ThemePack {
        val default = LayoutProfile(
            id = "default",
            name = "原生布局",
            extends = null,
            overrides = mapOf(
                "button" to NodeOverride(rect = UiRect(120f, 1180f, 600f, 180f))
            ),
        )
        val ai = LayoutProfile(
            id = "ai",
            name = "AI 布局",
            extends = "default",
            background = com.sideroca.xiting.ui.core.model.BackgroundSpec(asset = "assets/backgrounds/bg.png"),
            overrides = mapOf(
                "button" to NodeOverride(
                    rect = UiRect(500f, 1900f, 500f, 500f),
                    transform = TransformSpec(rotationDeg = 30f, z = 2f),
                    shape = ShapeSpec.PathData("M 0 0 L 100 0 L 50 100 Z"),
                    paint = PaintSpec(FillSpec.LinearGradient(listOf(0xFF112233.toInt(), 0xFF445566.toInt()), 45f)),
                    label = LabelOverride(text = "AI", offsetX = 12f, offsetY = -8f, align = TextAlign.LEFT),
                    icon = IconOverride(asset = "assets/icons/star.png", tint = 0xFFFFFFFF.toInt(), tintProvided = true),
                    visible = true,
                )
            ),
            extraDecorNodes = listOf(
                NodeDef(
                    id = "decor.star",
                    type = NodeType.SHAPE,
                    layer = Layer.DECOR,
                    defaultGeometry = UiRect(10f, 20f, 30f, 40f),
                    defaultShape = ShapeSpec.Polygon(listOf(UiPoint(0f, 0f), UiPoint(1f, 0f), UiPoint(0.5f, 1f))),
                    defaultPaint = PaintSpec(FillSpec.Solid(0xFFFFCC00.toInt())),
                )
            ),
            hidden = setOf("title"),
        )
        return ThemePack(
            manifest = ThemePackManifest(
                schemaVersion = 1,
                engineVersion = "0.1.0",
                minEngineVersion = "0.1.0",
                id = id,
                name = "Demo Pack",
                version = "1.2.3",
                kind = ThemePackKind.FULL,
            ),
            theme = ThemeTokens(
                paletteRef = paletteRef,
                colors = mapOf("bg" to 0xFFF7FCFC.toInt(), "accent" to 0xFF5AA4AE.toInt()),
                derived = mapOf("gen" to 0xFF86CBD5.toInt()),
                shapeDefaults = ShapeDefaults(cardRadius = 16f, btnRadius = 12f, elev = 0f, solidBtn = true),
                fontFamily = "default",
                animationDefaults = mapOf("pressMs" to 90f),
            ),
            layouts = mapOf("demo" to linkedMapOf("default" to default, "ai" to ai)),
        )
    }

    private val assets = mapOf(
        "assets/backgrounds/bg.png" to byteArrayOf(1, 2, 3, 4),
        "assets/icons/star.png" to byteArrayOf(9, 8, 7),
    )

    private fun <T> withTempDir(name: String, block: (File) -> T): T {
        val dir = File(System.getProperty("java.io.tmpdir"), "xiting-ui-test-$name-${System.nanoTime()}")
        if (!dir.mkdirs()) error("cannot create temp dir $dir")
        try {
            return block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun exportAndReadRoundTrip() = withTempDir("roundtrip") { root ->
        val pack = samplePack()
        val dir = File(root, "pack")
        ThemePackStore.export(pack, dir, assets)
        assertTrue(File(dir, "manifest.json").isFile)
        assertTrue(File(dir, "theme.json").isFile)
        assertTrue(File(dir, "layouts/demo/default.json").isFile)
        assertTrue(File(dir, "layouts/demo/ai.json").isFile)
        assertTrue(File(dir, "assets/backgrounds/bg.png").isFile)

        val read = ThemePackStore.read(dir)
        assertEquals("demo-pack", read.manifest.id)
        assertEquals("1.2.3", read.manifest.version)
        assertEquals(ThemePackKind.FULL, read.manifest.kind)
        assertEquals(listOf("demo"), read.manifest.pages)
        assertTrue(read.manifest.files.any { it.path == "theme.json" })
        assertTrue(read.manifest.files.any { it.path == "layouts/demo/ai.json" })
        assertTrue(read.manifest.files.any { it.path == "assets/icons/star.png" })
        assertEquals(pack.theme, read.theme)
        assertEquals(pack.layouts["demo"]!!["default"], read.layouts["demo"]!!["default"])
        assertEquals(pack.layouts["demo"]!!["ai"], read.layouts["demo"]!!["ai"])
        assertEquals("AI", read.layouts["demo"]!!["ai"]!!.overrides["button"]!!.label!!.text)
        assertEquals(true, read.layouts["demo"]!!["ai"]!!.overrides["button"]!!.icon!!.tintProvided)
    }

    @Test
    fun corruptedFileIsRejected() = withTempDir("checksum") { root ->
        val dir = File(root, "pack")
        ThemePackStore.export(samplePack(), dir, assets)
        File(dir, "assets/backgrounds/bg.png").writeBytes(byteArrayOf(99, 99))
        try {
            ThemePackStore.read(dir)
            throw AssertionError("expected failure")
        } catch (e: Exception) {
            assertTrue(e.message.orEmpty().contains("mismatch") || e.message.orEmpty().contains("size"))
        }
    }

    @Test
    fun missingFileIsRejected() = withTempDir("missing") { root ->
        val dir = File(root, "pack")
        ThemePackStore.export(samplePack(), dir, assets)
        File(dir, "theme.json").delete()
        try {
            ThemePackStore.read(dir)
            throw AssertionError("expected failure")
        } catch (e: Exception) {
            // sha256 mismatch happens first because manifest still lists theme.json
            assertTrue(e.message.orEmpty().contains("missing") || e.message.orEmpty().contains("mismatch"))
        }
    }

    @Test
    fun newerSchemaOrEngineVersionIsRejected() = withTempDir("version") { root ->
        val schemaDir = File(root, "schema2")
        ThemePackStore.export(samplePack().copy(manifest = samplePack().manifest.copy(schemaVersion = 2)), schemaDir)
        try {
            ThemePackStore.read(schemaDir)
            throw AssertionError("expected schema rejection")
        } catch (e: Exception) {
            assertTrue(e.message.orEmpty().contains("schemaVersion"))
        }

        val engineDir = File(root, "engine9")
        ThemePackStore.export(samplePack().copy(manifest = samplePack().manifest.copy(minEngineVersion = "9.0.0")), engineDir)
        try {
            ThemePackStore.read(engineDir)
            throw AssertionError("expected engine rejection")
        } catch (e: Exception) {
            assertTrue(e.message.orEmpty().contains("engine"))
        }
    }

    @Test
    fun unsafeAssetPathIsRejected() = withTempDir("unsafe") { root ->
        try {
            ThemePackStore.export(samplePack(), File(root, "pack"), mapOf("../evil.txt" to byteArrayOf(1)))
            throw AssertionError("expected path rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("path") || e.message.orEmpty().contains(".."))
        }
    }

    @Test
    fun importIsTransactionalAndRollsBackOnFailure() = withTempDir("import") { root ->
        val store = File(root, "store")
        val goodDir = File(root, "good")
        ThemePackStore.export(samplePack(paletteRef = "tea"), goodDir, assets)
        val ok = ThemePackStore.import(goodDir, store)
        assertTrue(ok is ThemePackImportResult.Success)
        val installed = File(store, "themes/demo-pack")
        assertEquals("tea", ThemePackStore.read(installed).theme.paletteRef)

        // Prepare an invalid pack with the same id; validation must fail before touching the installed pack.
        val badDir = File(root, "bad")
        ThemePackStore.export(samplePack(paletteRef = "ink"), badDir, assets)
        File(badDir, "assets/backgrounds/bg.png").writeBytes(byteArrayOf(7))
        val bad = ThemePackStore.import(badDir, store)
        assertTrue(bad is ThemePackImportResult.Failure)
        // Existing pack remains intact.
        assertEquals("tea", ThemePackStore.read(installed).theme.paletteRef)
        assertEquals(byteArrayOf(1, 2, 3, 4).toList(), File(installed, "assets/backgrounds/bg.png").readBytes().toList())
        // No staging/backup leftovers.
        assertFalse(store.listFiles().orEmpty().any { it.name.startsWith(".import_tmp_") || it.name.startsWith(".import_backup_") })
    }

    @Test
    fun unlistedFileIsRejected() = withTempDir("unlisted") { root ->
        val dir = File(root, "pack")
        ThemePackStore.export(samplePack(), dir, assets)
        File(dir, "evil.txt").writeText("oops")
        try {
            ThemePackStore.read(dir)
            throw AssertionError("expected failure")
        } catch (e: Exception) {
            assertTrue(e.message.orEmpty().contains("unlisted"))
        }
    }
}
