# EdMoonlight JavaScript 脚本 API

脚本放在 `EdMoonlight-NextGen/scripts/`：每个 `*.js` 文件（或 `子目录/main.js`）是一个脚本。
引擎是 Mozilla Rhino 1.9（ES6 大部分语法），保存文件后约 1 秒自动重载（`.script autoreload off` 关闭）。
`scripts/examples/` 里是示例，挪到 `scripts/` 下就会加载。`scripts/lib/` 放 `require()` 用的公共代码。

## 支持的 JavaScript

可以用：`let` `const` 箭头函数 模板字符串 解构（含默认值）`for...of` 生成器 `function*` 展开到数组 `[...a]`
`Map` `Set` `Promise` `Symbol` `JSON` `?.` `??` `**` 方法简写 `{ f() {} }` getter/setter 计算属性名 数字分隔符 `1_000`。

**不支持**：`class`（用对象 / 工厂函数）、`async` / `await`（用 `task()` 或回调）、函数调用里的展开 `f(...args)`（用 `f.apply(null, args)`）、
剩余参数 `(...rest)`（用 `arguments`）、对象剩余解构 `{a, ...rest}`。`for (const x of ...)` 加载时自动换成 `let`。

## 命令

| 命令 | 作用 |
|---|---|
| `.script list` | 列出脚本和状态（loaded / error / stopped / disabled） |
| `.script reload [名字]` | 重载一个或全部脚本 |
| `.script enable/disable <名字>` | 启用 / 禁用（禁用会记住，下次启动不加载） |
| `.script unload <名字>` | 临时卸载 |
| `.script info <名字>` | 模块、HUD、事件、错误 |
| `.script new <名字>` | 用模板新建 `名字.js` |
| `.script folder` | 打开脚本目录（ClickGUI Scripts 分类标题栏也有 Folder 按钮） |
| `.script prompt` | 复制给 AI 用的说明（AI_PROMPT.md） |
| `.js <代码>` | 控制台执行代码（变量会保留，`.js reset` 清空），例：`.js player.pos()` |

## 基本结构

```js
script.info({ author: 'me', version: '1.0', description: '...' });

const m = script.module({ name: 'MyModule', category: 'Scripts', key: 'R' });
const speed = m.slider('Speed', 1.0, 0.1, 5.0, 0.1);

m.onEnable = () => client.print('on');
m.onTick = () => { if (speed.get() > 2) player.strafe(); };

const h = m.hud({ name: 'MyHud', x: 6, y: 40, width: 100, height: 20 });
h.draw = function (w, hh) {            // this = HUD 句柄
  draw.panel(0, 0, w, hh, 5);
  draw.text('speed ' + speed.get(), 6, hh / 2, -1, { valign: 'middle' });
};
```

## 事件

两种写法（另有 Brisk 风格的全局函数，见最后一节）：
- 模块事件（模块开着才触发）：`m.onTick = fn` 或 `m.on('tick', fn)`；处理函数里的 `this` 是模块句柄。
- 脚本事件（脚本加载就触发）：`script.on('tick', fn)` / `script.off('tick', [fn])`
- 处理函数**返回 `false`** 会取消可取消的事件（也可以 `e.setCancelled(true)`）。

| 事件 | 参数 | 说明 |
|---|---|---|
| `tick` | | 每个客户端 tick（菜单里也有） |
| `update` | | 玩家 onUpdate |
| `preMotion` / `postMotion` | `e`（MotionEvent：`e.getX() e.setYaw(v) e.isOnGround() ...`） | 发移动包前 / 后 |
| `move` | `e`（`e.x e.y e.z` 本次移动量，可改） | |
| `moveInput` | `e`（`e.getForward() e.setForward(v) e.getStrafe() e.isJumping() e.setJumping(b) e.isSneaking() ...`） | |
| `strafe` / `jump` | `e` | |
| `attack` | `target, e` | 攻击实体 |
| `packetSend` / `packetReceive` | `packet, e` | **网络线程**（见下面"线程"） |
| `chat` | `纯文本, 带§格式文本, e` | 收到聊天消息（网络线程） |
| `sendMessage` | `文本, e` | 自己发聊天 |
| `key` | `键码` | 按键按下（游戏内，1.8 LWJGL 键码） |
| `mouse` | `按钮(0左 1右 2中), 是否按下` | 没开界面时 |
| `render2D` | `partialTicks, 屏宽, 屏高` | 每帧 HUD 层，坐标是缩放后的 GUI 像素 |
| `render3D` | `partialTicks` | 世界层，用 `render.*` |
| `shader2D` | `'blur'` / `'shadow'` | 后处理遮罩阶段，画的形状会被模糊 / 加阴影 |
| `nameTag` | `entity, e` | 原版名字标签，返回 false 隐藏 |
| `worldChange` | `新世界, 旧世界` | 进入 / 离开世界（新世界为 null = 退出） |
| `teleport` | `e` | 服务器传送 |
| `screen` | `新界面类名, 旧界面类名` | 打开 / 关闭界面 |
| `damage` | `扣了多少血, 当前血量` | 自己掉血 |
| `death` / `respawn` | | 自己死亡 / 复活 |
| `moduleToggle` | `模块名, 是否开启, 模块对象` | 任意模块（内置或脚本）开关，下一轮主线程循环发出 |
| `settingChange` | `模块名, 设置名, 新值, 旧值` | 任意模块的设置变了（有脚本监听时每 tick 对比） |
| `message` | `频道, 数据, 来自脚本` | 别的脚本 `ipc.emit` |
| `enable` / `disable` | | 只对模块 |
| `load` / `unload` | | 只对脚本 |

## script

| 函数 | 说明 |
|---|---|
| `script.module({name, category='Scripts', key, description, enabled=false})` | 注册模块，返回模块句柄 `m`。`enabled: true` 表示第一次加载时默认开启 |
| `script.hud({name, x, y, width, height, title, visible, draw})` | 注册独立 HUD 元素（不绑定模块） |
| `script.command({name, aliases: [], usage, run(args, line), complete(args)})` | 注册 `.命令`；`run` 返回字符串会显示在聊天栏 |
| `script.on(event, fn)` / `script.off(event, [fn])` | 脚本级事件 |
| `script.info({author, version, description})` | 元信息（`.script info` 显示） |
| `script.log(...)` / `script.error(...)` | 写游戏日志 / 报告错误（聊天栏 + 日志） |
| `script.reload()` / `script.unload()` | 重载 / 卸载自己 |
| `script.name` / `script.dir` | 名字 / 所在目录 |
| `print(...)` / `console.log(...)` | 输出到聊天栏（每秒最多 40 行，其余进日志） |
| `format(fmt, ...)` / `printf(fmt, ...)` | Java 的 `String.format`（`%d` 可以直接给 JS 数字） |
| `dump(value)` | 把对象 / 数组转成可读字符串 |
| `require(name)` | CommonJS 模块：`scripts/lib/name.js`（或脚本目录），里面用 `exports.x = ...` / `module.exports = ...` |
| `setTimeout(fn, ms)` `setInterval(fn, ms)` `clearTimeout(id)` | 浏览器风格定时器（主线程） |

分类：`Combat Movement Player Misc Visual Accessories Display Performance Scripts`。

## 模块句柄 `m`

`m.enabled()` `m.setEnabled(b)` `m.toggle()` `m.setTag('文字')`（ArrayList 后缀）`m.tag()` `m.key()` `m.keyName()` `m.setKey('R')` `m.setHidden(b)`
`m.on(event, fn)` `m.off(event)` `m.hud({...})`（绑定到模块的 HUD：模块开着才显示，HUD 编辑器里开关它 = 开关模块）`m.raw`（Java 模块对象）`m.name` `m.description`

### 设置（模块和 HUD 句柄都有）

位置参数或一个选项对象都行：`m.slider('Speed', 1, 0, 5, 0.1)` = `m.slider({name: 'Speed', default: 1, min: 0, max: 5, step: 0.1, visible: fn})`

| 函数 | get() 返回 |
|---|---|
| `slider(name, default, min, max, step)` | 数字 |
| `bool(name, default)` | 布尔 |
| `mode(name, ['A', 'B'], default)` | 字符串（`s.is('A')`） |
| `text(name, default, numbersOnly)` | 字符串 |
| `color(name, default)` | ARGB 整数 |
| `multi(name, ['Players', 'Mobs'], ['Players'])` | `{Players: true, Mobs: false}`（`s.has('Players')`） |
| `range(name, low, high, min, max, step)` | `{low, high}` |

设置句柄：`s.get()` `s.set(v)` `s.visible(() => ...)` `s.onChange((value, old) => ...)` `s.name` `s.raw`。
设置出现在 ClickGUI / HUD 编辑器里，也能用 `.模块名 设置名 值` 修改；值、开关、按键、HUD 位置保存在 `scripts/scripts-state.json`，重载不丢。

## HUD 元素 `h`

`draw` 函数：`h.draw = function (w, hh, partialTicks) {...}`（`this` = HUD 句柄），坐标是元素的局部坐标（左上角 0,0），编辑器里的缩放已经应用。
在 `draw` 里改 `this.width` / `this.height` 就能改变尺寸（编辑器的框跟着变）。

初始位置 `x`/`y`：0~1 = 屏幕比例；大于 1 = 像素；负数 = 从右 / 下边算（`x: -4` 贴右边）。

`h.pos()` → `{x, y}` `h.setPos(x, y)` `h.setSize(w, hh)` `h.visible()` `h.setVisible(b)` `h.scale()` + 上面的设置函数。

## draw（2D）

颜色：ARGB 整数（`0xFFRRGGBB`，`-1` = 白）、`'#RRGGBB'` / `'#RRGGBBAA'`、`[r, g, b, a]` 或 `{r, g, b, a}`。

| 函数 | 说明 |
|---|---|
| `rect(x, y, w, h, c)` | 矩形 |
| `round(x, y, w, h, radius, c)` | 圆角矩形（抗锯齿着色器） |
| `outline(x, y, w, h, radius, thickness, lineColor, [fillColor])` | 圆角描边 |
| `border(x, y, w, h, thickness, c)` | 直角边框 |
| `gradient(x, y, w, h, c1, c2, vertical, radius)` | 两色渐变 |
| `gradient4(x, y, w, h, radius, topLeft, topRight, bottomLeft, bottomRight)` | 四角渐变 |
| `circle(cx, cy, r, c)` / `ring(cx, cy, r, progress, thickness, c)` / `arc(cx, cy, r, from°, to°, thickness, c)` | 圆 / 进度环（从正上方顺时针）/ 弧 |
| `line(x1, y1, x2, y2, width, c)` / `triangle(...)` / `polygon([x1, y1, x2, y2, ...], c, filled, width)` | 线 / 三角形 / 多边形 |
| `text(s, x, y, c, [字体|字号|选项], [字号|字体])` → 宽度 | 选项：`{font, size, shadow, align: 'left|center|right', valign: 'top|middle|bottom'}`；支持 § 颜色码和中文 |
| `textWidth(s, [字体], [字号])` / `textHeight([字体], [字号])` | |
| `font(name, size)` → `f.draw(s, x, y, c, opts)` `f.width(s)` `f.height()` | 字体句柄 |
| `item(stack, x, y, size=16, overlay=true)` | 物品（ItemStack 或 inventory 返回的对象） |
| `head(entity或名字, x, y, size, hat=true, alpha=1)` | 玩家头像 |
| `entity(entity, x, y, size, [lookX, lookY])` | 3D 实体模型（x,y 是脚底），默认看向鼠标 |
| `image(路径|URL|资源, x, y, w, h, tint)` → 是否画出 / `imageSize(...)` → `{width, height}` | 图片（相对脚本目录；URL 后台下载） |
| `push()` `pop()` `translate(x, y)` `scale(k)` `rotate(度, cx, cy)` | 变换（忘了 pop 会自动补） |
| `scissor(x, y, w, h, [fn])` / `endScissor()` | 裁剪 |
| `panel(x, y, w, h, radius=5, color=主题底色, blur=true, shadow=true)` | 和内置 HUD 一样的底板（跟随 PostProcessing 的模糊 / 阴影） |
| `blur(x, y, w, h, r)` / `shadow(x, y, w, h, r)` | 只加模糊 / 阴影区域 |
| `mouse()` → `{x, y}` / `hover(x, y, w, h)` | 鼠标（局部坐标） |
| `width()` `height()` `scaleFactor()` `editing()` | 屏幕尺寸、HUD 编辑器是否打开 |

字体：`minecraft`（原版）、`interMedium`（默认）、`interBold` `interSemiBold` `interRegular` `psRegular` `psBold` `MuseBold` `harmony` … 别名 `inter bold semibold regular product museo`。字号 16 ≈ 原版字高。

## render（3D，在 render3D 里用）

`box(x1,y1,z1, x2,y2,z2, c, outline=true, fill=false)` `block(x, y, z, c, outline, fill)` `entity(e, c, outline, fill, expand=0.1)`
`line(x1,y1,z1, x2,y2,z2, width, c)` `tracer(e | x,y,z, c, width)`
`project(x, y, z)` / `project(entity, [yOffset])` → 屏幕 `{x, y}`（看不见时 null，2D 里也能用）
`lerpPos(entity)` → `{x, y, z}` 插值坐标；`partialTicks()`；`camera()` → `{x, y, z}` 相机坐标

## color

`rgb(r,g,b,[a])` `hex('#RRGGBB')` `hsb(h,s,b,[a])` `theme([i])`（Interface 主题色）`theme2()` `main()` `background([alpha])`
`rainbow([offset], [speed], [sat], [bri])` `astolfo(delay, offset, index)` `mix(c1, c2, t)` `fade(c1, c2, speed, offset)`
`alpha(c, 0..255)` `opacity(c, 0..1)` `darker(c, k)` `brighter(c, k)` `health(entity | 0..1)` `unpack(c)` → `{r, g, b, a}` `toHex(c)`
常量：`WHITE BLACK RED GREEN BLUE YELLOW GRAY TRANSPARENT`

## client

`print(s)`（本地）`message(s)`（本地，带客户端前缀）`chat(s)` / `send(s)`（发到服务器）`command('toggle Sprint')`
`notify(title, text, 'info|okay|notify|warning', seconds)`
`sendPacket(p)` `sendPacketNoEvent(p)` `receivePacket(p)`
`fps()` `latency()`（延迟毫秒）`server()` `singleplayer()` `inGame()` `screen()` → 界面类名 `gui()` `openScreen(gui)` `closeScreen()`
`timer()` `setTimer(speed)` `sound('random.orb', pitch)` `clipboard()` `setClipboard(s)` `time()` `nanoTime()`
`schedule(fn)`：放到主线程执行 · `isFriend(e|name)` `addFriend` `removeFriend` `isBot(player)` `isTeam(e)` `target()`（KillAura 目标）
`mc` 全局：Minecraft 实例（Mojang 官方名：`mc.player`、`mc.level`、`mc.options`）· `name` `version` `dataDir`

## player（本地玩家；`player.raw()` 是 LocalPlayer）

`exists()` `name()` `pos()` `lastPos()` `blockPos()` → `{x, y, z}` `setPos(x,y,z)` `motion()` → `{x, y, z}` `setMotion(x,y,z)`（null 分量不变）
`rotation()` → `{yaw, pitch}` `setRotation(yaw, pitch)` `silentRotate(yaw, pitch, 'silent|strict|off')`（只发服务器，每 tick 调用）`serverRotation()` `rotationsTo(e | x,y,z)`
`onGround()` `moving()` `speed()` `bps()` `strafe([speed])` `direction()` `jump()`
`health()` `maxHealth()` `absorption()` `food()` `saturation()` `armor()` `hurtTime()` `fallDistance()` `ticksExisted()` `potion(id)` → `{level, duration}` 或 null
`sprinting()` `setSprinting(b)` `sneaking()` `using()` `blocking()` `swing()` `attack(e)` `useItem()` `stopUsing()`
`distance(e | x,y,z)` `eyeHeight()` `dimension()` `gamemode()` `inWater()` `inLava()` `onLadder()` `collided()`

## world

`raw()` `players()` `entities()` `living()` `tileEntities()` `entity(id)` `nearest(range, 'player'|fn)`
`block(x,y,z)` → `{name, block}` `blockId()` `isAir()` `blockState()` `mouseOver()` `raycast(x1,y1,z1, x2,y2,z2, liquids)`
命中对象：`{type: 'block|entity|miss', x, y, z, block, side, hitX, hitY, hitZ, entity, raw}`
`time()` `raining()` `tabList()` → `[{name, display, ping, gamemode, raw}]` `sidebar()` → `{title, lines}`

## inventory

物品对象：`{name, id, count, damage, maxDamage, display, type: 'sword|tool|armor|block|food|item', enchants: {sharpness: 2, ...}, raw}`，空格子是 null。
`slot()` `setSlot(0..8)` `held()` `stack(0..35)` `armor(0头..3脚)` `find(name | fn, hotbarOnly)` → `{slot, item}` 或 null `count(name)`
`click(slot, button, mode)` `container()` → `{title, size, slots, windowId, chest, raw}` `containerStack(i)` `open()` `close()`

## input

`keyDown('R' | 键码)` `mouseDown(0|1|2)` `keyName(code)` `keyCode('R')` `binding('jump')` `setBinding('jump', true)` `bindingKey(name)` `chatOpen()` `inGui()`
绑定名：`forward back left right jump sneak sprint attack use drop inventory pick tab`

## packet（读写任意包）

`name(p)` `is(p, 'C03', 'S12PacketEntityVelocity', ...)`（1.8 名字前缀匹配，C03 也匹配 C04/C05/C06）`outgoing(p)`
`get(p, 'field')` `set(p, 'field', v)`（含 private 字段）`fields(p)` `class('C0APacketAnimation')` → 类

## combat（瞄准 / 转头 / 目标）

旋转参数可以是 `{yaw, pitch}`、`[yaw, pitch]` 或两个数字；点可以是实体、`{x, y, z}`、`[x, y, z]` 或三个数字。

| 函数 | 说明 |
|---|---|
| `rotationTo(实体或点)` → `{yaw, pitch}` | 看向实体碰撞箱上离眼睛最近的点（yaw 接在当前 yaw 附近） |
| `rotationToCenter(e)` / `rotationToEyes(e)` / `nearestPoint(e)` / `bestHitVec(e)` | |
| `limit(from, to, maxYaw, [maxPitch])` | 每 tick 最多转这么多度 |
| `smooth(to, [k=0.5], [from=服务器朝向])` | 按比例靠近 |
| `gcd(rotation, [prev])` | 按鼠标灵敏度取整（像真鼠标转的） |
| `difference(a, b)` `wrap(deg)` | 夹角 / 角度归一到 -180..180 |
| `rotate(rotation, [correction='silent'|'strict'|'off'], [keepTicks=1])` | 服务器朝向（不动视角），每 tick 调用 |
| `serverRotation()` `rotating()` | |
| `distance(e)` `inRange(e, range)` | 眼睛到碰撞箱的距离（服务器的攻击距离算法） |
| `fov(e, [yaw])` `canSee(e)` | 视线夹角 / 有没有墙挡 |
| `raycast(rotation, range=3, [expand])` → 命中对象 | `lookingAt(e, [range], [rotation])` 这个朝向先打到的是不是 e |
| `targets({range=6, players=true, mobs=false, animals=false, invisible=false, teams=false, friends=false, bots=false, walls=true, fov=360, sort='distance'|'health'|'fov'|'hurtTime'|'armor', limit})` → 数组 | `target({...})` 第一个 |
| `attack(e, [swing=true])` `swing(['main'|'off'])` | 按服务器版本的顺序挥手 + 攻击 |
| `cooldown()` → 0..1 `ready([0.9])` `hasCooldown()` | 1.9+ 攻击冷却（1.8 服务器总是 1） |
| `canCrit()` `predict(e, ticks)` → `{x, y, z}` | 现在打是不是暴击 / 按速度外推位置 |
| `auraTarget()` `auraEnabled()` `isBot(e)` `isTeam(e)` `isFriend(e)` | |

## entity（1.9+ / 26.2 实体信息）

参数省略 = 自己。
`info(e)` → `{id, uuid, type, name, display, x, y, z, yaw, pitch, onGround, pose, sneaking, crouching, sprinting, swimming, invisible, glowing, onFire, inWater, inLava, riding, team,
health, maxHealth, absorption, armor, hurtTime, using, useHand, useTicks, blocking, gliding, riptide, sleeping, mainHand, offHand, creative, spectator, flying, level, food, raw}`
`type(e)`（`'player'` `'zombie'` …）`is(e, 'minecraft:zombie')` `mainHand(e)` `offHand(e)` `equipment(e, 'head|chest|legs|feet|mainhand|offhand')`
`effects(e)` → `[{id, legacyId, name, level, duration, ambient, good}]` `blocking(e)` `gliding(e)` `using(e)` `useTicks(e)` `pose(e)` `vehicle(e)` `passengers(e)` `team(e)`
`attribute(e, 'attack_speed' | 'movement_speed' | ...)` → 当前值 · `attackStrength([pt])` `attackDelay()` `itemCooldown([stack])` → 0..1 `onCooldown([stack])`

## packets（按 26.2 协议构造包，ViaFabricPlus 翻译给老服务器）

构造（不发送）：`swing('main'|'off')` `useItem(hand)` `useItemOn(x, y, z, face, [hx, hy, hz])` `slot(i)` `attack(e)`
`action('start_destroy_block'|'abort_destroy_block'|'stop_destroy_block'|'drop_item'|'drop_all_items'|'release_use_item'|'swap_item_with_offhand', [x, y, z], [face])`
`command('start_sprinting'|'stop_sprinting'|...)` `closeContainer([id])` `pos(x, y, z, onGround)` `rot(yaw, pitch, onGround)` `posRot(x, y, z, yaw, pitch, onGround)` `ground(onGround)`
发送：`send(p)` `sendNoEvent(p)`（或 `client.sendPacket`）· `name(p)` 类名 `serverbound(p)` · `version()` 服务器版本名 `legacy()` 是不是 1.8

## gui（自己的界面）

```js
const s = gui.screen({ title: 'My Menu', pause: false, background: true });
const name = s.input({ x: 20, y: 20, width: 150, height: 18, placeholder: 'name', onSubmit: v => client.print(v) });
s.slider({ text: 'Size', x: 20, y: 46, width: 150, height: 20, min: 0, max: 10, step: 1, value: 4, onChange: v => {} });
s.toggle({ text: 'Enabled', x: 20, y: 72, width: 150, height: 18, value: true, onChange: on => {} });
s.button({ text: 'Close', x: 20, y: 96, width: 70, height: 20, onClick: () => s.close() });
s.draw = function (mx, my, pt) { draw.panel(10, 10, 170, 120, 8); };   // 先画（控件在上面）
s.open();
```

控件选项（都是对象字段，随时改）：`x y width height text visible enabled color font`，加上 `value`（slider/toggle/input）`min max step`（slider）`placeholder password maxLength`（input）`align textColor`（label）。
控件方法：`w.remove()` `w.focus()` `w.focused()`。回调：`onClick` `onChange(value)` `onSubmit(text)`（回车）。
界面回调：`init(w, h)` `draw(mx, my, pt)` `drawOver(...)` `click(x, y, button)` `release` `drag` `scroll(x, y, amount)` `key(keyCode, char)`（返回 false 拦下 ESC）`tick()` `close()`。
选项：`pause` `background` `closeOnEsc=true` `allowMove`（InvMove 能不能在这个界面走路）。方法：`s.open()` `s.close()` `s.isOpen()` `s.mouse()` `s.clear()`。

## ipc（脚本之间）

每个脚本的作用域是独立的，传的值按 JSON 复制（Java 对象如实体按引用传）。
`ipc.set(key, v)` `ipc.get(key, [default])` `has` `remove` `keys()`：共享存储（内存里，重启清空）
`ipc.on(channel, (data, from) => ...)` → 取消函数 · `ipc.emit(channel, data)` → 收到的脚本数（也作为 `message` 事件发出）
`ipc.export(name, fn)` / `ipc.call('脚本名', name, ...args)` → 返回值 · `ipc.exports('脚本名')` `ipc.scripts()` `ipc.loaded('脚本名')`

## modules / hud（控制客户端自己的模块和 HUD）

`modules.enabled(name)` `enable` `disable` `toggle` `setEnabled(name, b)` `exists` `list([分类])` `categories()` `info(name)`
`modules.get('KillAura', 'Range')` `modules.set('KillAura', 'Range', 3.2)` `settings(name)` → `[{name, type, value, min, max, modes, ...}]`
`key(name)` `setKey(name, 'R')` `setHidden(name, b)` `tag(name)` `raw(name)` → Java 模块对象
`modules.onToggle(name | '*', (name, enabled, module) => ...)` → 取消函数 · `modules.onSetting(模块, 设置, (value, old) => ...)`

`hud.list()` → `[{id, title, type, visible, x, y, width, height}]`（HUD 编辑器里的所有元素）
`hud.show(id)` `hide(id)` `setVisible(id, b)` `move(id, x, y)` `bounds(id)` → `{x, y, width, height}` `get(id, 设置)` `set(id, 设置, 值)` `settings(id)`
`hud.vanilla(part, false)` 隐藏原版 HUD 的一部分，`hud.vanilla(part)` 查询；脚本卸载时自动恢复。
部分：`crosshair hotbar stats(血量/护甲/饥饿/氧气) exp bossbar itemName title actionbar scoreboard chat tablist vignette`

## timer / storage / util / json / http

`timer.after(ms, fn)` `timer.every(ms, fn)` → id，`timer.cancel(id)` `timer.count()` `timer.now()`
`timer.stopwatch()` → `w.elapsed()` `w.reset()` `w.passed(ms)`

按 tick 写顺序逻辑用生成器：
```js
task(function* () {
  player.jump();
  yield sleep(10);                                   // 等 10 tick
  yield waitUntil(() => player.onGround());          // 等到条件成立
  client.print('landed');
});                                                  // 返回 {cancel(), done}
```

`storage.get(key, default)` `set(key, v)` `remove(key)` `all()` `clear()` `save()` — 每个脚本一个 JSON 文件（`scripts/data/`），自动存盘

`util.lerp(a,b,t)` `clamp(v,lo,hi)` `approach(cur, target, step)` `anim(key, target, speed, [start])`（和帧率无关的平滑动画）
`util.ease('outCubic', t)`（`linear inQuad outQuad inOutQuad inCubic outCubic inOutCubic outQuint outExpo outBack outElastic outBounce outSine inOutSine`）
`round(v, digits)` `random(a,b)` `randomInt(a,b)` `wrapDegrees(d)` `stripColor(s)` `formatTime(ms)` `split(s, sep)` `trim` `startsWith` `endsWith` `contains`
`base64` `unbase64` `md5` `sha256` `uuid()` `readFile(path)` `writeFile(path, s, append)` `exists(path)` `listFiles(dir)`（沙箱：只能用相对路径。文件夹脚本的沙箱是自己的文件夹，单文件脚本是 `scripts/data/files/<脚本名>/`；读不到时再找脚本所在目录（只读）。不能写 `.js`，单次写入 ≤ 1 MB，沙箱总量 ≤ 16 MB，单次读取 ≤ 4 MB。`java.io` / `java.nio.file` / `java.net` / 进程 / 反射 / 类加载 / 账号令牌相关的 Java 类对脚本不可见）

`json.encode(v, pretty)` `json.decode(s)`（也可以直接用 JS 的 `JSON`）

`http.get(url, (body, status, headers) => {}, [headers])` `http.post(url, body或对象, cb, [headers])` `http.request({method, url, body, headers, callback})`
请求在后台线程，回调在主线程；失败时 `body = null, status = 0`。

## Java / Minecraft 原版 API

Java 对象可以直接用：方法 `obj.method(...)`，公有字段 `obj.field`。26.2 用 Mojang 官方名（`mc.player`、`getX()`、`getHealth()`）。
类可以直接写全名（`java.util.UUID.randomUUID()`、`net.minecraft.client.Minecraft.getInstance()`），也可以 `Java.type`：

```js
const Vec3 = Java.type('net.minecraft.world.phys.Vec3');
const v = new Vec3(1, 2, 3);
const list = new java.util.ArrayList();
const r = new java.lang.Runnable({ run() { print('hi'); } });   // 用对象实现接口
client.sendPacket(packets.swing('main'));
```

| 函数 | 说明 |
|---|---|
| `Java.type(name)` | 类（`new` 构造，静态方法 / 字段直接用） |
| `Java.new(类或类名, ...)` | 构造（含非公有构造函数） |
| `Java.from(javaList | array | map)` / `Java.to(jsArray, 'int[]' | 'java.util.List')` | Java ↔ JS 数组 |
| `Java.array('float', [1, 2])` / `Java.array('int', 16)` | 建 Java 数组 |
| `Java.get(obj, 'field')` / `Java.set(obj, 'field', v)` | 读写字段（含 private、父类；obj 是类时为静态字段） |
| `Java.call(obj, 'method', ...)` | 调用方法（含 private） |
| `Java.fields(obj)` / `Java.methods(obj)` | 列出字段值 / 方法名 |
| `Java.proxy('java.lang.Runnable', {run() {}})` / `Java.proxy(iface, fn)` | 实现接口（调用走脚本锁和看门狗） |
| `Java.instanceof(obj, '类名')` `Java.className(obj, simple)` `Java.isJava(v)` `Java.isNull(v)` | |

Java 的 List 可以用下标和 `.length`（也可以 `.get(i)` `.size()`）；JS 数组也有 `.size()` `.get(i)`（方便抄 Brisk 的 Java 脚本）。

## 线程和安全

- 脚本在主线程运行；`packetReceive` / `chat` 在网络线程。在这两个事件里碰世界、界面、聊天栏要包在 `client.schedule(fn)` 里。
- 死循环保护：一次回调超过 2 秒（加载 10 秒）会停掉脚本（关掉它的模块），聊天栏提示，改完 `.script reload 名字`。`try/catch` 拦不住这个超时。
- 5 秒内报错超过 100 次也会停掉脚本（通常是每帧都在报同一个错）。错误信息带 `文件#行号` 和调用栈，完整内容在 `logs/latest.log`。
- 脚本有完整的 Java / 文件访问权限，只运行你信任的脚本。

## 给内置模块加模式：防砍动画、Scaffold 计数器

脚本可以往 **Visuals → Animations 的 Block Anim** 和 **Movement → Scaffold 的 Counter** 里加模式，选法和内置模式一样。
返回的模式句柄可以加设置（`slider bool mode text color multi range`），这些设置显示在 Animations / Scaffold 的设置里，**只在选中这个模式时出现**，值随脚本保存。

```js
const anim = animations.block('My Anim', (ctx, mode) => {
  ctx.transform(ctx.equip, 0);      // 原版手持位置（equip, swing）
  ctx.block();                      // 原版举剑防砍姿势；ctx.vanilla() = 两者一起
  ctx.rotate(-ctx.swingSin * mode.setting('Tilt'), 1, 0, 0);
});
anim.slider('Tilt', 30, 0, 90, 1);

scaffold.counter('My Counter', (ctx, mode) => {
  draw.text(ctx.blocks + ' blocks', ctx.cx, ctx.cy + 20, color.opacity(-1, ctx.anim), { align: 'center' });
});
```

| | 防砍动画 ctx | 计数器 ctx |
|---|---|---|
| 数值 | `swing`（0..1）`swingSin` `swingSq` `equip` `time` `partialTicks` `item` | `blocks`（全部方块）`stack`（当前这组）`slot` `item` `anim`（0..1 淡入淡出）`enabled` `cx cy width height partialTicks` |
| 方法 | `ctx.transform([equip],[swing])` `ctx.block()` `ctx.vanilla()` `ctx.translate(x,y,z)` `ctx.rotate(deg,x,y,z)` `ctx.scale(k | x,y,z)` | 用 `draw.*` 画（屏幕坐标） |

- 第二个参数 `mode` 是模式句柄：`mode.setting('Tilt')` 读设置，`mode.selected()` 是否选中，`mode.select()` 选中它。
- 动画在已经做过 Animations 的 Block-X/Y/Z 偏移之后调用；脚本出错时这一帧按原版画。
- 模式名不能和内置模式重名；脚本没加载时选中的模式会记住，加载后自动选回来。
- 示例：`examples/block_anim.js`、`examples/scaffold_counter.js`。

## 自定义内置 HUD（Island、ArrayList、通知 ...）

`hud.style(目标, 样式名, fn)` 给内置 HUD 加样式，样式出现在**该 HUD 原来的样式下拉**里；选中后内置画法（包括模糊/阴影遮罩）整个换成脚本，取消选择就回到内置。和其他模式一样，返回的句柄可以加只在选中时显示的设置。

| 目标 | 设置位置 | 坐标 | ctx 数据 |
|---|---|---|---|
| `island` | Display → Island → Style | 屏幕 | `kind`（idle/scaffold/notification/toggles/music/label ...）`title description extra progress count flag item image chips[{module,enabled}] offset bps type` |
| `arraylist` | Display → Arraylist → Styles | 屏幕 | `modules[{name,tag,category,enabled,anim}]`（按宽度排好，`anim` 是开关的淡入淡出）`offsetX offsetY scale`（HUD 编辑器里的位置） |
| `notifications` | Display → Notifications → Mode | 屏幕 | `list[{title,description,type,color,progress（剩余时间）,anim,toggle}]` |
| `scoreboard` | Display → Scoreboard → Style | 屏幕 | `title lines[{text,score}]` |
| `keybind` | Display → Key Bind → Mode | 局部 | `modules[{name,key,enabled,category}]` |
| `playerlist` | Display → PlayerList → Style | 局部 | `players[{name,display,health,maxHealth,absorption,armor,hurtTime,distance,held,friend,raw}]` |
| `targethud` | Display → TargetHUD → Mode | 局部 | `target`、`targets[{...同上, anim}]` |
| `potion` | Display → Potion HUD → Mode | 局部 | `effects[{name,level,duration,time,id,good,color}]` |
| `armor` | Display → Armor HUD → Style | 局部 | `armor[0..3]`（头→脚）`held` |
| `progressbar` | Display → Progress Bar → Style | 局部 | `rows[{title,value,progress,anim}]` |

- 所有 ctx 都有 `screenWidth screenHeight time editing`（HUD 编辑器是否打开）。
- **局部**坐标的 HUD 在 HUD 编辑器里的位置和缩放上画（左上角 0,0）；把 `ctx.width` / `ctx.height` 设成实际大小，编辑器的框跟着变。**屏幕**坐标的自己决定位置（arraylist 可以加上 `ctx.offsetX/offsetY` 跟随编辑器拖动）。
- ClickGUI 打开时灵动岛要显示设置卡片，这时照常用内置画法；脚本样式接管灵动岛时 Tab 列表交还给原版。

```js
hud.style('island', 'My Island', (ctx, mode) => {
  const text = ctx.title !== '' ? ctx.title : 'EdMoonlight';
  const w = util.anim('w', draw.textWidth(text, 15) + 24, 14);
  draw.panel((ctx.screenWidth - w) / 2, ctx.offset, w, 20, 10);
  draw.text(text, ctx.screenWidth / 2, ctx.offset + 10, -1, { align: 'center', valign: 'middle' });
});
```

示例：`examples/hud_styles.js`（灵动岛、ArrayList、通知、按键绑定、TargetHUD、记分板各一个样式）。

## Silent Chest View 动画 和 animation 库

ChestStealer（开 Silent + Silent Chest View）的设置里有 **View Animation**（内置 `Pop`）和 **Click Effect**（内置 `Ripple` / `None`），脚本可以往里加模式：

```js
// 弹出动画：返回 {value, alpha, scale, x, y}（都可省略），返回 null = 用内置 Pop
chest.view('My Slide', (ctx, mode) => {
  // ctx.value 内置进度（0..1，打开时略过冲）ctx.alpha ctx.opening ctx.t（本次打开/关闭的 0..1）ctx.lidX ctx.lidY ctx.time
  const e = animation.ease(ctx.opening ? 'outBack' : 'inCubic', ctx.opening ? ctx.t : 1 - ctx.t);
  return { value: 1, alpha: e, y: -(1 - e) * 30 };
});

// 点击效果：每个被点的槽每帧调用一次，用 draw.* 画（屏幕坐标）
chest.click('My Click', (ctx, mode) => {
  // ctx.x ctx.y 槽中心 ctx.size 槽大小 ctx.progress 0..1 ctx.elapsed 毫秒 ctx.alpha 窗口透明度 ctx.slot ctx.item
  animation.ripple(ctx.x, ctx.y, ctx.size, ctx.progress, color.theme());   // 内置波纹，可以叠加
});
```

`animation.*` 是客户端自带的动画，脚本里任何地方都能用（HUD、模式回调 ...）：

| 函数 | 说明 |
|---|---|
| `ripple(cx, cy, size=18, progress, color)` | Silent Chest View 的点击波纹，时长常量 `animation.RIPPLE_MS` = 420 |
| `press(elapsedMs)` → 缩放 | 槽位按下：180ms 内缩小再弹回 |
| `popOpen(from, t)` `popClose(from, t)` `popAlpha(v)` `popScale(v)` | Silent Chest View 的弹出 / 收回曲线 |
| `pop([openMs=260], [closeMs=170])` → `p.open() p.close() p.set(bool) p.value() p.alpha() p.scale() p.visible()` | 封装好的弹出动画对象 |
| `tween(durationMs, easing)` → `w.forward() w.backward() w.toggle() w.value() w.progress() w.finished() w.set(v)` | 0↔1 定长过渡 |
| `spring(start, stiffness=180, damping=18)` → `s.target(v) s.value() s.set(v) s.settled()` | 弹簧 |
| `ease(name, t)` `pulse(periodMs, [offset])` | 缓动（名字同 `util.ease`）/ 0..1..0 往复 |

示例：`examples/chest_view.js`。

## 让 AI 帮你写

`scripts/AI_PROMPT.md` 是给 AI 看的英文说明（API 摘要和写法规则）。ClickGUI 的 Scripts 分类标题栏有 **AI Prompt** 按钮（或 `.script prompt`），点一下复制到剪贴板，粘贴给 AI 后描述想要的脚本即可。文件开头的 `RESPONSE LANGUAGE:` 决定 AI 用什么语言回答。

## Brisk 兼容 API（B4 / XD / bS）

Brisk B4 / Brisk XD / Brisk bS 的脚本接口全部可用（它们原本是 Java 写的），抄过来时：

| Brisk（Java） | EdMoonlight（JavaScript） |
|---|---|
| `void onPreUpdate() { }` | `function onPreUpdate() { }` |
| `boolean onPacketSent(CPacket p) { return true; }` | `function onPacketSent(p) { return true; }`（返回 false 取消） |
| `Entity e = world.getPlayerEntity();` | `const e = world.getPlayerEntity();` |
| `new Vec3(1, 2, 3)` | `new Vec3(1, 2, 3)` 或 `Vec3(1, 2, 3)` |
| `C03 c03 = (C03) packet; c03.ground` | 不用转换，直接 `p.ground`（`p.name` 是包名） |
| `client.async(() -> { ... })` | `client.async(() => { ... })` |
| `List<Entity>` / `float[]` | JS 数组，下标从 0 开始（`rot[0]` 是 yaw）；`.size()` `.get(i)` 也能用 |
| `for (Entity e : list)` | `for (const e of list)` |
| `String.format(...)` | `format(...)` |

- **事件**：`onLoad onEnable onDisable onPreUpdate onPostUpdate onPreMotion(state) onPostMotion onPrePlayerInput(input) onPostPlayerInput onPlayerMove(motion)`
  `onPacketSent(p) onPacketReceived(p) onChat(msg) onKeyPress(char, code) onMouse(button, state) onRenderTick(pt) onRenderWorld(pt)`
  `onWorldJoin(entity) onDisconnect onGuiUpdate(name, opened) onAttackEntity(target, attacker) onAntiCheatFlag(flag, entity) getRotations()`
- 只要脚本定义了上面任何一个全局函数，就会有一个**以脚本文件名命名的模块**（Scripts 分类）。这些事件只在模块开着时调用；`onLoad` 在加载时调用一次，在里面用 `modules.registerButton / registerSlider / registerDescription / registerGroup / registerKey` 注册设置。
- `onPreMotion(state)` 的 `state.x y z yaw pitch onGround isSprinting isSneaking` 可以改；`onPrePlayerInput(input)` 的 `input.forward strafe jump sneak` 可以改；`onPlayerMove(motion)` 的 `motion.x y z` 可以改。
- `getRotations()` 返回 `[yaw, pitch]`（或 `{yaw, pitch}`）就这一 tick 静默转头，在里面调用 `client.enableMovementFix()` 会修正移动方向。
- 函数库：`client render world inventory keybinds modules config bridge util gl`（和 EdMoonlight 自己的同名库合并：参数对得上 Brisk 写法时用 Brisk 的实现）。
- 对象：`Vec3 Entity ItemStack Block TileEntity NetworkPlayer PlayerState Image Json Request Response Message Simulation` 和包 `C01 C02 C03 C07 C08 C09 C0A C0B C0D C0E C0F C10 C13 C16 S02 S06 S08 S09 S12 S23 S25 S27 S29 S2A S3E S45`。
- 和 EdMoonlight 写法的区别：`client.chat(s)` 是**发到服务器**（Brisk 的意思），本地提示用 `client.print(s)`；`client.ping()` 是播放提示音，延迟用 `client.latency()`。
- `Request.fetch()` 和 `client.sleep(ms)` 会阻塞当前线程，放在 `client.async` 里用；等待期间不占用脚本锁。

```js
// Brisk 风格的例子
function onLoad() {
  modules.registerSlider('Range', '', 3.0, 3.0, 6.0, 0.1);
  modules.registerButton('Players only', true);
}

function onPreMotion(state) {
  const target = modules.getKillAuraTarget();
  if (target && modules.getButton(script.name, 'Players only') && !target.isPlayer) return;
  if (target) {
    const rot = client.getRotationsToEntity(target);
    state.yaw = rot[0];
    state.pitch = rot[1];
  }
}

function onRenderTick(pt) {
  render.text('Range ' + modules.getSlider(script.name, 'Range'), 5, 5, 1, -1, true);
}
```
