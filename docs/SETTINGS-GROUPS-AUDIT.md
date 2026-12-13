# 设置分组审计：设置项过多的模块

> 目的：把 ClickGUI 里"设置项太多、难找难调"的模块逐个列出来，给出可直接落地的分组方案。
> 对象：`EdMoonlight nextgen` 的 150 个模块，共 1403 个设置项；本文覆盖其中 28 个设置项 ≥15 的模块。

## 1. 问题与判定

ClickGUI 的分组规则（`gui/click/dropdown/modules/SettingsView.java`）：

- 模块**没有**显式分组、且可见设置 ≥7 项时，按控件类型自动拆成 `Modes / Toggles / Values / Colors / Text` 五张卡。
  这个规则对少量设置够用，但会把功能相关的项拆散：例如 `Click Mode` 在 Modes 卡，`Delay` 在 Values 卡，调一个行为要跨卡找。
- 模块**有**显式分组（`LabelValue(title, true)`）时，按声明顺序渲染成可折叠卡片，组内保持声明顺序；分组标题不算设置项，不参与配置保存。
- 已落地的两个模块是这套做法的范例：`InvManager`（60 项 → 9 组）、`ChestStealer`（46 项 → 9 组）。
  同时 `SettingsView` 已改为**默认只展开第一组**，其余组点标题展开——所以分组后的模块打开就是 `General`，不会一屏铺开几十行。

判定标准：

| 设置数 | 结论 | 处理方式 |
| --- | --- | --- |
| ≥ 40 | 必须拆分 | 6–9 组，每组 3–12 项 |
| 20–39 | 建议拆分 | 4–7 组 |
| 15–19 | 可选 | 3–5 组，或维持自动分组 |
| < 15 | 无需处理 | 自动分组足够 |

## 2. 总览

22 个模块 ≥20 项（合计 750 项设置），另有 6 个 15–19 项。

| 模块 | 分类 | 设置数 | 状态 |
| --- | --- | ---: | --- |
| KillAura | Combat | 95 | 待分组（本文给出 8 组方案） |
| Arraylist | Display | 65 | 待分组（本文给出 7 组方案） |
| InvManager | Player | 60 | **已分组**（General / Timing / Armor / Offhand / Keep Weapons / Keep Combat / Keep Utility / Slots / Advanced） |
| ChestStealer | Player | 46 | **已分组**（General / Timing / Distance / Double Click / Humanize / Silent View / Container / Chest Aura / Advanced） |
| Scaffold | Movement | 41 | 待分组 |
| AutoProjectile | Combat | 38 | 待分组 |
| AutoPlay | Misc | 35 | 待分组 |
| AimAssist | Combat | 31 | 待分组 |
| Velocity | Combat | 31 | 待分组 |
| ArmorBreaker | Combat | 29 | 待分组 |
| ESP2D | Visual | 27 | 待分组 |
| NameTags | Visual | 27 | 待分组 |
| Disabler | Misc | 26 | 待分组 |
| NoRender | Visual | 26 | 待分组 |
| AutoRod | Combat | 25 | 待分组 |
| Animations | Visual | 23 | 待分组 |
| Speed | Movement | 23 | 待分组 |
| BowAimBot | Combat | 21 | 待分组 |
| Scoreboard | Display | 21 | 待分组 |
| AntiFireball | Player | 20 | 待分组 |
| Camera | Visual | 20 | 待分组 |
| Dreamcore | Visual | 20 | 待分组 |
| TargetHUD | Display | 19 | 可选（次要） |
| HackerDetector | Misc | 18 | 可选（次要） |
| AutoGapple | Combat | 17 | 可选（次要） |
| PostProcessing | Display | 17 | 可选（次要） |
| Atmosphere | Visual | 16 | 可选（次要） |
| Interface | Display | 16 | 可选（次要） |

## 3. 落地方式

在模块类里加一个 `group()` 辅助方法，然后用它声明分组标题（与 `InvManager` / `ChestStealer` 完全一致）：

```java
   /** 声明一个设置分组标题：生成 ClickGUI 的可折叠卡片，并把标题按声明顺序插进设置列表。 */
   private LabelValue group(String title) {
      LabelValue label = new LabelValue(title, true);
      this.addValue(label);
      return label;
   }
```

声明顺序 = 卡片顺序 = 卡片内顺序：

```java
   private final LabelValue groupGeneral = this.group("General");
   private final ListValue mode = new ListValue("Mode", new String[]{"..."}, "...", this);
   private final BoolValue autoBlock = new BoolValue("Auto Block", true, this);

   private final LabelValue groupTargeting = this.group("Targeting");
   private final SliderValue range = new SliderValue("Range", 3.0F, 1.0F, 6.0F, this, this.autoBlock::get);
```

硬性规则：

1. **只调分组与顺序**，不改设置名、默认值、行为。改名会让旧配置对不上（要改名必须同时在 `ModeNames.selector` 登记旧键）。
2. 分组标题不参与配置保存，所以拆分/合并分组不会动用户已有配置。
3. 依赖项（数量滑块、只在某模式显示的参数）必须与触发它的开关/模式同组，并排在它后面。
4. 第一个组固定 `General`（主 `Mode` + 核心总开关），最后一个组 `Advanced`（Debug / 兼容 / 边缘项）。
5. 分组只在 `dropdownGroups` 开关打开时生效；关闭后仍按声明顺序平铺，不会丢设置。
6. 改完跑 `python test-scripts/check-mode-naming.py`，0 问题再构建。

## 4. 各模块分组方案

（下列方案的设置名与源码一致，括号内为组内项数；"←"表示右侧开关/模式控制左侧项是否显示。）

### KillAura（95 项 → 8 组）
- **General**（12）：`Mode`、`SwitchDelay`、`Range Mode`、`Priority`、`FOV`、`Shield Policy`、`APS Mode`、`Weapon Only`、`Click Only`、`Max Clicks Per Tick`、`Min Aps`、`Max Aps`
- **Targeting**（12）：`Targets`、`Players`、`Mobs`、`Animals`、`Invisible`、`Dead`、`Filter`、`Teams`、`Friends`、`Through Walls`、`Wall Attack Range`、`Search Range`
- **Rotations**（12）：`Custom Rotation Setting`、`Aim Position`、`Rotation In Range`、`Lowest Aim Range`、`Highest Aim Range`、`Heuristics`、`Bruteforce`、`Smart Vec`、`Smart Rotation`、`Smoothly Reset Rotation`、`Rotation Speed`、`Cryptix Rotation Mode`
- **Timing**（12）：`Attack Cooldown`、`Cooldown Charge`、`Ignore When Exiting Range`、`Pause Rotations`、`Pause Range`、`Pre Swing With Rotation Range`、`Rotation Range`、`Keep Length`、`Min Yaw Rotation Speed`、`Min Pitch Rotation Speed`、`Max Yaw Rotation Speed`、`Max Pitch Rotation Speed`
- **Style**（11）：`Rotation Smoothing`、`Elasticity`、`Damping Factor`、`Bezier P0`、`Bezier P1`、`Bezier P2`、`Bezier P3`、`Bezier P4`、`Bezier P5`、`Bezier P6`、`Bezier P7`
- **Humanize**（12）：`Randomize`、`Randomize Rotation`、`Noise Strength`、`YawStrength`、`PitchStrength`、`Random Addons`、`Sin Cos Random`、`SpeedSinCos`、`YStrengthAmplitudeSinCos`、`XStrengthAmplitudeSinCos`、`Yaw Strength Randomize`、`Pitch Strength Randomize`
- **Combat**（12）：`Addons`、`Movement Fix`、`Movement`、`Only Jump Strict`、`Perfect Hit`、`Ray Cast`、`Hit Select`、`Hit Select Range`、`Auto`、`Sprint Check`、`Swing Range`、`Block Range`
- **Advanced**（12）：`Auto Block`、`Interact`、`Via`、`Slowdown`、`Block Rate`、`Blink Tick`、`Block Rate Display`、`Force Display Blocking`、`No Scaffold`、`No Blink`、`No Inventory`、`No Bed Nuker`
- 依赖：`SwitchDelay` ← `Mode`；`Aim Position`／`Rotation In Range`／`Heuristics`／`Smart Vec`／`Smart Rotation`／`Smoothly Reset Rotation` ← `Custom Rotation Setting`；`Lowest Aim Range`／`Highest Aim Range` ← `Rotation In Range`；`Bruteforce` ← `Custom Rotation Setting` + `Through Walls`；`Rotation Speed`／`Cryptix Rotation Mode` ← `Custom Rotation Setting` 关闭时；`Rotation Smoothing`／四个 Rotation Speed ← `Custom Rotation Setting`；`Elasticity`／`Damping Factor` ← `Rotation Smoothing`（弹性模式）；`Bezier P0`–`P7` ← `Rotation Smoothing`（Bezier 模式）；`Randomize Rotation`／`Noise Strength`／`YawStrength`／`PitchStrength`／`Random Addons` ← `Randomize`；`SpeedSinCos`／`YStrengthAmplitudeSinCos`／`XStrengthAmplitudeSinCos` ← `Random Addons`→`Sin Cos Random`；`Yaw Strength Randomize`／`Pitch Strength Randomize` ← `Random Addons`→`Randomize`；`Cooldown Charge`／`Ignore When Exiting Range` ← `Attack Cooldown`；`Pause Range` ← `Pause Rotations`；`Wall Attack Range` ← `Through Walls`；`Movement`／`Only Jump Strict` ← `Addons`→`Movement Fix`；`Hit Select Range`／`Auto` ← `Addons`→`Hit Select`，`Sprint Check` ← `Auto`；`Interact`／`Via`／`Slowdown` ← `Auto Block`≠None/Fake；`Block Rate` ← `Auto Block`=Release；`Blink Tick` ← `Auto Block`=Blink；`Block Rate Display` ← `Auto Block`≠None
- 备注：单组上限 12 项时 95 项至少要 8 组（7×12=84 不够）；`Custom Rotation Setting` 门控 38 项放不进一张卡，按"瞄点与默认转头（Rotations）→ 平滑曲线（Style）→ 随机抖动（Humanize）"切三卡，卡内仍是总开关在前、依赖项紧跟；`Advanced` 收自动格挡的服务器特化实现、显示调试与四组模块互斥开关。

### Arraylist（65 项 → 7 组）
- **General**（10）：`Style`、`Font Mode`、`Font Size`、`Animation`、`Suffix`、`Background`、`Background Alpha`、`Important`、`Position`、`Text Height`
- **Layout**（11）：`Icon Style`、`Background Color Mode`、`HotKeys Display`、`Array Count`、`Radius`、`Glass Alpha`、`Corner Radius`、`Group Gap`、`Flow Width`、`Chip Gap`、`Item Height`
- **Info**（6）：`Category Dots`、`Dot Color`、`Group Headers`、`Group Count`、`HLine`、`Rectangle`
- **Style**（12）：`Onyx Style`、`Pill Outline`、`Text Shadow`、`Lowercase`、`Onyx Animation`、`Onyx Sort`、`Onyx Anim Speed`、`Row Spacing`、`Xylitol Animation`、`Xylitol BG Alpha`、`Custom Speed`、`Southside Scale`
- **Colors**（12）：`Onyx Colors`、`Onyx Color`、`Onyx First Color`、`Onyx Second Color`、`Onyx Color Speed`、`Onyx Color Spread`、`Rainbow`、`Rainbow Speed`、`Rainbow Offset`、`Southside Color`、`Custom Color A`、`Custom Color B`
- **Render**（10）：`Flux Color Mode`、`Flux Color`、`Flux Second Color`、`Flux Fade Speed`、`Flux Suffix`、`Flux Suffix Color`、`Flux Smooth Font`、`Flux Gap`、`Flux Side Line`、`Flux Top Line`
- **Advanced**（4）：`Remix RGB`、`Remix Spacing`、`Flux Blur`、`Flux Opacity`
- 依赖：`Font Mode` ← `Style` 非自带字体（Xylitol / Onyx / Naven / Southside / Flux / Remix）；`Font Size` ← `Font Mode`≠Minecraft；`Position`／`Text Height` ← `Style`≠Hot Key；`Icon Style`／`Background Color Mode`／`HotKeys Display`／`Array Count`／`Radius` ← `Style`=Hot Key；`Animation`／`Rectangle` ← `Style`=Normal；`Background` ← `Style`≠Hot Key；`Background Alpha` ← `Background` 开或 Normal 或 `Background Color Mode`=Dark；`Glass Alpha`／`Corner Radius`／`Category Dots` ← `Style`∈Grouped/Flow，`Dot Color` ← `Category Dots`；`Group Headers` ← Grouped，`Group Count` ← `Group Headers`，`Group Gap` ← Grouped；`Flow Width`／`Chip Gap` ← Flow；`HLine`／`Item Height`／`Xylitol Animation` ← Xylitol，`Xylitol BG Alpha` ← `Background`；`Pill Outline` ← `Onyx Style`=Pills，`Text Shadow` ← `Onyx Style`=Text；`Onyx Color` ← `Onyx Colors`=Static，`Onyx First Color`／`Onyx Second Color` ← Fade/Gradient，`Onyx Color Speed`／`Onyx Color Spread` ← Fade/Rainbow；`Rainbow Speed`／`Rainbow Offset` ← `Rainbow`；`Custom Color A`／`Custom Color B` ← `Southside Color`=Custom；`Flux Second Color` ← `Flux Color Mode`=Blend，`Flux Fade Speed` ← Fade/Blend；`Flux Blur`／`Flux Opacity` ← `Background`；`Remix RGB`／`Remix Spacing` ← `Style`=Remix
- 备注：十个 Style 互斥，按"样式参数（Style）／配色（Colors）／Flux 版式（Render）"三卡切分，Onyx 的开关留在 Style、配色统一进 Colors；HUD 元素开关只进 Info、尺寸与间距只进 Layout，两者不混；Advanced 放 Remix 移植项与 Flux 背景模糊/透明度这类性能与边缘项。

### Scaffold（41 项 → 6 组）
- **General**（6）：`Mode`、`Style`、`Counter`、`Spoof Item`、`No Swing`、`Fix Rotation`
- **Rotations**（9）：`Rotation Mode`、`Zen Rotation Speed`、`Zen Jitter`、`ACA Legit Pace`、`ACA UpTelly`、`ACA Double Lane`、`Always Update Rotation`、`RotationTick`、`Snap`
- **Timing**（3）：`PlaceTick`、`Place Delay`、`Place Delay Random`
- **Movement**（11）：`Eagle`、`EagleTick`、`KeepEagleTick`、`No Uptelly`、`Heypixel UpTelly`、`Safe Mode`、`Test OnGround`、`SlowUpTelly`、`Jump Mode`、`Tower Mode`、`Tower Move No Speed`
- **Checks**（9）：`Block Slot Mode`、`Interact Item Before Place`、`Clutch Safe Distance`、`Stuck Rescue`、`Knockback Rescue`、`Down Rescue`、`Down Min Fall`、`Sprint Mode`、`Vulcan Sprint Speed`
- **Advanced**（3）：`Debug`、`Mark`、`DuplicateRotPlace`
- 依赖：`Style` ← `Mode`=Southside（紧跟 `Mode`）；`Rotation Mode` ← `Mode`=Southside；`Zen Rotation Speed`／`Zen Jitter` ← `Rotation Mode`=Zen；`ACA Legit Pace`／`ACA UpTelly`／`ACA Double Lane` ← `Rotation Mode`=ACA（`ACA Double Lane` 另需 `ACA UpTelly` 关、`ACA Legit Pace` 关）；`Always Update Rotation`／`RotationTick`／`Snap` ← `Rotation Mode`=Heypixel 或 ACA 非 Legit Pace；`PlaceTick`／`Jump Mode`／`No Uptelly`／`Heypixel UpTelly`／`SlowUpTelly` ← `Style`=Telly（后三项另需 Heypixel 系转头）；`Safe Mode` ← `Heypixel UpTelly`，`Test OnGround` ← `Safe Mode`；`EagleTick`／`KeepEagleTick` ← `Eagle`；`Knockback Rescue` ← `Stuck Rescue`；`Down Min Fall` ← `Down Rescue`；`Vulcan Sprint Speed` ← `Sprint Mode`=Vulcan；`Place Delay`／`Place Delay Random` ← `Mode`∈Elowen/Polar（Southside、Cryptix、Raven B4 下不显示）
- 备注：构造器给 `southsideValueCount` 之前的项统一加了 `mode=Southside` 门（`Eagle`／`Debug`／`Mark` 单独放宽），除 General 外各卡都只在 Southside 引擎下出现；`Counter` 与 `Mode` 对所有引擎通用故留在 General；`Place Delay` 是 Elowen/Polar 共用节流，与 Southside 的 `PlaceTick` 同卡、由 Mode 区分显示。

### InvManager（60 项 → 9 组，已落地）
- **General**（5）：`Mode`、`Click Mode`、`Drop Items`、`Send Inv Status`、`Debug`
- **Timing**（9）：`Throw Delay`、`Move Delay`、`Equip Delay`、`Start Delay`、`Clicks Per Tick`、`No Using`、`Humanize`、`Pause Chance`、`Pause Time`
- **Armor**（7）：`AutoArmor`、`Save Armor`、`Save Armor Amount`、`Ghost Armor Refresh`、`Ghost Armor Durability`、`No Armor Near Players`、`No Armor Range`
- **Offhand**（2）：`Offhand`、`Offhand Totem Health`
- **Keep Weapons**（6）：`Keep Multi Sword`、`Wooden Sword Keep`、`Stone Sword Keep`、`Iron Sword Keep`、`Gold Sword Keep`、`Diamond Sword Keep`
- **Keep Combat**（8）：`Keep Totems`、`Keep Shield`、`Keep Crossbow/Trident/Mace`、`Keep Arrows`、`Keep Pearls`、`Keep Knockback Ball`、`Knockback Ball Count`、`Keep Debuff Potions`
- **Keep Utility**（9）：`Keep Bucket`、`Water Bucket Keep`、`Lava Bucket Keep`、`Keep Other Food`、`Keep Projectiles`、`Keep Fishing Rod`、`Keep Blocks`、`Keep Ore`、`Ore Keep Count`
- **Slots**（11）：`Sword Slot`、`Bow Slot`、`Throwable Slot`、`Gapple Slot`、`Block Slot`、`EnderPearl Slot`、`Bucket Slot`、`Potion Slot`、`Pickaxe Slot`、`Axe Slot`、`Rod Slot`
- **Advanced**（3）：`Stow Duplicates`、`Stack Merge`、`No Action`
- 备注：已随本次改动落地（删除原 `Page` 下拉分页，改为 9 张可折叠卡）；Offhand 只有 2 项，可按需并入 Armor。

### ChestStealer（46 项 → 9 组，已落地）
- **General**（5）：`Mode`、`Click Mode`、`Title Check`、`Free Look`、`No Using`
- **Timing**（3）：`Delay`、`Start Delay`、`Close Delay`
- **Distance**（4）：`Distance Delay`、`Min Per Slot`、`Max Per Slot`、`Nearest First`
- **Double Click**（3）：`Shift Double Click`、`Double Click Min`、`Double Click Max`
- **Humanize**（5）：`Humanize`、`Delay Jitter`、`Pause Chance`、`Pause Time`、`Order Noise`
- **Silent View**（5）：`Stealing Indicator`、`Silent Chest View`、`BackGround Color`、`View Animation`、`Click Effect`
- **Container**（9）：`Ignore Trash`、`Drop On Chest`、`Make Room`、`Wait Confirm`、`Hotbar Sort`、`Reverse`、`Ender Chest`、`Hopper`、`Dispenser`
- **Chest Aura**（11）：`Chest Aura`、`Detect Other Opened`、`Chest Aura Mode`、`Auto Tool`、`Switch Back`、`Spoof Item`、`Range`、`Movement Fix`、`Swing`、`No Combat`、`No Scaffold`
- **Advanced**（1）：`Debug`
- 备注：已随本次改动落地；Advanced 只有 `Debug` 一项，可并入 Container。

### AutoProjectile（38 项 → 5 组）
- **General**（5）：`Mode`、`Range`、`FOV`、`Delay`、`Switch Back Delay`
- **Prediction**（9）：`Predictor`、`Predict Size`、`Max Iterations`、`Converge Epsilon`、`Vertical Model`、`Aim Height`、`Latency Comp`、`Max Stall Ticks`、`Min Throw Confidence`
- **Rotations**（7）：`Custom Rotation Setting`、`Rotation Smoothing`、`Smoothly Reset Rotation`、`Min Yaw Rotation Speed`、`Min Pitch Rotation Speed`、`Max Yaw Rotation Speed`、`Max Pitch Rotation Speed`
- **Style**（10）：`Bezier P0`、`Bezier P1`、`Bezier P2`、`Bezier P3`、`Bezier P4`、`Bezier P5`、`Bezier P6`、`Bezier P7`、`Elasticity`、`Damping Factor`
- **Advanced**（7）：`Residual Learning`、`Residual Min Samples`、`Residual Max Correction`、`Passive Learning`、`Predict Log`、`Move Fix`、`Move Fix Mode`
- 依赖：`Predict Size` ← `Predictor`=Legacy；`Max Iterations`、`Converge Epsilon`、`Vertical Model`、`Aim Height`、`Latency Comp`、`Max Stall Ticks`、`Min Throw Confidence` ← `Predictor`=Iterative；`Rotation Smoothing`、`Smoothly Reset Rotation`、四个 Rotation Speed、`Bezier P0`–`P7`、`Elasticity`、`Damping Factor` ← `Custom Rotation Setting`；`Bezier P0`–`P7` ← `Rotation Smoothing`（Adaptive Bezier / Bezier）；`Elasticity`、`Damping Factor` ← `Rotation Smoothing`（Elastic Spring）；`Residual Min Samples`、`Residual Max Correction`、`Passive Learning` ← `Residual Learning`；`Residual Learning`、`Predict Log` ← `Predictor`=Iterative；`Move Fix Mode` 没有 lambda 恒可见
- 备注：这份清单是"预测 + 旋转"两套设置叠加：`Predictor` 下 13 项、`Custom Rotation Setting` 下 18 项，都超过单组 12 项上限，所以切成 `Prediction`（运动学）/`Advanced`（残差自学习、日志）、`Rotations`（开关与速度）/`Style`（Bezier、Elasticity 曲线）。落 `Style`、`Advanced` 时保留原 lambda 即可，代价是这两组会随模式整体显隐，未命中模式时只剩标题。

### AutoPlay（13 项可见 → 2 组，另 22 项未接进 ClickGUI）
- **General**（6）：`AutoPlay`、`On Respawn`、`Victory Animation`、`AutoGG`、`Auto Message`、`Messages`
- **Capture**（7）：`Screenshot`、`Capture Mode`、`Region X (%)`、`Region Y (%)`、`Region Width (%)`、`Region Height (%)`、`Third Person`
- 依赖：`Messages` ← `Auto Message`；`Capture Mode` ← `Screenshot`；`Region X/Y/Width/Height (%)` ← `Screenshot`（后四项还需 `Capture Mode`=Region）；`Third Person` ← `Screenshot`
- 未接进 ClickGUI 的 22 项（`(Module)null` 或双参构造，源码注释称"固定参数"）：`AutoGG Message`、`Delay`、`Victory Detect`、`Detect Chat`、`Player Chat`、`Only Own Win`、`Detect Title`、`Detect Sidebar`、`Victory Words`、`Reset Words`、`Duplicate Window (s)`、`Shot Delay (ms)`、`Save Folder`、`File Name`、`View`、`Switch Delay (ms)`、`Message Delay (ms)`、`Max Per Round`、`Message Interval (ms)`、`Jitter (ms)`、`Round Cooldown (s)`、`Debug`
- 备注：35 项声明里只有 13 项注册进了 `module.getValues()`，ClickGUI 目前只渲染这 13 项。接回那 22 项是分组的前提；接回后按"胜利判定（Checks）/ 截图（Capture）/ 消息（Messages）/ 文件与调试（Advanced）"扩展成 4–5 组，新键要走 `ModeNames.selector` 迁移。

### AimAssist（31 项 → 5 组）
- **General**（3）：`Only Click`、`Only Weapon`、`Switch Delay`
- **Targeting**（12）：`Targets`、`Players`、`Mobs`、`Animals`、`Invisible`、`Filter`、`Teams`、`Friends`、`Through Walls`、`Prefer Low Health`、`Range`、`FOV`
- **Rotations**（8）：`Vertical`、`Vertical Strength`、`Pull`、`Lock`、`Smoothness`、`Max Speed`、`Aim Zone`、`Flick Release`
- **Prediction**（5）：`Predict Ticks`、`Projectile Aim`、`Min Predict Confidence`、`Enemy Pearls`、`Pearl Range`
- **Advanced**（3）：`Reaction Time`、`Randomness`、`Jitter`
- 依赖：`Players`、`Mobs`、`Animals`、`Invisible` 是 `Targets`（MultiBoolValue）的子项；`Teams`、`Friends` 是 `Filter` 的子项；`Vertical Strength` ← `Vertical`；`Min Predict Confidence` ← `Projectile Aim`；`Pearl Range` ← `Enemy Pearls`
- 备注：模块没有 `Mode` 选择器，`General` 只放"什么时候开始生效"的前提开关与换目标延迟；`Targeting` 正好 12 项到上限；`Advanced` 收只影响手感的 `Reaction Time`、`Randomness`、`Jitter`（无 Debug/兼容项）。

### Velocity（31 项 → 5 组）
- **General**（4）：`Mode`、`Grim Mode`、`Stuck Tick`、`Max Hold Ticks`
- **Combat**（10）：`Reduce Strength`、`Safe Reach`、`Jump Reset`、`Attack Invalid Entity`、`Force Entity`、`Force With Rotation`、`Attack Distance`、`Stack Attacks`、`Reduce Window`、`KB Attacks Per Tick`
- **Timing**（8）：`Jump Reset Mode`、`On Ground`、`Jump Reset Hurt Time`、`Jump Reset Chance`、`Hits Until Jump`、`Ticks Until Jump`、`Reduce Hurt Time`、`Reduce Factor`
- **Movement**（6）：`Vertical`、`Horizontal`、`Boost Tick`、`Boost Strength`、`Skip Ticks`、`Skip Chance`
- **Advanced**（3）：`Require Raycast`、`Grim Debug`、`On Swing`
- 依赖：`Grim Mode` ← `Mode`=Grim；`Stuck Tick`、`Max Hold Ticks` ← `Grim Mode`=Send C07；`Reduce Strength`、`Attack Distance`、`Attack Invalid Entity`、`Force Entity` ← `Mode`=Grim + `Grim Mode`=Reduce；`Safe Reach`、`Jump Reset`、`Reduce Window` ← 同上且 `Reduce Strength`≠Old；`Stack Attacks` ← `Reduce Strength`=Stack；`KB Attacks Per Tick` ← `Reduce Strength`=Legit；`Force With Rotation` ← `Force Entity`；`Jump Reset Mode`、`On Ground` ← `Mode`=Jump Reset；`Jump Reset Hurt Time`、`Jump Reset Chance`、`Hits Until Jump`、`Ticks Until Jump` ← 其上再加 `Jump Reset Mode` 分支；`Vertical`、`Horizontal` ← `Mode`=Cancel；`Boost Tick`、`Boost Strength` ← `Mode`=Boost；`Skip Ticks`、`Skip Chance` ← `Mode`=Skip Tick；`Reduce Hurt Time`、`Reduce Factor` ← `Mode`=Reduce；`Grim Debug` ← `Mode`=Grim；`On Swing` ← 任一 Rise 子模式且非 Heypixel
- 备注：24 个模式里只有 Grim（Reduce / Send C07）、Cancel、Boost、Skip Tick、Jump Reset、Reduce 有专属参数，所以 `Combat` 收 Grim Reduce 的发包细节、`Movement` 收 Cancel/Boost/Skip Tick 数值、`Timing` 收受击窗口；`Advanced` 只留 debug、Rise 专属开关与保守发包检查。若要严格同组，`Require Raycast` 可回 `Combat`，此时 `Advanced` 只剩 2 项，按规则并入 `Timing`。

### ArmorBreaker（29 项 → 5 组）
- **General**（5）：`Switch Mode`、`Keep Equal Score Weapons`、`No Auto Gapple`、`Only Sword When Gapple`、`Switch Force Block`
- **Targeting**（5）：`Include Axe`、`Only Diamond Axe`、`Blink Switch Axe`、`Min Sharpness`、`Max Axe Hold Ticks`
- **Timing**（6）：`Smart Rung`、`Pre Switch`、`Timing Mode`、`Max Ladder Size`、`Auto Ladder Size`、`Early Switch Tick`
- **Checks**（10）：`Burst`、`Tick Hit`、`Tick Hit Planner`、`Server Hit Gap`、`Edge Risk`、`Crit Forecast`、`Align Crits`、`Knockback Forecast`、`No Climb Knockback`、`Burst Interval`
- **Advanced**（3）：`Burst Refresh`、`Debug`、`Trace Log`
- 依赖：`Only Sword When Gapple` ← `No Auto Gapple`；`Only Diamond Axe`、`Blink Switch Axe`、`Min Sharpness` ← `Include Axe`；`Tick Hit Planner`、`No Climb Knockback` ← `Tick Hit`；`Server Hit Gap`、`Edge Risk`、`Crit Forecast` ← `Tick Hit` + `Tick Hit Planner`；`Align Crits`、`Knockback Forecast` ← `Crit Forecast`；`Burst Interval` ← `Burst` 或 `Tick Hit`；`Timing Mode` ← 关闭 `Pre Switch`；`Auto Ladder Size` ← `Max Ladder Size`=0；`Early Switch Tick` ← `Smart Rung`；`Trace Log` ← `Debug`；`Burst Refresh` 可见性恒为 false（已停用，保留兼容）
- 备注：按「换手主逻辑 → 斧专用 → 时序/梯子 → 命中校验 → 调试」拆卡；`Checks` 的两个引擎开关（`Burst`/`Tick Hit`）排在该卡最前，共享参数 `Burst Interval` 排最后；`Burst Refresh` 已停用，与 Debug 同进 Advanced。

### ESP2D（27 项 → 4 组）
- **General**（6）：`Mode`、`Xylitol Armor`、`Xylitol Health`、`Xylitol Box`、`Xylitol Name`、`Box Width`
- **Elements**（9）：`Tags`、`Font Tags`、`Font Tags Background`、`Font Tags Health`、`Tags Health`、`Tags Background`、`Tags Health Bar`、`Item`、`Tags Size`
- **Render**（6）：`2D ESP`、`Box`、`Health Bar`、`Armor Bar`、`Skeletons`、`Skeletons Width`
- **Colors**（6）：`Box Sync Color`、`Box Color`、`Health Bar Sync Color`、`Absorption Color`、`Armor Bar Color`、`Skeletons Color`
- 依赖：`Tags`、`Font Tags`、`2D ESP` ← `Mode`=Default；`Font Tags Background`、`Font Tags Health` ← `Font Tags`；`Tags Health`、`Tags Background`、`Tags Health Bar`、`Item`、`Tags Size` ← `Tags`；`Box`、`Health Bar`、`Armor Bar`、`Skeletons` ← `2D ESP`；`Box Sync Color` ← `Box`，`Box Color` ← `Box Sync Color` 关闭；`Health Bar Sync Color` ← `Health Bar`，`Absorption Color` ← `Health Bar Sync Color` 关闭；`Armor Bar Color` ← `Armor Bar`；`Skeletons Width`、`Skeletons Color` ← `Skeletons`；Xylitol 四项与 `Box Width` ← `Mode`=Xylitol
- 备注：`Render` 只放「渲染什么」（元素开关、`2D ESP` 根开关），`Colors` 只放「怎么画」，每个颜色紧跟同卡内的 Sync 开关；`Tags Size`/`Skeletons Width` 各只 1 项，随所属元素放回 `Elements`/`Render`，不单独开 Style 卡；无 Debug/兼容项，不设 Advanced。

### NameTags（27 项 → 5 组）
- **General**（3）：`Mode`、`Scale`、`Prevent Overlap`
- **Targeting**（5）：`Zen Style`、`Max Distance`、`Invisibles`、`Show Artifacts`、`Hide Teammates`
- **Elements**（7）：`Avatar`、`Health Ring`、`Team Colors`、`Distance`、`Background`、`Background Alpha`、`Panel`
- **Info**（7）：`Armor`、`Held Item`、`Durability`、`Enchant Levels`、`Gapples`、`Detail Range`、`Potions`
- **Render**（5）：`Health Bar`、`Armor Bar`、`Health Bar Sync Color`、`Health Color`、`Armor Color`
- 依赖：`Zen Style`、`Max Distance`、`Invisibles`、`Show Artifacts`、`Hide Teammates` ← `Mode`=Zen；`Scale` ← `Mode` 非 Xylitol；`Prevent Overlap` ← `Mode`=Apple/Modern；`Avatar`、`Health Ring`、`Team Colors`、`Distance`、`Background` ← `Mode`=Apple；`Background Alpha` ← `Background`；`Armor` ← Apple/Modern；`Held Item`、`Durability`、`Enchant Levels`、`Gapples`、`Detail Range` ← `Armor`；`Potions`、`Health Bar`、`Armor Bar`、`Panel` ← `Mode`=Modern；`Health Bar Sync Color` ← `Health Bar`，`Health Color` ← `Health Bar Sync Color` 关闭；`Armor Color` ← `Armor Bar`
- 备注：`Mode` 门控 4 个分支，General 只放模式与两个全局样式项，Zen 分支自成一卡（`Zen Style` 排该卡首位）；`Armor` 是装备信息链的根，与 5 个信息项同卡；Modern 的两条 bar + 颜色链同居 `Render`；无 Debug/兼容项，不设 Advanced。

### Disabler（26 项 → 4 组）
- **General**（5）：`Disablers`、`Watchdog Motion`、`Watchdog Inventory`、`Singleplayer Check`、`Tick`
- **Checks**（9）：`Grim`、`Grim Checks (Nilore)`、`Grim Inventory Move`、`Grim Spectate`、`Grim Addons`、`Post`、`Speed Mine`、`BadPackets F`、`BadPackets G`
- **Elements**（7）：`Verus`、`Verus Addons`、`Combat`、`Vulcan Scaffold`、`Vulcan Checks`、`Vulcan Riptide`、`Sentinel`
- **Advanced**（5）：`Matrix Semi`、`Miniblox`、`Cancel C0B (Cryptix)`、`BlocksD (Cryptix)`、`ACA (Zen)`
- 依赖：`Singleplayer Check`、`Tick` ← `Disablers` 勾选 `Watchdog Motion`；`Grim Addons` ← `Disablers` 勾选 `Grim`，`Post`/`Speed Mine`/`BadPackets F`/`BadPackets G` ← `Grim Addons`；`Verus Addons` ← `Disablers` 勾选 `Verus`，`Combat` ← `Verus Addons`
- 备注：`Disablers` 与唯一带参数的 Watchdog 家族留在 General（`Tick` 数值排尾）；其余按反作弊家族成卡，`Grim Addons` 及 4 个芯片紧跟 `Grim`，`Verus Addons` 及 `Combat` 紧跟 `Verus`；`Grim`/`Verus`/`Watchdog Motion` 等实为 `Disablers` 的 MultiBoolValue 芯片，家族卡是语义方案（见 §5 的 MultiBoolValue 说明）。

### NoRender（26 项 → 4 组）
- **General**（4）：`Do`、`Title`、`Boss Bars`、`Gui Background`
- **Elements**（9）：`Armor`、`Mob In Spawner`、`Invisible Entities`、`Floating Items`、`Falling Blocks`、`Beacon Beams`、`Enchant Table Book`、`Sign Text`、`World Border`
- **Render**（10）：`Blinding`、`Nausea`、`Pumpkin Blur`、`Liquids Fog`、`Portal`、`Wall Overlay`、`Eat Particles`、`Block Break Particles`、`Explosion Particles`、`Block Break Overlay`
- **Advanced**（3）：`Map Contents`、`Map Markers`、`Skylight Updates`
- 依赖：上述 25 个开关都是 `Do`（MultiBoolValue）的芯片，可见性跟随容器，没有独立 lambda
- 备注：25 个芯片在 ClickGUI 里挤在 `Do` 一行，卡片划分实际是给芯片归族；要真正分卡，需要先把芯片做成同名顶层 `BoolValue`（会动配置键，需要 `ModeNames.selector` 迁移），否则 `Do` 会整体占 General 一张卡。

### AutoRod（25 项 → 5 组）
- **General**（3）：`Mode`、`Range`、`FOV`
- **Timing**（3）：`Attack Filter`、`Attack Pause`、`Delay`
- **Rotation**（5）：`Custom Rotation Setting`、`Rotation Smoothing`、`Smoothly Reset Rotation`、`Move Fix`、`Move Fix Mode`
- **Speeds**（4）：`Min Yaw Rotation Speed`、`Min Pitch Rotation Speed`、`Max Yaw Rotation Speed`、`Max Pitch Rotation Speed`
- **Bezier**（10）：`Bezier P0`、`Bezier P1`、`Bezier P2`、`Bezier P3`、`Bezier P4`、`Bezier P5`、`Bezier P6`、`Bezier P7`、`Elasticity`、`Damping Factor`
- 依赖：`Attack Pause` ← `Attack Filter`；`Rotation Smoothing`、`Smoothly Reset Rotation`、4 个 Rotation Speed ← `Custom Rotation Setting`；`Bezier P0`–`P7` ← `Rotation Smoothing`（Adaptive Bezier / Bezier）；`Elasticity`、`Damping Factor` ← `Rotation Smoothing`（Elastic Spring）；`Move Fix Mode` 无可见性 lambda，仅在 `Move Fix` 为真时被代码读取。
- 备注：`Mode`（Silent/Always）与目标筛选放 General，抛竿节奏独立成 Timing；16 项平滑参数按"开关+基础 → 速度 → Bezier/弹性"切三卡，单卡否则会超 12 项上限；源码无 Debug 项，故不设 Advanced。

### Animations（23 项 → 4 组）
- **General**（6）：`Block Anim`、`Exhibition Y`、`Swing Anim`、`Cancel Equip`、`Cancel Equip Blocking Only`、`Swing Slowdown`
- **Item Offsets**（4）：`Scale`、`Item-X`、`Item-Y`、`Item-Z`
- **Block Offsets**（3）：`Block-X`、`Block-Y`、`Block-Z`
- **Legacy**（10）：`1.7 Blockhit`、`1.7 Punching`、`No Use Anim`、`1.7 Rod`、`1.7 Enchant Glint`、`1.7 Hearts`、`1.7 Red Armor`、`1.7 Deep Red`、`1.7 Third Person Block`、`Hide Offhand Shield`
- 依赖：`Exhibition Y` ← `Block Anim`=Exhibition；`Cancel Equip Blocking Only` ← `Cancel Equip`；`1.7 Deep Red` ← `1.7 Red Armor`。
- 备注：`Block Anim` 是主模式，`Swing Anim`/`Cancel Equip`/`Swing Slowdown` 同属挥动主体；`Item-X`–`Item-Z` 与 `Block-X`–`Block-Z` 是两套互不影响的位移，拆成两张偏移卡；十个 1.7 兼容/元素开关集中为 Legacy，无 Debug 项故无 Advanced。

### Speed（23 项 → 4 组）
- **General**（3）：`Mode`、`No Bob`、`Force Stop`
- **Timing**（6）：`Fast Fall`、`Hurt Time Check`、`Disable While Scaffold`、`Friction Override`、`Extra Strafe`、`Fast Fall Mode`
- **Modes**（10）：`Pull Down`、`On Tick`、`On Hurt`、`Air Boost`、`Damage Boost`、`More Expand`、`Ignore Damage`、`Ticks`、`Vanilla Speed`、`Vanilla Pull Down`
- **Advanced**（4）：`Lag Back Check`、`Liquid Check`、`Gui Check`、`Print Off Ground Ticks`
- 依赖：`Fast Fall`、`Hurt Time Check`、`Disable While Scaffold`、`Friction Override`、`Extra Strafe`、`Fast Fall Mode` ← `Mode`∈{Watchdog Fast/Glide/Ground Test}；`Hurt Time Check`、`Fast Fall Mode` 另需 `Fast Fall`；`On Tick`、`On Hurt` ← `Pull Down`（NCP）；`More Expand`、`Ignore Damage` ← `Mode`=Entity Collide；`Ticks` ← `Mode`=Miniblox；`Vanilla Speed`、`Vanilla Pull Down` ← `Mode`=Vanilla。
- 备注：`Mode` 是唯一入口，Watchdog 的落地节奏与各模式专属参数分成 Timing / Modes 两卡；源码里 `Pull Down` 有两条同名声明（NCP 的 `pullDown` 与 Vanilla 的 `vanillaPullDown`），清单按名去重为一项，`Vanilla Pull Down` 实际依赖后者；`Print Off Ground Ticks` 是唯一 Debug 项，Advanced 靠三个状态 Check 凑满 3 项。

### BowAimBot（21 项 → 4 组）
- **General**（3）：`FOV`、`Range`、`Custom Rotation Setting`
- **Rotation**（4）：`Rotation Smoothing`、`Smoothly Reset Rotation`、`Move Fix`、`Move Fix Mode`
- **Speeds**（4）：`Min Yaw Rotation Speed`、`Min Pitch Rotation Speed`、`Max Yaw Rotation Speed`、`Max Pitch Rotation Speed`
- **Bezier**（10）：`Bezier P0`、`Bezier P1`、`Bezier P2`、`Bezier P3`、`Bezier P4`、`Bezier P5`、`Bezier P6`、`Bezier P7`、`Elasticity`、`Damping Factor`
- 依赖：`Rotation Smoothing`、`Smoothly Reset Rotation`、4 个 Rotation Speed ← `Custom Rotation Setting`；`Bezier P0`–`P7` ← `Custom Rotation Setting` + `Rotation Smoothing`；`Elasticity`、`Damping Factor` ← `Custom Rotation Setting` + `Rotation Smoothing`；`Move Fix Mode` 无可见性 lambda。
- 备注：本模块没有 `Mode` 下拉，General 用 FOV/Range/`Custom Rotation Setting` 充当总开关；18 项旋转平滑按"基础+速度+Bezier"拆三卡。

### Scoreboard（21 项 → 4 组）
- **General**（5）：`Style`、`Background`、`Background Color`、`Corner Radius`、`Accent Bar`
- **Elements**（8）：`Hide Title`、`Title Align`、`Title Color`、`Title Background`、`Red Numbers`、`Score Color`、`Replace IP`、`IP Text`
- **Text**（3）：`Font`、`Font Size`、`Text Shadow`
- **Layout**（5）：`Text Align`、`Max Lines`、`Line Spacing`、`Padding`、`Smooth Resize`
- 依赖：`Background Color`、`Corner Radius` ← `Background` + `Style`=Default；`Accent Bar` ← `Style`=Default；`Title Background` ← `Background` + `Hide Title`=false + `Style`=Default；`Title Align`、`Title Color` ← `Hide Title`=false；`Score Color` ← `Red Numbers`；`Font Size` ← `Font`≠Minecraft；`IP Text` ← `Replace IP`。
- 备注：General 只管卡片底板，Elements 是所有"渲染什么"的开关并把依赖项紧随其后，Text 管字体，Layout 管对齐与行距；无 Debug 项，`Smooth Resize` 并入 Layout 而不单开 Advanced。

### AntiFireball（20 项 → 4 组）
- **General**（3）：`Aps`、`Range`、`Custom Rotation Setting`
- **Rotation**（3）：`Rotation Smoothing`、`Smoothly Reset Rotation`、`Move Fix`
- **Speeds**（4）：`Min Yaw Rotation Speed`、`Min Pitch Rotation Speed`、`Max Yaw Rotation Speed`、`Max Pitch Rotation Speed`
- **Bezier**（10）：`Bezier P0`、`Bezier P1`、`Bezier P2`、`Bezier P3`、`Bezier P4`、`Bezier P5`、`Bezier P6`、`Bezier P7`、`Elasticity`、`Damping Factor`
- 依赖：`Rotation Smoothing`、`Smoothly Reset Rotation`、4 个 Rotation Speed ← `Custom Rotation Setting`；`Bezier P0`–`P7` ← `Custom Rotation Setting` + `Rotation Smoothing`；`Elasticity`、`Damping Factor` ← `Custom Rotation Setting` + `Rotation Smoothing`。
- 备注：20 项里 17 项属于旋转平滑，General 只保留触发频率 `Aps`、检测 `Range` 和总开关；本模块没有 `Move Fix Mode`，Rotation 卡因此只有 3 项。

### Camera（20 项 → 3 组）
- **General**（9）：`Option`、`View Clip`、`No Hurt Cam`、`Third Person Distance`、`Distance`、`Bright Players`、`Motion Camera`、`Motion Interpolation`、`Better Bobbing`
- **Animation**（5）：`Third Person Animation`、`FreeLook Animation`、`Animation Mode`、`Animation Duration`、`Fly In Speed`
- **Screen**（6）：`No Fire`、`No Fire Value`、`NoFov`、`Fov`、`Aspect Ratio`、`Aspect Value`
- 依赖：`Distance` ← `Third Person Distance`；`Motion Interpolation` ← `Motion Camera`；`Animation Mode`、`Animation Duration`、`Fly In Speed` ← `Third Person Animation` 或 `FreeLook Animation`；`No Fire Value` ← `No Fire`；`Fov` ← `NoFov`；`Aspect Value` ← `Aspect Ratio`。
- 备注：`Option` 是 MultiBoolValue 容器，6 个子项必须与容器同卡；第三人称/自由视角动画单独成卡；火焰覆盖层、FOV、宽高比三对开关+数值合为 Screen；无 Debug 项故无 Advanced。

### Dreamcore（20 项 → 4 组）
- **General**（8）：`Preset`、`Aerial Fog`、`Fog Start`、`Fog Density`、`Fog Max`、`Fog Height`、`Sky Fog`、`Sun Glow`
- **Bloom**（3）：`Bloom`、`Bloom Size`、`Bloom Threshold`
- **Colors**（4）：`Exposure`、`Saturation`、`Tint`、`Haze`
- **Film**（5）：`Soft Focus`、`White Vignette`、`Chromatic`、`Bokeh`、`Grain`
- 依赖：`Fog Start`、`Fog Density`、`Fog Max`、`Fog Height`、`Sky Fog`、`Sun Glow` ← `Aerial Fog`；其余 13 项无可见性 lambda。
- 备注：`Preset` 是唯一模式选择器，与高度雾总开关及 6 个参数同卡；其余按渲染阶段分成泛光链、合成调色、镜头胶片；无 Debug 项故无 Advanced。

## 5. 统计口径与三个坑

本文的"设置数"= 源码里 `new *Value("名字", ...)` 的声明数。这个数字与 ClickGUI 里实际看到的行数并不总相等，落地前必须注意三类情况：

### 5.1 MultiBoolValue 的芯片

`NoRender` 的 `Do`、`Disabler` 的 `Disablers` / `Verus Addons`、`AimAssist` 的 `Targets` / `Filter`、`Camera` 的 `Option`、`KillAura` 的 `Filter` / `Addons` / `Random Addons` 等，都是**一个多选块**，子项在 ClickGUI 里挤在同一行，不能单独归组。

- 影响：`NoRender`（26 项里 25 项是 `Do` 的芯片）、`Disabler`（`Disablers` 家族）实际只有一个多选块。
- 想把它们分卡，必须先把芯片提成同名顶层 `BoolValue`——这会新增配置键，旧配置用 `ModeNames.selector` 迁移。
- 不拆也可以：本文给出的家族分卡只是"如果拆开，应该怎么分"的语义方案。

### 5.2 没有注册进 ClickGUI 的设置

`AutoPlay` 是唯一的例外：35 项声明里只有 13 项真正进了 `module.getValues()`，另外 22 项用 `(Module)null` 或双参构造声明（源码注释称"固定参数"），玩家在 ClickGUI 里既看不到也改不了。

- 落地分组前先决定：这些参数接回 UI（新增可见项 + 配置键迁移），还是删掉。否则这 22 项仍然只能在源码里改默认值。

### 5.3 已停用与同名项

- `ArmorBreaker` 的 `Burst Refresh` 可见性恒为 `false`（已停用，保留兼容），分组时和 `Debug` 一起放 Advanced 即可。
- `Speed` 里 `Pull Down` 有两条同名声明（NCP 的 `pullDown` 与 Vanilla 的 `vanillaPullDown`），按名字去重会漏掉一个；落地时按字段名区分。
- `KillAura` 顶层 `Randomize`（BoolValue）与 `Random Addons` 里的子芯片 `Randomize` 同名，按名字读写设置容易撞；落地时按字段名（`randomize` / `rdadvanceaddons`）区分。

## 6. 可选的 15–19 项模块

这 6 个模块靠现有的按类型自动分组已经能用，只有在顺手改的时候才建议拆：

| 模块 | 分类 | 设置数 | 建议方向（落地前逐项核对） |
| --- | --- | ---: | --- |
| TargetHUD | Display | 19 | General / Elements / Text / Colors |
| HackerDetector | Misc | 18 | General / Checks / Info |
| AutoGapple | Combat | 17 | General / Timing / Checks |
| PostProcessing | Display | 17 | General / Effects / Colors |
| Atmosphere | Visual | 16 | General / Sky / Fog |
| Interface | Display | 16 | General / Elements / Layout |

## 7. 建议推进顺序

1. **先修 AutoPlay 的隐形设置**（§5.2）——不修的话，这个模块只有 13 项能调，分组也只能覆盖这 13 项。
2. **待拆分的 40 项以上模块有三个**：`KillAura`（95 → 8 组）→ `Arraylist`（65 → 7 组）→ `Scaffold`（41 → 6 组）；`InvManager` / `ChestStealer` 已落地。这三个是打开 ClickGUI 最常翻的模块，收益最大。
3. **20–39 项的 17 个**：`AutoProjectile`、`AutoPlay`、`AimAssist`、`Velocity`、`ArmorBreaker`、`ESP2D`、`NameTags`、`Disabler`、`NoRender`、`AutoRod`、`Animations`、`Speed`、`BowAimBot`、`Scoreboard`、`AntiFireball`、`Camera`、`Dreamcore`（按使用频率排，方案见 §4）。
4. **15–19 项的 6 个**（§6）按需处理。
5. 一次最多改 2–3 个模块再编译，出问题好定位。

## 8. 验收清单

改完每个模块后：

```powershell
python test-scripts/check-mode-naming.py
.\gradlew.bat compileClientJava jar --no-daemon
.\deploy.ps1        # 游戏必须已退出
```

游戏里确认：

- 模块标题旁的 `N settings` 与卡片里实际项数一致（分组标题不算设置）；
- 打开模块默认只展开 `General`，其余组点标题展开、再点收起；
- 依赖项跟随它的开关：开关关掉，从属项一起消失，不会留在别的卡里；
- 切换 `Mode` 时，专属参数的卡片整体显隐（KillAura / Scaffold / Velocity 这类多模式模块尤其要看）；
- 旧配置进游戏后值不变（重点验证改过名的项，如 `Ore Keep Count`、`Knockback Ball Count`）。

## 9. 附：审计脚本

本文的统计由一次性脚本生成，未纳入工程：

- `_tmp/audit2.py`：扫描全部 150 个模块，输出 `_tmp/module_settings_audit.json`（模块 → 设置清单）。
- `_tmp/split_inv.py`：把 ≥20 项的模块拆成 `_tmp/inv/<Module>.md`，供逐模块设计分组。
- `_tmp/audit_unregistered.py`：找出没有注册进 ClickGUI 的 Value（`(Module)null` / 双参构造）。

需要重新统计时，在 `F:\moonlight\Moonlight` 下执行 `python _tmp/audit2.py`。
