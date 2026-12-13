# 模式命名规范（Mode Naming）

模块里的模式（下拉框里的一个选项）统一按本文命名。规范的可执行版本是
`wtf.moonlight.module.values.ModeNames`，检查脚本是 `test-scripts/check-mode-naming.py`。

## 1. 语法

```text
<Family>[ <Variant>][ <Version>][ (<Edition>)]
```

| 段 | 含义 | 例子 |
| --- | --- | --- |
| Family | 反作弊 / 服务端名字，固定拼写 | `Vanilla`、`NCP`、`Grim`、`Vulcan`、`Sentinel`、`Intave`、`CubeCraft`、`BlocksMC` |
| Variant | 同一家族下的变体，Title Case，单词间一个空格 | `Ground`、`Jump Reset`、`Under Block`、`Timer` |
| Version | 只写点分数字，可带 `+` 或 `a-b` 范围 | `2.3.65`、`2.8.6`、`1.9+`、`1.9-1.18.1` |
| Edition | 同一套写法的收敛代号，放结尾圆括号 | `(Classic)`、`(Legacy)`、`(Retro)`、`(Modern)`、`(Alt)`、`(Edge)`、`(Prime)`、`(Swift)`、`(Quiet)`、`(Ink)`、`(Brisk)` |

顺序固定为 **家族 → 变体 → 版本 → 代号**：

```text
NCP New (Legacy)          ✅
NewNCP (Legacy)           ❌
Vulcan Teleport 2.8.8     ✅
Vulcan TP 2.8.8           ❌
```

## 2. 选择器名

- 模块的主模式选择器一律叫 `Mode`。
- 次级选择器叫 `<Subject> Mode`：`Time Mode`、`Weather Mode`、`Jump Mode`、`Watchdog Mode`。
- 不使用连字符、逗号、下划线、复数：`Time-Mode` ❌、`Fonts Mode` ❌、`Styles` ❌。
- 字段名统一用 `mode`（不用 `modeValue`）。

## 3. 写法

- 不用 camelCase / 下划线 / 连字符连接单词：`Auto Freeze`、`No Ground`、`On Tick`、`Snowflake`。
- 品牌和协议的固定拼写：`CubeCraft`、`BlocksMC`、`NeverLose`、`Heypixel`、`EdMoonlight`。
- 括号只用来标同一套写法的收敛代号，且只允许 `Classic`、`Legacy`、`Retro`、`Modern`、`Alt`、`Edge`、`Prime`、`Swift`、`Quiet`、`Ink`、`Brisk`；
  判断某个模式属于哪一代写法用 `ModeNames.hasTag(mode, ModeNames.TAG_*)`，不要在模块里自己拼字符串后缀。
- 默认值必须出现在模式表里；模式表不允许重复项。
- 新增模式时先在 `ModeNames` 里查一遍：能复用已有名字就不要造新写法。

## 4. 兼容性

- `ModeNames.canonical()` 保存了旧名 → 规范名的映射；`ListValue` 在声明、配置读取和 `is()`
  比较时都会走它，所以旧配置、旧脚本、旧测试里的旧名字继续有效（不需要手工迁移 config）。
- 选择器改名（例如 `Time-Mode` → `Time Mode`）通过 `ModuleConfig` 的旧键回退读取，
  旧配置键仍能找到对应的 `Value`。
- 旧名字只允许出现在 `ModeNames` 的迁移表里；其他位置出现会被检查脚本判为错误。

## 5. 组合模式（Scaffold / Speed）

模块的主模式选择器保持短小，子维度放在紧邻的次级选择器里：

| 模块 | 选择器 | 值 |
| --- | --- | --- |
| Scaffold | `Mode`（放置风格） | `Telly`、`Snap`、`Normal`、`Keep Y` |
| Scaffold | `Rotation Mode` | `Heypixel`、`Quiet`、`Hypixel`、`On Tick`、`Unfair Smart Center`、`Normal`、`Normal 2`、`Normal 3`、`Smart Center`、`Strict`、`Back`、`Custom`、`Unfair Pitch`、`Derp`、`Strict (Brisk)`、`God Bridge`、`Side`、`Simple`、`Brisk`（切换到 Brisk B4 引擎） |
| Scaffold | `Rotation Smoothing`（原版 Moonlight 与并进来的转头，Derp / Unfair Pitch 除外） | `None`、`Linear`、`Sigmoid`、`Curve` |
| Scaffold | `Tower Mode` | `None`、`Vulcan`、`Vulcan (Prime)`、`2 Tick`、`3 Tick`、`4 Tick`、`Hypixel` |
| Speed | `Mode` | `Watchdog Fast`、`Watchdog Glide`、`Watchdog Ground Test` 与其余加速实现并列（`Grim`、`Grim 2`、`Grim Hop` …） |

- Scaffold 只有一个引擎（Edge 核心）。原来的 Elowen / Brisk B4 / Polar / Retro 引擎已删除，它们独有的手法并成上表里的转头、平滑和塔选项，共用同一套找方块、放置、换槽和 Stuck / Down 自救。
- Speed 的 Watchdog 三种子模式已经展开成独立条目；`Fast Fall Mode` 这类调参项仍保留为次级设置。
- 旧配置由 `ModuleConfig.migrateScaffold` 自动迁移：`Engine` + `Mode`、`Mode = Edge Telly`、`Mode = Edge` + `Style` 都变成 `Mode = <风格>`；`Mode = Elowen / Brisk B4 / Polar / Retro` 按各自的旧设置换算成 `Mode`、`Rotation Mode`、`Rotation Smoothing`、`Tower Mode`；`Watchdog` + `Watchdog Mode` → `Watchdog <Variant>`。

## 6. 已统一的改名

| 旧名 | 规范名 |
| --- | --- |
| `Cubecraft` / `Cubecraft 2` | `CubeCraft` / `CubeCraft 2` |
| `EntityCollide` | `Entity Collide` |
| `AutoFreeze` / `AutoSpeed` | `Auto Freeze` / `Auto Speed` |
| `NoGround` | `No Ground` |
| `HurtTime` | `Hurt Time` |
| `LastPacket` | `Last Packet` |
| `OnTick` / `OnTickSnap` | `On Tick` / `On Tick Snap` |
| `CancelS08` / `SendC07` | `Cancel C08` / `Send C07` |
| `TwoD (Classic)` | `2D (Classic)` |
| `SnowFlake` | `Snowflake` |
| `LightRainbow` | `Light Rainbow` |
| `MoveIn` / `ScaleIn` | `Move In` / `Scale In` |
| `SlideSwing` / `SmallPush` / `MoonPush` / `AstolfoSpin` | `Slide Swing` / `Small Push` / `Moon Push` / `Astolfo Spin` |
| `Sigma3` / `Sigma4` / `Tap1` / `Tap2` / `Test2` | `Sigma 3` / `Sigma 4` / `Tap 1` / `Tap 2` / `Test 2` |
| `1_8` | `1.8 (Legacy)` |
| `1.8 (Loser)` | `1.8 Loser` |
| `Grim2365` | `Grim 2.3.65` |
| `UpdatedNCP` | `NCP Updated` |
| `NewNCP (Legacy)` / `NewNCP1` / `NewNCP2` | `NCP New (Legacy)` / `NCP New 1` / `NCP New 2` |
| `NCPPacket (Legacy)` | `NCP Packet (Legacy)` |
| `MotionNCP (Legacy)` | `NCP Motion (Legacy)` |
| `OldNCP (Legacy)` | `NCP Old (Legacy)` |
| `Vulcan TP 2.8.8` | `Vulcan Teleport 2.8.8` |
| `QuadStapple` / `TriangleStapple` / `TriangleStipple` | `Quad Stapple` / `Triangle Stapple` / `Triangle Stipple`（贴图名保留拼写，仅分词） |
| `Bw4v4` / `Bw1v1` / `Bw32` / `Bw16` | `BW 4v4` / `BW 1v1` / `BW 32` / `BW 16` |
| `heypixel` | `Heypixel` |
| `KonchalEbal` / `CubicalPieces` | `Konchal Ebal` / `Cubical Pieces` |
| `Polar Under-Block` | `Polar Under Block` |
| `Exhi` / `Exhi 2` / `Exhi 3` | `Exhibition` / `Exhibition 2` / `Exhibition 3` |
| `OpenInv` | `Open Inv` |
| `TellyBridge` / `KeepY` / `Keepy A` / `Keepy B` | `Telly Bridge` / `Keep Y` / `Keep Y A` / `Keep Y B` |
| `InvSwitch` | `Inv Switch` |
| `DoNotHide` / `HideForBoth` / `HideForClient` / `HideForServer` | `Do Not Hide` / `Hide For Both` / `Hide For Client` / `Hide For Server` |
| `BlocksMC2` / `SemiStrafe` / `MiniJump` / `OnGround` | `BlocksMC 2` / `Semi Strafe` / `Mini Jump` / `On Ground` |
| `2 tick` / `3 tick` / `4 tick` | `2 Tick` / `3 Tick` / `4 Tick` |
| `SafeWalk`（Polar 选择器标签） | `Safe Walk` |
| `Categor`（ArrayList 图标样式） | `Category` |

模块合并：

| 旧模块 | 现状 |
| --- | --- |
| `AntiFall`（Movement） | 并入 `NoFall`（Player）。模式 `Hypixel` / `Bounce` / `Normal (Retro)` / `BlocksMC (Retro)` 原样保留，阈值滑块统一成 `Fall Distance`（旧键 `Min Distance` 由 `ModeNames.selector` 回退读取，旧配置自动迁移） |

选择器标签：

| 旧标签 | 规范标签 |
| --- | --- |
| `Styles` | `Style` |
| `Fonts Mode` | `Font Mode` |
| `Back Ground` / `Back Ground C` / `Back Ground Alpha` | `Background` / `Background Color Mode` / `Background Alpha` |
| `Time-Mode` / `Weather-Mode` | `Time Mode` / `Weather Mode` |
| `Cycle-Speed` / `Reverse-Cycle` / `Static-Time` / `Rain-Strength` | `Cycle Speed` / `Reverse Cycle` / `Static Time` / `Rain Strength` |
| `GetName Mode` | `Get Name Mode` |
| `Background Color, Mode` | `Background Color Mode` |
| `Rotations` / `Rotations Smooth` / `Retro Rotations` | `Rotation Mode` / `Rotation Smoothing` / `Retro Rotation Mode` |
| `Aps Mode` | `APS Mode` |
| `RandomizeRotation` / `AutoBlock` | `Randomize Rotation` / `Auto Block` |

设置项（非模式）改名的配置键回退也走 `ModeNames.selector`，旧配置继续读回新设置，例如
`Ore Keep Count` ← `Keep Ores`、`Knockback Ball Count` ← `Keep Knockback Balls`。

## 7. 已知修正

- `Speed` 的 `Watchdog Mode` 默认值原为表外的 `Basic`，运行时实际回退到 `Fast`；现在显式写 `Fast`。
- `Speed` 的 `Fast Fall Mode` 默认值原为表外的 `8 Tick`，运行时实际回退到 `7 Tick`；现在显式写 `7 Tick`（保持原行为；
  若本意是带 tick 6 补速的 8 tick 版本，应显式改成 `8 Tick Strafe`）。
- `MoreKB` 的 `Mode` 默认值原为表外的 `Legit Test`，运行时实际回退到 `Legit Fast`；现在显式写 `Legit Fast`。
- `ListValue` 的默认值不在表里时会记录一条 warning 并回退到第一项，不再留下 `index = -1`。

## 8. 校验

在 `EdMoonlight nextgen` 目录下：

```powershell
python test-scripts/check-mode-naming.py
```

检查项：选择器/模式名的空白与分词、camelCase、下划线、连字符、代代号括号、重复项、默认值归属，
以及其他文件里残留的旧名字。构建前跑一遍，0 问题再编译。
