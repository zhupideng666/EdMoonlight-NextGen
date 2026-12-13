package wtf.moonlight.gui.hud;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.Client;
import wtf.moonlight.gui.notification.NotificationManager;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.gui.widget.impl.HotKeyWidget;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.impl.display.ArrayListMod;
import wtf.moonlight.module.impl.display.ArmorHud;
import wtf.moonlight.module.impl.display.IslandHud;
import wtf.moonlight.module.impl.display.KeyBindHud;
import wtf.moonlight.module.impl.display.NotificationHud;
import wtf.moonlight.module.impl.display.PlayerListHud;
import wtf.moonlight.module.impl.display.PotionHud;
import wtf.moonlight.module.impl.display.ProgressBarHud;
import wtf.moonlight.module.impl.display.ScoreboardMod;
import wtf.moonlight.module.impl.misc.AutoPlay;
import wtf.moonlight.module.impl.misc.VictoryBanner;
import wtf.moonlight.module.impl.visual.RealHandItemOverlay;
import wtf.moonlight.module.impl.visual.TargetHUD;
import wtf.moonlight.module.values.Value;

/** 内置 HUD 元素的编辑器适配：每个元素只有一份，可开关；能定位的可拖动/缩放，设置里放它相关的选项。 */
final class BuiltinHuds {
   private static final Minecraft mc = Minecraft.getInstance();

   private BuiltinHuds() {
   }

   private static Widget widget(String name) {
      return Client.INSTANCE.getWidgetManager().get(name);
   }

   private static float[] widgetBounds(Widget w) {
      if (w == null) {
         return null;
      }

      float k = w.getScale();
  // 没内容时（比如没有药水效果）给一个能点到的最小框
      return new float[]{w.getRenderX(), w.getRenderY(), Math.max(24.0F, w.width * k), Math.max(12.0F, w.height * k)};
   }

   private static void setModule(Class<? extends Module> type, boolean on) {
      Module m = Client.INSTANCE.getModuleManager().getModule(type);
      if (m != null) {
         m.setEnabled(on);
      }
   }

   private static boolean module(Class<? extends Module> type) {
      Module m = Client.INSTANCE.getModuleManager().getModule(type);
      return m != null && m.isEnabled();
   }

   private abstract static class Builtin implements HudItem {
      final String id;
      final String title;
      final String subtitle;
      final Supplier<List<Value>> settings;

      Builtin(String id, String title, String subtitle, Supplier<List<Value>> settings) {
         this.id = id;
         this.title = title;
         this.subtitle = subtitle;
         this.settings = settings;
      }

      @Override
      public String id() {
         return this.id;
      }

      @Override
      public String title() {
         return this.title;
      }

      @Override
      public String subtitle() {
         return this.subtitle;
      }

      @Override
      public List<Value> settings() {
         return this.settings.get();
      }
   }

  /** 基于 Widget 的内置元素：Widget 自带位置，缩放由 Widget.scaleValue 控制。 */
   private static HudItem widgetItem(
      String id, String title, String subtitle, String widgetName, Supplier<Boolean> visible, java.util.function.Consumer<Boolean> setVisible, Value... extra
   ) {
      return new Builtin(id, title, subtitle, () -> {
         List<Value> list = new ArrayList<>();
         Widget w = widget(widgetName);
         if (w != null) {
            list.add(w.scaleValue);
         }

         list.addAll(Arrays.asList(extra));
         return list;
      }) {
         @Override
         public boolean visible() {
            return visible.get();
         }

         @Override
         public void setVisible(boolean v) {
            setVisible.accept(v);
         }

         @Override
         public float[] bounds() {
            return widgetBounds(widget(widgetName));
         }

         @Override
         public void moveTo(float x, float y) {
            Widget w = widget(widgetName);
            if (w != null) {
               w.moveTo(x, y);
            }
         }

         @Override
         public boolean placeholder() {
            Widget w = widget(widgetName);
            return w == null || w.width * w.getScale() < 24.0F || w.height * w.getScale() < 12.0F;
         }
      };
   }

  /** Display 分类里的单个 HUD 模块：显示 = 模块开关，设置 = Widget 缩放 + 模块自己的设置。 */
   private static HudItem moduleItem(String id, String title, String subtitle, String widgetName, Class<? extends Module> type) {
      HudItem base = widgetItem(id, title, subtitle, widgetName, () -> module(type), v -> setModule(type, v));
      return new Builtin(id, title, subtitle, () -> {
         List<Value> list = base.settings();
         list.addAll(Client.INSTANCE.getModuleManager().getModule(type).getValues());
         return list;
      }) {
         @Override
         public boolean visible() {
            return base.visible();
         }

         @Override
         public void setVisible(boolean v) {
            base.setVisible(v);
         }

         @Override
         public float[] bounds() {
            return base.bounds();
         }

         @Override
         public void moveTo(float x, float y) {
            base.moveTo(x, y);
         }

         @Override
         public boolean placeholder() {
            return base.placeholder();
         }
      };
   }

   static List<HudItem> items(HudManager manager) {
      List<HudItem> list = new ArrayList<>();
      list.add(moduleItem("key-bind", "Key Bind", "Bound modules", "Key Bind", KeyBindHud.class));
      list.add(moduleItem("keystrokes", "Keystrokes", "WASD / mouse / space", "Keystrokes", wtf.moonlight.module.impl.display.KeystrokesHud.class));
      list.add(moduleItem("lyrics", "Lyrics", "Netease lyrics", "Lyrics", wtf.moonlight.module.impl.display.LyricsHud.class));
      list.add(moduleItem("player-list", "Player List", "Nearby players", "PlayerList", PlayerListHud.class));
      list.add(new PotionItem());
      list.add(moduleItem("armor", "Armor HUD", "Armor durability", "Armor HUD", ArmorHud.class));
      list.add(moduleItem("inventory", "Inventory HUD", "Backpack items", "Inventory HUD", wtf.moonlight.module.impl.display.InventoryHud.class));
      list.add(new TargetItem());
      list.add(new ArraylistItem(manager.arraylist));
      list.add(new NotificationItem(manager.notifications));
      list.add(new RealHandItem());
      list.add(moduleItem("progress-bar", "Progress Bar", "Shows while Timer / Blink…", "Progress Bar", ProgressBarHud.class));
      list.add(new AutoItem("block-rate", "Block Rate", "Shows during KillAura block", "Block Rate"));
      list.add(new VictoryItem(manager.victory));
      list.add(new IslandItem());
      list.add(new ScoreboardItem());
      return list;
   }

  // ---------------------------------------------------------------- 各元素

   private static final class PotionItem extends Builtin {
      PotionItem() {
         super("potion", "Potion HUD", "Active effects", () -> Arrays.asList(widget("Potion HUD").scaleValue, hud().mode));
      }

      private static PotionHud hud() {
         return Client.INSTANCE.getModuleManager().getModule(PotionHud.class);
      }

      @Override
      public boolean visible() {
         return module(PotionHud.class);
      }

      @Override
      public void setVisible(boolean v) {
         setModule(PotionHud.class, v);
      }

      @Override
      public boolean movable() {
  // Default / Exhi / Moon / Surge are drawn by PotionHud at their original
  // fixed positions; only widget-owned styles can be moved here.
         return !hud().mode.is("Default") && !hud().mode.is("Exhibition") && !hud().mode.is("Moon") && !hud().mode.is("Surge");
      }

      @Override
      public String subtitle() {
         return this.movable() ? "Active effects" : "This style is fixed";
      }

      @Override
      public float[] bounds() {
         return this.movable() ? widgetBounds(widget("Potion HUD")) : null;
      }

      @Override
      public void moveTo(float x, float y) {
         widget("Potion HUD").moveTo(x, y);
      }

      @Override
      public boolean placeholder() {
         Widget w = widget("Potion HUD");
         return w.width * w.getScale() < 24.0F || w.height * w.getScale() < 12.0F;
      }
   }

   private static final class TargetItem extends Builtin {
      TargetItem() {
         super("target-hud", "Target HUD", "Current target", () -> new ArrayList<>(Client.INSTANCE.getModuleManager().getModule(TargetHUD.class).getValues()));
      }

      @Override
      public boolean visible() {
         return module(TargetHUD.class);
      }

      @Override
      public void setVisible(boolean v) {
         setModule(TargetHUD.class, v);
      }

      @Override
      public float[] bounds() {
  // Target HUD 自带 Scale（模块设置），宽高已经乘过
         Widget w = widget("Target HUD");
         return w == null ? null : new float[]{w.getRenderX(), w.getRenderY(), Math.max(24.0F, w.width), Math.max(12.0F, w.height)};
      }

      @Override
      public void moveTo(float x, float y) {
         widget("Target HUD").moveTo(x, y);
      }
   }

   private static final class ArraylistItem extends Builtin {
      private final HudTransform transform;

      ArraylistItem(HudTransform transform) {
         super("arraylist", "Arraylist", "Enabled modules", () -> {
            List<Value> list = new ArrayList<>();
            ArrayListMod mod = Client.INSTANCE.getModuleManager().getModule(ArrayListMod.class);
            list.add(mod.renderMod.is("Hot Key") ? Client.INSTANCE.getWidgetManager().get(HotKeyWidget.class).scaleValue : transform.scale);
            list.addAll(mod.getValues());
            return list;
         });
         this.transform = transform;
      }

      private static ArrayListMod mod() {
         return Client.INSTANCE.getModuleManager().getModule(ArrayListMod.class);
      }

      @Override
      public String subtitle() {
         return mod().renderMod.getValue();
      }

      @Override
      public boolean visible() {
         return module(ArrayListMod.class);
      }

      @Override
      public void setVisible(boolean v) {
         setModule(ArrayListMod.class, v);
      }

  /** 原始（未平移缩放）的列表区域，锚点在屏幕右上角。 */
      private float[] base(ScaledResolution sr) {
         ArrayListMod m = mod();
         float w = Math.max(40.0F, m.lastListWidth);
         float h = Math.max(12.0F, m.lastListHeight);
         float right = sr.getScaledWidth() - m.positionOffset.getValue();
         return new float[]{right - w - 1.0F, m.lastListTop, w + 1.0F, h};
      }

      @Override
      public float[] bounds() {
         if (mod().renderMod.is("Hot Key")) {
            return widgetBounds(Client.INSTANCE.getWidgetManager().get(HotKeyWidget.class));
         }

         ScaledResolution sr = new ScaledResolution(mc);
         return this.transform.apply(this.base(sr), sr.getScaledWidth(), 0.0F, sr.getScaledWidth(), sr.getScaledHeight());
      }

      @Override
      public void moveTo(float x, float y) {
         if (mod().renderMod.is("Hot Key")) {
            Client.INSTANCE.getWidgetManager().get(HotKeyWidget.class).moveTo(x, y);
            return;
         }

         ScaledResolution sr = new ScaledResolution(mc);
         this.transform.moveTo(this.base(sr), sr.getScaledWidth(), 0.0F, x, y, sr.getScaledWidth(), sr.getScaledHeight());
      }

      @Override
      public boolean placeholder() {
         return !mod().renderMod.is("Hot Key") && mod().lastListHeight < 1.0F;
      }
   }

  /** 通知区域：原本固定在右下角（Default/Exhi 居中），现在整体可以拖动、缩放。 */
   private static final class NotificationItem extends Builtin {
      private final HudTransform transform;

      NotificationItem(HudTransform transform) {
         super("notifications", "Notifications", "Toggle & alert popups", () -> {
            List<Value> list = new ArrayList<>();
            list.add(transform.scale);
            list.addAll(hud().getValues());
            return list;
         });
         this.transform = transform;
      }

      private static NotificationHud hud() {
         return Client.INSTANCE.getModuleManager().getModule(NotificationHud.class);
      }

      @Override
      public String subtitle() {
         return hud().mode.getValue();
      }

      @Override
      public boolean visible() {
         return module(NotificationHud.class);
      }

      @Override
      public void setVisible(boolean v) {
         setModule(NotificationHud.class, v);
      }

      @Override
      public float[] bounds() {
         ScaledResolution sr = new ScaledResolution(mc);
         float[] a = NotificationAnchor.anchor(hud(), sr);
         return this.transform.apply(NotificationAnchor.box(hud(), sr), a[0], a[1], sr.getScaledWidth(), sr.getScaledHeight());
      }

      @Override
      public void moveTo(float x, float y) {
         ScaledResolution sr = new ScaledResolution(mc);
         float[] a = NotificationAnchor.anchor(hud(), sr);
         this.transform.moveTo(NotificationAnchor.box(hud(), sr), a[0], a[1], x, y, sr.getScaledWidth(), sr.getScaledHeight());
      }

      @Override
      public boolean placeholder() {
         return NotificationManager.notifications.isEmpty();
      }
   }

   private static final class RealHandItem extends Builtin {
      RealHandItem() {
         super(
            "real-hand",
            "Real Hand Item",
            "Real held item",
            () -> new ArrayList<>(Client.INSTANCE.getModuleManager().getModule(RealHandItemOverlay.class).getValues())
         );
      }

      private static RealHandItemOverlay hand() {
         return Client.INSTANCE.getModuleManager().getModule(RealHandItemOverlay.class);
      }

      @Override
      public boolean visible() {
         return module(RealHandItemOverlay.class);
      }

      @Override
      public void setVisible(boolean v) {
         setModule(RealHandItemOverlay.class, v);
      }

      @Override
      public float[] bounds() {
         float[] b = hand().editorBounds();
         return new float[]{b[0], b[1], b[2], b[2]};
      }

      @Override
      public void moveTo(float x, float y) {
         hand().editorMoveTo(x, y);
      }
   }

  /** 自动出现的元素：不能手动开关，编辑时显示预览以便定位。 */
   private static final class AutoItem extends Builtin {
      private final String widgetName;

      AutoItem(String id, String title, String subtitle, String widgetName, Value... extra) {
         super(id, title, subtitle, () -> {
            Widget w = widget(widgetName);
            List<Value> list = new ArrayList<>();
            if (w != null) {
               list.add(w.scaleValue);
            }

            list.addAll(Arrays.asList(extra));
            return list;
         });
         this.widgetName = widgetName;
      }

      @Override
      public boolean toggleable() {
         return false;
      }

      @Override
      public boolean visible() {
         Widget w = widget(this.widgetName);
         return w != null && w.shouldRender();
      }

      @Override
      public void setVisible(boolean v) {
      }

      @Override
      public float[] bounds() {
         return widgetBounds(widget(this.widgetName));
      }

      @Override
      public void moveTo(float x, float y) {
         widget(this.widgetName).moveTo(x, y);
      }
   }

  /**
  * AutoPlay 的胜利横幅（VictoryBanner）：新版式画在屏幕中上方，这里给它接上拖动与缩放。
  * 显示 = AutoPlay 里的 Victory Animation 开关（不看模块总开关，方便先摆位置）；位置和 Scale 存在 HudTransform 里
  * （elements.json 的 "victory"）。编辑器打开时 VictoryBanner 会自己画一帧静态预览，所以即使还没赢过也能直接拖到位。
  */
   private static final class VictoryItem extends Builtin {
      private final HudTransform transform;

      VictoryItem(HudTransform transform) {
         super("victory", "Victory Animation", "AutoPlay MVP banner", () -> Arrays.asList(transform.scale));
         this.transform = transform;
      }

      private static AutoPlay autoplay() {
         return Client.INSTANCE.getModuleManager().getModule(AutoPlay.class);
      }

      @Override
      public boolean visible() {
         AutoPlay autoPlay = autoplay();
  // 只看胜利动画自己的开关：AutoPlay 整个模块关掉时也能先摆好位置，不需要为了拖动去开自动截图/自动发言
         return autoPlay != null && autoPlay.isVictoryAnimationEnabled();
      }

      @Override
      public void setVisible(boolean v) {
         AutoPlay autoPlay = autoplay();
         if (autoPlay != null) {
            autoPlay.setVictoryAnimationEnabled(v);
         }
      }

      @Override
      public float[] bounds() {
         return VictoryBanner.INSTANCE.editorBounds();
      }

      @Override
      public void moveTo(float x, float y) {
         VictoryBanner.INSTANCE.editorMoveTo(x, y);
      }
   }

   private static final class IslandItem extends Builtin {
      IslandItem() {
         super("island", "Island", "Fixed at top center", () -> new ArrayList<>(Client.INSTANCE.getModuleManager().getModule(IslandHud.class).getValues()));
      }

      @Override
      public boolean movable() {
         return false;
      }

      @Override
      public boolean visible() {
         return module(IslandHud.class);
      }

      @Override
      public void setVisible(boolean v) {
         setModule(IslandHud.class, v);
      }

      @Override
      public float[] bounds() {
         return null;
      }
   }

  /** 侧边栏记分板：ScoreboardWidget 画，默认在原版位置（右侧居中），可拖动/缩放。没有记分板时编辑器里画示例。 */
   private static final class ScoreboardItem extends Builtin {
      ScoreboardItem() {
         super("scoreboard", "Scoreboard", "Sidebar", () -> {
            List<Value> list = new ArrayList<>();
            Widget w = widget("Scoreboard");
            if (w != null) {
               list.add(w.scaleValue);
            }

            list.addAll(Client.INSTANCE.getModuleManager().getModule(ScoreboardMod.class).getValues());
            return list;
         });
      }

      @Override
      public String subtitle() {
         Widget w = widget("Scoreboard");
         return w instanceof wtf.moonlight.gui.widget.impl.ScoreboardWidget sb && sb.isPreview() ? "Sidebar (preview)" : "Sidebar";
      }

      @Override
      public boolean visible() {
         return module(ScoreboardMod.class);
      }

      @Override
      public void setVisible(boolean v) {
         setModule(ScoreboardMod.class, v);
      }

      @Override
      public float[] bounds() {
         return widgetBounds(widget("Scoreboard"));
      }

      @Override
      public void moveTo(float x, float y) {
         Widget w = widget("Scoreboard");
         if (w != null) {
            w.moveTo(x, y);
         }
      }
   }
}
