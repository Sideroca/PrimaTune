# 夕汀 UI 引擎 · M0 架构冻结记录（ADR-000）

> 日期：2026-12-21 · 分支：`ui-engine` · 状态：M0 已落地
> 本文件只记录已冻结的决定与边界，不重复架构长文。

## 1. 模块边界

- `:ui-core`：Kotlin/JVM 纯模块（无 `android.*`）。包含数据模型、布局解析、主题包 JSON 编解码/校验/存取。
- `:ui-android`：Android Library。包含 Canvas 渲染器、AssetResolver、后续 Native Host/UiEditor/资源管线；依赖 `:ui-core`。
- `:app`：现有 PrimaTune，不改业务页面；M0 只通过库模块与自动合并的 `UiDemoActivity` 验证。
- 暂不拆独立 Git 仓库；M5 跨 App 时再抽为 `XitingUI`。

## 2. 节点模型

- 四件事分离：**身份/行为（NodeDef.behaviorId）**、**外观（Paint/Shape/parts）**、**几何（LayoutProfile/Transform/rect）**、**运行时状态（NodeState）**。
- `UiDocument = metadata + nodes(Map<NodeId, NodeDef>) + profiles + defaultProfileId + theme`。
- `ResolvedNode = NodeDef + active profile chain`（由 `LayoutResolver` 纯 JVM 解析），渲染器只读 `ResolvedPage`。
- 节点类型：`SHAPE / TEXT / IMAGE / COMPONENT / CONTAINER / HOST / LIST / EFFECT / SCENE`。按钮 = `COMPONENT`（背景形状 + 可独立偏移的 `label`/`icon` + `behaviorId`）。
- 设计坐标：页面 `CanvasSpec` 设计单位；`ViewportTransform` 支持 `FIT_WIDTH` / `CONTAIN`。节点变换含 scale/rotation/translation/z（预留未来 3D）。

## 3. 布局档案

- `LayoutProfile`：`extends` 控制**属性继承**；业务节点完整性独立于继承。
- App 内部：`default` 为基准，其他档案稀疏覆盖；缺省节点回落 `NodeDef` 默认值。
- 独立档案 `extends = null` 不继承默认档案的覆盖，但**所有业务节点仍存在**（缺省回落 NodeDef）；`hidden` 必须显式记录。
- `extraDecorNodes` 仅允许 `SHAPE/TEXT/IMAGE` 且 `behaviorId == null`；功能节点只能由 App 注册。
- 切换档案只重算 `ResolvedPage`，不重建 Activity、不重载数据。

## 4. 渲染与 Native Host

- 主视觉用 Canvas 场景；原生 View 只做系统能力宿主（输入法、可选中文本、列表宿主等）。
- M0 已实现最小 Canvas 场景渲染：Shape（rect/roundrect/circle/capsule/polygon/path）、text（StaticLayout）、image、icon、z 顺序、形状命中、点击回调、文字运行时覆盖。
- Host 能力约束（v1）：Canvas 节点支持移动/缩放/旋转/自定义形状；原生输入框/文本选择/列表宿主支持移动，缩放有限制，**v1 禁止旋转**，外壳支持自定义形状。Native Host 层与编辑器层在 M1/M3 实现。

## 5. 主题包

- 目录结构：`manifest.json`、`theme.json`、`layouts/<pageId>/<profileId>.json`、`assets/`、`fonts/`（预留）、`effects/`（预留）。
- `manifest.json` 包含 `schemaVersion=1`、`engineVersion`、`minEngineVersion`、`id/name/version/kind/pages/files[]`；`files[]` 含 `path/sha256/bytes`。
- 导入事务：先完整校验（schema/版本/路径安全/文件存在/字节数/SHA-256/JSON），再复制到 staging，备份旧目录后原子替换；失败恢复旧包。拒绝绝对路径、`..`、反斜杠、未登记文件。
- 主题包不包含可执行代码；`behaviorId` 只是 App 注册表 key。`theme.json` 保存 11 语义槽覆盖/派生色/形状默认/字体/动画默认；布局档案保存几何/形状/部件偏移/隐藏/装饰节点。

## 6. 迁移与旧自定义模式

- 现有 `ScopeEditSession`/`FreeUiEdit`/`K5Calib`/`K5EditBall` 暂不改动；UX（狙击镜、编辑球、实时改字、1/5/10 步进、拖动、单元素还原）保留，数据层后续迁移到 LayoutProfile。
- 旧 `K5/K6/天水碧` 硬编码布局保留为 legacy art theme；不进入新引擎核心实现。
- 第一竖切页面：`设置 → 模型页 (pageModel)`；之后 `pageTheme` → 其余设置页 → `MainActivity`。

## 7. 性能约束（M1 起落实）

- 布局解析只在数据/档案/视口变化时执行；动画走 transform/alpha。
- 文字布局缓存、静态层/装饰层离屏缓存、动态节点局部重绘、图片采样解码/LRU、命中检测外接框粗判 + Path 精判、列表仅渲染可见行、Host 只在布局变化时同步。M0 先保证正确性，不堆缓存。
