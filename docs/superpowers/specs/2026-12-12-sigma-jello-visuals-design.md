# Sigma Jello 视觉移植设计

日期：2026-12-12
来源：`F:\moonlight\Moonlight\Sigma-CN`（Sigma 5 Jello，1.16.5）
目标：EdMoonlight NextGen（26.2）

## 范围

搬 Sigma-CN 的 Jello HUD 全套与 Jello ClickGUI 的外观。全部作为新增模式，现有模式与默认值不变，旧配置照常读取。

不搬：主菜单与其他界面（单人 / 多人 / 设置 / Alt Manager）、MiniMap / Compass / RearView / Maps / 小游戏等整功能模块、Sigma 的模块逻辑。

## 命名

按 `docs/MODE-NAMING.md`：新模式名统一为 `Jello`（Sigma 5 自己对这套界面的叫法）。Watermark 拆两个：`Jello Info`、`Jello Coords`。ClickGUI 新增主选择器 `Mode`，值 `EdMoonlight`（默认）/ `Jello`。加完跑 `python test-scripts/check-mode-naming.py`，0 问题再构建。

## 1. 共享层 `wtf.moonlight.gui.jello`

- `JelloTheme`：浅色 / 深色两套色板，按 Sigma `ClientColors.resolve` 的对照表：
  | 角色 | 浅色 | 深色 |
  |---|---|---|
  | 正文 | `#010101` | `#F1F2F5` |
  | 面板 | `#FEFEFE` | `#14161A` |
  | 强调 | `#6DCE27` | `#2A2E36` |
  | 强调暗 | `#549F1E` | `#B3B9C4` |
  | 次要文字 | `#999999` | `#B0B6C0` |
  | 青 | `#037C8C` | `#101720` |
  HUD 文字用 `LIGHT_GREYISH_BLUE`（`#FEFEFE`）80–95% 不透明度。深浅由 ClickGUI 模块的 `Dark Mode` 开关决定，HUD 与 ClickGUI 共用。
- `JelloDraw`：圆角矩形、背景模糊（复用 `util/render/engine/BlurEngine` / `shader/KawaseBlur`）、文字柔影（Sigma 用 `shadow.png` 拉伸贴图，一并搬资源）、`easeOutBack` / `easeInOutQuad`。
- 字体：把 Sigma 仓库的 `helvetica-neue-light.ttf`、`helvetica-neue medium.ttf` 放到 `assets/moonlight/font/jello/`，在 `Fonts` 注册 `jelloLight`、`jelloMedium`。中文字符回退到现有 `Regular`（思源黑体）。

## 2. HUD 新模式

| 模块 | 模式 | 外观（照 Sigma 源码） |
|---|---|---|
| `ArrayListMod` | `Jello` | 右上纯文字无底板，jelloLight 20 / 18 / 14 三档（`Size`），白 95%，文字后一张柔影贴图（宽 = 文字宽 × 3，透明度 0.36 × √min(1.2, 宽/63)），按字宽降序，开关时 150ms 缩放 0.86→1 + 透明度 + 行高 easeInOutQuad |
| `Watermark` | `Jello Info` | 左下：玩家小人模型（高 114）、护甲竖排 32px 图标 + 耐久条（<20% 变黄）、坐标（Normal / Precise） |
| `Watermark` | `Jello Coords` | 左上坐标，jelloLight 18，黑影 + 白字，移动时 easeOutBack 跳字，静止 1.5s 后缩回 0.9 |
| `TargetHUD` | `Jello` | 210×62 卡，头像 40 @ (8,11)，文字从 x=56；背景模糊 + 面板色；血条与战斗进度条；受击粒子。多目标沿用 NextGen 现有的多目标布局 |
| `NotificationHud` | `Jello` | 圆角毛玻璃 toast，标题 jelloMedium、正文 jelloLight，右下堆叠，滑入 |
| `KeystrokesHud` | `Jello` | 圆角半透明按键，按下时面板色填充扩散 |
| `PotionHud` | `Jello` | 右下纯文字行 `名称 罗马数字 m:ss`，jelloMedium 20，行高 20，按剩余时间降序 |
| `ScoreboardMod` | `Jello` | 圆角模糊底板，jelloLight 文字，可隐藏标题 |
| `PlayerListHud` | `Jello` | 圆角模糊底板，头像 + 名字 + 延迟 |
| `InventoryHud` | `Jello` | 圆角模糊卡，3×9 物品格 |

每个模式一个独立渲染类，放在已有对应位置（如 `module/impl/display/ArrayListJello.java`、`gui/widget/impl/JelloTargets.java`），模块里只做分发。HUD 编辑器里的拖动 / 缩放照旧生效。

## 3. ClickGUI `Jello` 模式

新包 `wtf.moonlight.gui.click.jello`：

- `JelloGUI`（继承 `LegacyScreen`）：每个分类一个面板，从 (30,30) 起横排，每行 4 个，间距 10；面板可拖动，位置存进配置。
- `JelloPanel`：分类标题 + 模块行；模块开启时行底变强调色，右键展开设置。
- `JelloSettings`：设置浮层（居中卡片，背景模糊），控件：开关、滑条、下拉、颜色、文本。复用 NextGen 现有 `Value` 类型，不新增设置种类。
- 顶部搜索框（宽 120–270，高 40），按名字过滤，没有匹配的面板隐藏。
- 打开 / 关闭 450ms 缩放 + 淡入，背景模糊。
- 入口：`ClickGUI.onEnable` 按 `Mode` 打开 `DropdownGUI` 或 `JelloGUI`。HUD 编辑器、配置、音乐页只在 EdMoonlight 模式里有；Jello 模式右上加一个按钮跳到 EdMoonlight 的 HUD 编辑器。

## 4. 验证

- `python test-scripts/check-mode-naming.py` 0 问题。
- 构建通过。
- 用现有 GameTest 截图通道（`GameTest.shot`）各截一张：每个 HUD 的 Jello 模式、ClickGUI Jello 浅色 / 深色、设置浮层展开。截图对照 Sigma 源码里的尺寸和颜色检查。
- 切回默认模式确认原界面不受影响。
