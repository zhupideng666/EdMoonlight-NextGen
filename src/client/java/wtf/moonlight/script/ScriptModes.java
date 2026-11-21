package wtf.moonlight.script;

import org.mozilla.javascript.Scriptable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import wtf.moonlight.Client;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.module.values.impl.ListValue;

/**
 * 脚本给内置模块的模式列表加的模式：Animations 的 Block Anim（animations.block）、Scaffold 的 Counter（scaffold.counter）。
 * 模式出现在原来的下拉里；模式自己的设置（mode:slider ...）加在模块设置末尾，只在选中这个模式时显示。
 */
public final class ScriptModes {
   static final class Entry {
      final Script script;
      final String name;
      final Object fn;
      final Scriptable handle = Js.obj();
      final List<Value> values = new ArrayList<>();
      Scriptable ctx;

      Entry(Script script, String name, Object fn) {
         this.script = script;
         this.name = name;
         this.fn = fn;
      }
   }

   /** 一种可扩展的模式列表：哪个模块、哪个 ListValue、原有的模式。 */
   static final class Slot {
      final Module module;
      final ListValue list;
      final String[] base;
      final Map<String, Entry> entries = new LinkedHashMap<>();

      Slot(Module module, ListValue list) {
         this.module = module;
         this.list = list;
         this.base = list.getModes().clone();
      }

      void sync() {
         List<String> modes = new ArrayList<>(Arrays.asList(this.base));
         modes.addAll(this.entries.keySet());
         this.list.setModes(modes.toArray(new String[0]));
         ScriptManager.refreshGui();
      }

      Entry selected() {
         return this.entries.get(this.list.getValue());
      }
   }

   private static Slot blockAnims;
   private static Slot counters;
   private static Slot chestViews;
   private static Slot chestClicks;

   private ScriptModes() {
   }

   static Slot blockAnims() {
      if (blockAnims == null) {
         wtf.moonlight.module.impl.visual.Animations a = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.visual.Animations.class);
         blockAnims = new Slot(a, a.type);
      }

      return blockAnims;
   }

   static Slot counters() {
      if (counters == null) {
         wtf.moonlight.module.impl.movement.Scaffold s = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.movement.Scaffold.class);
         counters = new Slot(s, s.counter);
      }

      return counters;
   }

   static Slot chestViews() {
      if (chestViews == null) {
         wtf.moonlight.module.impl.player.ChestStealer c = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.player.ChestStealer.class);
         chestViews = new Slot(c, c.viewAnimation);
      }

      return chestViews;
   }

   static Slot chestClicks() {
      if (chestClicks == null) {
         wtf.moonlight.module.impl.player.ChestStealer c = Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.player.ChestStealer.class);
         chestClicks = new Slot(c, c.clickEffect);
      }

      return chestClicks;
   }

   /** animations.block(name, fn) / scaffold.counter(name, fn)：返回模式句柄（可以加设置）。 */
   static Scriptable register(Script s, Slot slot, Args a, String what) {
      String name = a.str(1);
      Object fn = a.fn(2);
      for (String b : slot.base) {
         if (b.equalsIgnoreCase(name)) {
            throw Js.error(what + " '" + name + "' is a built-in mode");
         }
      }

      Entry old = slot.entries.get(name);
      if (old != null && old.script != s) {
         throw Js.error(what + " '" + name + "' is already registered by " + old.script.name);
      }

      if (old != null) {
         remove(slot, old);
      }

      Entry e = new Entry(s, name, fn);
      List<Value> target = slot.module.getValues();
      ScriptValues.install(s, e.handle, target);
      Js.set(e.handle, "name", name);
      Js.def(e.handle, "selected", b -> slot.list.is(name));
      Js.def(e.handle, "select", b -> {
         slot.list.setValue(name);
         return null;
      });
      slot.entries.put(name, e);
      s.modes.add(new Object[]{slot, e});
      // 新加的设置：只在选中这个模式时显示，保存的值读回来
      for (String m : new String[]{"slider", "bool", "mode", "text", "color", "multi", "range"}) {
         Object inner = Js.get(e.handle, m);
         Js.def(e.handle, m, b -> {
            int from = target.size();
            Object r = Js.call(inner, Js.scope(), e.handle, b.raw());
            for (int i = from; i < target.size(); i++) {
               Value v = target.get(i);
               java.util.function.Supplier<Boolean> own = v.visible;
               v.visible = () -> slot.list.is(name) && (own == null || own.get());
               e.values.add(v);
            }

            s.manager.state.applyMode(s, slot, e);
            return r;
         });
      }

      slot.sync();
      return e.handle;
   }

   private static void remove(Slot slot, Entry e) {
      slot.module.getValues().removeAll(e.values);
      slot.entries.remove(e.name);
   }

   /** 脚本卸载：去掉它的模式和设置（当前选中的模式会记住，脚本重新加载后自动选回来）。 */
   static void release(Script s) {
      for (Object[] o : s.modes) {
         Slot slot = (Slot)o[0];
         Entry e = (Entry)o[1];
         if (slot.entries.get(e.name) == e) {
            remove(slot, e);
            slot.sync();
         }
      }

      s.modes.clear();
   }

   // ---------------------------------------------------------------- 防砍动画

   /** 第一人称渲染（Animations / FirstPersonAnimations）给脚本 ctx:transform() / ctx:block() 用的原版摆放。 */
   public interface BlockAnimHost {
      /** 1.8 ItemRenderer.transformFirstPersonItem(equip, swing)。 */
      void transformFirstPersonItem(float equipProgress, float swingProgress);

      /** 1.8 ItemRenderer.doBlockTransformations()。 */
      void doBlockTransformations();
   }

   /**
    * 第一人称防砍时（Block Anim 的 default 分支），选中的是脚本模式就调用它（已经做过 Block-X/Y/Z 偏移）。
    * 脚本的变换直接作用在 {@code pose} 上；返回 false：不是脚本模式或者脚本出错（pose 已恢复），调用方按 NightX / 原版画。
    */
   public static boolean blockAnim(BlockAnimHost r, com.mojang.blaze3d.vertex.PoseStack pose, float equip, float swing, float partialTicks) {
      Slot slot = blockAnims;
      Entry e = slot == null ? null : slot.selected();
      if (e == null || !e.script.active()) {
         return false;
      }

      Scriptable ctx = e.ctx;
      if (ctx == null) {
         ctx = e.ctx = ScriptModeCtx.blockAnim();
      }

      // 1.8 是 pushMatrix，失败时 popMatrix；这里记下当前矩阵，失败时还原
      com.mojang.blaze3d.vertex.PoseStack.Pose before = pose.last().copy();
      ScriptModeCtx.updateBlock(ctx, r, pose, equip, swing, partialTicks);
      Object res;
      try {
         res = e.script.invoke("block anim " + e.name, e.fn, e.handle, new Object[]{ctx, e.handle}, Script.FRAME_BUDGET);
      } finally {
         ScriptModeCtx.afterItem();
      }

      if (res == Script.FAILED) {
         pose.last().set(before);
         return false;
      }

      return true;
   }

   // ---------------------------------------------------------------- Silent Chest View

   /**
    * ChestStealer 弹出窗口每帧：View Animation 选了脚本模式就让脚本算 {进度, 透明度, 缩放, x 偏移, y 偏移}；否则 null。
    * 脚本返回 nil 也按内置动画。
    */
   public static float[] chestView(float value, float alpha, boolean opening, float time, float lidX, float lidY) {
      Slot slot = chestViews;
      Entry e = slot == null ? null : slot.selected();
      if (e == null || !e.script.active()) {
         return null;
      }

      Scriptable ctx = e.ctx;
      if (ctx == null) {
         ctx = e.ctx = Js.obj();
      }

      Js.set(ctx, "value", value);
      Js.set(ctx, "alpha", alpha);
      Js.set(ctx, "opening", opening);
      Js.set(ctx, "t", time);
      Js.set(ctx, "lidX", lidX);
      Js.set(ctx, "lidY", lidY);
      Js.set(ctx, "time", (double)System.currentTimeMillis());
      Object r = e.script.invoke("chest view " + e.name, e.fn, e.handle, new Object[]{ctx, e.handle}, Script.FRAME_BUDGET);
      if (r == Script.FAILED || !Js.isObj(r)) {
         return null;
      }

      // 返回 {value, alpha, scale, x, y}（都可省略）或数组 [value, alpha, scale, x, y]
      boolean arr = Js.isArr(r);
      float progress = arr ? num(Js.get(r, 0), value) : Js.f(r, "value", value);
      float a = arr ? num(Js.get(r, 1), alpha) : Js.f(r, "alpha", alpha);
      float scale = arr ? num(Js.get(r, 2), 1.0F) : Js.f(r, "scale", 1.0F);
      float dx = arr ? num(Js.get(r, 3), 0.0F) : Js.f(r, "x", 0.0F);
      float dy = arr ? num(Js.get(r, 4), 0.0F) : Js.f(r, "y", 0.0F);
      return new float[]{Math.max(0.0F, progress), Math.max(0.0F, Math.min(1.0F, a)), Math.max(0.0F, scale), dx, dy};
   }

   /** Click Effect 选了脚本模式就让脚本画这个槽的点击效果，返回 true；否则 false（调用方画内置 Ripple / 不画）。 */
   public static boolean chestClick(int slotIndex, float cx, float cy, float size, float progress, long elapsed, float popupAlpha, net.minecraft.world.item.ItemStack stack) {
      Slot slot = chestClicks;
      Entry e = slot == null ? null : slot.selected();
      if (e == null || !e.script.active()) {
         return false;
      }

      Scriptable ctx = e.ctx;
      if (ctx == null) {
         ctx = e.ctx = Js.obj();
      }

      Js.set(ctx, "slot", slotIndex);
      Js.set(ctx, "x", cx);
      Js.set(ctx, "y", cy);
      Js.set(ctx, "size", size);
      Js.set(ctx, "progress", progress);
      Js.set(ctx, "elapsed", (double)elapsed);
      Js.set(ctx, "alpha", popupAlpha);
      Js.set(ctx, "item", stack == null || stack.isEmpty() ? null : ScriptInventoryLib.stack(stack));
      ScriptDraw.beginLocal(0.0F, 0.0F, 1.0F);
      try {
         e.script.invoke("chest click " + e.name, e.fn, e.handle, new Object[]{ctx, e.handle}, Script.FRAME_BUDGET);
      } finally {
         ScriptDraw.endLocal();
      }

      return true;
   }

   private static float num(Object v, float def) {
      return v instanceof Number n ? n.floatValue() : def;
   }

   // ---------------------------------------------------------------- 方块计数

   private static float counterAnim;
   private static long counterLast;

   /** ScriptEvents.onRender2D 里调用：选中的是脚本计数器就画它（Scaffold 开着时，关掉后淡出）。 */
   static void drawCounter(wtf.moonlight.util.render.ScaledResolution sr, float partialTicks) {
      Slot slot = counters;
      Entry e = slot == null ? null : slot.selected();
      if (e == null || !e.script.active()) {
         counterAnim = 0.0F;
         return;
      }

      boolean on = slot.module.isEnabled();
      long now = System.nanoTime();
      float dt = counterLast == 0L ? 0.0F : Math.min(0.1F, (now - counterLast) / 1.0E9F);
      counterLast = now;
      // 约 0.2 秒淡入 / 淡出
      counterAnim = Math.max(0.0F, Math.min(1.0F, counterAnim + (on ? dt : -dt) * 5.0F));
      if (counterAnim <= 0.0F) {
         return;
      }

      Scriptable ctx = e.ctx;
      if (ctx == null) {
         ctx = e.ctx = Js.obj();
      }

      ScriptModeCtx.updateCounter(ctx, sr, counterAnim, on, partialTicks);
      ScriptDraw.beginLocal(0.0F, 0.0F, 1.0F);
      try {
         e.script.invoke("counter " + e.name, e.fn, e.handle, new Object[]{ctx, e.handle}, Script.FRAME_BUDGET);
      } finally {
         ScriptDraw.endLocal();
      }
   }
}
