# Porting brief (shared by all workers)

Goal: EdMoonlight client running on **Minecraft 26.2 Fabric** (Mojang names, Java 25), with **every feature and behaviour of the
1.8.9 client** `F:\moonlight\Moonlight\Moonlight-src\src\main\java\wtf\moonlight` (read-only). That 1.8.9 tree is the specification.

Project: `F:\moonlight\Moonlight\EdMoonlight nextgen` (git, branch main). Code lives in `src/client/java`. Read `docs/PORTING-26.2.md` first.

## Sources you use

| What | Where | Use it for |
|---|---|---|
| 1.8.9 client (the spec) | `Moonlight-src/src/main/java/wtf/moonlight/**` | behaviour, settings (names, defaults, ranges), timings, packet order, maths, Chinese comments |
| 1.8.9 game source | `Moonlight-src/src/main/java/net/minecraft/**` | what the 1.8 code called |
| NextGen 1.21.11 port | already copied into `src/client/java` (original in `port/legacy-1.21.11`) | **hints only** for 1.8 → modern API names. It is incomplete: 111 files missing (`port/missing-from-nextgen.txt`, copied raw from 1.8 into `src/client/java`, unported) and many files cut down (`port/truncated-in-nextgen.txt`: file, 1.8 lines, NextGen lines). Never trust a NextGen file to be complete. |
| 26.2 game source | `F:\moonlight\Moonlight\_tmp\ng262\src262\net\minecraft\**`, `...\src262\com\mojang\**` | ground truth for every class, method, field name. grep it. Never guess an API. |
| 1.21.11 game source | `F:\moonlight\Moonlight\_tmp\ng262\src12111\src\main\java\**` | to see what a NextGen call meant before 26.2 renamed it |
| API diff 1.21.11 → 26.2 | `F:\moonlight\Moonlight\_tmp\ng262\apidiff\<pkg.Class>.txt`, `_missing_classes.txt` | quick lookup of renamed/removed members |
| Fabric API sources | `~/.gradle/caches/modules-2/files-2.1/net.fabricmc.fabric-api/<module>/**/*-sources.jar` (unzip -p) | events (HudElementRegistry, WorldRenderEvents, ClientTickEvents...) |

## Per file

1. Open the 1.8 file and the current `src/client/java` file side by side. If the current file is missing a feature, setting, mode,
   branch or method that the 1.8 file has, **port it from the 1.8 code** (the result must behave like 1.8). Keep class name, package,
   public API, setting names/defaults, comments. Files in `missing-from-nextgen.txt` are raw 1.8 code: port the whole file.
2. Only change what 26.2 forces. Keep 1.8 timings, packet order and maths exactly (both the 1.8 and 1.21 attack mechanics stay).
3. No `@SuppressWarnings`, no commenting out features, no stubs that silently do nothing to make it compile. If something truly
   cannot exist on 26.2, implement the closest safe equivalent and write it to `port/notes/<worker>.md` under "Needs rewrite / decision".
4. No `net.minecraftforge`, no MCP/Searge names (`func_*`, `field_*`), no Yarn names, no raw `GL11`/`GL20`/`GlStateManager` calls
   (26.2 has OpenGL and Vulkan backends): draw through the client's render API (`wtf.moonlight.util.render.*`, owned by worker
   `render`) or 26.2 `RenderPipeline`/`GpuDevice`/`GuiGraphicsExtractor`.

## 26.2 facts (verified)

- `GuiGraphics` → `GuiGraphicsExtractor` (`drawString`→`text`, `drawCenteredString`→`centeredText`, `renderItem`→`item`,
  `renderItemDecorations`→`itemDecorations`, `renderOutline`→`outline`, `hLine/vLine`→`horizontalLine/verticalLine`).
  `Screen.render` → `extractRenderState`, `renderBackground` → `extractBackground`. A global rename pass already ran
  (`port/global_renames.py`): it also hit AWT `Graphics2D g.drawString` in a few font files, fix those back where you see them.
- Screens: `mc.gui.screen()` / `mc.gui.setScreen(s)` (the old in-game HUD is `mc.gui.hud`, class `Hud`).
- `GameRenderer.mainCamera()`, `mainRenderTarget()`, `renderBuffers()`, `lighting()`, `featureRenderDispatcher()`; `mc.hasSingleplayerServer()`.
- Attack is its own packet `ServerboundAttackPacket(entityId)`; `ServerboundInteractPacket(entityId, hand, location, usingSecondaryAction)`,
  `ClientboundSetEntityMotionPacket(id, movement)`, `ServerboundContainerClickPacket`, `ClientboundPlayerPositionPacket(id, change, relatives)` are records.
  `ClickType` → `ContainerInput` (same constants).
- Client additions to vanilla classes (already implemented, use them): `entity.ed()` (`offGroundTicks`, `onGroundTicks`, `ticksSince*`,
  `lastLastTickPos*`, `rotationPitchHead`, `prevRotationPitchHead`, `healthAnimation()`), `entity.getLookCustom/rayTraceCustom/isInWeb/setInWeb/setStepHeight`,
  `localPlayer.edPlayer()` (`omniSprint`, `pickRange`), `BlockPos.offset(Direction)/up/down/add/getBlock/equalsBlockPos`,
  `BlockPosExt.of(entity)` instead of `new BlockPos(entity)`, `HitResult.getBlockPos/getDirection/getEntity`,
  `connection.sendPacketNoEvent(p)` (ClientPacketListener and Connection), `gameMode.onPlayerRightClick(...)/getIsHittingBlock()`.
  See `src/client/java/wtf/moonlight/core/ext`. Events fired by mixins: see `wtf/moonlight/mixin/**` and `docs/PORTING-26.2.md`.

## Ownership (do not edit files outside yours)

Each worker owns path prefixes under `src/client/java/` (listed in its task). Need something in a file you don't own? Append a
request to `port/notes/requests-<owner>.md` (what, why, exact signature) and continue with other files; owners check their request
file regularly. Shared files you may NOT edit: `core/ext/**`, `mixin/{client,entity,player,network,misc}/**`, `hook/Hooks.java`,
`fabric.mod.json`, `edmoonlight.client.mixins.json`, `build.gradle` (ask the coordinator in `port/notes/requests-coordinator.md`).

- Access wideners: put lines (`accessible field|method|class ...`, `mutable field ...`, official names, `classTweaker v1` syntax) in
  your own `port/aw/<worker>.txt`, then run `port/merge_aw.sh` (merges all fragments and refreshes the classpath; ~1 min; if Gradle is
  locked by another worker, wait and retry). Prefer public API; widen only what you really need.
- Mixins: only in your package `wtf.moonlight.mixin.<worker>` registered in `src/client/resources/edmoonlight.<worker>.mixins.json`.
  Prefer a Fabric API event if one exists. Every target/descriptor must exist in the 26.2 source. Fire the existing event/hook the
  client expects (see `hook/HookHandler.java`, `ClientHookHandler.java`, and where NextGen called it: `F:\moonlight\Moonlight\_tmp\ng262\game.diff`,
  `_tmp/ng262/hooksites.txt`).

## Checking

`port/check.sh <yourname> <prefix> [<prefix>...]` compiles the whole tree with javac (≈30–60 s, parallel-safe) and prints only errors
in your prefixes; exit 0 = your files compile. Errors elsewhere are other workers' business. Do not run Gradle `build`/`runClient`
(the coordinator does integration). Commit nothing; the coordinator commits.

## Report

At the end write `port/notes/<worker>.md`: files done, 1.8 features you restored that NextGen had dropped, anything rewritten
differently from 1.8 and why, open problems. Your final message: a short summary (the coordinator reads it).
