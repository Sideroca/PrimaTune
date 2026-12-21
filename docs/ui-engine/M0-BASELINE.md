# M0 工程基线

> 记录于 2026-12-21，分支 `ui-engine`。

## 现有工程事实

- PrimaTune：AGP 8.7.3 / Kotlin 2.0.21 / Gradle 8.9 / JDK 17（本机 JDK 21），version 1.10.27 (131)，minSdk 26 / target 34 / compile 35；单 `:app`。
- 现状：`MainActivity.kt` 6000 行、`SettingsActivity.kt` 3629 行；`activity_main.xml` 824 行、`activity_settings.xml` 1003 行；`drawable-nodpi` 约 20 MB。
- 现有主题：64 套 `Palettes` + `Skin`；`LeatherTheme` / `TianshuiTheme` 独立艺术主题。
- 现有自定义模式：`ScopeEditSession`（786 行）、`FreeUiEdit`（126 行）、`K5Calib`（226 行）、`K5EditBall`（164 行）。
- 性能参考（README 记录，待真机复核）：`Skin.apply` ≈19ms；冷启动建 25 张记录卡 ≈334ms（第二遍 ≈9ms）；`MainActivity.mark()` 写 `filesDir/startup.txt`。

## 开工前状态（不得混入 M0）

- 当前分支之前为 `main`；PrimaTune 工作区有未提交修改：`MainActivity.kt`、`SettingsActivity.kt`（多版本翻译把原文作为一版、译文过滤）。
- Shinian 工作区有未提交修改：`GlowLabActivity.kt` 与 `.kotlin/errors/*.log`。
- 这些修改在 M0 中保持原状，未修改、未提交。

## 基线验证（M0 前）

- `cd /workspace/PrimaTune && /workspace/.tools/gradle-8.9/bin/gradle assembleDebug --console=plain`：EXIT=0，BUILD SUCCESSFUL（1m40s）。
- `python3 tools/preflight_check.py`：EXIT=0（PASS）。

## M0 交付

- 新模块：`:ui-core`、`:ui-android`，`settings.gradle.kts` / 根 `build.gradle.kts` 仅做 include 与 Kotlin JVM 插件声明。
- 模型：`UiDocument`、`NodeDef`、`LayoutProfile`、`ThemeTokens`、`NodeState`、`ResolvedNode`、`ResolvedPage`、`ThemePack/ThemePackManifest`。
- 布局解析：`LayoutResolver`（默认/稀疏覆盖/继承/独立档案/隐藏/装饰节点/新增节点回落/坐标映射）。
- 主题包：`ThemePackCodec` + `ThemePackStore`（JSON、manifest、SHA-256、版本校验、目录导入导出、事务回滚）。
- 渲染：`UiSceneView`（Canvas 绘制 shape/text/image/icon/z 顺序/命中/点击/运行时文字覆盖）+ `UiDemoActivity`（两套布局，可切换，可点击）。
- 测试：`ui-core` 纯 JVM JUnit 测试（LayoutResolver、ThemePackStore、Json）。
- 未修改任何 `app/src` 业务文件。

## M0 实际验证结果（2026-12-22）

- `gradle :ui-core:test`：EXIT=0；19 tests，0 failures（JsonTest 2、LayoutResolverTest 10、ThemePackStoreTest 7）。
- `gradle :ui-android:assembleDebug assembleDebug`：EXIT=0；`app-debug.apk` 生成（约 25MB）。
- `python3 tools/preflight_check.py`：EXIT=0（PASS）。
- `grep -R "android\\." ui-core/src/main`：无命中（OK）。
- `UiDemoActivity` 已合并进 `app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml`（行 194），可通过
  `adb shell am start -n com.sideroca.voicetuner/com.sideroca.xiting.ui.demo.UiDemoActivity` 启动（M0 dev-only，exported=true）。
- 说明：工作区期间有另一会话自动提交 `9851e67`/`2410251`；其中 `2410251` 连带包含了 M0 早期的 `ui-core`/构建文件版本。M0 完整改动以 `ui-engine` 分支的后续工作区/提交为准；未修改任何 `app/src` 业务页面。
