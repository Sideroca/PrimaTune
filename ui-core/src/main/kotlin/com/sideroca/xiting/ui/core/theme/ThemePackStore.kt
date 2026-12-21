package com.sideroca.xiting.ui.core.theme

import com.sideroca.xiting.ui.core.codec.Json
import com.sideroca.xiting.ui.core.codec.JsonException
import com.sideroca.xiting.ui.core.codec.JsonValue
import com.sideroca.xiting.ui.core.codec.ThemePackCodec
import com.sideroca.xiting.ui.core.codec.asStringOrNull
import com.sideroca.xiting.ui.core.codec.jsonObject
import com.sideroca.xiting.ui.core.codec.optString
import com.sideroca.xiting.ui.core.model.LayoutProfile
import com.sideroca.xiting.ui.core.model.PackFileEntry
import com.sideroca.xiting.ui.core.model.PageId
import com.sideroca.xiting.ui.core.model.ProfileId
import com.sideroca.xiting.ui.core.model.ThemePack
import com.sideroca.xiting.ui.core.model.ThemePackKind
import com.sideroca.xiting.ui.core.model.ThemePackManifest
import com.sideroca.xiting.ui.core.model.ThemeTokens
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

sealed interface ThemePackImportResult {
    data class Success(val packId: String, val dir: File) : ThemePackImportResult
    data class Failure(val message: String) : ThemePackImportResult
}

/**
 * Directory-backed ThemePack (manifest.json + theme.json + layouts/ + assets/).
 * Import is transactional: validate fully first, copy to staging, swap target with backup, restore on failure.
 */
object ThemePackStore {
    const val MANIFEST = "manifest.json"
    const val THEME = "theme.json"
    const val LAYOUTS_DIR = "layouts"
    const val ASSETS_DIR = "assets"

    private val ID_REGEX = Regex("[A-Za-z0-9_.-]+")

    fun export(pack: ThemePack, dir: File, assets: Map<String, ByteArray> = emptyMap()) {
        validateIds(pack)
        val payloads = LinkedHashMap<String, ByteArray>()
        payloads[THEME] = Json.stringify(ThemePackCodec.encodeTheme(pack.theme), pretty = true).toByteArray(Charsets.UTF_8)
        val pageIds = LinkedHashSet<String>()
        for ((pageId, profiles) in pack.layouts) {
            pageIds.add(pageId)
            for ((profileId, profile) in profiles) {
                requireSafeId(pageId, "pageId")
                requireSafeId(profileId, "profileId")
                val path = "$LAYOUTS_DIR/$pageId/$profileId.json"
                payloads[path] = Json.stringify(ThemePackCodec.encodeLayout(profile), pretty = true).toByteArray(Charsets.UTF_8)
            }
        }
        for ((rawPath, bytes) in assets) {
            val path = safeRelativePath(rawPath)
            require(safeRelativePath(path) == path) { "unsafe asset path: $rawPath" }
            require(!payloads.containsKey(path)) { "duplicate asset path: $path" }
            payloads[path] = bytes
        }
        val entries = payloads.keys.sorted().map { path ->
            val bytes = payloads.getValue(path)
            PackFileEntry(path = path, sha256 = sha256(bytes), bytes = bytes.size.toLong())
        }
        val manifest = pack.manifest.copy(
            engineVersion = ThemePackCodec.ENGINE_VERSION,
            pages = pageIds.toList(),
            files = entries,
        )
        payloads[MANIFEST] = Json.stringify(ThemePackCodec.encodeManifest(manifest), pretty = true).toByteArray(Charsets.UTF_8)

        val parent = dir.absoluteFile.parentFile ?: throw IOException("target has no parent: $dir")
        if (!parent.exists() && !parent.mkdirs()) throw IOException("cannot create parent: $parent")
        val tmp = File(parent, ".export_tmp_${UUID.randomUUID()}")
        try {
            if (!tmp.mkdirs()) throw IOException("cannot create staging: $tmp")
            for ((path, bytes) in payloads) {
                val out = File(tmp, path)
                out.parentFile?.mkdirs()
                out.writeBytes(bytes)
            }
            replaceDirectory(tmp, dir)
            if (tmp.exists()) tmp.deleteRecursively()
        } catch (e: Exception) {
            tmp.deleteRecursively()
            throw e
        }
    }

    fun read(dir: File): ThemePack {
        if (!dir.isDirectory) throw IOException("theme pack dir not found: $dir")
        val manifestFile = File(dir, MANIFEST)
        if (!manifestFile.isFile) throw JsonException("manifest.json missing")
        val manifest = ThemePackCodec.decodeManifest(Json.parse(manifestFile.readText(Charsets.UTF_8)))
        validateManifest(manifest)
        val listed = LinkedHashSet<String>()
        for (entry in manifest.files) {
            val path = safeRelativePath(entry.path)
            require(path == entry.path) { "unsafe pack path: ${entry.path}" }
            require(listed.add(path)) { "duplicate manifest file: $path" }
            val f = File(dir, path)
            if (!f.isFile) throw IOException("pack file missing: $path")
            if (f.length() != entry.bytes) throw IOException("pack file size mismatch: $path")
            if (sha256(f.readBytes()) != entry.sha256) throw IOException("pack file sha256 mismatch: $path")
        }
        // Reject unexpected files (except manifest.json).
        val seen = LinkedHashSet<String>()
        collectRelativeFiles(dir, seen)
        for (p in seen) {
            if (p != MANIFEST && p !in listed) throw IOException("unlisted file in pack: $p")
        }

        val themeFile = File(dir, THEME)
        val theme = if (themeFile.isFile) {
            ThemePackCodec.decodeTheme(Json.parse(themeFile.readText(Charsets.UTF_8)))
        } else {
            if (manifest.kind != ThemePackKind.LAYOUT) throw IOException("theme.json missing")
            ThemeTokens()
        }

        val layouts = LinkedHashMap<PageId, MutableMap<ProfileId, LayoutProfile>>()
        for (p in listed) {
            if (!p.startsWith("$LAYOUTS_DIR/") || !p.endsWith(".json")) continue
            val parts = p.split('/')
            if (parts.size != 4) throw IOException("bad layout path: $p")
            val pageId = parts[1]
            val profileId = parts[2].removeSuffix(".json")
            requireSafeId(pageId, "pageId")
            requireSafeId(profileId, "profileId")
            val profile = ThemePackCodec.decodeLayout(Json.parse(File(dir, p).readText(Charsets.UTF_8)))
            if (profile.id != profileId) throw IOException("layout id '$profile.id' != file '$profileId'")
            layouts.getOrPut(pageId) { LinkedHashMap() }[profileId] = profile
        }
        if (manifest.pages.isNotEmpty()) {
            for (page in manifest.pages) {
                if (!layouts.containsKey(page)) throw IOException("manifest page '$page' has no layout file")
            }
        }
        return ThemePack(manifest = manifest, theme = theme, layouts = layouts)
    }

    fun import(sourceDir: File, storeRoot: File): ThemePackImportResult {
        val pack = try {
            read(sourceDir)
        } catch (e: Exception) {
            return ThemePackImportResult.Failure("invalid theme pack: ${e.message ?: e.javaClass.simpleName}")
        }
        val themesDir = File(storeRoot, "themes")
        if (!themesDir.exists() && !themesDir.mkdirs()) {
            return ThemePackImportResult.Failure("cannot create store dir: $themesDir")
        }
        val target = File(themesDir, pack.manifest.id)
        val staging = File(storeRoot, ".import_tmp_${UUID.randomUUID()}")
        val backup = File(storeRoot, ".import_backup_${UUID.randomUUID()}")
        return try {
            copyDirectory(sourceDir, staging)
            var backedUp = false
            if (target.exists()) {
                if (!target.renameTo(backup)) throw IOException("cannot move existing pack to backup")
                backedUp = true
            }
            if (!staging.renameTo(target)) throw IOException("cannot move staging to target")
            staging.deleteRecursively()
            if (backedUp) backup.deleteRecursively()
            ThemePackImportResult.Success(pack.manifest.id, target)
        } catch (e: Exception) {
            if (target.exists()) target.deleteRecursively()
            if (backup.exists()) backup.renameTo(target)
            staging.deleteRecursively()
            ThemePackImportResult.Failure("import failed: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun validateIds(pack: ThemePack) {
        requireSafeId(pack.manifest.id, "pack.id")
        for (pageId in pack.layouts.keys) requireSafeId(pageId, "pageId")
        for (profiles in pack.layouts.values) {
            for (profileId in profiles.keys) requireSafeId(profileId, "profileId")
        }
    }

    private fun validateManifest(m: ThemePackManifest) {
        requireSafeId(m.id, "pack.id")
        if (m.schemaVersion > ThemePackCodec.SUPPORTED_SCHEMA_VERSION) {
            throw JsonException("unsupported schemaVersion ${m.schemaVersion}")
        }
        if (compareVersion(m.minEngineVersion, ThemePackCodec.ENGINE_VERSION) > 0) {
            throw JsonException("pack requires engine ${m.minEngineVersion}, current ${ThemePackCodec.ENGINE_VERSION}")
        }
        for (p in m.pages) requireSafeId(p, "pageId")
    }

    private fun requireSafeId(id: String, label: String) {
        require(id.isNotBlank() && ID_REGEX.matches(id)) { "invalid $label '$id'" }
    }

    /** Relative, slash-separated, no empty / . / .. segments, no absolute path, no backslash. */
    private fun safeRelativePath(raw: String): String {
        val p = raw.trim()
        require(p.isNotEmpty()) { "empty path" }
        require(!p.startsWith("/") && !p.startsWith("\\") && !p.contains('\\')) { "absolute or backslash path" }
        require(!p.contains(':')) { "colon path not allowed" }
        val segments = p.split('/')
        require(segments.all { it.isNotEmpty() && it != "." && it != ".." }) { "unsafe path '$raw'" }
        return segments.joinToString("/")
    }

    private fun collectRelativeFiles(root: File, out: MutableSet<String>, prefix: String = "") {
        val children = root.listFiles() ?: return
        for (f in children) {
            val rel = if (prefix.isEmpty()) f.name else "$prefix/${f.name}"
            if (f.isDirectory) collectRelativeFiles(f, out, rel) else out.add(rel)
        }
    }

    private fun copyDirectory(src: File, dst: File) {
        if (!dst.mkdirs()) throw IOException("cannot create dir: $dst")
        val children = src.listFiles() ?: throw IOException("cannot list: $src")
        for (f in children) {
            val target = File(dst, f.name)
            if (f.isDirectory) copyDirectory(f, target) else {
                target.parentFile?.mkdirs()
                f.copyTo(target, overwrite = true)
            }
        }
    }

    private fun replaceDirectory(src: File, dst: File) {
        val parent = dst.absoluteFile.parentFile ?: throw IOException("target has no parent")
        val old = File(parent, ".old_${UUID.randomUUID()}")
        var movedOld = false
        try {
            if (dst.exists()) {
                if (!dst.renameTo(old)) throw IOException("cannot move old dir")
                movedOld = true
            }
            if (!src.renameTo(dst)) throw IOException("cannot move new dir into place")
            if (movedOld) old.deleteRecursively()
        } catch (e: Exception) {
            if (dst.exists()) dst.deleteRecursively()
            if (movedOld && old.exists()) old.renameTo(dst)
            throw e
        }
    }

    private fun sha256(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(bytes).joinToString("") { "%02x".format(it) }
    }

    private fun compareVersion(a: String, b: String): Int {
        val pa = parseVersion(a)
        val pb = parseVersion(b)
        for (i in 0..2) {
            val d = pa[i].compareTo(pb[i])
            if (d != 0) return d
        }
        return 0
    }

    private fun parseVersion(v: String): IntArray {
        val core = v.substringBefore('-').substringBefore('+')
        val parts = core.split('.')
        require(parts.size == 3) { "bad version '$v'" }
        return IntArray(3) { i -> parts[i].toIntOrNull() ?: throw IllegalArgumentException("bad version '$v'") }
    }
}
