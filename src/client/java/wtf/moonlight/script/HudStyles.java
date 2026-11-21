package wtf.moonlight.script;

import org.mozilla.javascript.Scriptable;
import java.util.LinkedHashMap;
import java.util.Map;
import wtf.moonlight.Client;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.impl.ListValue;

/**
 * hud.style(target, name, fn)：给内置 HUD 加样式。样式出现在该 HUD 模块原来的样式下拉里，选中后内置画法整个换成脚本。
 * target：island arraylist notifications keybind playerlist targethud potion armor progressbar scoreboard。
 */
public final class HudStyles {
   /** target → {模块类, 样式设置字段名}。 */
   private static final Map<String, Object[]> TARGETS = new LinkedHashMap<>();

   static {
      TARGETS.put("island", new Object[]{wtf.moonlight.module.impl.display.IslandHud.class, "style"});
      TARGETS.put("arraylist", new Object[]{wtf.moonlight.module.impl.display.ArrayListMod.class, "renderMod"});
      TARGETS.put("notifications", new Object[]{wtf.moonlight.module.impl.display.NotificationHud.class, "mode"});
      TARGETS.put("keybind", new Object[]{wtf.moonlight.module.impl.display.KeyBindHud.class, "mode"});
      TARGETS.put("playerlist", new Object[]{wtf.moonlight.module.impl.display.PlayerListHud.class, "style"});
      TARGETS.put("targethud", new Object[]{wtf.moonlight.module.impl.visual.TargetHUD.class, "targetHudMode"});
      TARGETS.put("potion", new Object[]{wtf.moonlight.module.impl.display.PotionHud.class, "mode"});
      TARGETS.put("armor", new Object[]{wtf.moonlight.module.impl.display.ArmorHud.class, "style"});
      TARGETS.put("progressbar", new Object[]{wtf.moonlight.module.impl.display.ProgressBarHud.class, "style"});
      TARGETS.put("scoreboard", new Object[]{wtf.moonlight.module.impl.display.ScoreboardMod.class, "style"});
   }

   private static final Map<String, ScriptModes.Slot> SLOTS = new LinkedHashMap<>();

   private HudStyles() {
   }

   static java.util.Set<String> targets() {
      return TARGETS.keySet();
   }

   static ScriptModes.Slot slot(String target) {
      String t = target.toLowerCase(java.util.Locale.ROOT).replace(" ", "").replace("_", "");
      Object[] def = TARGETS.get(t);
      if (def == null) {
         throw Js.error("unknown hud '" + target + "'. Targets: " + String.join(", ", TARGETS.keySet()));
      }

      return SLOTS.computeIfAbsent(t, k -> {
         Module m = Client.INSTANCE.getModuleManager().getModule(((Class<?>)def[0]).asSubclass(Module.class));
         try {
            return new ScriptModes.Slot(m, (ListValue)m.getClass().getField((String)def[1]).get(m));
         } catch (ReflectiveOperationException e) {
            throw Js.error("hud '" + target + "' has no style setting");
         }
      });
   }

   static Scriptable register(Script s, Args a) {
      ScriptModes.Slot slot = slot(a.str(1));
      return ScriptModes.register(s, slot, a.sub(2), a.str(1) + " style");
   }

   private static ScriptModes.Entry selected(String target) {
      ScriptModes.Slot slot = SLOTS.get(target);
      ScriptModes.Entry e = slot == null ? null : slot.selected();
      return e != null && e.script.active() ? e : null;
   }

   /** 这个 HUD 现在用的是脚本样式（内置的绘制 / 模糊遮罩都跳过）。 */
   public static boolean active(String target) {
      return selected(target) != null;
   }

   /**
    * 画脚本样式。builder 往 ctx 里填这个 HUD 的数据。返回 false = 没选脚本样式（照常画内置的）。
    * 坐标是屏幕坐标（缩放后的 GUI 像素）。
    */
   public static boolean draw(String target, java.util.function.Consumer<Scriptable> builder) {
      ScriptModes.Entry e = selected(target);
      if (e == null) {
         return false;
      }

      Scriptable ctx = e.ctx;
      if (ctx == null) {
         ctx = e.ctx = Js.obj();
      }

      common(ctx);
      builder.accept(ctx);
      ScriptDraw.beginLocal(0.0F, 0.0F, 1.0F);
      try {
         e.script.invoke(target + " style " + e.name, e.fn, e.handle, new Object[]{ctx, e.handle}, Script.FRAME_BUDGET);
      } finally {
         ScriptDraw.endLocal();
      }

      return true;
   }

   /**
    * Widget 类 HUD（keybind / playerlist / targethud / potion / armor / progressbar）：在 HUD 编辑器里的位置和缩放里画，
    * 坐标是局部坐标（左上角 0,0）。脚本把 ctx.width / ctx.height 改成实际大小，编辑器的框跟着变。
    */
   public static boolean drawWidget(String target, Widget w, java.util.function.Consumer<Scriptable> builder) {
      ScriptModes.Entry e = selected(target);
      if (e == null) {
         return false;
      }

      Scriptable ctx = e.ctx;
      if (ctx == null) {
         ctx = e.ctx = Js.obj();
      }

      common(ctx);
      Js.set(ctx, "width", w.width);
      Js.set(ctx, "height", w.height);
      Js.set(ctx, "x", w.getRenderX());
      Js.set(ctx, "y", w.getRenderY());
      builder.accept(ctx);
      // WidgetManager 已经按 Scale 以 (renderX, renderY) 为原点缩放过了，这里只再平移到元素左上角
      ScriptDraw.beginLocalTracked(w.getRenderX(), w.getRenderY(), w.getScale());
      try {
         e.script.invoke(target + " style " + e.name, e.fn, e.handle, new Object[]{ctx, e.handle}, Script.FRAME_BUDGET);
      } finally {
         ScriptDraw.endLocal();
      }

      w.width = Math.max(1.0F, Js.f(ctx, "width", w.width));
      w.height = Math.max(1.0F, Js.f(ctx, "height", w.height));
      return true;
   }

   private static void common(Scriptable ctx) {
      wtf.moonlight.util.render.ScaledResolution sr = ScriptDraw.res();
      Js.set(ctx, "screenWidth", sr.getScaledWidth());
      Js.set(ctx, "screenHeight", sr.getScaledHeight());
      Js.set(ctx, "time", (double)System.currentTimeMillis());
      Js.set(ctx, "editing", wtf.moonlight.gui.click.dropdown.HudEditor.isEditing());
   }
}
