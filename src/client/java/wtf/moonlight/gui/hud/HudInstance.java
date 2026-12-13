// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.hud;

import net.minecraft.client.Minecraft;
import wtf.moonlight.util.render.ScaledResolution;

import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.module.values.impl.SliderValue;

/**
 * 可添加多份的自定义 HUD 实例。每个实例有独立的位置、缩放、显示开关和设置。
 * 子类只需在本地坐标（左上角为原点）里绘制并给出尺寸。
 */
public abstract class HudInstance implements HudItem {
   protected static final Minecraft mc = Minecraft.getInstance();
   public final String uid;
   public final String type;
   public String title;
  /** 左上角（屏幕宽高的比例）。 */
   public float x;
   public float y;
   public boolean shown = true;
   public final SliderValue scale = new SliderValue("Scale", 1.0F, 0.5F, 2.0F, 0.05F, null);
   protected final List<Value> values = new ArrayList<>();
  /** 上一帧绘制时的屏幕区域（编辑器命中用）。 */
   protected float[] lastBounds;

   protected HudInstance(String uid, String type) {
      this.uid = uid;
      this.type = type;
      this.values.add(this.scale);
   }

  /** 本地尺寸 {w, h}（未缩放）。 */
   public abstract float[] size();

  /** 在本地坐标里绘制内容。 */
   public abstract void draw();

  /** 模糊/阴影遮罩（本地坐标）；没有背景的实例什么也不画。 */
   public void drawMask(boolean blurPass) {
   }

   public List<Value> values() {
      return this.values;
   }

   @Override
   public String id() {
      return this.uid;
   }

   @Override
   public String title() {
      return this.title;
   }

   @Override
   public String subtitle() {
      return this.type;
   }

   @Override
   public boolean custom() {
      return true;
   }

   @Override
   public boolean visible() {
      return this.shown;
   }

   @Override
   public void setVisible(boolean visible) {
      this.shown = visible;
   }

   @Override
   public float[] bounds() {
      if (this.lastBounds != null) {
         return this.lastBounds;
      }

      ScaledResolution sr = new ScaledResolution(mc);
      float[] s = this.size();
      float k = this.scale.getValue();
      return new float[]{this.x * sr.getScaledWidth(), this.y * sr.getScaledHeight(), s[0] * k, s[1] * k};
   }

   @Override
   public void moveTo(float px, float py) {
      ScaledResolution sr = new ScaledResolution(mc);
  // same clamp as HudManager.place, so the editor frame and the "x, y" label stay on the element at the screen edge
      float[] s = this.size();
      float k = this.scale.getValue();
      px = Math.max(0.0F, Math.min(sr.getScaledWidth() - s[0] * k, px));
      py = Math.max(0.0F, Math.min(sr.getScaledHeight() - s[1] * k, py));
      this.x = px / sr.getScaledWidth();
      this.y = py / sr.getScaledHeight();
      this.lastBounds = null;
   }

   @Override
   public List<Value> settings() {
      return this.values;
   }

   @Override
   public void remove() {
      HudManager.get().remove(this);
   }

   void setLastBounds(float[] bounds) {
      this.lastBounds = bounds;
   }
}
