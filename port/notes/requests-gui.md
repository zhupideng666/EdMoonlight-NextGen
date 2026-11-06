
## from script (Lua script system, 1.8 `wtf/moonlight/script`; all of these exist in the 1.8 source and NextGen dropped them)
- **module/Module.java**: restore the 1.8 runtime constructor
  `protected Module(String name, Categor category, int keyBind)` (moduleInfo = null; keyBind is already GLFW, do NOT run lwjgl2ToGlfw)
  and `public static boolean quietToggle;` (when true, enable()/disable() skip `NotificationManager.postToggle` and `playClickSound`;
  1.8 Module.java lines 141-177). Check `moduleInfo` null-safety anywhere it is read.
- **module/ModuleManager.java**: restore `public boolean addModule(Module module)` (false if a module with that name exists, adds to
  `modules` and `categories.get(category)`) and `public void removeModule(Module module)` (1.8 lines 271-286).
- **module/Categor.java**: restore `Scripts("Scripts", "C")` (between Performance and Config) and `Accessories("Accessories", "E")`
  (1.8 order). The ClickGUI Scripts category header has the Folder / Reload / AI Prompt chips
  (1.8 `gui/click/dropdown/modules/ModuleList.java` 150-195) calling `wtf.moonlight.script.ScriptManager.openFolder() / reloadAllScripts() / copyAiPrompt()`.
- **module/values/impl/ListValue.java**: restore `pending` + `public void setModes(String[] modes)` + `public String getSavedValue()`
  and the pending branch in `setValue(String)` (1.8 lines 37-67); `config/impl/ModuleConfig.saveConfig` should save `getSavedValue()` (1.8 line 259).
- **gui/click/dropdown/DropdownGUI.java**: restore `public void refreshModules()` (1.8 line 49) and `public void openTab(int tab)` (1.8 line 174,
  on 26.2: `mc.gui.setScreen(this)` then `setTab(tab)`).
- **gui/hud/HudManager.java**: restore `list.addAll(wtf.moonlight.script.ScriptManager.hudItems());` (1.8 line 107).
- **Client.java**: restore `wtf.moonlight.script.ScriptManager.get().init();` after managers are created (1.8 line 82) and
  `wtf.moonlight.script.ScriptManager.shutdownIfLoaded();` on shutdown (1.8 line 237).
- **module/impl/player/ChestStealer.java** (forward to its owner if not you): restore the two ListValues
  `viewAnimation` ("View Animation", {"Pop"}) and `clickEffect` ("Click Effect", {"Ripple","None"}) (1.8 lines 103-109) and the
  script calls `ScriptModes.chestView(...)` (1.8 line 531) and `ScriptModes.chestClick(slot, cx, cy, size, progress, elapsed, alpha, net.minecraft.world.item.ItemStack)` (1.8 line 712).
- **events/player/MotionEvent.java** (forward if not yours): restore `public Boolean sprinting; public Boolean sneaking;` (null = no override, 1.8 lines 13-15).
- (script, 2nd batch) **module/impl/display/ScoreboardMod.java**: restore `public final ListValue style = new ListValue("Style", new String[]{"Default"}, "Default", this);`
  (1.8 line 17; Lua `hud.style("scoreboard", ...)` adds modes to it). The scoreboard draw hook itself is in the coordinator request.
- (script) **gui/widget/impl/ProgressBarWidget.java**: restore the two script hooks of 1.8 lines 139 / 171:
  `if (wtf.moonlight.script.HudStyles.drawWidget("progressbar", this, c -> wtf.moonlight.script.HudStyleData.progressbar(c, this.rows))) return;`
  and `HudStyles.active("progressbar")` in the background/mask condition.
- (script) **module/impl/misc/hackerdetector/Check.java** (forward if not yours): restore `wtf.moonlight.script.RavenHooks.antiCheatFlag(this.getName(), player);`
  in `flag(...)` (1.8 line 61; signature now takes `net.minecraft.world.entity.player.Player`).
