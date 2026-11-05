# EdMoonlight → Minecraft 26.2 Fabric：移植状态

## 来源

基于 EdMoonlight NextGen（`MCP-Reborn`，1.21.11，Mojang 官方名，commit `80621b2`）移植，**不直接从 1.8.9 移植**：
NextGen 已经把 1.8.9 的 MCP 名称、渲染和功能换成了 1.21 写法，1.21.11 → 26.2 的差距比 1.8.9 → 26.2 小得多。

| | NextGen 1.21.11 | 26.2 Fabric（本工程） |
|---|---|---|
| 游戏钩子 | 直接改游戏源码（52 个文件，约 150 处 `Hooks.*`） | Mixin（`wtf.moonlight.mixin.*`）+ Fabric 事件 |
| 新增成员（`offGroundTicks`、`BlockPos.add`…） | 直接加进游戏类 | Loom 接口注入 `wtf.moonlight.core.ext.*Ext`（`fabric.mod.json` → `loom:injected_interfaces`），字段放在 `ed()` / `edPlayer()` 数据对象里 |
| 私有成员 | 改源码 | `edmoonlight.classtweaker`（访问加宽） |
| 优化模组 Sodium/Lithium/Iris/… | 源码内嵌 + 自制 Mixin 启动器 | 不内嵌：作为独立模组安装（`fabric.mod.json` 的 `recommends`）；`wtf.moonlight.launch.*`、Fabric Loader/API shim、`EmbeddedResourcePack` 全部删除（Fabric 原生提供） |
| ViaFabricPlus | 内嵌 | 可选的独立模组；只编译依赖 `viaversion-common`（compileOnly） |
| Fabric API | — | 只引入用到的模块（见 `build.gradle`），不依赖总包 |

## 目录

- `src/client/java`：已经能在 26.2 下编译的代码（只放这里的才会进 jar）。
- `port/legacy-1.21.11`：还没移植的 NextGen 客户端（597 个文件）。每移植完一个包就挪到 `src/client/java`，编译通过后再提交。
- `port/apidiff.py`：按类列出 1.21.11 → 26.2 的 API 差异（客户端 import 到的 376 个游戏类，其中 139 个有改动、15 个已删除），输出到 `apidiff/`。
- `port/hooksites.py`：NextGen 每个钩子所在的 1.21.11 方法，以及 26.2 里是否还有这个方法。
- 两个脚本需要 `_tmp/ng262/src12111`（`git -C MCP-Reborn archive 983bf94`）和 `_tmp/ng262/src262`（`./gradlew genSources` 生成的源码 jar 解压）。

## 已完成（已构建，Mixin 审计通过）

- 骨架：Loom 1.19（26.1+ 不再混淆，不 remap）、Java 25、`splitEnvironmentSourceSets`、仅 client 入口点。
- 核心：`com.cubk` 事件总线、`wtf.moonlight.events.*`、`Hooks` / `HookHandler`。
- 游戏玩法钩子 Mixin（12 个）：Entity（计时器、PreStep/PostStep、Strafe、Look）、LivingEntity（Jump/AfterJump、MoveMath、挥手时长、头部俯仰、SilentView 身体）、Player（SafeWalk、KeepSprint）、LocalPlayer（PlayerTick、Motion/sendPosition、Update、SlowDown、Sprint、Omni、Move、拾取距离）、KeyboardInput（MoveInput）、Connection（Packet 收/发、wire、sendPacketNoEvent）、ClientPacketListener（Velocity、Teleport、Explosion、SendMessage）、MultiPlayerGameMode（Attack）、Minecraft（RightClick、World）、KeyboardHandler（KeyPress/Release）。TickEvent 用 Fabric `ClientTickEvents.START_CLIENT_TICK`，不用 Mixin。
- 验证：`./gradlew runClient -Paudit` 启动时强制应用全部 Mixin（`defaultRequire: 1`，任何注入点找不到都会失败），然后退出。

## 26.2 的 API 断裂（已核实）

- `GuiGraphics` → `GuiGraphicsExtractor`（`drawString` → `text`、`renderItem` → `item`…）；`Screen.render` → `extractRenderState`，`renderBackground` → `extractBackground`。
- 屏幕：`mc.screen` / `mc.setScreen(x)` → `mc.gui.screen()` / `mc.gui.setScreen(x)`；原来的 HUD `Gui` 拆成了 `Gui`（屏幕/覆盖层）+ `Hud`。
- 攻击单独成包 `ServerboundAttackPacket`；`ServerboundInteractPacket`、`ClientboundSetEntityMotionPacket`（`id()`/`movement()`）、`ServerboundContainerClickPacket` 都变成了 record；`ClickType` → `ContainerInput`。
- 渲染：`DepthTestFunction`/`SourceFactor`/`DestFactor`、`LightTexture`、`CachedOrthoProjectionMatrixBuffer`、`CameraRenderState`、`ItemRenderer`、`BakedQuad`、`BlockStateModel` 已删除；`RenderPipeline.Builder` 的 `withSampler/withUniform/withBlend` 改了。26.2 有 OpenGL 和 Vulkan 两套后端，所以客户端只能经 `RenderPipeline` / `GpuDevice` 画，不能直接调 GL11。
- 渲染/界面钩子在 26.2 里大多已不存在（`hooksites.py` 里标 GONE 的：`Camera.setup`、`Screen.renderWithTooltipAndSubtitles`、`ChatComponent.render`、`AbstractSelectionList.renderWidget`、`Gui.renderTitle`、`LevelRenderer.extractBlockDestroyAnimation`、`LightTexture`、`GameRenderer.getProjectionMatrix`…），需要对着 26.2 的提取/提交（extract/submit）流程重新找注入点。

## 剩余工作（按顺序）

1. **渲染引擎**：`util/render/engine`（Draw2D/Draw3D/BlurEngine/Projection）、`gui/font/FontRenderer`、`util/render/legacy`，改写到 `GuiGraphicsExtractor` 和 26.2 的 `RenderPipeline`。几乎所有 HUD/GUI/ESP 都依赖这一层，必须最先做。
2. 模块 / 设置 / 配置 / 命令系统、`component`、`util`（除 render 外）：大多是机械改名（屏幕 API、record 访问器、`ed()` 字段、`BlockPosExt.of(entity)` 代替 `new BlockPos(entity)`）。
3. 战斗与移动模块：适配 `ServerboundAttackPacket` 和 `ContainerInput`，保留 1.8 / 1.21 两套攻击机制。
4. 渲染/界面钩子 Mixin（上面标 GONE 的那些）+ HUD 改用 Fabric `HudElementRegistry`。
5. GUI（ClickGUI、主菜单、账号管理）、音乐（重新加回 `embed` 的 javacv/ffmpeg）、IngameIME（native DLL）。
6. 包结构：按功能域整理（`feature.*` / `core.*` / `util.*`）。这一步放在全部编译通过之后，避免同一批文件改两次。
7. 资源：`assets/moonlight`（NextGen 里 73 MB），只保留代码实际引用到的。

## 构建

```bash
export JAVA_HOME=<JDK 25>          # Loom 1.19 必须用 Java 25 运行 Gradle
./gradlew build                    # build/libs/edmoonlight-<ver>.jar
./gradlew runClient -Paudit        # 验证全部 Mixin 目标
```
