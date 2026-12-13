# EdMoonlight NextGen — `wtf.moonlight.script` 模块解析

> 分析对象：`EdMoonlight nextgen/src/client/java/wtf/moonlight/script/`（61 个 Java 文件，14,415 行）
> 加 `src/client/resources/assets/moonlight/scripts/`（API.md 411 行、AI_PROMPT.md 175 行、prelude.js 142 行、13 个示例）
> 加 `src/client/java/wtf/moonlight/mixin/script/`（6 个 Mixin）与 `Client.java` / `HudManager` / 各 HUD 模块的接入点
> 引擎：Mozilla Rhino `1.9.2`（`build.gradle` 里 `embed 'org.mozilla:rhino:1.9.2'`），解释模式，Java 25 / MC 26.2

---

## 1. 一句话定位

这是一个**在客户端进程内跑 JavaScript 的完整宿主**：每个 `.js` 文件一个独立作用域，可以注册真正的 `Module`（进 ClickGUI / ArrayList / 按键绑定 / `.模块名 设置 值`）、注册可拖拽 HUD、注册 `.命令`、监听 32 个客户端事件、给内置模块的模式下拉框塞新模式、给 10 个内置 HUD 换整套皮肤，并且**额外兼容 Raven B4 / XD / bS 的 Java 脚本写法**（`function onPreUpdate() {}` 这种直接抄过来能跑）。

两套 DSL 并存是理解这个模块的第一把钥匙：

| 风格 | 入口 | 模块来源 | 事件注册方式 |
|---|---|---|---|
| 原生（EdMoonlight JS） | `script.module()` / `script.hud()` / `script.on()` | `script.module({name,...})` 显式创建，可多个 | `m.on('tick', fn)` / `m.onTick = fn` / `script.on(...)` |
| Raven 兼容 | 顶层直接写 `function onLoad(){}` 等 | 检测到任意 `onXxx` 全局函数就**自动**建一个同名模块 | 全局函数名即事件名，只在该模块开启时调用 |

判定逻辑就一处：`RavenRuntime.afterChunk()`（`RavenRuntime.java:26-44`）——脚本顶层代码执行完后，扫描 25 个 `onXxx` 名字，命中任一（或脚本已经调用过 `modules.register*`）就 `RavenSupport.module(s)` 建模块并调 `onLoad()`。

---

## 2. 代码地图（按职责分层）

```
wtf.moonlight.script
├─ 宿主骨架
│   ├─ ScriptManager       生命周期总控：目录扫描、加载/卸载/重载、状态读写、注册命令
│   ├─ Script              一个脚本实例：独立 scope、锁、看门狗、模块/HUD/命令/定时器/存储
│   ├─ ScriptModule        extends Module —— 脚本注册的客户端模块
│   ├─ ScriptHud           implements HudItem —— 脚本注册的 HUD 元素
│   ├─ ScriptWatchdog      死循环保护（deadline / killed）
│   ├─ ScriptScheduler     timer.after / timer.every
│   ├─ ScriptListeners     事件名规范化 + 处理函数表
│   └─ ScriptState         scripts-state.json 的读写与 1.8 键码迁移
├─ Rhino 胶水
│   ├─ Js                  ContextFactory、WrapFactory、HostFn、Java↔JS 值转换、颜色解析
│   ├─ Args                宿主函数参数访问器（n/arg/f/d/i/l/b/s/str/fn/obj/java/color）
│   ├─ ScriptPrelude       polyfill（Java 风格集合方法）+ prelude.js（dump/console/timer/task）
│   ├─ ScriptApi           往全局作用域装全部 API（install）
│   ├─ ScriptRegister      script.module / script.hud / script.command 的具体实现
│   └─ 名字映射层：Legacy18 / PacketNames / ScreenNames（1.8 名字 ↔ 26.2 名字）
├─ 功能库（都是 Scriptable 对象，直接挂在全局）
│   ├─ draw (ScriptDrawLib/2/3) + ScriptDraw（2D 状态机：平移缩放/裁剪/模糊遮罩）
│   ├─ render (ScriptRenderLib) / color (ScriptColorLib) / animation (ScriptAnimLib)
│   ├─ client / player / world / inventory / input / packet / combat / entity / packets
│   ├─ modules / hud / gui (ScriptScreens) / ipc (ScriptIpc) / http (ScriptHttp) / json
│   ├─ util (ScriptUtilLib) / storage (ScriptStorage) / Java (ScriptJavaLib)
│   └─ timer / storage / require（ScriptApi 内联实现）
├─ 内置 UI 扩展点
│   ├─ ScriptModes         Slot/Entry：Animations.Block Anim、Scaffold.Counter、ChestStealer 两个动画插槽
│   ├─ ScriptModeCtx       这些模式的 ctx 构造（PoseStack 变换 / 计数文本）
│   ├─ HudStyles           hud.style(target,...)：10 个内置 HUD 整块换皮
│   ├─ HudStyleData        各 target 的 ctx 数据填充
│   ├─ ScriptVanillaHud    原版 HUD 各部分的显隐（按脚本归属，卸载自动恢复）
│   └─ ScriptSettingWatch  模块开关 / 设置变更 → 脚本事件
├─ Raven 兼容层（wtf.moonlight.script.raven）
│   ├─ Raven               53 个嵌套类型：函数库 + 对象类 + 26 个 1.8 包名壳（反编译产物）
│   ├─ RavenJs             Raven 类型 ↔ JS 的反射桥（字段/方法/重载打分/接口 Proxy/构造函数）
│   ├─ RavenRuntime        Raven 事件派发（全局函数名）
│   ├─ RavenSupport        当前脚本、Raven 模块、register* 设置、async、blocking
│   ├─ RavenBridge         B4 的 ScriptBridge 行为 → 用 26.2 API 重写
│   ├─ RavenPackets        26.2 包 → 1.8 包名的双向映射
│   ├─ RavenHooks          原版代码里的 5 个钩子入口
│   └─ RavenReflection / RavenUtil / Defaults
└─ 命令：ScriptMainCommand（.script ...）、ScriptMainCommand.Eval（.js / .eval / .lua）
```

事件/渲染的实际接线在包外：`mixin/script/*`（6 个 Mixin）与 `wtf.moonlight.gui.*`、`module.impl.*` 里的 `HudStyles.` / `ScriptModes.` 调用点。

---

## 3. 启动、加载、卸载

### 3.1 初始化顺序

`Client.init()`（`Client.java:86-119`）中：

```
setupMainDirectory()
AssetDownloads.start()
moduleManager / widgetManager / configManager / commandManager / friendManager / islandManager / dropdownGUI  ← 全部先建
ScriptManager.get().init()        // Client.java:103，整段 try/catch，脚本系统挂了不影响客户端
MusicCore.init(...)
registerEventHandlers()           // 事件总线在这里才开始收事件
```

顺序很关键：脚本 `init()` 时 `ModuleManager` / `CommandManager` 已存在（脚本要往里加模块和命令），但 `EventManager` 还没注册任何 handler——`ScriptManager.init()` 自己 `eventManager.register(new ScriptEvents(this))`（`ScriptManager.java:89`）。

`init()` 做的事（`ScriptManager.java:84-104`）：

1. `scripts/`、`scripts/lib/` mkdirs；
2. `ScriptResources.install(dir)`：把 `API.md`、`AI_PROMPT.md` 每次覆盖写入，13 个 `examples/*.js` **缺了才写**（用户改过的不覆盖），首次运行（`data/.installed` 不存在）额外放一份 `hello.js`；
3. `state.load()` → `scripts/scripts-state.json`；
4. 注册事件、注册 `.script` / `.js` 命令；
5. `discover()` 逐个 `new Script(...)` 放进 map，非 `disabled` 的 `load(s,false)`；
6. `rebuild()` 生成 `active` 数组缓存；日志输出 `[Script] x of y JavaScript script(s) loaded from ...`。

### 3.2 发现规则

`discover()`（`ScriptManager.java:138-158`）：

- `scripts/*.js` → 一个脚本，名字 = 去掉 `.js`；
- `scripts/<目录>/main.js` → 一个脚本，名字 = **目录名**；
- 保留目录不扫：`lib`、`data`、`examples`（`RESERVED`，`ScriptManager.java:23`）；
- 排序用 `Arrays.sort(fs)`，保证加载顺序稳定；
- map 的 key 是 `name.toLowerCase(Locale.ROOT)`，所以**脚本名大小写不敏感**，但也意味着 `Foo.js` 和 `foo.js` 会互相覆盖。

### 3.3 单脚本加载（关键路径）

`Script.load()`（`Script.java:161-199`），整个过程**持脚本锁**（网络线程上的事件分发看不到半初始化的 scope）：

```
lastModified = file.lastModified(); suspended = false
lock.lock()
cx = Js.enter()                       // Rhino Context（解释模式 + 10000 指令回调）
src = preprocess(readAllBytes)        // 去 BOM / #! 注释化 / for (const x of → for (let x of)
RavenSupport.CURRENT.set(this)        // 线程局部：当前脚本
top = createScope(cx)                 // ImporterTopLevel + associateValue(OWNER_KEY) + polyfill + ScriptApi.install + prelude.js
watchdog.arm(10_000)                  // 加载预算 10 秒
cx.evaluateString(top, src, fileName, 1, null)
RavenRuntime.afterChunk(this)         // Raven 风格判定 + onLoad
loaded = true
```

失败路径 `fail()`（`Script.java:242-247`）：记 `loadError`、`cleanup()` 撤销已注册的一切、返回 false；`ScriptManager.load()` 会把首行错误发到聊天栏并写日志。

`createScope()`（`Script.java:131-140`）的顺序是有讲究的：polyfill → `ScriptApi.install` → `prelude.js`。因为 prelude 里的 `console.log` 要调 `print`，`task()` 要调 `script.on('tick')`，所以 API 必须先就位。

加载成功后 `ScriptManager.load()`（`ScriptManager.java:227-251`）继续：

```
state.apply(s)          // 恢复开关/按键/隐藏/设置/HUD 位置
ScriptRegister.moduleCommands(s)   // 给有设置的脚本模块挂 .模块名 命令（ModuleCommand）
rebuild(); s.fire("load"); refreshGui()
```

### 3.4 热重载

三条通道：

1. **自动**：`ScriptEvents.onTick` 每 20 tick（约 1 秒）`if (state.autoReload()) manager.rescan(true)`（`ScriptEvents.java:82-84`）。`rescan` 对每个文件建一个探测 `new Script(...)`；已存在且 `lastModified` 变了、且距文件修改时间已过 300ms（防写到一半）→ `load(s, true)`；删掉的文件 → `unload` + 从 map 移除（`ScriptManager.java:322-354`）。
2. **命令**：`.script reload [名字]`、`.script autoreload on|off`。
3. **脚本自调**：`script.reload()` / `script.unload()` 走 `Minecraft.execute(...)` 排到下一轮主线程（`ScriptApi.java:41-42`），避免在脚本自己的调用栈里卸载自己。

### 3.5 卸载与退出

`Script.unload()`（`Script.java:250-271`）：

```
lock.lock()
if (loaded && !suspended) fire("unload")
Module.quietToggle = true          // 关模块不触发 onDisable 的副作用（不刷日志、不写配置）
for (m : modules) if (m.isEnabled()) m.setEnabled(false)
loaded = false; cleanup()
```

`cleanup()`（`Script.java:273-304`）是**撤销清单**，也是这个模块的"所有权"清单：

```
watchdog.killed = true             // 其他线程上还在跑的 client.async 下一条指令就停
ravenModule = null
ModuleManager.removeModule(每个脚本模块)
CommandManager.cmd.removeAll(commands)
modules/huds/commands/listeners/scheduler.clear()
storage.save()
ScriptVanillaHud.release(this)     // 恢复被这个脚本隐藏的原版 HUD
ScriptModes.release(this)          // 摘掉加在内置模块上的模式与设置
ScriptDraw.release(this)           // 清遮罩 + 图片纹理
ScriptIpc.release(this)            // 清监听 / export
ScriptScreens.release(this)        // 关掉它开的界面
ScriptSettingWatch.release(this)
ScriptApi.release(this)            // 清 require 缓存（按 scope）
```

退出时 `Client`（`Client.java:237`）调 `ScriptManager.shutdownIfLoaded()`：对每个已加载脚本 `state.capture(s)` + `unload()`，最后 `state.save()`（`ScriptManager.java:356-369`）。

---

## 4. 执行模型（Rhino + 锁 + 看门狗）

这是全模块最值得细看的部分，所有"脚本把客户端卡死"的风险都由这一层兜住。

### 4.1 Context 配置

`Js.Factory`（`Js.java:77-117`）：

| 设置 | 值 | 原因 |
|---|---|---|
| `setLanguageVersion` | `VERSION_ES6` | 支持 `let/const`、箭头、模板串、`?.`、`??`、生成器 |
| `setInterpretedMode(true)` | 开 | 只有解释模式才有指令计数（看门狗）；也不为每个脚本生成字节码类 |
| `setInstructionObserverThreshold` | 10000 | 每 10000 条指令回调一次 `observeInstructionCount` |
| `setMaximumInterpreterStackDepth` | 2000 | 无限递归更快炸成 `StackOverflowError`（有专门 catch） |
| `setLocale` | `ENGLISH` | `String.format` / 数字格式与脚本作者预期一致 |
| `setWrapFactory` | `Js.WRAPS` | 见下 |

`Js.Wraps`（`Js.java:49-75`）：`Character → String`；`Long/Float/Short/Byte → double`（JS 只有 double，避免 `1L` 在脚本里变成对象）；`Raven.*` 类型 → `RavenJs.Obj`（字段直读写 + 方法重载自动选择）。

### 4.2 时间预算

`Script` 里的三个常量（`Script.java:28-30`）：

```java
LOAD_BUDGET  = 10_000;  // 加载（顶层代码）
FRAME_BUDGET =  2_000;  // 事件 / HUD / 模式回调（每帧路径，超时即挂起）
CALL_BUDGET  =  5_000;  // 其它 invoke（含定时器、gui 回调）
```

`guarded()`（`Script.java:331-385`）统一收口：**加锁 → 深度计数 → 最外层 arm 预算 → 设 ThreadLocal → 进 Context → 跑 body**；异常分三类处理：

- `ScriptWatchdog.Timeout`：最外层 → `suspend(...)`（挂起、关模块、聊天栏提示 `.script reload 名字`），嵌套层 → 继续往上抛，共用最外层预算；
- `RhinoException`：`report()`（带 `文件#行号` + 脚本栈），返回 `FAILED` 哨兵值（和 JS 的 `null` / `undefined` 区分开）；
- `StackOverflowError` / 其它 `Throwable`：`report()` 后返回 `FAILED`。

`blocking()`（`Script.java:429-457`）是给阻塞操作开的口子：`client.sleep(ms)`、Raven `Request.fetch()` 会把**锁和看门狗都放开**，做完再拿回来重新计时，所以 HTTP 请求不会把整个客户端的事件分发堵死。

### 4.3 死循环保护

`ScriptWatchdog`（`ScriptWatchdog.java`）只有两个 volatile 字段：`deadline`、`killed`。`observeInstructionCount` 每 10000 条指令 `check()` 一次，超时抛 `Timeout`。

`Timeout extends Error`，构造用 `super(message, null, false, false)`——**没有栈、没有抑制**，并且是 `Error` 而不是 `Exception`，Rhino 不会把它交给脚本的 `try/catch`。所以 `while(true){}` 一定死，`try { while(true){} } catch(e){}` 也一样死（`test-scripts/selftest_loop.js` 与 `GameTest` 的 `js-loop-check` 步骤就在验证这点）。

### 4.4 线程与锁规则

`Script.acquire()`（`Script.java:313-325`）：

| 调用方 | 行为 |
|---|---|
| 已持锁（递归） | 直接重入 |
| Minecraft 主线程 | `lock.lock()` 无限等 |
| `client.async` 的线程（`Script.ASYNC` 标记） | 无限等（它自己不会被主线程等） |
| 其它线程（**网络线程**） | `tryLock(50ms)`，拿不到就**跳过这次调用** |

这条 50ms 规则决定了：`packetReceive` / `chat` 事件在主线程正忙跑脚本时**可能被静默跳过**；`Script.dispatch()` 在 `acquire()` 失败时返回 `true`（= 不取消），也就是"这次网络包照常处理"。属于有意的取舍，但脚本侧没有感知（没有丢弃计数）。

`Js.Factory.doTopCall`（`Js.java:107-116`）补了另一个口子：当 Java 侧（不是脚本）直接调用 JS 函数——例如脚本把函数包成 `Runnable` / `Comparator` 传给 Java——Rhino 会走 `doTopCall`，这里按 scope 找回所属 `Script`，补上锁和看门狗，出错只报告不抛。

### 4.5 `client.async`

`RavenSupport.async()`（`RavenSupport.java:176-196`）用 **daemon `newCachedThreadPool`**，线程名 `EdMoonlight-JS-Async`，线程上设 `Script.ASYNC`，执行前检查 `dog.killed`（脚本已卸载就不再跑），异常走 `report`。

---

## 5. 事件系统

### 5.1 事件清单

`ScriptListeners.EVENTS`（`ScriptListeners.java:14-20`）共 32 个：

```
tick update preMotion postMotion move moveInput strafe jump attack
packetSend packetReceive chat sendMessage key mouse
render2D render3D shader2D nameTag worldChange teleport screen
enable disable load unload
moduleToggle settingChange message death respawn damage
```

别名：`render → render2D`、`world → worldChange`、`motion → preMotion`（`ScriptListeners.java:30-32`），名字大小写不敏感；未知事件名直接抛错并列出全部合法事件。

### 5.2 两条注册路径与派发顺序

- 脚本级：`script.on('tick', fn)`，`this` = 全局作用域；
- 模块级：`m.on('tick', fn)` 或 `m.onTick = fn`（`ScriptRegister.copyHandlers` 把选项对象里所有 `on*` / `draw` 函数抄到句柄上），`this` = 模块句柄，**只在模块开启时**调用。

`Script.dispatch()`（`Script.java:523-544`）：脚本级监听先跑，然后遍历**当前开启的模块**跑 `fireModule`；任一处理函数返回 `false` → 整个事件被取消；同时支持 `e.setCancelled(true)`。

一个性能设计：`ScriptEvents.fire()`（`ScriptEvents.java:45-64`）先 `s.listens(name)` 预判，**没人监听就不构造参数对象**（`Supplier<Object[]>` 懒创建）；`Script.listeners` 用 `CopyOnWriteArrayList`，网络线程读、主线程写不互斥。

### 5.3 事件源

| 事件 | 来源 | 线程 |
|---|---|---|
| `tick` / `moduleToggle` / `settingChange` / `damage` / `death` / `respawn` / `screen` | `ScriptEvents.onTick`（EventManager `TickEvent`） | 主 |
| `update` `preMotion` `postMotion` `move` `moveInput` `strafe` `jump` `attack` `teleport` `nameTag` `worldChange` `sendMessage` `key` | 对应的 EventManager 事件 | 主 |
| `packetSend` / `packetReceive` / `chat` | `PacketEvent` | **网络** |
| `render2D` / `render3D` / `shader2D` | Render2D / Render3D / Shader2D | 渲染 |
| `mouse` | `onRender2D` 里对 `Mouse.isButtonDown(0..2)` 做边沿检测（没开界面时） | 主 |
| `message` | 别的脚本 `ipc.emit` | 主 |
| Raven `onChat` / `onMouse` / `onPostPlayerInput` / `onWorldJoin` / `onAntiCheatFlag` | `RavenHooks` ← 6 个 Mixin / `Check.flag` | 主 |

几个"推导"出来的事件值得记：

- `damage(扣血量, 当前血量)`：`ScriptEvents.lifeEvents()`（`:122-144`）每 tick 比较 `mc.player.getHealth()`，**只在服务器同步后掉血**才发；`death` / `respawn` 用 `isDeadOrDying()` 的边沿；进入世界前 `lastHealth = -1` 复位。
- `screen(新类名, 旧类名)`：用 `ScreenNames.name(screen)` 把 26.2 的 `AbstractContainerScreen` 之类映射回 1.8 的 `GuiInventory` 一类名字，兼容老脚本。
- `moduleToggle(name, enabled, module)`：`Module.setEnabled()` 末尾调 `ScriptSettingWatch.moduleToggled()`（`Module.java:118`），再 `Minecraft.execute(...)` 排到**下一轮主循环**发出——避免在别的模块 `onEnable` 中间重入脚本、造成开关递归。
- `settingChange(模块, 设置, 新, 旧)`：`Value` 子类没有统一 setter，所以**每 tick 对全部模块 × 全部设置做快照对比**（`ScriptSettingWatch.tick()`，`:108-163`），只在有脚本监听时才做；`s.onChange()` / `modules.onSetting()` 则是单点 watch。
- `shader2D('blur'|'shadow')`：PostProcessing 阶段，先 `ScriptDraw.drawMasks(...)` 把本帧 `draw.panel/blur/shadow` 记下的遮罩画进模板，再给脚本自己画。

### 5.4 渲染与 HUD 的坐标纪律

`ScriptEvents.onRender2D`（`:304-361`）顺序：`ScriptDraw.beginFrame` → 每脚本 `scheduler.run()` → 鼠标边沿 → **F3 调试屏打开就整体 return**（脚本 HUD 与 `render2D` 都不画）→ `ScriptModes.drawCounter` → 每个 `ScriptHud` 用 `beginLocal(x,y,scale)` 包住 draw 回调 → Raven `onRenderTick` → 每脚本 `render2D`。

`ScriptDraw`（`ScriptDraw.java`）维护"局部 → 屏幕"的仿射：`screen = (ox, oy) + local * scale`。这个映射只为了两件事：**裁剪矩形**和**模糊/阴影遮罩**能在屏幕坐标里重画（`scissor()` `:143-156`、`mask()/drawMasks()` `:158-176`）。`endLocal()`（`:90-105`）会补齐脚本忘掉的 `pop()` 和 `endScissor()`，并把颜色/纹理状态复位——这是防止一个写坏的脚本污染整帧渲染状态的关键。

---

## 6. 注册面（脚本能碰到的 API）

`ScriptApi.install()`（`ScriptApi.java:22-117`）一次性往全局塞了这些对象：

| 名字 | 实现 | 关键点 |
|---|---|---|
| `script` | 内联 | `module/hud/command/on/off/info/log/error/reload/unload/name/dir/events` |
| `print` `format` `dump` `console` `printf` | `ScriptLog` + prelude | 聊天栏输出 40 行/秒限频，其余进日志 |
| `draw` | `ScriptDrawLib` + `ScriptDrawLib2` + `ScriptDrawLib3` | 矩形/圆角/渐变/圆环/文字/物品/头像/3D 实体/图片/变换/裁剪/面板 |
| `render` | `ScriptRenderLib` | 3D box/block/entity/line/tracer/project/lerpPos/camera |
| `color` | `ScriptColorLib` | 主题色、rainbow、astolfo、mix/fade、health、unpack |
| `client` | `ScriptClientLib` | print/chat/notify/发包/收包/fps/latency/schedule/timer/sound/clipboard |
| `player` `world` `inventory` `input` `packet` | 各自 Lib | 位置/旋转/血量/方块/实体/容器/按键/包字段反射读写 |
| `combat` | `ScriptCombatLib` | `rotationTo/limit/smooth/gcd/rotate/targets/target/attack/cooldown/canCrit/predict` |
| `entity` `packets` | `ScriptModernLib` | 26.2 实体信息；按 26.2 协议**构造**包（`swing/useItem/useItemOn/slot/attack/action/command/pos/rot/...`） |
| `gui` | `ScriptScreens` | 自己的 Screen + input/slider/toggle/button 控件 |
| `ipc` | `ScriptIpc` | 共享存储 + channel + `export/call`（跨脚本 JSON 拷贝） |
| `modules` `hud` | `ScriptModulesLib` | 开关/设置/按键/标签/`onToggle`/`onSetting`；`hud.list/show/hide/move/bounds/get/set/vanilla` |
| `timer` `storage` `util` `json` `http` | `ScriptApi` + `ScriptStorage` + `ScriptUtilLib` + `ScriptJson` + `ScriptHttp` | — |
| `Java` | `ScriptJavaLib` | `type/new/from/to/array/get/set/call/fields/methods/proxy/instanceof/className` |
| `mc` | `Js.of(Minecraft.getInstance())` | 官方名 `mc.player` / `mc.level` |
| `require` | `ScriptApi.require` | 脚本目录优先 → `scripts/lib` → `name/index.js`；按 scope 缓存；循环 require 返回未完成 exports（Node 语义） |
| `animation` `animations` `scaffold` `chest` | `ScriptAnimLib` / `ScriptModes` | 内置插槽，见 §8 |

### 6.1 设置 DSL

`script.module()` / `script.hud()` 返回的句柄上各有 7 个设置函数，实现在 `ScriptValues.install()`（`ScriptValues.java:624`）：`slider / bool / mode / text / color / multi / range`，位置参数或选项对象两种写法等价。返回的设置句柄：`get() set() visible(fn) onChange(fn) name raw`，`mode` 额外 `is()`，`multi` 额外 `has()`。

关键点：设置**不是**脚本私有的数据结构，而是直接 `Module.getValues()` 里的真 `Value` 子类——所以它们自动出现在 ClickGUI / HUD 编辑器里，自动被 `.模块名 设置名 值` 修改，自动写进 `scripts-state.json`（`ScriptState.values()` / `readValues()`）。

### 6.2 Rhino 方言的限制（写脚本时最容易踩）

`API.md` 第一屏就列了：不支持 `class`、`async/await`、调用处展开 `f(...args)`、剩余参数 `(...rest)`、对象剩余解构 `{a,...rest}`；`for (const x of ...)` 由 `Script.preprocess()` 改写成 `let`（正则 `(\\bfor\\s*\\(\\s*)const\\s+` → `$1let `，`Script.java:158`）。

配套的补救是 prelude 与 polyfill：

- polyfill（`ScriptPrelude.POLYFILL`）：给 `Array.prototype` 加 `size/get/isEmpty/contains`，给 `String.prototype` 加 `equals/equalsIgnoreCase/contains/isEmpty`——为的是让 Raven 那些 Java 写法的脚本 `list.size()`、`s.equals("x")` 直接可用，且不可枚举（不会污染 `for...in`）。
- prelude（`prelude.js`）：`dump`（4 层展开、40 项截断、循环引用 `<cycle>`）、`printf`、`console`、`setTimeout/setInterval/clearTimeout`、以及 `task(function*(){ yield sleep(n); yield waitUntil(fn); })` 的协程式写法（`:116-142`，靠 `script.on('tick', __taskPump)` 驱动）。

---

## 7. 模块 / HUD 集成

### 7.1 为什么 `ScriptModule` 不注册 EventManager

`ScriptModule`（`ScriptModule.java:11-45`）注释写明：同一个 `ScriptModule` 类的多个实例在 EventManager 里会**互相覆盖**（事件总线按类索引），所以脚本模块的事件不走总线，而是 `ScriptManager` / `Script.dispatch` 按实例分发。`onEnable/onDisable` 里做两件事：`script.fireModule(this,"enable"/"disable")` + `RavenRuntime.moduleToggled(...)`（Raven 风格脚本的 `onEnable/onDisable`）。

`RavenSupport.module()` 创建的是"脚本名即模块名"的 `ScriptModule`，若同名模块已存在会明确报错（`a module named 'x' already exists (rename the script file)`）。

### 7.2 `ScriptHud` 作为一等 HUD 元素

`ScriptHud implements HudItem`（`ScriptHud.java`）：

- `id() = "script:<脚本名>/<HUD 名>"`，所以 HUD 编辑器、`hud.list()`、`hud.move()` 都用同一套 id；
- `visible()`：绑定了模块 → 模块开启状态；否则看自己的 `shown`——也就是**HUD 编辑器里开关一个绑定 HUD = 开关那个模块**；
- 位置 `x/y` 存的是**屏幕比例 0..1**（`place()` 再夹进屏内），注册时的换算在 `ScriptRegister.frac()`（`:146-153`）：`0..1` = 比例，`>1` = 像素，负数 = 从右/下边算；
- `width()/height()` 每帧从 JS 句柄读，所以脚本在 `draw` 里改 `this.width` 能让编辑器框跟着变；
- `scale` 是内置 `SliderValue("Scale",1,0.5,3,0.05)`。

### 7.3 状态持久化（`ScriptState`）

`scripts-state.json` 结构：

```json
{
  "autoReload": true,
  "disabled": ["名字", ...],
  "scripts": {
    "<脚本名>": {
      "keys": "glfw",
      "modules": { "<模块名>": { "enabled": true, "key": 82, "hidden": false, "values": {...} } },
      "huds":    { "<HUD 名>": { "x": 0.1, "y": 0.3, "shown": true, "values": {...} } },
      "modeValues": { "<模块名>/<模式名>": {...} }
    }
  }
}
```

- `capture()` 卸载前 / 每 600 tick（30 秒）写一次；`apply()` 加载后回填；`dirty` 标记由 HUD 拖动触发；
- `values()` 跳过 `LabelValue`，`KeyValue` 存 int，`RangeValue` 存 `{Low,High}`，其余交给 `HudManager.writeValue/readValue`；
- **1.8 键码迁移**：没有 `"keys":"glfw"` 标记的旧记录按 LWJGL2 键码解释，`key()` 走 `Legacy18.toGlfw()` 转一次（`ScriptState.java:116-119,152-154`）。

---

## 8. 扩展点：样式 / 模式 / 原版 HUD

这三块是"脚本能改客户端本身外观与手感"的地方，机制都是同一个 `ScriptModes.Slot`。

### 8.1 `ScriptModes.Slot` / `Entry` 机制

一个 `Slot` = `(Module, ListValue, 原始模式数组)`（`ScriptModes.java:35-57`）。注册一个脚本模式：

1. 拒绝与内置模式重名、拒绝被别的脚本占用同名；
2. 建 `Entry`（脚本 + 名字 + 回调 + 句柄），`ScriptValues.install` 把设置函数装到句柄上，**设置直接追加到模块的 `values` 列表**；
3. 用 `visible` 包装：`() -> slot.list.is(name) && (原 visible)`——只有选中这个模式时设置才显示；
4. `slot.sync()`：`base + 脚本模式名` 重建 `ListValue.setModes`，然后 `ScriptManager.refreshGui()` 让下拉框立刻更新；
5. 设置的真实值由 `ScriptState.applyMode()`（`scripts-state.json` 的 `modeValues.<模块>/<模式>`）回读。

卸载时 `ScriptModes.release()` 把模式与设置一起摘掉；**当前选中的模式名会留在 ListValue 里**，脚本重新加载后同名模式自动回到被选状态。

### 8.2 四个插槽

| API | 目标 | 调用点 | ctx |
|---|---|---|---|
| `animations.block(name, fn)` | `Animations.type`（Visual） | `ScriptModes.blockAnim(...)`（`:189-217`），第一人称防砍 `default` 分支 | `swing swingSin swingSq equip time partialTicks item` + `transform/block/vanilla/translate/rotate/scale` |
| `scaffold.counter(name, fn)` | `Scaffold.counter`（Movement） | `ScriptEvents.onRender2D` → `drawCounter`（`:300-330`） | `blocks stack slot item anim enabled cx cy width height partialTicks` |
| `chest.view(name, fn)` | `ChestStealer.viewAnimation` | `ChestStealer.java:628` → `chestView`（`:225-257`） | `value alpha opening t lidX lidY time`，返回 `{value,alpha,scale,x,y}` 或数组 |
| `chest.click(name, fn)` | `ChestStealer.clickEffect` | `ChestStealer.java:799` → `chestClick`（`:260-288`） | `slot x y size progress elapsed alpha item` |

`animations.block` 的实现细节值得单独提：脚本的变换直接作用在 26.2 的 `PoseStack` 上，调用前 `pose.last().copy()` 存档；脚本返回 `FAILED`（报错/超时）就 `pose.last().set(before)` 回滚，让调用方退回 NightX / 原版画法——**脚本崩了不会把第一人称手部渲染搞坏**。

`BlockAnimHost` 是给脚本 ctx 的"原版摆放"抽象（`transformFirstPersonItem` = 1.8 的 `ItemRenderer.transformFirstPersonItem`，`doBlockTransformations` = 1.8 的防砍姿势），这样抄 1.8 的防砍动画代码时写法几乎不变。

### 8.3 `hud.style(target, name, fn)`

`HudStyles.TARGETS`（`HudStyles.java:19-30`）10 个 target，用 `模块类 + ListValue 字段名` 描述：

| target | 模块 | 字段 |
|---|---|---|
| `island` | `IslandHud` | `style` |
| `arraylist` | `ArrayListMod` | `renderMod` |
| `notifications` | `NotificationHud` | `mode` |
| `keybind` | `KeyBindHud` | `mode` |
| `playerlist` | `PlayerListHud` | `style` |
| `targethud` | `TargetHUD` | `targetHudMode` |
| `potion` | `PotionHud` | `mode` |
| `armor` | `ArmorHud` | `style` |
| `progressbar` | `ProgressBarHud` | `style` |
| `scoreboard` | `ScoreboardMod` | `style` |

（以上 10 个字段已逐个核对存在且为 `public final ListValue`。字段名是**反射字符串**，重命名不会编译报错，只会运行时 `hud 'x' has no style setting`。）

两种绘制入口：

- `active(target)`：告诉内置 HUD "别画了"——内置绘制、模糊/阴影遮罩、Tab 列表让位全跳过（例如 `ArrayListMod.java:183,193`、`IslandHud.java:34,44`、`NotificationManager.java:108`）。
- `draw(target, builder)`：屏幕坐标（`ScriptDraw.beginLocal(0,0,1)`），builder 往 ctx 里填数据；
- `drawWidget(target, w, builder)`：Widget 类 HUD，局部坐标，`beginLocalTracked(renderX, renderY, scale)`，画完把 `ctx.width/height` 回写给 `w`，编辑器框跟着变。

ctx 公共字段：`screenWidth screenHeight time editing`（`HudStyles.common()`）；各 target 的数据在 `HudStyleData`（`island/arraylist/notifications/keybind/playerlist/targethud/potion/armor/progressbar/scoreboard`）。

### 8.4 `hud.vanilla(part, false)`

`ScriptVanillaHud` 12 个部分：`crosshair hotbar stats exp bossbar itemName title actionbar scoreboard chat tablist vignette`（`health/armor/food/air` 归一到 `stats`）。

实现是 `hiddenBy[part] = 当前脚本` 的**归属数组** + 6 个 Mixin 在渲染 HEAD 处 `ci.cancel()`（`ScriptHudMixin` 11 个注入点、`ScriptExpBarMixin` 管经验条）。好处是：脚本卸载时 `release(this)` 只恢复**自己关掉的**部分，多个脚本关同一部分互不干扰（后关的记名）。

---

## 9. Raven 兼容层（这个模块的第二张脸）

目标是让 Raven B4 / XD / bS 的脚本"基本原样搬运"。它拆成 7 个文件，职责很清楚：

### 9.1 `RavenRuntime` —— 事件语义

- `EVENTS` 25 个：`onLoad onEnable onDisable onPreUpdate onPostUpdate onPreMotion onPostMotion onPrePlayerInput onPostPlayerInput onPlayerMove onPacketSent onPacketReceived onChat onKeyPress onMouse onRenderTick onRenderWorld onWorldJoin onDisconnect onGuiUpdate onAttackEntity onAntiCheatFlag getRotations onSwing onTick`（`RavenRuntime.java:13-17`）。
- 只在该脚本的 `ravenModule` 开着时派发（`onLoad` 例外，加载时一次）。
- 参数是可变对象时**回写**：`onPreMotion(state)` 改 `state.x/y/z/yaw/pitch/onGround/isSprinting/isSneaking` 后，`ScriptEvents.onMotion` 把值塞回 `MotionEvent`；`onPrePlayerInput(input)` 改 `forward/strafe/jump/sneak` 后塞回 `MoveInputEvent`；`onPlayerMove(motion)` 同理（`ScriptEvents.java:160-212`）。
- `getRotations()`：第一个返回 `[yaw,pitch]`（或 `{yaw,pitch}`）的脚本生效，本 tick 走 `RotationUtil.setRotation(..., SILENT/OFF, 1)`；`client.enableMovementFix()` 置 `movementFix`，转成 `MovementCorrection.SILENT`（`ScriptEvents.onUpdate`，`:147-158`）。
- 取消语义：返回 `false` → 事件取消（`onPacketSent/Received`、`onChat`、`onMouse`、`onKeyPress`、`onAttackEntity`）。

### 9.2 `RavenJs` —— 反射桥（约 690 行，最技术上的一块）

- `isRavenType`：沿 `getEnclosingClass()` 判断是否 `Raven` 的嵌套类；
- `Obj`（`ScriptableObject + Wrapper`）：`get/put` 直接把 `public` 字段映射到 JS 属性（`final` 字段写入报 `read-only`），方法名映射成 `HostFn`；`equivalentValues` 让"同一个原版对象的两个包装"相等（`entity === entity` 这种写法能成立）；
- 重载选择：`score(v, type)` 给每个候选参数打分（int 系列 0、double/float 1、接口 2、数组 3、Map 4 ...，`NO=1000` 表示不可转换），取总分最低；没有匹配时若有 `fallback`（同名 EdMoonlight 函数）就退给它——这就是"Raven 的函数优先，参数对不上时用 EdMoonlight 的实现"（`RavenJs.library`，`:564-592`）；
- `toJs / toJava`：数组/集合 → JS 数组，Map → JS 对象，枚举 → 名字，Raven 类型 → `Obj`；`{x,y,z}` 对象可直接喂给要 `Vec3` 的参数（`table()`，`:402-441`）；
- `proxy(fn, iface)`：JS 函数 → 任意接口（`Runnable`、`Comparator`...），调用走 `script.guarded(...)` 带锁和看门狗；
- `install(scope)`：`Raven` 的 53 个嵌套类按首字母大小写分派——小写当**函数库**合并进已有同名对象，大写当**构造函数/对象类**挂成全局。

### 9.3 `Raven` / `RavenBridge` / `RavenPackets`

- `Raven.java`（2123 行，53 个嵌套类型）是**反编译产物**：方法按字母排序、`protected_of`、`access$200` 这类名字保留着。内容是 Raven 的 API 面：`client`（97 个方法）、`render`（3D/2D/世界坐标投影/模糊 bloom）、`world`、`inventory`、`modules`、`keybinds`、`gl`（GL 状态机）、`config`、`bridge`、`util` + 对象类 `Vec3 Entity ItemStack Block TileEntity NetworkPlayer PlayerState MovementInput Message Json Request Response Image Simulation` + 26 个 1.8 包壳 `C01 C02 C03 C07 C08 C09 C0A C0B C0D C0E C0F C10 C13 C16` / `S02 S06 S08 S09 S12 S23 S25 S27 S29 S2A S3E S45`。
- `RavenBridge.java`（584 行）= OpenB4 `ScriptBridge` 的行为，用 26.2 API 重写：模块查找（忽略大小写和空格）、滑块/按钮/按键读写、KillAura/BackTrack 目标、`canPlaceBlock`、`raycastEntity/Block`、方向 `direction8`、`getSidebarLines`、`getRotationsTo*`（都过 `RotationUtil.applyGCDFix`，模拟真鼠标取整）、`prepareBlur/applyBlur`、`prepareBloom/applyBloom`。
- `RavenPackets.java`：26.2 包 ↔ 1.8 包名的双向表（`ServerboundSwingPacket → C0APacketAnimation` 等），未识别的包降级成 `CPacket/SPacket` 基类并保留 `name`。
- 已知空实现（搬 B4 脚本时会静默不生效）：`getLagRangeTarget()`、`getAimAssistTarget()`、`getWhitelistedBedPos()` 返回 `null`；`getUID()` 返回 `0`；`getMode()` 返回 `""`（`RavenBridge.java:236-308`）。

### 9.4 `Legacy18` / `ScreenNames` / `PacketNames` —— 名字与原版数据映射

- `Legacy18`：GLFW ↔ 1.8 LWJGL 键码互转、1.8 药水 id ↔ `Holder<MobEffect>`、1.8 方块/物品 id、`Component` → `§` 文本、1.8 包名、1.8 附魔名、`chatComponent/chatType`、`sound(name)`。
- `ScreenNames`：26.2 `Screen` → 1.8 `GuiXxx` 名（给 `screen` 事件和 `client.getScreen()`）。
- `PacketNames`：26.2 包 → 可读名 + 前缀匹配（`is(p,'C03')` 也匹配 C04/C05/C06），`class('C0APacketAnimation')` 反查类。

### 9.5 `RavenHooks` + Mixin

| Hook | Mixin | 作用 |
|---|---|---|
| `chat(Component, overlay)` | `ScriptChatMixin`（`ChatComponent.addMessage` HEAD） | `onChat`；`SYSTEM_CLIENT` 来源不拦 |
| `mouse(button, state, wheel)` | `ScriptHooksMixin`（`MouseHandler.onButton` / `onScroll`） | `onMouse`；滚轮 = `button -1`；`action==2`（释放）不拦 |
| `postPlayerInput()` | `ScriptInputMixin`（`KeyboardInput.tick` TAIL，priority 1100） | `onPostPlayerInput` |
| `entityJoined(Entity)` | `ScriptLevelMixin`（`ClientLevel.addEntity` TAIL） | `onWorldJoin`；玩家自己进世界时清 `Raven.Entity` 缓存 |
| `antiCheatFlag(check, player)` | 无 Mixin，`Check.flag` 直接调 | `onAntiCheatFlag` |

---

## 10. 数据文件与运行时目录

```
<gameDir>/scripts/
├─ API.md                 // 每次启动覆盖（文档随版本走）
├─ AI_PROMPT.md           // 同上；.script prompt / ClickGUI Scripts 标题栏按钮复制到剪贴板
├─ hello.js               // 仅首次（data/.installed 不存在时）放一份
├─ *.js / <dir>/main.js   // 脚本
├─ examples/*.js          // 13 个示例，缺了才写
├─ lib/*.js               // require 的公共模块
├─ data/
│   ├─ .installed
│   ├─ <脚本名>.json      // storage.get/set：脏标记 + 30 秒防抖落盘（每 100 tick 检查），卸载/退出立即 save
│   └─ script_config.txt  // Raven config.get/set，跨脚本共享，1MB 上限
└─ scripts-state.json     // 模块/HUD 状态、disabled 列表、autoReload、模式设置
```

内存态：`ipc` 共享表（重启清空）、`require` 缓存（按 scope，卸载清）、`Raven.Entity.cacheMap`（每 800 tick 或玩家进世界时 prune）、`RavenJs.METHODS/FIELDS`（按 Class 永久缓存）、`ScriptImages` 纹理（卸载时释放）。

---

## 11. 测试与可观测性

- **游戏内自测**：`GameTest.scriptsTest()`（`GameTest.java:8976-9096`）是一套完整烟测：
  1. `test-scripts/` → `scripts/` 复制并 `reloadAllScripts()`，逐脚本打印 `loaded/error`；
  2. 造僵尸 + `damage @s`，等 `selftest.done`；
  3. 读 `selftest.results`（`test-scripts/selftest.js` 里 30 个断言：ES6 语法、生成器、`format/dump/polyfill/json/storage/color/util/Java/proxy/require/tryCatch`、设置 DSL、`modules.onToggle`、`onEnable` 的 `this`、ipc export/call/shared/echo、`gui.screen` + 控件、HUD 绘制、`combat.targets/rotationTo/limit`、`packets.name`、`timer`、`task`、`hud.vanilla`）；
  4. Raven：开 `selftest_raven`，`tellraw` + 造实体，读 `raven.updates/slider/button/motion/render/chat/join/postInput/place/keyCode` 与 `ravenGroups()`；
  5. 死循环：开 `JsLoopTest`（对应 `selftest_loop.js`）后检查 `entered/caught/suspended/moduleOn/stall`；
  6. 全量示例：13 个 example 全拷进去、全开模块跑 2 秒，逐个报 `PASS/FAIL + modules/huds/lastError`；
  7. 清理临时脚本并 `reloadAllScripts()`。
- **Java 侧测试钩子**：`ScriptManager.sharedValue(key)`（读 `ipc` 共享值）、`ScriptManager.consoleEval(code)`（`.js` 控制台求值，返回 `dump` 后的字符串）。
- **可观测性**：`.script list/info`、`Script.getLastError()`、日志 `[Script] name (where): message`（带 `文件#行号` + 脚本调用栈）、错误限频（同一条错误 5 秒一次日志 / 3 秒一次聊天栏）。

---

## 12. 风险清单与改进建议

按"会不会咬人"排序：

1. **网络线程事件被静默丢弃**（`Script.acquire()` 50ms + `dispatch` 返回 `true`）。`packetReceive`/`chat` 在主线程长任务期间会漏事件，脚本无法察觉。建议：给 `Script` 加 `droppedEvents` 计数并在 `.script info` 暴露。
2. **`settingChange` 的 O(模块×设置) 每 tick 快照**（`ScriptSettingWatch.tick()`）。只要有一个脚本监听，就要对全部 `Value` 做 `snapshot()`（`multi` 建 List、`range` 建 List、`color` 取 RGB），每 tick 一次分配。建议：在 `Value` 上加脏标记，或改成写时通知。
3. **`client.async` 用无界 `newCachedThreadPool`**（`RavenSupport.java:169`）。脚本 `for(...) client.async(...)` 能瞬间开出上千线程。建议：定长池 + 队列上限。
4. **反射耦合点没有编译期保护**：`HudStyles.TARGETS` 的 10 个字段名、`RavenBridge.getBedAuraProgress` 的私有字段 `breakProgress`、`HudStyles.slot()` 的 `getModule(Class)`。字段一改名就静默失效（`has no style setting` 只在注册时报）。建议：加一个 gametest 步骤逐个 target `hud.style` 冒烟。
5. **`Raven.java` 是反编译产物**（`protected_*`、`access$N`、字母序方法），维护成本高；`RavenBridge` 里 5 个 B4 API 是空实现。建议：要么补齐（`getLagRangeTarget` → BackTrack/LagRange 模块），要么在 `API.md` 明确标注"不支持"。
6. **`rescan` 每秒为每个文件 `new Script(...)` 探测**（`ScriptManager.java:325-342`）。几十个脚本时是每秒几十个短命对象 + `listFiles`。可接受，但可改为只 `File.lastModified()` 比对。
7. **`util.readFile/writeFile/exists/listFiles` 接受绝对路径与 `..`**（`ScriptUtilLib.java:55-58`）。设计上就是"信任脚本"（`API.md` 明说"脚本有完整的 Java / 文件访问权限"），但如果将来做脚本市场/一键安装，这里必须加根目录约束。
8. **无编译期校验入口**。错语法只能"加载失败 + 聊天栏一行"。`cx.compileString(...)` 可以先只编译不执行，给 `.script check <名字>` 用，几行就能加。
9. **F3 调试屏打开时脚本 HUD 与 `render2D` 整体不画**（`ScriptEvents.java:328-330` 提前 `return`），但 `scheduler` 已经跑过、`mouse` 边沿已经检测过。行为本身合理，但文档没写，容易让人误判"脚本死了"。
10. **死代码**：`ScriptLog.Stream`（"脚本的 io.write / STDOUT"）在全仓库没有任何调用点，`print` 也不经过它——早期把 `System.out` 重定向给脚本的遗留。可以删，或补上 `console.out`/`io` 的接线。

---

## 13. 二次开发指引

| 想做的事 | 改哪里 |
|---|---|
| 加一个全局库对象 | `ScriptApi.install()` 里 `g.put("名称", g, XxxLib.create(s))`，新建 `ScriptXxxLib`，用 `Js.obj()/Js.def/Js.defProc` 定义函数 |
| 加一个事件 | `ScriptListeners.EVENTS` 加名字 → 在 `ScriptEvents` 里加 `@EventTarget` + `this.fire("名字", ...)`（懒创建参数）；Raven 风格事件同时加 `RavenRuntime.EVENTS` 与调用点 |
| 给内置模块加新模式列表 | `ScriptModes` 里加 `Slot`（`getModule(...)` + 对应 `ListValue` 字段）+ `static Slot xxx()` + `ScriptApi` 里挂到某个命名空间对象；若是绘制型再加一个 `public static` 入口给模块调用 |
| 给内置 HUD 加可换皮肤的目标 | `HudStyles.TARGETS.put("名字", new Object[]{模块类.class, "字段名"})` + `HudStyleData` 里加 ctx 填充方法 + 在模块绘制处调 `HudStyles.active/draw/drawWidget` |
| 加一个原版 HUD 开关 | `ScriptVanillaHud` 加常量与 `NAMES` 项 → 目标渲染方法加 `@Inject(HEAD, cancellable)` + `ScriptVanillaHud.show(...)`（参照 `mixin/script/ScriptHudMixin.java`） |
| 加 Raven B4 API | 在 `Raven` 的对应嵌套类里加 `public static` 方法 → 什么都不用改，`RavenJs.library` 反射自动挂上；实现体放 `RavenBridge` |
| 加 1.8 包名壳 | `Raven` 里加 `public static class Cxx extends CPacket`，并在 `RavenPackets.wrapSent/wrapReceived/legacyName` 三处同时补映射 |

---

## 14. 关键文件索引

| 文件 | 行数 | 一句话 |
|---|---|---|
| `Script.java` | 606 | 单脚本实例：scope、锁、预算、invoke/dispatch、错误策略 |
| `ScriptManager.java` | 370 | 生命周期、目录扫描、热重载、状态落盘 |
| `Js.java` | 710 | Rhino Context/包装/值转换/颜色 |
| `ScriptApi.java` | 276 | 全局 API 装配、`require`、timer/storage |
| `ScriptEvents.java` | 427 | 客户端事件 → 脚本事件（32 个） |
| `ScriptRegister.java` | 199 | module/hud/command 注册 |
| `ScriptValues.java` | 370 | 设置 DSL（7 种 Value + 句柄） |
| `ScriptModes.java` | 324 | 四个内置插槽 + 模式设置 |
| `HudStyles.java` / `HudStyleData.java` | 136 / 236 | 10 个 HUD 换皮的注册与 ctx |
| `ScriptState.java` | 294 | `scripts-state.json` + 1.8 键码迁移 |
| `ScriptDraw.java` | 219 | 2D 变换/裁剪/遮罩状态机 |
| `RavenJs.java` | 686 | Raven 类型的反射桥 |
| `Raven.java` | 2123 | Raven API 面（反编译） |
| `RavenBridge.java` | 584 | B4 语义的 26.2 实现 |
| `RavenPackets.java` | 160 | 26.2 包 ↔ 1.8 包名 |
| `mixin/script/*.java` | 6 文件 | 聊天/鼠标/输入/实体/HUD/经验条钩子 |
| `assets/moonlight/scripts/API.md` | 411 | 面向脚本作者的唯一权威文档 |
| `test-scripts/selftest.js` | 143 | 30 条断言的系统自测 |
