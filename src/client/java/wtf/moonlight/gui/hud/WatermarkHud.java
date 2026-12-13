// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.hud;



import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.Client;
import wtf.moonlight.gui.widget.impl.WatermarkWidget;
import wtf.moonlight.gui.widget.impl.ClassicWatermarks;
import wtf.moonlight.module.impl.display.Watermark;
import wtf.moonlight.module.values.impl.ListValue;

/**
 * 水印实例：可以添加多个、每个选不同样式，各自拖动 / 缩放。
 * 绘制复用 Watermark 模块里原有的各样式代码：按样式的原包围盒平移，让左上角落在实例位置。
 */
public final class WatermarkHud extends HudInstance {
   public final ListValue style = new ListValue("Style", Watermark.STYLES, "EdMoonlight", null);

   public WatermarkHud(String uid) {
      super(uid, "Watermark");
      this.title = "Watermark";
      this.values.add(this.style);
      this.values.add(module().nlOptions);
      this.values.add(module().edOptions);
      this.values.add(module().surgeTabGui);
   }

   static Watermark module() {
      return Client.INSTANCE.getModuleManager().getModule(Watermark.class);
   }

   private static WatermarkWidget nl() {
      return Client.INSTANCE.getWidgetManager().get(WatermarkWidget.class);
   }

   @Override
   public String subtitle() {
      return this.style.getValue();
   }

   @Override
   public boolean visible() {
  // Watermark 模块关掉时所有水印都不显示（总开关）
      return this.shown && module().isEnabled();
   }

   @Override
   public void setVisible(boolean visible) {
      this.shown = visible;
      if (visible && !module().isEnabled()) {
         module().setEnabled(true);
      }
   }

  /** 样式原坐标里的包围盒。 */
   private float[] box() {
      if (this.style.is("NeverLose")) {
         float[] m = nl().measure();
         return new float[]{0.0F, 0.0F, m[0], m[1]};
      }

      return module().styleBounds(this.style.getValue());
   }

   @Override
   public float[] size() {
      float[] b = this.box();
      return new float[]{b[2], b[3]};
   }

   @Override
   public void draw() {
      try {
         if (this.style.is("NeverLose")) {
            nl().drawAt(0.0F, 0.0F, false);
            return;
         }

         float[] b = this.box();
         GlStateManager.pushMatrix();
         try {
            GlStateManager.translate(-b[0], -b[1], 0.0F);
            module().drawStyle(this.style.getValue());
         } finally {
            GlStateManager.popMatrix();
         }
      } catch (Exception e) {
  // 个别样式依赖服务器信息，进服前拿不到时跳过这一帧；每个样式第一次失败记一条日志，方便查"不显示"
         if (LOGGED.add(this.style.getValue())) {
            Client.LOGGER.warn("[Watermark] style {} failed to draw", this.style.getValue(), e);
         }
      }
   }

   private static final java.util.Set<String> LOGGED = java.util.concurrent.ConcurrentHashMap.newKeySet();

   @Override
   public void drawMask(boolean blurPass) {
      if (this.style.is("NeverLose")) {
         try {
            nl().drawAt(0.0F, 0.0F, true);
         } catch (Exception var3) {
         }
      } else if (this.style.is("EdMoonlight")) {
         try {
            float[] b = this.box();
            GlStateManager.pushMatrix();
            try {
               GlStateManager.translate(-b[0], -b[1], 0.0F);
               module().drawStyleMask("EdMoonlight");
            } finally {
               GlStateManager.popMatrix();
            }
         } catch (Exception var5) {
         }
      } else if (ClassicWatermarks.is(this.style.getValue())) {
  // Classic 的 EventShader 分支：按原坐标画黑色底板，平移方式同 draw()
         try {
            float[] b = this.box();
            GlStateManager.pushMatrix();
            try {
               GlStateManager.translate(-b[0], -b[1], 0.0F);
               ClassicWatermarks.drawMask(this.style.getValue());
            } finally {
               GlStateManager.popMatrix();
            }
         } catch (Exception var4) {
         }
      }
   }
}
