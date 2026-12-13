package wtf.moonlight.script;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import wtf.moonlight.util.render.ScaledResolution;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.Scriptable;
import wtf.moonlight.gui.hud.HudItem;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.module.values.impl.SliderValue;

/**
 * script.hud / m:hud 注册的 HUD 元素。出现在 HUD 编辑器里，可拖动、缩放、开关，带脚本声明的设置。
 * 绑定了模块的元素：显示 = 模块开着，编辑器里开关它就是开关模块。
 */
public final class ScriptHud implements HudItem {
   private static final Minecraft mc = Minecraft.getInstance();
   final Script script;
   final String name;
   final Scriptable handle;
   final ScriptModule module;
   final SliderValue scale = new SliderValue("Scale", 1.0F, 0.5F, 3.0F, 0.05F, null);
   final List<Value> values = new ArrayList<>();
  /** 左上角（屏幕宽高的比例）。 */
   float x;
   float y;
   boolean shown = true;
   String title;
   float[] lastBounds;

   ScriptHud(Script script, String name, Scriptable handle, ScriptModule module) {
      this.script = script;
      this.name = name;
      this.title = name;
      this.handle = handle;
      this.module = module;
      this.values.add(this.scale);
   }

   String key() {
      return this.script.name + "/" + this.name;
   }

   @Override
   public String id() {
      return "script:" + this.key();
   }

   @Override
   public String title() {
      return this.title;
   }

   @Override
   public String subtitle() {
      return "JS · " + this.script.name;
   }

   @Override
   public boolean visible() {
      return this.module != null ? this.module.isEnabled() : this.shown;
   }

   @Override
   public void setVisible(boolean visible) {
      if (this.module != null) {
         this.module.setEnabled(visible);
      } else {
         this.shown = visible;
      }
   }

   float width() {
      return Math.max(1.0F, Js.f(this.handle, "width", 60.0F));
   }

   float height() {
      return Math.max(1.0F, Js.f(this.handle, "height", 20.0F));
   }

  /** 本帧绘制区域（夹在屏幕内）。 */
   float[] place(ScaledResolution sr) {
      float k = this.scale.getValue();
      float w = this.width() * k;
      float h = this.height() * k;
      float px = Math.max(0.0F, Math.min(sr.getScaledWidth() - w, this.x * sr.getScaledWidth()));
      float py = Math.max(0.0F, Math.min(sr.getScaledHeight() - h, this.y * sr.getScaledHeight()));
      return new float[]{px, py, w, h};
   }

   @Override
   public float[] bounds() {
      if (!this.visible()) {
         return null;
      }

      return this.lastBounds != null ? this.lastBounds : this.place(new ScaledResolution(mc));
   }

   @Override
   public void moveTo(float px, float py) {
      ScaledResolution sr = new ScaledResolution(mc);
      this.x = px / sr.getScaledWidth();
      this.y = py / sr.getScaledHeight();
      this.lastBounds = null;
      this.script.manager.markDirty();
   }

  /** 屏幕坐标（缩放后的 GUI 像素）定位，脚本里 h:setPos(x, y) 用。 */
   void setPixel(float px, float py) {
      this.moveTo(px, py);
   }

   @Override
   public List<Value> settings() {
      return this.values;
   }

   Object drawFn() {
      Object f = Js.get(this.handle, "draw");
      return f instanceof Function ? f : Js.get(this.handle, "onDraw");
   }
}
