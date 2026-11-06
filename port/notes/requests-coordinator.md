
## from gui
- **build.gradle**: add `embed('net.raphimc:MinecraftAuth:5.0.1-20260217.194827-4') { exclude group: 'com.google.code.gson', module: 'gson' }`
  (same line as MCP-Reborn/build.gradle; jar already in the Gradle cache). Used by `gui/main/alt/utils/AltLoginThread`
  for the 1.8 alt-manager e-mail/password Microsoft login (1.8 used vendored OpenAuth `loginWithCredentials`). Then refresh
  `build/client-classpath.txt`.
- done (coordinator): MinecraftAuth embedded, classpath refreshed

## from script
- **mixin/player LocalPlayerMixin (sendPosition)**: once MotionEvent has `Boolean sprinting/sneaking` (requested from gui), use them like
  1.8 EntityPlayerSP.onUpdateWalkingPlayer lines 177-189: the sprint/shift state sent to the server is `event.sprinting != null ? event.sprinting : isSprinting()`
  (same for sneaking). Raven `onPreMotion` scripts set `isSprinting/isSneaking`.
- **hook sites for the script system** (1.8 game-source calls; please add to the shared mixins/hooks, script owns only `wtf.moonlight.script`):
  - `ClientLevel.addEntity` → `wtf.moonlight.script.RavenHooks.entityJoined(Entity)` (1.8 WorldClient 163)
  - incoming system/player chat (ClientPacketListener handleSystemChat / handlePlayerChat) → `if (!RavenHooks.chat(Component, boolean overlay)) cancel` (1.8 NetHandlerPlayClient 713)
  - mouse button press (MouseHandler.onButton, in game, before vanilla handling) → `if (!RavenHooks.mouse(button, pressed, 0)) cancel`; scroll → `RavenHooks.mouse(-1, false, wheel*120)` (1.8 Minecraft 1469)
  - after KeyboardInput.tick computes the move input (after MoveInputEvent) → `RavenHooks.postPlayerInput()` (1.8 MovementInputFromOptions 62)
  - Animations first-person block-anim `default:` branch (module/impl/visual/FirstPersonAnimations ~line 297, owner visual):
    `if (!wtf.moonlight.script.ScriptModes.blockAnim(this /*implements ScriptModes.BlockAnimHost*/, T.pose, equipProgress, swingProgress, partialTicks)) renderNightXBlock(...)`
  - vanilla HUD parts (Hud.extract*) gated by `wtf.moonlight.script.ScriptVanillaHud.show(ScriptVanillaHud.HOTBAR|CROSSHAIR|...)` (1.8 GuiIngame 114-310)
    and scoreboard `HudStyles.draw("scoreboard", c -> HudStyleData.scoreboard(c, objective))`.
- **build.gradle `writeClasspath`** has no declared inputs, so Gradle reports it UP-TO-DATE and `port/merge_aw.sh` leaves
  `build/client-classpath.txt` pointing at the previous remapped jar (new class-tweaker lines do not show up in check.sh).
  Fix: add `inputs.files(cp)` to the task (or `outputs.upToDateWhen { false }`), or call it with `--rerun` in merge_aw.sh.
  (gui ran `./gradlew writeClasspath --rerun` once as a workaround.)
- **hook/ClientHookHandler.java:289** (replaceScreen, used by gui's GuiMixin): `mc.gui.getChat()` → `mc.gui.hud.getChat()` on 26.2.
  (Lines 427/458 are render/visual's.) Also: gui now fires these HookHandler methods from `wtf.moonlight.mixin.gui`:
  onGameLoaded, onGameStop (Minecraft.exitWorldAndClose HEAD), afterFrame, replaceScreen, screenChanged, fullscreenToggle,
  screenRender, screenText, screenBackground, widgetRender, guiText, menuList, listItems, listSelection, screenMouse*,
  onScroll, menuJoin. Nobody else should add mixins for them.

## from visual
- **module/Categor.java**: add the 1.8 constant `Accessories("Accessories", "E"),` (1.8 Categor has it; check the exact icon letter in
  `Moonlight-src/.../module/Categor.java`). Used by `module/impl/accessories/*` and `ArrayListCards` category colour.
- **module/ModuleManager.java**: register the 1.8 HUD-split modules exactly as 1.8 does (1.8 lines ~221-247):
  `IslandHud, KeyBindHud, PlayerListHud, PotionHud, ArmorHud, NotificationHud, ProgressBarHud` (display) and
  `Headwear, Wings, Cape, Pet` (accessories). `Interface` is back to the 1.8 version (colours only); the HUD element
  settings moved to those modules like 1.8. (1.8 also migrates old Interface "Elements" config to the modules; port that
  wherever 1.8 does it if it is in config/module code.)

## from render
- resources: render copied `assets/moonlight/shaders/**` (client shaders, from MCP-Reborn). Fonts referenced by `gui/font/Fonts`
  (incl. 1.8 `southside/*`, `naven/*` TTFs from 1.8 `assets/minecraft/moonlight/font/`) still need to go to `src/client/resources/assets/moonlight/font/` in the resources step.
