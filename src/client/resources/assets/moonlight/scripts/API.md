# EdMoonlight Lua 脚本 API

脚本放在 `.minecraft/EdMoonlight/scripts/`：每个 `*.lua` 文件（或 `子目录/main.lua`）是一个脚本。
Lua 5.2（LuaJ 3.0.1），保存文件后约 1 秒自动重载（`.script autoreload off` 关闭）。
`scripts/examples/` 里是示例，挪到 `scripts/` 下就会加载。`scripts/lib/` 放 `require` 用的公共代码。

## 命令

| 命令 | 作用 |
|---|---|
| `.script list` | 列出脚本和状态（loaded / error / stopped / disabled） |
| `.script reload [名字]` | 重载一个或全部脚本 |
| `.script enable/disable <名字>` | 启用 / 禁用（禁用会记住，下次启动不加载） |
| `.script unload <名字>` | 临时卸载 |
| `.script info <名字>` | 模块、HUD、事件、错误 |
| `.script new <名字>` | 用模板新建脚本 |
| `.script folder` | 打开脚本目录（ClickGUI Scripts 分类标题栏也有 Folder 按钮） |
| `.script prompt` | 复制给 AI 用的说明（AI_PROMPT.md） |
| `.lua <代码>` | 控制台执行代码（变量会保留，`.lua reset` 清空），例：`.lua player.pos()` |

## 基本结构

```lua
script.info { author = "me", version = "1.0", description = "..." }

local m = script.module { name = "MyModule", category = "Scripts", key = "R" }
local speed = m:slider("Speed", 1.0, 0.1, 5.0, 0.1)

function m:onEnable() client.print("on") end
function m:onTick() if speed:get() > 2 then player.strafe() end end

local h = m:hud { name = "MyHud", x = 6, y = 40, width = 100, height = 20 }
function h:draw(w, hh)
  draw.panel(0, 0, w, hh, 5)
  draw.text("speed " .. speed:get(), 6, hh / 2, -1, { valign = "middle" })
end
```

## 事件

两种写法（另有 Raven 风格的全局函数，见最后一节）：
- 模块事件（模块开着才触发）：`function m:onTick() end` 或 `m:on("tick", function() end)`
- 脚本事件（脚本加载就触发）：`script.on("tick", fn)`
- 处理函数**返回 `false`** 会取消可取消的事件（也可以 `e:setCancelled(true)`）。

| 事件 | 参数 | 说明 |
|---|---|---|
| `tick` | | 每个客户端 tick（菜单里也有） |
| `update` | | 玩家 onUpdate |
| `preMotion` / `postMotion` | `e`（MotionEvent：`e.x e.y e.z e.yaw e.pitch e.onGround`，可改） | 发移动包前 / 后 |
| `move` | `e`（`e.x e.y e.z` 本次移动量，可改） | |
| `moveInput` | `e`（`e:getForward() e:setForward(v) e:getStrafe() e:isJumping() e:setJumping(b) e:isSneaking() ...`） | |
| `strafe` | `e`（`e:getYaw() e:setYaw() e:getFriction() ...`） | |
| `jump` | `e`（`e:getYaw() e:setYaw() e:getMotionY() ...`） | |
| `attack` | `target, e` | 攻击实体 |
| `packetSend` / `packetReceive` | `packet, e` | **网络线程**（见下面"线程"） |
| `chat` | `纯文本, 带§格式文本, e` | 收到聊天消息（网络线程） |
| `sendMessage` | `文本, e` | 自己发聊天 |
| `key` | `键码` | 按键按下（游戏内） |
| `mouse` | `按钮(0左 1右 2中), 是否按下` | 没开界面时 |
| `render2D` | `partialTicks, 屏宽, 屏高` | 每帧 HUD 层，坐标是缩放后的 GUI 像素 |
| `render3D` | `partialTicks` | 世界层，用 `render.*` |
| `shader2D` | `"blur"` / `"shadow"` | 后处理遮罩阶段，画的形状会被模糊 / 加阴影 |
| `nameTag` | `entity, e` | 原版名字标签，返回 false 隐藏 |
| `worldChange` | `新世界, 旧世界` | 进入 / 离开世界（新世界为 nil = 退出） |
| `teleport` | `e` | 服务器传送 |
| `screen` | `新界面类名, 旧界面类名` | 打开 / 关闭界面 |
| `enable` / `disable` | | 只对模块 |
| `load` / `unload` | | 只对脚本 |

## script

| 函数 | 说明 |
|---|---|
| `script.module{name, category="Scripts", key, description, enabled=false}` | 注册模块，返回模块句柄 `m`。`enabled=true` 表示第一次加载时默认开启 |
| `script.hud{name, x, y, width, height, title, visible, draw}` | 注册独立 HUD 元素（不绑定模块） |
| `script.command{name, aliases={}, usage, run=fn(args, line), complete=fn(args)}` | 注册 `.命令`；`run` 返回字符串会显示在聊天栏 |
| `script.on(event, fn)` / `script.off(event, [fn])` | 脚本级事件 |
| `script.info{author, version, description}` | 元信息（`.script info` 显示） |
| `script.log(...)` | 写游戏日志 |
| `script.error(...)` | 报告错误（聊天栏 + 日志） |
| `script.reload()` / `script.unload()` | 重载 / 卸载自己 |
| `script.name` / `script.dir` | 名字 / 所在目录 |
| `print(...)` | 输出到聊天栏（每秒最多 40 行，其余进日志） |

分类：`Combat Movement Player Misc Visual Accessories Display Performance Scripts`。

## 模块句柄 `m`

`m:enabled()` `m:setEnabled(b)` `m:toggle()` `m:setTag("文字")`（ArrayList 后缀）`m:key()` `m:setKey("R")`
`m:on(event, fn)` `m:off(event)` `m:hud{...}`（绑定到模块的 HUD：模块开着才显示，HUD 编辑器里开关它 = 开关模块）`m.raw`（Java 模块对象）

### 设置（模块和 HUD 句柄都有）

位置参数或一个选项表都行：`m:slider("Speed", 1, 0, 5, 0.1)` = `m:slider{name="Speed", default=1, min=0, max=5, step=0.1, visible=fn}`

| 函数 | get() 返回 |
|---|---|
| `slider(name, default, min, max, step)` | 数字 |
| `bool(name, default)` | 布尔 |
| `mode(name, {"A","B"}, default)` | 字符串（`s:is("A")`） |
| `text(name, default, numbersOnly)` | 字符串 |
| `color(name, default)` | ARGB 整数 |
| `multi(name, {"Players","Mobs"}, {"Players"})` | `{Players=true, Mobs=false}`（`s:has("Players")`） |
| `range(name, low, high, min, max, step)` | `{low, high}`（也有 `.low .high`） |

设置句柄：`s:get()` `s:set(v)` `s:visible(function() return ... end)` `s.name` `s.raw`。
设置出现在 ClickGUI / HUD 编辑器里，也能用 `.模块名 设置名 值` 修改；值、开关、按键、HUD 位置保存在 `scripts/scripts-state.json`，重载不丢。

## HUD 元素 `h`

`draw` 函数：`function h:draw(w, hh, partialTicks)`，坐标是元素的局部坐标（左上角 0,0），编辑器里的缩放已经应用。
在 `draw` 里改 `self.width` / `self.height` 就能改变尺寸（编辑器的框跟着变）。

初始位置 `x`/`y`：0~1 = 屏幕比例；大于 1 = 像素；负数 = 从右 / 下边算（`x = -4` 贴右边）。

`h:pos()` `h:setPos(x, y)` `h:setSize(w, hh)` `h:visible()` `h:setVisible(b)` `h:scale()` + 上面的设置函数。

## draw（2D）

颜色：ARGB 整数（`0xFFRRGGBB`，`-1` = 白）、`"#RRGGBB"` / `"#RRGGBBAA"`、`{r, g, b, a}`。

| 函数 | 说明 |
|---|---|
| `rect(x, y, w, h, c)` | 矩形 |
| `round(x, y, w, h, radius, c)` | 圆角矩形（抗锯齿着色器） |
| `outline(x, y, w, h, radius, thickness, lineColor, [fillColor])` | 圆角描边 |
| `border(x, y, w, h, thickness, c)` | 直角边框 |
| `gradient(x, y, w, h, c1, c2, vertical, radius)` | 两色渐变 |
| `gradient4(x, y, w, h, radius, topLeft, topRight, bottomLeft, bottomRight)` | 四角渐变 |
| `circle(cx, cy, r, c)` / `ring(cx, cy, r, progress, thickness, c)` / `arc(cx, cy, r, from°, to°, thickness, c)` | 圆 / 进度环（从正上方顺时针）/ 弧 |
| `line(x1, y1, x2, y2, width, c)` / `triangle(...)` / `polygon({x1,y1,...}, c, filled, width)` | 线 / 三角形 / 多边形 |
| `text(s, x, y, c, [字体|字号|选项], [字号|字体])` → 宽度 | 选项：`{font, size, shadow, align="left|center|right", valign="top|middle|bottom"}`；支持 § 颜色码和中文 |
| `textWidth(s, [字体], [字号])` / `textHeight([字体], [字号])` | |
| `font(name, size)` → `f:draw(s, x, y, c, opts)` `f:width(s)` `f:height()` | 字体句柄 |
| `item(stack, x, y, size=16, overlay=true)` | 物品（ItemStack 或 inventory 返回的表） |
| `head(entity或名字, x, y, size, hat=true, alpha=1)` | 玩家头像 |
| `entity(entity, x, y, size, [lookX, lookY])` | 3D 实体模型（x,y 是脚底），默认看向鼠标 |
| `image(路径|URL|资源, x, y, w, h, tint)` → 是否画出 / `imageSize(...)` | 图片（相对脚本目录；URL 后台下载） |
| `push()` `pop()` `translate(x, y)` `scale(k)` `rotate(度, cx, cy)` | 变换（忘了 pop 会自动补） |
| `scissor(x, y, w, h, [fn])` / `endScissor()` | 裁剪 |
| `panel(x, y, w, h, radius=5, color=主题底色, blur=true, shadow=true)` | 和内置 HUD 一样的底板（跟随 PostProcessing 的模糊 / 阴影） |
| `blur(x, y, w, h, r)` / `shadow(x, y, w, h, r)` | 只加模糊 / 阴影区域 |
| `mouse()` → x, y / `hover(x, y, w, h)` | 鼠标（局部坐标） |
| `width()` `height()` `scaleFactor()` `editing()` | 屏幕尺寸、HUD 编辑器是否打开 |

字体：`minecraft`（原版）、`interMedium`（默认）、`interBold` `interSemiBold` `interRegular` `psRegular` `psBold` `MuseBold` `harmony` … 别名 `inter bold semibold regular product museo`。字号 16 ≈ 原版字高。

## render（3D，在 render3D 里用）

`box(x1,y1,z1, x2,y2,z2, c, outline=true, fill=false)` `block(x, y, z, c, outline, fill)` `entity(e, c, outline, fill, expand=0.1)`
`line(x1,y1,z1, x2,y2,z2, width, c)` `tracer(e | x,y,z, c, width)`
`project(x, y, z)` / `project(entity, [yOffset])` → 屏幕 x, y（看不见时 nil，2D 里也能用）
`lerpPos(entity)` → 插值坐标；`partialTicks()`；`camera()` → 相机坐标

## color

`rgb(r,g,b,[a])` `hex("#RRGGBB")` `hsb(h,s,b,[a])` `theme([i])`（Interface 主题色）`theme2()` `main()` `background([alpha])`
`rainbow([offset], [speed], [sat], [bri])` `astolfo(delay, offset, index)` `mix(c1, c2, t)` `fade(c1, c2, speed, offset)`
`alpha(c, 0..255)` `opacity(c, 0..1)` `darker(c, k)` `brighter(c, k)` `health(entity | 0..1)` `unpack(c)` → r,g,b,a `toHex(c)`
常量：`WHITE BLACK RED GREEN BLUE YELLOW GRAY TRANSPARENT`

## client

`print(s)`（本地）`message(s)`（本地，带客户端前缀）`chat(s)` / `send(s)`（发到服务器）`command("toggle Sprint")`
`notify(title, text, "info|okay|notify|warning", seconds)`
`sendPacket(p)` `sendPacketNoEvent(p)` `receivePacket(p)`
`fps()` `latency()`（延迟毫秒）`server()` `singleplayer()` `inGame()` `screen()` → 界面类名 `gui()` `openScreen(gui)` `closeScreen()`
`timer()` `setTimer(speed)` `sound("random.orb", pitch)` `clipboard()` `setClipboard(s)` `time()` `nanoTime()`
`schedule(fn)`：放到主线程执行 · `isFriend(e|name)` `addFriend` `removeFriend` `isBot(player)` `isTeam(e)` `target()`（KillAura 目标）
`mc()` / 全局 `mc`：Minecraft 实例 · `name` `version` `dataDir`

## player（本地玩家；`player.raw()` 是 EntityPlayerSP）

`exists()` `name()` `pos()` `lastPos()` `blockPos()` `setPos(x,y,z)` `motion()` `setMotion(x,y,z)`（nil 分量不变）
`rotation()` `setRotation(yaw, pitch)` `silentRotate(yaw, pitch, "silent|strict|off")`（只发服务器，每 tick 调用）`serverRotation()` `rotationsTo(e | x,y,z)`
`onGround()` `moving()` `speed()` `bps()` `strafe([speed])` `direction()` `jump()`
`health()` `maxHealth()` `absorption()` `food()` `saturation()` `armor()` `hurtTime()` `fallDistance()` `ticksExisted()` `potion(id)` → 等级, 剩余 tick
`sprinting()` `setSprinting(b)` `sneaking()` `using()` `blocking()` `swing()` `attack(e)` `useItem()` `stopUsing()`
`distance(e | x,y,z)` `eyeHeight()` `dimension()` `gamemode()` `inWater()` `inLava()` `onLadder()` `collided()`

## world

`raw()` `players()` `entities()` `living()` `tileEntities()` `entity(id)` `nearest(range, "player"|fn)`
`block(x,y,z)` → 名字, Block `blockId()` `isAir()` `blockState()` `mouseOver()` `raycast(x1,y1,z1, x2,y2,z2, liquids)`
命中表：`{type="block|entity|miss", x, y, z, block, side, hitX, hitY, hitZ, entity, raw}`
`time()` `raining()` `tabList()` → `{{name, display, ping, gamemode, raw}}` `sidebar()` → 标题, 行列表

## inventory

物品表：`{name, id, count, damage, maxDamage, display, type="sword|tool|armor|block|food|item", enchants={sharpness=2,...}, raw}`，空格子是 nil。
`slot()` `setSlot(0..8)` `held()` `stack(0..35)` `armor(0头..3脚)` `find(name | fn, hotbarOnly)` → 槽位, 物品 `count(name)`
`click(slot, button, mode)` `container()` → `{title, size, slots, windowId, chest, raw}` `containerStack(i)` `open()` `close()`

## input

`keyDown("R" | 键码)` `mouseDown(0|1|2)` `keyName(code)` `keyCode("R")` `binding("jump")` `setBinding("jump", true)` `bindingKey(name)` `chatOpen()` `inGui()`
绑定名：`forward back left right jump sneak sprint attack use drop inventory pick tab`

## packet

`name(p)` `is(p, "C03", "S12PacketEntityVelocity", ...)`（前缀匹配，C03 也匹配 C04/C05/C06）`outgoing(p)`
`get(p, "field")` `set(p, "field", v)`（含 private 字段）`fields(p)` `class("C0APacketAnimation")` → 类（`.new(...)` 构造）

## modules / hud（控制客户端自己的模块和 HUD）

`modules.enabled(name)` `enable` `disable` `toggle` `setEnabled(name, b)` `exists` `list([分类])` `categories()` `info(name)`
`modules.get("KillAura", "Range")` `modules.set("KillAura", "Range", 3.2)` `settings(name)` → `{{name, type, value, min, max, modes, ...}}`
`key(name)` `setKey(name, "R")` `setHidden(name, b)` `tag(name)` `raw(name)` → Java 模块对象（公有字段 / 方法直接用）

`hud.list()` → `{{id, title, type, visible, x, y, width, height}}`（HUD 编辑器里的所有元素，包括内置的和脚本的）
`hud.show(id)` `hide(id)` `setVisible(id, b)` `move(id, x, y)` `bounds(id)` `get(id, 设置)` `set(id, 设置, 值)` `settings(id)`
`hud.vanilla(part, false)` 隐藏原版 HUD 的一部分，`hud.vanilla(part)` 查询；脚本卸载时自动恢复。
部分：`crosshair hotbar stats(血量/护甲/饥饿/氧气) exp bossbar itemName title actionbar scoreboard chat tablist vignette`

## timer / storage / util / json / http

`timer.after(ms, fn)` `timer.every(ms, fn)` → id，`timer.cancel(id)` `timer.count()` `timer.now()`
`timer.stopwatch()` → `w:elapsed()` `w:reset()` `w:passed(ms)`
`task(fn)` + `sleep(ticks)`：按 tick 等待的顺序逻辑（协程；不要在 task 里画东西）

`storage.get(key, default)` `set(key, v)` `remove(key)` `all()` `clear()` `save()` — 每个脚本一个 JSON 文件（`scripts/data/`），自动存盘

`util.lerp(a,b,t)` `clamp(v,lo,hi)` `approach(cur, target, step)` `anim(key, target, speed, [start])`（和帧率无关的平滑动画）
`util.ease("outCubic", t)`（`linear inQuad outQuad inOutQuad inCubic outCubic inOutCubic outQuint outExpo outBack outElastic outBounce outSine inOutSine`）
`round(v, digits)` `random(a,b)` `randomInt(a,b)` `wrapDegrees(d)` `stripColor(s)` `formatTime(ms)` `split(s, sep)` `trim` `startsWith` `endsWith` `contains`
`base64` `unbase64` `md5` `sha256` `uuid()` `readFile(path)` `writeFile(path, s, append)` `exists(path)` `listFiles(dir)`（相对脚本目录）

`json.encode(t, pretty)` `json.decode(s)`

`http.get(url, function(body, status, headers) end, [headers])` `http.post(url, body或表, cb, [headers])` `http.request{method, url, body, headers, callback}`
请求在后台线程，回调在主线程；失败时 `body = nil, status = 0`。

prelude：`dump(v)` `printf(fmt, ...)` `string.split/trim/startsWith/endsWith` `table.contains/keys/copy/map/filter` `math.clamp/lerp/round`

## Java / Minecraft 原版 API

所有 Java 对象可以直接用：方法 `obj:method(...)`，公有字段 `obj.field`。客户端是 MCP 名字（`mc.thePlayer`、`posX`、`getHealth()`）。

```lua
local p = mc.thePlayer
print(p.posX, p:getHealth(), p.inventory.currentItem)
local Vec3 = java.class("net.minecraft.util.Vec3")
local v = Vec3.new(1, 2, 3)                 -- 构造用 .new
local System = java.class("java.lang.System")
print(System:currentTimeMillis())           -- 静态方法用 :
client.sendPacket(packet.class("C0APacketAnimation").new())
```

| 函数 | 说明 |
|---|---|
| `java.class(name)` / `java.import` | 类 |
| `java.new(类或类名, ...)` | 构造 |
| `java.get(obj, "field")` / `java.set(obj, "field", v)` | 读写字段（含 private、父类；obj 是类时为静态字段） |
| `java.call(obj, "method", ...)` | 调用方法（含 private） |
| `java.fields(obj)` / `java.methods(obj)` | 列出字段值 / 方法名 |
| `java.list(collection | array | map)` | 转成 Lua 表 |
| `java.array("float", {1, 2})` | 建 Java 数组 |
| `java.proxy("java.lang.Runnable", {run = function() end})` | 用 Lua 表实现接口 |
| `java.instanceof(obj, "类名")` `java.className(obj, simple)` | |

Java 数组下标从 1 开始（LuaJ 的规则）；`nil` 就是 Java 的 null。

## 线程和安全

- 脚本在主线程运行；`packetReceive` / `chat` 在网络线程。在这两个事件里碰世界、界面、聊天栏要包在 `client.schedule(fn)` 里。
- 死循环保护：一次回调超过 2 秒（加载 10 秒）会停掉脚本（关掉它的模块），聊天栏提示，改完 `.script reload 名字`。`pcall` 拦不住这个超时。
- 5 秒内报错超过 100 次也会停掉脚本（通常是每帧都在报同一个错）。错误信息带 `文件:行号`，完整内容在 `logs/latest.log`。
- 脚本有完整的 Java / 文件访问权限，只运行你信任的脚本。

## 给内置模块加模式：防砍动画、Scaffold 计数器

脚本可以往 **Visuals → Animations 的 Block Anim** 和 **Movement → Scaffold 的 Counter** 里加模式，选法和内置模式一样。
返回的模式句柄可以加设置（`slider bool mode text color multi range`），这些设置显示在 Animations / Scaffold 的设置里，**只在选中这个模式时出现**，值随脚本保存。

```lua
local anim = animations.block("My Anim", function(ctx, mode)
  ctx:transform(ctx.equip, 0)      -- 原版手持位置（equip, swing）
  ctx:block()                      -- 原版举剑防砍姿势；ctx:vanilla() = 两者一起
  ctx:rotate(-ctx.swingSin * mode:setting("Tilt"), 1, 0, 0)
end)
anim:slider("Tilt", 30, 0, 90, 1)

scaffold.counter("My Counter", function(ctx, mode)
  draw.text(ctx.blocks .. " blocks", ctx.cx, ctx.cy + 20, color.opacity(-1, ctx.anim), { align = "center" })
end)
```

| | 防砍动画 ctx | 计数器 ctx |
|---|---|---|
| 数值 | `swing`（0..1）`swingSin` `swingSq` `equip` `time` `partialTicks` `item` | `blocks`（全部方块）`stack`（当前这组）`slot` `item` `anim`（0..1 淡入淡出）`enabled` `cx cy width height partialTicks` |
| 方法 | `ctx:transform([equip],[swing])` `ctx:block()` `ctx:vanilla()` `ctx:translate(x,y,z)` `ctx:rotate(deg,x,y,z)` `ctx:scale(k | x,y,z)` | 用 `draw.*` 画（屏幕坐标） |

- 第二个参数 `mode` 是模式句柄：`mode:setting("Tilt")` 读设置，`mode:selected()` 是否选中，`mode:select()` 选中它。
- 动画在已经做过 Animations 的 Block-X/Y/Z 偏移之后调用；脚本出错时这一帧按原版画。
- 模式名不能和内置模式重名；脚本没加载时选中的模式会记住，加载后自动选回来。
- 示例：`examples/block_anim.lua`、`examples/scaffold_counter.lua`。

## 自定义内置 HUD（Island、ArrayList、通知 ...）

`hud.style(目标, 样式名, fn)` 给内置 HUD 加样式，样式出现在**该 HUD 原来的样式下拉**里；选中后内置画法（包括模糊/阴影遮罩）整个换成脚本，取消选择就回到内置。和其他模式一样，返回的句柄可以加只在选中时显示的设置。

| 目标 | 设置位置 | 坐标 | ctx 数据 |
|---|---|---|---|
| `island` | Display → Island → Style | 屏幕 | `kind`（idle/scaffold/notification/toggles/music/label ...）`title description extra progress count flag item image chips{module,enabled} offset bps type` |
| `arraylist` | Display → Arraylist → Styles | 屏幕 | `modules{name,tag,category,enabled,anim}`（按宽度排好，`anim` 是开关的淡入淡出）`offsetX offsetY scale`（HUD 编辑器里的位置） |
| `notifications` | Display → Notifications → Mode | 屏幕 | `list{title,description,type,color,progress（剩余时间）,anim,toggle}` |
| `scoreboard` | Display → Scoreboard → Style | 屏幕 | `title lines{text,score}` |
| `keybind` | Display → Key Bind → Mode | 局部 | `modules{name,key,enabled,category}` |
| `playerlist` | Display → PlayerList → Style | 局部 | `players{name,display,health,maxHealth,absorption,armor,hurtTime,distance,held,friend,raw}` |
| `targethud` | Display → TargetHUD → Mode | 局部 | `target`、`targets{...同上, anim}` |
| `potion` | Display → Potion HUD → Mode | 局部 | `effects{name,level,duration,time,id,good,color}` |
| `armor` | Display → Armor HUD → Style | 局部 | `armor[1..4]`（头→脚）`held` |
| `progressbar` | Display → Progress Bar → Style | 局部 | `rows{title,value,progress,anim}` |

- 所有 ctx 都有 `screenWidth screenHeight time editing`（HUD 编辑器是否打开）。
- **局部**坐标的 HUD 在 HUD 编辑器里的位置和缩放上画（左上角 0,0）；把 `ctx.width` / `ctx.height` 设成实际大小，编辑器的框跟着变。**屏幕**坐标的自己决定位置（arraylist 可以加上 `ctx.offsetX/offsetY` 跟随编辑器拖动）。
- ClickGUI 打开时灵动岛要显示设置卡片，这时照常用内置画法；脚本样式接管灵动岛时 Tab 列表交还给原版。

```lua
hud.style("island", "My Island", function(ctx, mode)
  local text = ctx.title ~= "" and ctx.title or "EdMoonlight"
  local w = util.anim("w", draw.textWidth(text, 15) + 24, 14)
  draw.panel((ctx.screenWidth - w) / 2, ctx.offset, w, 20, 10)
  draw.text(text, ctx.screenWidth / 2, ctx.offset + 10, -1, { align = "center", valign = "middle" })
end)
```

示例：`examples/hud_styles.lua`（灵动岛、ArrayList、通知、按键绑定、TargetHUD、记分板各一个样式）。

## Silent Chest View 动画 和 animation 库

ChestStealer（开 Silent + Silent Chest View）的设置里有 **View Animation**（内置 `Pop`）和 **Click Effect**（内置 `Ripple` / `None`），脚本可以往里加模式：

```lua
-- 弹出动画：返回 {value, alpha, scale, x, y}（都可省略），返回 nil = 用内置 Pop
chest.view("My Slide", function(ctx, mode)
  -- ctx.value 内置进度（0..1，打开时略过冲）ctx.alpha ctx.opening ctx.t（本次打开/关闭的 0..1）ctx.lidX ctx.lidY ctx.time
  local e = animation.ease(ctx.opening and "outBack" or "inCubic", ctx.opening and ctx.t or 1 - ctx.t)
  return { value = 1, alpha = e, y = -(1 - e) * 30 }
end)

-- 点击效果：每个被点的槽每帧调用一次，用 draw.* 画（屏幕坐标）
chest.click("My Click", function(ctx, mode)
  -- ctx.x ctx.y 槽中心 ctx.size 槽大小 ctx.progress 0..1 ctx.elapsed 毫秒 ctx.alpha 窗口透明度 ctx.slot ctx.item
  animation.ripple(ctx.x, ctx.y, ctx.size, ctx.progress, color.theme())   -- 内置波纹，可以叠加
end)
```

`animation.*` 是客户端自带的动画，脚本里任何地方都能用（HUD、模式回调 ...）：

| 函数 | 说明 |
|---|---|
| `ripple(cx, cy, size=18, progress, color)` | Silent Chest View 的点击波纹（放大的圆角方块，先亮后淡），时长常量 `animation.RIPPLE_MS` = 420 |
| `press(elapsedMs)` → 缩放 | 槽位按下：180ms 内缩小再弹回 |
| `popOpen(from, t)` `popClose(from, t)` `popAlpha(v)` `popScale(v)` | Silent Chest View 的弹出 / 收回曲线 |
| `pop([openMs=260], [closeMs=170])` → `p:open() p:close() p:set(bool) p:value() p:alpha() p:scale() p:visible()` | 封装好的弹出动画对象（和 Silent Chest View 同一曲线） |
| `tween(durationMs, easing)` → `w:forward() w:backward() w:toggle() w:value() w:progress() w:finished() w:set(v)` | 0↔1 定长过渡，换方向从当前值接着走 |
| `spring(start, stiffness=180, damping=18)` → `s:target(v) s:value() s:set(v) s:settled()` | 弹簧 |
| `ease(name, t)` `pulse(periodMs, [offset])` | 缓动（名字同 `util.ease`）/ 0..1..0 往复 |

示例：`examples/chest_view.lua`（Lua Slide 弹出、Lua Sparkle 点击效果、一个按住潜行弹出的 HUD 卡片）。

## 让 AI 帮你写

`scripts/AI_PROMPT.md` 是给 AI 看的英文说明（API 摘要和写法规则）。ClickGUI 的 Scripts 分类标题栏有 **AI Prompt** 按钮（或 `.script prompt`），点一下复制到剪贴板，粘贴给 AI 后描述想要的脚本即可。文件开头的 `RESPONSE LANGUAGE:` 决定 AI 用什么语言回答。同一标题栏还有 **Folder**（打开脚本目录）和 **Reload**（重载全部）。

## Raven B4 兼容 API

Raven B4（https://blowsy.gitbook.io/raven-b4）文档里的接口全部可用，写法从 Java 换成 Lua：

| Raven（Java） | EdMoonlight（Lua） |
|---|---|
| `void onPreUpdate() { }` | `function onPreUpdate() end` |
| `boolean onPacketSent(CPacket p) { return true; }` | `function onPacketSent(p) return true end`（返回 false 取消） |
| `entity.getHealth()` | `entity:getHealth()` |
| `new Vec3(1, 2, 3)` | `Vec3(1, 2, 3)` 或 `Vec3.new(1, 2, 3)` |
| `C03 c03 = (C03) packet; c03.ground` | 不用转换，直接 `p.ground`（`p.name` 是包名） |
| `client.async(() -> { ... })` | `client.async(function() ... end)` |
| `List<Entity>` / `float[]` | Lua 表，下标从 1 开始（`rot[1]` 是 yaw） |

- **事件**：`onLoad onEnable onDisable onPreUpdate onPreMotion(state) onPostMotion onPrePlayerInput(input) onPostPlayerInput onPlayerMove(motion)`
  `onPacketSent(p) onPacketReceived(p) onChat(msg) onKeyPress(char, code) onMouse(button, state) onRenderTick(pt) onRenderWorld(pt)`
  `onWorldJoin(entity) onDisconnect onGuiUpdate(name, opened) onAttackEntity(target, attacker) onAntiCheatFlag(flag, entity) getRotations()`
- 只要脚本定义了上面任何一个全局函数，就会有一个**以脚本文件名命名的模块**（Scripts 分类）。这些事件只在模块开着时调用；`onLoad` 在加载时调用一次，在里面用 `modules.registerButton / registerSlider / registerDescription / registerGroup / registerKey` 注册设置。
- `onPreMotion(state)` 的 `state.x y z yaw pitch onGround isSprinting isSneaking` 可以改；`onPrePlayerInput(input)` 的 `input.forward strafe jump sneak` 可以改；`onPlayerMove(motion)` 的 `motion.x y z` 可以改。
- `getRotations()` 返回 `{yaw, pitch}` 就这一 tick 静默转头，在里面调用 `client.enableMovementFix()` 会修正移动方向。
- 函数库：`client render world inventory keybinds modules config bridge util gl`（和 EdMoonlight 自己的同名库合并：参数对得上 Raven 写法时用 Raven 的实现）。
- 对象：`Vec3 Entity ItemStack Block TileEntity NetworkPlayer PlayerState Image Json Request Response Message Simulation` 和包 `C01 C02 C03 C07 C08 C09 C0A C0B C0D C0E C0F C10 C13 C16 S02 S06 S08 S09 S12 S23 S25 S27 S29 S2A S3E S45`。
- 和 EdMoonlight 写法的区别：`client.chat(s)` 是**发到服务器**（Raven 的意思），本地提示用 `client.print(s)`（或带客户端前缀的 `client.message(s)`）；`client.ping()` 是播放提示音，延迟用 `client.latency()`。
- `Request:fetch()` 和 `client.sleep(ms)` 会阻塞当前线程，放在 `client.async` 里用；等待期间不占用脚本锁，主线程照常调用脚本。
- 没有对应功能、返回空值的：`modules.getLagRangeTarget / getAimAssistTarget / getWhitelistedBedPos`、`client.getUID`（0）、`world.getMode`（""）、`http` 的 `load - "URL"` 远程加载。

```lua
-- Raven 风格的例子
function onLoad()
  modules.registerSlider("Range", "", 3.0, 3.0, 6.0, 0.1)
  modules.registerButton("Players only", true)
end

function onPreMotion(state)
  local target = modules.getKillAuraTarget()
  if target and modules.getButton(script.name, "Players only") and not target.isPlayer then return end
  if target then
    local rot = client.getRotationsToEntity(target)
    state.yaw, state.pitch = rot[1], rot[2]
  end
end

function onRenderTick(pt)
  render.text("Range " .. modules.getSlider(script.name, "Range"), 5, 5, 1, -1, true)
end
```
