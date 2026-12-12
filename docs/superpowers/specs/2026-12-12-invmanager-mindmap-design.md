# InvManager 思维导图规则编辑器 设计

日期：2026-12-12

## 目标

InvManager 现在的 Keep / Toss 名单 + 合并组（文件夹）+ Types（`ItemKind`）模式整体删除。
面板上保留现有的 10 格快捷栏卡片样式；点击卡片（或某个格子）打开一个全屏思维导图编辑器，
在里面用节点树描述"每个格子放什么、按什么顺序、什么条件下换"、"哪些一定留、哪些见到就丢"。
节点能力不够时，可以用 JS 脚本注册自定义节点。

## 现状与问题

- `LoadoutRule` 构造时把组内物品按 key 字母序排序（`LoadoutRule.java:30`），用户的组内顺序存不下来。
- 快捷栏格子（`HotbarLayout`）只能绑单个 `ItemFilter`，不能绑一个有序组。
- "任意剑 / 增益药水"等只能靠写死的 `ItemKind`，判定逻辑用户改不了。

## 1. 数据模型：规则树

整棵树一个根，根下固定的主干：

| 主干 | 含义 |
|---|---|
| `格子 1` … `格子 9` | 这个快捷栏格子的候选链 |
| `保留` | 匹配的物品不当垃圾丢；可设数量上限 |
| `丢弃` | 匹配的物品见到就丢（快捷栏格子正在用的除外） |

主干下面挂节点，子节点**有序**，顺序 = 优先级。节点类型：

| 节点 | 作用 | 属性 |
|---|---|---|
| **物品** Match | 匹配物品。匹配方式可多选、取并集：物品 ID、物品标签（如 `#minecraft:swords`）、名字包含、药水效果、附魔、脚本过滤器 | 数量、排序方式、启用 |
| **组** Group | 把子节点串成一条链 | 模式：`顺序`（按子节点顺序，前面的有就用前面的）/ `最佳`（所有子节点的候选放一起按排序方式比）；数量上限；启用 |
| **条件** If | 条件成立时才走子节点，可带一个`否则`分支 | 条件：血量 < x、饥饿 < x、背包里有某物品 / 数量 ≥ x、开着某模块、脚本条件；可取反 |
| **脚本** Script | 引用 JS 注册的过滤器 / 评分 / 条件，作为上面三类节点的一个选项出现 | 参数（字符串，传给脚本） |

排序方式沿用现有 `RuleCondition`：自动 / 最佳 / 等级 / 数量 / 耐久 / 槽位，外加"脚本评分"。

### 求值

**格子 N**：按顺序深度优先遍历。`If` 不成立就跳过（有否则分支走否则）；遇到 `Match` 时在背包（0-35，
排除已分给前面格子的槽位）里找匹配的物品，找到就按该节点排序方式选最好的一个，这个格子就定了；
找不到继续下一个节点。`Group(最佳)` 把所有子 Match 的候选合并后按组的排序方式选一个。
格子之间按 1→9 分配，一个背包槽只分给一个格子；格子里现有物品已经匹配同一节点且不比候选差时不动
（沿用现有 `layoutPlan` 的防抖规则）。

**保留**：每个启用的 Match 收集匹配的槽位；有数量时按排序方式取前 N 个（按物品个数累计，跨过上限的
那一组整组留），组的数量上限对组内所有成员合计生效。盔甲规则把身上穿的算进名额（沿用现有逻辑）。

**丢弃**：匹配即丢，优先于保留；被某个格子选中的物品、Scaffold 正在用的方块不丢。

没有命中任何规则的物品，仍然走 InvManager 现有的内置判断（最好的剑 / 盔甲 / 工具、垃圾判定等），
这部分不改。格子主干为空时，该格子沿用现有的 `defaultHotbarSlot` 内置分类。

### 存储

整棵树序列化为 JSON，存在一个隐藏 `StringValue("Loadout Tree")` 里，随模块配置保存和分享。
旧的 `Keep Rules` / `Toss Rules` / `Hotbar Layout` 三个值删除，**不做迁移**（旧模式整体删掉）。

## 2. 编辑器

- 面板上的快捷栏卡片保持现在的样子，显示每个格子当前会放的物品。点卡片打开编辑器，点某个格子打开并
  定位到该格子的主干。
- 编辑器是一个全屏 Screen：左边根节点，主干和子节点向右展开，节点是带图标和一行摘要的卡片，父子之间画曲线。
  - 滚轮缩放，右键或中键拖动平移；节点可折叠。
  - 左键拖节点：上下拖改顺序，拖到另一个节点上挂成它的子节点，拖到主干上移到该主干。
  - 节点右侧 `+` 添加子节点（选类型）；右键节点弹出菜单：编辑、复制、启用/禁用、删除。
  - 选中节点后右侧属性栏编辑属性；物品选择复用现有的搜索选择器（按名字 / ID，任意 ID 可直接输入）。
- 改动立即写入 `StringValue`；提供撤销（Ctrl+Z，至少 50 步）。

## 3. 脚本接口

在现有 Rhino 脚本系统里加一个 `invmanager` 对象：

```js
invmanager.filter("满血药", function (stack, arg) { return stack.name == "splash_potion" && ...; });
invmanager.score("药水优先", function (stack, arg) { return stack.count; });
invmanager.condition("残血", function (ctx, arg) { return ctx.health < 10; });
```

- `stack` 用现有 `ScriptInventoryLib.stack()` 的表结构（name / count / damage / enchants / raw …），
  另加 `effects`（药水效果名列表）和 `tags`。
- `ctx` 提供 health、maxHealth、food、hotbar 和背包物品列表、开启的模块名。
- 注册的名字出现在编辑器的选择列表里；脚本卸载后对应节点显示为"失效"，求值时当作不匹配 / 条件不成立。
- 调用走 `Script.invoke`（限时、出错只报告），每 tick 求值结果缓存，背包签名不变时不重复调用。

## 4. 删除项

- `ItemKind`、`LoadoutRule`、`FilterList`（InvManager 部分）、`HotbarLayout`，以及 `LoadoutComponent`
  里 InvManager 用的名单 / 文件夹 / Types 区块。
- ChestStealer 也在用 `FilterList` 和 `LoadoutComponent` 的 Take / Skip 名单：这次只去掉它的 Types 区块，
  名单本身保留；配置里的 `t:` 条目读取时忽略。
- `GameTest` 里旧 loadout 测试删除，换成规则树求值和编辑器的测试。

## 5. 对外接口保持

ChestStealer 调用的 `ruleKeeps`、`keepAmountReached`、`preferredHotbarSlot`、`ruleIncludesArmor`
语义不变，内部改为查规则树。

## 分期

1. 规则树模型 + 求值 + 接入 InvManager，删除旧模式和 `ItemKind`；面板卡片暂时只读。
2. 思维导图编辑器。
3. 脚本接口。

每期都执行 `compileClientJava jar` 并在 NextGen 实例里验证。
