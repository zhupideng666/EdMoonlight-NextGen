// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.hud;

import net.minecraft.client.Minecraft;
import wtf.moonlight.util.render.ScaledResolution;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import wtf.moonlight.Client;
import wtf.moonlight.gui.notification.NotificationManager;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.gui.widget.impl.HotKeyWidget;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.impl.display.ArrayListMod;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.display.ScoreboardMod;
import wtf.moonlight.module.impl.visual.RealHandItemOverlay;
import wtf.moonlight.module.impl.visual.TargetHUD;
import wtf.moonlight.module.values.Value;

/** 内置 HUD 元素的编辑器适配：每个元素只有一份，可开关；能定位的可拖动/缩放，设置里放它相关的选项。 */
final class BuiltinHuds {
   private static final Minecraft mc = Minecraft.getInstance();

   private BuiltinHuds() {
   }

   private static Interface ui() {
      return Client.INSTANCE.getModuleManager().getModule(Interface.class);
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

   /** Interface → Elements 里的元素：显示 = Interface 开启且勾选；显示时顺带开启 Interface。 */
   private static void setElement(String element, boolean on) {
      ui().elements.set(element, on);
      if (on && !ui().isEnabled()) {
         ui().setEnabled(true);
      }
   }

   private static boolean element(String element) {
      return ui().isEnabled() && ui().elements.isEnabled(element);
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

   static List<HudItem> items(HudManager manager) {
      Interface ui = ui();
      List<HudItem> list = new ArrayList<>();
      list.add(widgetItem("key-bind", "Key Bind", "Bound modules", "Key Bind", () -> element("Key Bind"), v -> setElement("Key Bind", v), ui.keyBindMode));
      list.add(widgetItem("player-list", "Player List", "Nearby players", "PlayerList", () -> element("PlayerList"), v -> setElement("PlayerList", v)));
      list.add(new PotionItem(ui));
      list.add(widgetItem("armor", "Armor HUD", "Armor durability", "Armor HUD", () -> element("Armor HUD"), v -> setElement("Armor HUD", v)));
      list.add(new TargetItem());
      list.add(new ArraylistItem(manager.arraylist));
      list.add(new NotificationItem(manager.notifications, ui));
      list.add(new RealHandItem());
      list.add(new AutoItem("progress-bar", "Progress Bar", "Shows while Timer / Blink…", "Progress Bar"));
      list.add(new AutoItem("block-rate", "Block Rate", "Shows during KillAura block", "Block Rate"));
      list.add(new IslandItem(ui));
      list.add(new ScoreboardItem());
      return list;
   }

   // ---------------------------------------------------------------- 各元素

   private static final class PotionItem extends Builtin {
      private final Interface ui;

      PotionItem(Interface ui) {
         super("potion", "Potion HUD", "Active effects", () -> Arrays.asList(widget("Potion HUD").scaleValue, ui.potionHudMode));
         this.ui = ui;
      }

      @Override
      public boolean visible() {
         return element("Potion HUD");
      }

      @Override
      public void setVisible(boolean v) {
         setElement("Potion HUD", v);
      }

      @Override
      public boolean movable() {
         // Exhi 样式画在原版位置，不走 Widget
         return !this.ui.potionHudMode.is("Exhi");
      }

      @Override
      public String subtitle() {
         return this.movable() ? "Active effects" : "Exhi style is fixed";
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
      private final Interface ui;

      NotificationItem(HudTransform transform, Interface ui) {
         super(
            "notifications",
            "Notifications",
            "Toggle & alert popups",
            () -> Arrays.asList(transform.scale, ui.notificationMode, ui.maxNotifications, ui.typedNotifIcon, ui.centerNotif)
         );
         this.transform = transform;
         this.ui = ui;
      }

      @Override
      public String subtitle() {
         return this.ui.notificationMode.getValue();
      }

      @Override
      public boolean visible() {
         return element("Notification");
      }

      @Override
      public void setVisible(boolean v) {
         setElement("Notification", v);
      }

      @Override
      public float[] bounds() {
         ScaledResolution sr = new ScaledResolution(mc);
         float[] a = NotificationAnchor.anchor(this.ui, sr);
         return this.transform.apply(NotificationAnchor.box(this.ui, sr), a[0], a[1], sr.getScaledWidth(), sr.getScaledHeight());
      }

      @Override
      public void moveTo(float x, float y) {
         ScaledResolution sr = new ScaledResolution(mc);
         float[] a = NotificationAnchor.anchor(this.ui, sr);
         this.transform.moveTo(NotificationAnchor.box(this.ui, sr), a[0], a[1], x, y, sr.getScaledWidth(), sr.getScaledHeight());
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

      AutoItem(String id, String title, String subtitle, String widgetName) {
         super(id, title, subtitle, () -> {
            Widget w = widget(widgetName);
            return w == null ? new ArrayList<>() : Arrays.asList(w.scaleValue);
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

   private static final class IslandItem extends Builtin {
      IslandItem(Interface ui) {
         super(
            "island",
            "Island",
            "Fixed at top center",
            () -> Arrays.asList(ui.islandStyle, ui.islandBounce, ui.islandTabList, ui.islandTabColors, ui.islandOffset)
         );
      }

      @Override
      public boolean movable() {
         return false;
      }

      @Override
      public boolean visible() {
         return element("Island");
      }

      @Override
      public void setVisible(boolean v) {
         setElement("Island", v);
      }

      @Override
      public float[] bounds() {
         return null;
      }
   }

   private static final class ScoreboardItem extends Builtin {
      ScoreboardItem() {
         super(
            "scoreboard", "Scoreboard", "Vanilla position", () -> new ArrayList<>(Client.INSTANCE.getModuleManager().getModule(ScoreboardMod.class).getValues())
         );
      }

      @Override
      public boolean movable() {
         return false;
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
         return null;
      }
   }
}
