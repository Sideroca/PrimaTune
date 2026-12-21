package com.sideroca.xiting.ui.core.model

data class DocumentMetadata(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val pageId: PageId,
    val title: String = "",
    val canvas: CanvasSpec,
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

/**
 * The authoritative UI description of one page.
 * NodeDef owns identity/behavior/parts structure; LayoutProfile owns geometry/appearance overrides.
 */
data class UiDocument(
    val metadata: DocumentMetadata,
    val nodes: Map<NodeId, NodeDef>,
    val profiles: Map<ProfileId, LayoutProfile>,
    val defaultProfileId: ProfileId = "default",
    val theme: ThemeTokens? = null,
)

data class ThemePackManifest(
    val schemaVersion: Int = 1,
    val engineVersion: String,
    val minEngineVersion: String = "0.1.0",
    val id: String,
    val name: String,
    val version: String = "1.0.0",
    val kind: ThemePackKind = ThemePackKind.FULL,
    val pages: List<PageId> = emptyList(),
    val files: List<PackFileEntry> = emptyList(),
    val createdAt: String? = null,
)

enum class ThemePackKind { FULL, THEME, LAYOUT }

data class PackFileEntry(
    val path: String,
    val sha256: String,
    val bytes: Long,
)

/** Layout profiles keyed by pageId -> profileId. Theme pack never contains executable code. */
data class ThemePack(
    val manifest: ThemePackManifest,
    val theme: ThemeTokens = ThemeTokens(),
    val layouts: Map<PageId, Map<ProfileId, LayoutProfile>> = emptyMap(),
)
