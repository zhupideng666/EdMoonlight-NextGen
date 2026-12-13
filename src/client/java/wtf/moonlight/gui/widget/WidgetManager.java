// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.widget;



import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.List;
// EdMoonlight-PORT: 1.8 import org.lwjglx.opengl.Display
import wtf.moonlight.events.render.ChatGUIEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.widget.impl.ArmorStatusWidget;
import wtf.moonlight.gui.widget.impl.HotKeyWidget;
import wtf.moonlight.gui.widget.impl.KeyBindWidget;
import wtf.moonlight.gui.widget.impl.PlayerListWidget;
import wtf.moonlight.gui.widget.impl.PotionHUDWidget;
import wtf.moonlight.gui.widget.impl.ProgressBarWidget;
import wtf.moonlight.gui.widget.impl.TargetHUDWidget;
import wtf.moonlight.gui.widget.impl.WatermarkWidget;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.animations.advanced.Direction;

public class WidgetManager implements InstanceAccess {
   public List<Widget> widgetList = new ArrayList<>();

   public WidgetManager() {
      INSTANCE.getEventManager().register(this);
  // 全屏歌词频谱最先画：在其它 HUD 元素下面
      this.register(new wtf.moonlight.gui.widget.impl.LyricsBackdropWidget());
      this.register(new HotKeyWidget());
      this.register(new KeyBindWidget());
      this.register(new PlayerListWidget());
      this.register(new WatermarkWidget());
      this.register(new TargetHUDWidget());
      this.register(new PotionHUDWidget());
      this.register(new ArmorStatusWidget());
      this.register(new wtf.moonlight.gui.widget.impl.InventoryWidget());
      this.register(new ProgressBarWidget());
      this.register(new wtf.moonlight.gui.widget.impl.BlockRateWidget());
      this.register(new wtf.moonlight.gui.widget.impl.GifWidget());
      this.register(new wtf.moonlight.gui.widget.impl.ScoreboardWidget());
      this.register(new wtf.moonlight.gui.widget.impl.KeystrokesWidget());
      this.register(new wtf.moonlight.gui.widget.impl.LyricsWidget());
  // HUD 实例管理（自定义 HUD、通知/ArrayList 的位置），在读取 elements.json 之前创建并注册事件
      wtf.moonlight.gui.hud.HudManager.get();
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      if (mc.player == null || mc.level == null) {
         return;
      }

      if (!mc.debugEntries.isOverlayVisible()) {
         if (!net.minecraft.client.Minecraft.getInstance().getWindow().isIconified()) {
            for (Widget widget : this.widgetList) {
               if (widget.shouldRender()) {
                  widget.updatePos();
                  begin(widget);
                  try {
                     widget.render();
                  } finally {
                     end(widget);
                  }
               }
            }
         }
      }
   }

   @EventTarget
   public void onShader2D(Shader2DEvent event) {
      if (mc.player == null || mc.level == null) {
         return;
      }

      if (!mc.debugEntries.isOverlayVisible()) {
         if (!net.minecraft.client.Minecraft.getInstance().getWindow().isIconified()) {
            for (Widget widget : this.widgetList) {
               if (widget.shouldRender()) {
                  widget.updatePos();
                  begin(widget);
                  try {
                     widget.onShader(event);
                  } finally {
                     end(widget);
                  }
               }
            }
         }
      }
   }

  // HUD 元素的拖动已移到 ClickGUI（Dropdown）的 HUD 编辑器里，聊天栏不再负责拖动，见 gui.click.dropdown.HudEditor

  /** 按 Scale 以元素左上角为原点缩放；缩放时字体改用线性过滤。 */
   private static void begin(Widget widget) {
      float scale = widget.getScale();
      if (Math.abs(scale - 1.0F) > 1.0E-3F) {
         wtf.moonlight.util.render.legacy.GlStateManager.pushMatrix();
         wtf.moonlight.util.render.legacy.GlStateManager.translate(widget.getRenderX(), widget.getRenderY(), 0.0F);
         wtf.moonlight.util.render.legacy.GlStateManager.scale(scale, scale, 1.0F);
         wtf.moonlight.util.render.legacy.GlStateManager.translate(-widget.getRenderX(), -widget.getRenderY(), 0.0F);
         wtf.moonlight.gui.font.FontRenderer.linearFilter = true;
      }
   }

   private static void end(Widget widget) {
      if (Math.abs(widget.getScale() - 1.0F) > 1.0E-3F) {
         wtf.moonlight.gui.font.FontRenderer.linearFilter = false;
         wtf.moonlight.util.render.legacy.GlStateManager.popMatrix();
      }
   }

   private void register(Widget widget) {
      this.widgetList.add(widget);
   }

   public Widget get(String name) {
      for (Widget widget : this.widgetList) {
         if (widget.name.equalsIgnoreCase(name)) {
            return widget;
         }
      }

      return null;
   }

   public <module extends Widget> module get(Class<? extends module> moduleClass) {
      for (Widget module : this.widgetList) {
         if (module.getClass() == moduleClass) {
            return (module)module;
         }
      }

      return null;
   }
}
