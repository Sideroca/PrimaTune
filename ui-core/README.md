# ui-core

Kotlin/JVM pure module for the Xiting UI engine. **Must not import `android.*`.**

- `model/`: UiDocument, NodeDef, LayoutProfile, ThemeTokens, NodeState, ResolvedNode, ThemePack
- `layout/`: LayoutResolver, viewport transforms
- `codec/`: Json + ThemePackCodec
- `theme/`: ThemePackStore (manifest, checksums, schema/version validation, transactional import)

Tests: `./gradlew :ui-core:test` (or workspace Gradle 8.9).
