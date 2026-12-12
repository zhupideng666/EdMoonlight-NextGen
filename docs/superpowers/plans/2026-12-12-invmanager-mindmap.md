# InvManager 思维导图规则编辑器 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 用一棵可编辑的规则树（思维导图编辑器 + JS 节点）替换 InvManager 的 Keep/Toss 名单、合并组、Types 与 HotbarLayout。

**Architecture:** 新包 `module/impl/player/loadout/tree/` 放数据模型（`LoadoutTree` / `TreeNode` / `Matcher` / `TreeCondition`）、求值（`TreeEval`）和脚本注册表（`LoadoutScripts`）。树以 JSON 存在 InvManager 的隐藏 `StringValue("Loadout Tree")`。InvManager 原来调 `keepRules/tossRules/hotbarLayout` 的地方改调 `TreeEval`。面板卡片换成新的 `LoadoutTreeCard`，点击打开全屏 `LoadoutMapScreen`（`LegacyScreen` + `Draw2D`）。脚本侧在 `ScriptApi` 注册 `invmanager` 全局对象。

**Tech Stack:** Java 25, Fabric MC 26.2, Gson（MC 自带），Rhino 1.9.2，项目自带 `Draw2D` / `DropdownStyle` / `RenderUtil`。

## Global Constraints

- 只改 `EdMoonlight nextgen/`；构建：`$env:JAVA_HOME='D:\01-DevTools\Java\jdk-25\jdk-25.0.3+9'; .\gradlew.bat compileClientJava jar --no-daemon`。
- 部署只用 `.\deploy.ps1`，实例运行时禁止覆盖 jar。
- Vulkan 路径禁止直接调用 OpenGL；绘制只用 `Draw2D` / `RenderUtil` / 字体类。
- 旧的 `Keep Rules` / `Toss Rules` / `Hotbar Layout` 值删除，不迁移。
- ChestStealer 的 Take/Skip 名单保留；`ItemFilter.parse("t:…")` 返回 null（条目被忽略）。
- ChestStealer 依赖的 `ruleKeeps` / `keepAmountReached` / `preferredHotbarSlot` / `ruleIncludesArmor(LoadoutRule)` 签名和语义不变。
- 工作区有大量与本任务无关的未提交修改：每次提交只 `git add` 本任务的文件。
- 验证用 gametest：`.\gradlew.bat runClient -Pgametest=loadouttree --no-daemon`，结果在 `run/edtest`。

---

### Task 1: 规则树模型 + JSON

**Files:**
- Create: `src/client/java/wtf/moonlight/module/impl/player/loadout/tree/Matcher.java`
- Create: `.../tree/TreeCondition.java`
- Create: `.../tree/TreeNode.java`
- Create: `.../tree/LoadoutTree.java`
- Create: `.../tree/LoadoutScripts.java`

**Interfaces (Produces):**
- `Matcher(Kind kind, String value)`；`Kind = ID, TAG, NAME, EFFECT, ENCHANT, SCRIPT`；`boolean matches(ItemStack)`；`ItemStack icon()`；`String label()`。
- `TreeCondition(Kind kind, String arg, float value, boolean negate)`；`Kind = HEALTH_BELOW, FOOD_BELOW, HAS_ITEM, MODULE_ON, SCRIPT`；`boolean test()`。
- `TreeNode`：`enum Type {BRANCH, MATCH, GROUP, IF, ELSE}`；字段 `String id, Type type, String title, List<TreeNode> children, List<Matcher> matchers, int amount, RuleCondition sort, String scriptScore, boolean best (GROUP 最佳模式), TreeCondition condition, boolean enabled, boolean collapsed, transient TreeNode parent`；`boolean matches(ItemStack)`（MATCH：任一 matcher；GROUP/BRANCH：任一启用的子孙 MATCH，跳过条件不成立的 IF）；`TreeNode copy()`；`ItemStack icon()`。
- `LoadoutTree`：`TreeNode slot(int)`（0-8），`TreeNode keep()`，`TreeNode toss()`，`List<TreeNode> branches()`，`String toJson()`，`static LoadoutTree fromJson(String)`（坏 JSON → 空树），`TreeNode find(String id)`，`void relink()`（重建 parent）。
- `LoadoutScripts`：`registerFilter/Score/Condition(Object owner, String name, BiPredicate|ToDoubleBiFunction|Predicate)`，`unregisterAll(Object owner)`，`filter(name)`/`score(name)`/`condition(name)` 返回可空，`names(Kind)` 列表，`int revision()`。

- [ ] Step 1：写五个文件（Gson 手写读写 `JsonObject`，未知字段忽略，`id` 用 8 位随机 hex）。
- [ ] Step 2：`compileClientJava` 通过。
- [ ] Step 3：commit `feat(invmanager): loadout rule tree model`。

### Task 2: 求值 TreeEval

**Files:**
- Create: `.../tree/TreeEval.java`

**Interfaces:**
- Consumes：Task 1 全部；`LoadoutScore.score(RuleCondition, ItemStack, int)`。
- Produces：
  - `int[] planHotbar(Inventory inv)`：长度 9，-1 = 无。格子 1→9 依次走链；`settled` 规则沿用 `InvManager.layoutPlan`（格子里已匹配同一节点且不比候选差时不动，用 `double layoutScore(ItemStack)` 回调）。
  - `TreeNode keepQuota(ItemStack)`：保留主干里第一个命中的 MATCH，向上找最近的 `amount>0` 祖先（含自己，止于 BRANCH）；都没有返回 MATCH 本身。
  - `boolean tossMatches(ItemStack)`，`boolean keepMatches(ItemStack)`。
  - `int slotFor(ItemStack)`：第一个链里能到达匹配 MATCH 的格子，-1 无。
  - `boolean assigned(int slot)`：格子主干有启用的子节点。
  - `RuleCondition sortOf(TreeNode)` / `double score(TreeNode, ItemStack, int slot)`（`scriptScore` 非空时走 `LoadoutScripts`，否则 `LoadoutScore`）。
  - 构造 `TreeEval(LoadoutTree tree, ToDoubleFunction<ItemStack> layoutScore)`。

链求值规则：
```
walk(node): 
  if !enabled: skip
  IF: test(cond)? walk children : (下一个兄弟是 ELSE ? walk ELSE.children : skip)
  ELSE: 只由前一个 IF 驱动，单独遇到时跳过
  MATCH: 候选 = 背包 0-35 未被占用且 matches 的槽；有则按 score 取最高，结束
  GROUP: best=false → 依次 walk children，第一个有结果的结束；best=true → 收集所有子孙 MATCH 的候选，按 GROUP 自己的 sort 取最高
```
- [ ] Step 1：写 `TreeEval`。
- [ ] Step 2：编译通过；commit `feat(invmanager): rule tree evaluation`。

### Task 3: 接入 InvManager，删除旧模式

**Files:**
- Modify: `module/impl/player/InvManager.java`（字段 103-110；1191-1213；1331-1337；2458；2801-2807；2864-2898；3068-3360；3467-3478）
- Modify: `module/impl/player/loadout/ItemFilter.java`（去掉 kind 分支）
- Delete: `loadout/ItemKind.java`、`loadout/HotbarLayout.java`
- Modify: `gui/click/dropdown/component/impl/LoadoutComponent.java`（删 Types 区块、INV_MANAGER 全部分支，只剩 ChestStealer 用的名单）
- Modify: `core/test/GameTest.java`（删 5930-5980、8210-8530 的旧 loadout 测试）

步骤：
- [ ] InvManager 新字段：`public final StringValue loadoutTreeValue = new StringValue("Loadout Tree", "", this, () -> false);`，`public LoadoutTree tree()`（文本变化才重新解析），`public TreeEval eval()`。
- [ ] 替换调用：`tossRules.matches` → `eval().tossMatches`；`keepRules.ruleFor(s) == null` → `!eval().keepMatches(s)`；`applyKeepAmounts` 按 `keepQuota` 分组（key = 节点 id，数量/排序取该节点；盔甲判断改成 `quotaIncludesArmor(TreeNode)`：任一 ID matcher 是盔甲或 TAG 为盔甲标签）；`layoutPlan` → `eval().planHotbar(inv)`；`layoutWants` 用 `slotFor` + 同格覆盖检查；`hotbarLayout.isAssigned/slotFor/isEmpty` → `eval().assigned/slotFor`。
- [ ] `defersToSwordLimit`、`ruleKeeps`、`keepAmountReached` 改用 `TreeNode`；`ruleIncludesArmor(LoadoutRule)` 保留给 ChestStealer（删掉 kind 分支）。
- [ ] LoadoutComponent 去掉 INV_MANAGER 分支，`Settings.java` 对 `Kind.INV_MANAGER` 暂时返回只读的 `LoadoutTreeCard`（Task 4 实现，本任务先建一个只画标题的骨架）。
- [ ] 编译通过；commit `refactor(invmanager): drive loadout from rule tree, drop keep/toss/types`。

### Task 4: 面板卡片 LoadoutTreeCard

**Files:**
- Create: `gui/click/dropdown/component/impl/LoadoutTreeCard.java`
- Modify: `gui/click/dropdown/component/Settings.java:43-44`

- [ ] 画法沿用旧卡片：标题 "Loadout" + 状态点；9 个格子（`DropdownStyle.round`），格子里画 `planHotbar` 结果的物品，没有就画该格子链第一个 MATCH 的图标（半透明），未设置的格子画淡色序号；下面两颗胶囊 "保留 N" / "丢弃 N"（N = 主干下节点数）。
- [ ] 左键格子 → `LoadoutMapScreen.open(invManager, "slot:" + i)`；左键胶囊 → `"keep"` / `"toss"`；右键格子清空该格子主干（写回 JSON）。
- [ ] 编译；commit。

### Task 5: 思维导图编辑器

**Files:**
- Create: `gui/loadout/LoadoutMapScreen.java`（输入、相机、绘制主循环）
- Create: `gui/loadout/MapLayout.java`（布局：横向树，节点 132×26，层距 172，叶子行距 34，折叠节点只占一行）
- Create: `gui/loadout/MapInspector.java`（右侧 220px 属性栏）
- Create: `gui/loadout/MapMenu.java`（右键菜单 / `+` 添加菜单）
- Create: `gui/loadout/ItemSearch.java`（物品搜索：名字 / ID / `#tag`，结果网格，点击回调）

行为：
- 相机：`pose.translate(panX, panY); pose.scale(zoom)`，zoom 0.4–2.0 滚轮缩放（以鼠标为中心），右键或中键拖动平移；打开时把聚焦节点居中。
- 节点卡片：圆角底色按类型（MATCH 灰、GROUP 强调色淡、IF 黄、ELSE 橙、BRANCH 强调色）；左侧图标（`TreeNode.icon()`），一行摘要（标题或 matcher 标签，`×数量`，排序方式），禁用时 40% 透明；父子连线用三次贝塞尔折成 12 段 `Draw2D.line`。节点右侧 `+` 圆钮，左侧折叠三角（有子节点时）。
- 拖拽：左键按住节点移动 >4px 开始拖；落点：悬停节点上 1/4 → 插到它前面，下 1/4 → 后面，中间 → 成为它最后一个子节点（目标是 MATCH 时只允许前/后）；BRANCH 不可拖；不能拖进自己的子孙。
- 右键节点菜单：编辑（选中）、添加子节点 ▸（物品/组/条件/否则）、复制、启用/禁用、删除。
- 属性栏：
  - 通用：标题输入、启用开关。
  - MATCH：matcher 列表（每行 类型胶囊 + 值 + ×），"添加物品"打开 `ItemSearch`，"添加规则"循环类型并输入值；数量 `- [n] +`（Shift ×10）；排序方式循环；脚本评分下拉（`LoadoutScripts.names(SCORE)`）。
  - GROUP：模式 顺序/最佳、数量上限、排序方式。
  - IF：条件类型循环、参数输入、数值输入、取反开关。
- 键盘：Ctrl+Z 撤销 / Ctrl+Y 重做（每次修改前存 JSON 快照，上限 50）；Delete 删除选中；Ctrl+D 复制；Esc 先关菜单/搜索，再关界面。
- 每次修改后 `invManager.loadoutTreeValue.setText(tree.toJson())`。
- [ ] 按文件逐个实现，编译；commit `feat(invmanager): mind-map loadout editor`。

### Task 6: 脚本接口

**Files:**
- Create: `script/ScriptLoadoutLib.java`
- Modify: `script/ScriptApi.java:56`（`g.put("invmanager", g, ScriptLoadoutLib.create(s));`）
- Modify: `script/Script.java`（卸载时 `LoadoutScripts.unregisterAll(this)`）
- Modify: `script/ScriptInventoryLib.java`（`stack()` 增加 `effects` 数组、`tags` 数组）

```js
invmanager.filter(name, fn(stack, arg) -> bool)
invmanager.score(name, fn(stack, arg) -> number)
invmanager.condition(name, fn(ctx, arg) -> bool)   // ctx: {health, maxHealth, food, hotbar[], items[], modules[]}
invmanager.names()                                  // 已注册的名字
```
- 调用走 `s.invoke(where, fn, null, args, 5)`（5ms 预算），返回 `Script.FAILED` 视为不匹配 / 0 / false。
- [ ] 实现、编译；commit。

### Task 7: GameTest + 实例验证

**Files:**
- Modify: `core/test/GameTest.java`（新增 `case "loadouttree"`）

测试内容（日志 PASS/FAIL）：
1. JSON 往返：构造含 MATCH/GROUP/IF/ELSE 的树 → `toJson` → `fromJson` → `toJson` 相同。
2. 顺序组：格子 5 = GROUP(顺序)[金苹果, 面包]，背包同时有两者 → plan[4] 指向金苹果槽；移除金苹果后指向面包槽。
3. 最佳组：GROUP(最佳, sort=COUNT)[面包, 牛排]，面包 3 个、牛排 10 个 → 指向牛排。
4. IF：IF(HEALTH_BELOW 100)[治疗药水] + ELSE[速度药水] → 满血时选速度。
5. 保留数量：保留主干 GROUP(amount=16)[圆石, 橡木板] → 超出部分进入 toss。
6. 编辑器：打开 `LoadoutMapScreen`，模拟拖拽把节点 B 拖到 A 前面 → 树顺序改变；Ctrl+Z 恢复。
- [ ] 跑 `runClient -Pgametest=loadouttree`，全部 PASS。
- [ ] `compileClientJava jar`，实例退出后 `.\deploy.ps1`，进游戏检查 `logs\latest.log` 无异常。
- [ ] commit `test(invmanager): loadout tree gametest`。
