# worker gui: notes

## Status
- `port/check.sh gui <gui prefixes> wtf/moonlight/gui/ext` → 0 errors.

## Hooks (mixin package `wtf.moonlight.mixin.gui`, config `edmoonlight.gui.mixins.json`)
| HookHandler | 26.2 site |
|---|---|
| onGameLoaded | `Minecraft.onGameLoadFinished`, before `showScreen.run()` |
| onGameStop | `Minecraft.exitWorldAndClose` HEAD (normal quit; 1.8 shutdownMinecraftApplet) |
| afterFrame | `Minecraft.runTick` after `GameRenderer.render` |
| replaceScreen / screenChanged | `Gui.setScreen` (PUTFIELD screen / TAIL) |
| fullscreenToggle | `Window.toggleFullScreen` HEAD/TAIL |
| screenRender, screenText | `Screen.extractRenderStateWithTooltipAndSubtitles` |
| screenBackground | `Screen.extractBackground` HEAD |
| widgetRender | `AbstractWidget.extractRenderState` wraps `extractWidgetRenderState` |
| guiText | `GuiGraphicsExtractor.text(Font, FormattedCharSequence, int, int, int, boolean)` (all text overloads end here) |
| menuList / listItems / listSelection | `AbstractSelectionList.extractListBackground/extractListSeparators`, `extractListItems`, `extractSelection` |
| screenMouseClicked/Released/Dragged/Scrolled, onScroll | `MouseHandler.onButton/onMove/onScroll` |
| menuJoin | `JoinMultiplayerScreen.join`, `WorldSelectionList.WorldListEntry.joinWorld` |
| window title | `Minecraft.createTitle` returns `Client.getWindowTitle()` once init ran (1.8 set it once; 26.2 rebuilds it on every screen change) |

NextGen's game-class additions (`edList`, `edOrbitStyle`, `edCursorPos`, `edSetUser`, ...) are duck interfaces in
`wtf.moonlight.gui.ext` implemented by the gui mixins (`XxxExt.of(obj).ed$...()`).

## Decisions / differences from 1.8
- Window title: see table.
- `Client.handleFastRender` (OptiFine Fast Render off) has nothing to act on in 26.2; dropped with a comment.
- `Client.initViaMCP`: ViaFabricPlus is a separate optional mod on Fabric; nothing to start.
- Data folder stays `EdMoonlight-NextGen` (NextGen choice); 1.8 data is imported once by `config/LegacyImport`.
  1.8's DataDirMigration (Moonlight → EdMoonlight) is covered by LegacyImport looking for the 1.8 folder.
- Alt manager e-mail/password login: 1.8 OpenAuth → MinecraftAuth 5 `CredentialsMsaAuthService` (same MS flow).
- `SessionManager.setSession`: rebuilds profile future, user API service and chat key manager (26.2 binds them to the user).
- Key codes in GUI code are GLFW codes; literal LWJGL numbers (14 = Back, 28 = Return, 1 = Escape) replaced by `Keyboard.KEY_*`.

## Requests sent
- coordinator: MinecraftAuth embed (done), `writeClasspath --rerun` bug, ClientHookHandler `gui.hud.getChat()`.
