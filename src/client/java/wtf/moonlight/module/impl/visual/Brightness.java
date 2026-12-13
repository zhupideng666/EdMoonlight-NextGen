package wtf.moonlight.module.impl.visual;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

import com.cubk.EventTarget;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.ListValue;

@ModuleInfo(
   name = "Brightness",
   category = Categor.Visual
)
public class Brightness extends Module {
   private final ListValue mode = new ListValue("Mode", new String[]{"Gamma", "Potion"}, "Potion", this);
   private double oldGamma;

   @Override
   public void onEnable() {
      if (this.mode.is("Gamma")) {
         this.oldGamma = mc.options.gamma().get();
      }

      super.onEnable();
   }

   @Override
   public void onDisable() {
      String var1 = this.mode.getValue();
      switch (var1) {
         case "Gamma":
            mc.options.gamma().set(this.oldGamma);
            break;
         case "Potion":
            mc.player.removeEffect(MobEffects.NIGHT_VISION);
      }

      super.onDisable();
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (event.isPre()) {
         String var2 = this.mode.getValue();
         switch (var2) {
            case "Gamma":
  // 1.8 gammaSetting = 100. Modern gamma() only accepts 0..1 (set(100.0) is rejected, logged and reset to the
  // default), so the value is applied by the LightmapRenderStateExtractor hook through getGamma()
               break;
            case "Potion":
               mc.player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 16340, 1));
         }
      }
   }

  /** 1.8 gammaSetting = 100 in Gamma mode: brightness the lightmap extractor hook uses instead of options.gamma(). */
   public float getGamma(float vanilla) {
      return this.isEnabled() && this.mode.is("Gamma") ? 100.0F : vanilla;
   }
}
