# ui-android

Android Library for Xiting UI engine runtime (depends on `:ui-core`).

- `renderer/UiSceneView.kt`: M0 Canvas scene renderer (shapes/text/images/icons/z-order/hit-test/click)
- `renderer/AssetResolver.kt`: asset path -> Bitmap resolver
- `demo/UiDemoActivity.kt`: M0 dev-only runnable demo (two profiles switchable)

M1+ adds Native Host layer, UiEditor, accessibility, animation, asset/import pipeline.
