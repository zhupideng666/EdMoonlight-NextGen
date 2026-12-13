package wtf.moonlight.module.impl.display;

import com.cubk.EventTarget;
import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.hud.HudManager;
import wtf.moonlight.gui.hud.NotificationAnchor;
import wtf.moonlight.gui.notification.NotificationManager;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;

/** 开关提示 / 警告弹窗（原 Interface → Elements → Notification）。 */
@ModuleInfo(
   name = "Notifications",
   category = Categor.Display
)
public class NotificationHud extends Module {
   public final ListValue mode = new ListValue(
      "Mode", new String[]{"Moonlight", "Default", "Test", "Type 2", "Type 3", "Type 4", "Type 5", "Test 2", "Exhibition", "Lettuce (Classic)", "Lumen", "Edge", "Surge", "Fuliki", "Classic (Modern)", "Jello"}, "Default", this
   );
  // Jello（Sigma 5 Notifications 的 Background Blur / Rounded Corners）
   public final BoolValue jelloBlur = new BoolValue("Background Blur", true, this, () -> this.mode.is("Jello"));
   public final BoolValue jelloRounded = new BoolValue("Rounded Corners", true, this, () -> this.mode.is("Jello"));
   public final SliderValue max = new SliderValue("Max Notifications", 5.0F, 1.0F, 10.0F, 1.0F, this);
   public final BoolValue typedIcon = new BoolValue("Typed Icon", true, this, () -> this.mode.is("Default"));
   public final BoolValue center = new BoolValue("Center", true, this, () -> this.mode.is("Exhibition"));

   public NotificationHud() {
      this.setEnabled(true);
   }

  /** 通知区域在 HUD 编辑器里可以拖动、缩放：以原来的出现位置为锚点套一层变换。 */
   private void publish(boolean shader, boolean blur) {
      ScaledResolution sr = new ScaledResolution(mc);
      float[] a = NotificationAnchor.anchor(this, sr);
      HudManager.get().notifications.begin(a[0], a[1], sr.getScaledWidth(), sr.getScaledHeight());
      try {
         if (shader) {
            NotificationManager.publish(sr, true, blur);
         } else {
            NotificationManager.publish(sr, false);
         }
      } finally {
         HudManager.get().notifications.end();
      }
   }

   @EventTarget
   public void onShader2D(Shader2DEvent event) {
      this.publish(true, event.getShaderType() == Shader2DEvent.ShaderType.BLUR);
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      this.publish(false, false);
   }
}
