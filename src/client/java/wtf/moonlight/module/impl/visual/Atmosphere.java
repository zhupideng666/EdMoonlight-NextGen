package wtf.moonlight.module.impl.visual;

import net.minecraft.network.protocol.game.ClientboundSetTimePacket;

import com.cubk.EventTarget;
import java.awt.Color;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;

@ModuleInfo(
   name = "Atmosphere",
   category = Categor.Visual
)
public class Atmosphere extends Module {
   // Default = 原有时间/天气编辑；Ambience (Xylitol) = Xylitol Ambience（静态/循环时间 + 雨量）
   private final ListValue mode = new ListValue("Mode", new String[]{"Default", "Ambience (Xylitol)"}, "Default", this);
   private final BoolValue time = new BoolValue("Time Editor", true, this, this::isDefault);
   private final SliderValue timeValue = new SliderValue("Time", 18000.0F, 0.0F, 24000.0F, 1000.0F, this, () -> this.isDefault() && this.time.get());
   private final BoolValue weather = new BoolValue("Weather Editor", true, this, this::isDefault);
   private final ListValue weatherValue = new ListValue(
      "Weather", new String[]{"Clean", "Rain", "Thunder"}, "Clean", this, () -> this.isDefault() && this.weather.get()
   );
   // Xylitol Ambience 设置
   private final ListValue xyTimeMode = new ListValue("Time-Mode", new String[]{"Static", "Cycle"}, "Static", this, this::isXylitol);
   private final ListValue xyWeatherMode = new ListValue("Weather-Mode", new String[]{"Clear", "Rain"}, "Clear", this, this::isXylitol);
   private final SliderValue xyCycleSpeed = new SliderValue(
      "Cycle-Speed", 24.0F, 1.0F, 24.0F, 1.0F, this, () -> this.isXylitol() && this.xyTimeMode.is("Cycle")
   );
   private final BoolValue xyReverseCycle = new BoolValue("Reverse-Cycle", false, this, () -> this.isXylitol() && this.xyTimeMode.is("Cycle"));
   private final SliderValue xyTime = new SliderValue(
      "Static-Time", 24000.0F, 0.0F, 24000.0F, 100.0F, this, () -> this.isXylitol() && this.xyTimeMode.is("Static")
   );
   private final SliderValue xyRainStrength = new SliderValue(
      "Rain-Strength", 0.1F, 0.1F, 0.5F, 0.1F, this, () -> this.isXylitol() && this.xyWeatherMode.is("Rain")
   );
   private int timeCycle = 0;
   public final BoolValue worldColor = new BoolValue("World Color", true, this);
   public final ColorValue worldColorRGB = new ColorValue("World Color RGB", Color.WHITE, this, this.worldColor::get);
   public final BoolValue worldFog = new BoolValue("World Fog", false, this);
   public final ColorValue worldFogRGB = new ColorValue("World Fog RGB", Color.WHITE, this, this.worldFog::get);
   public final SliderValue worldFogDistance = new SliderValue("World Fog Distance", 0.1F, -1.0F, 0.9F, 0.1F, this, this.worldFog::get);

   private boolean isDefault() {
      return this.mode.is("Default");
   }

   private boolean isXylitol() {
      return this.mode.is("Ambience (Xylitol)");
   }

   @Override
   public void onEnable() {
      this.timeCycle = 0;
   }

   // Xylitol Ambience.onUpdate(EventTick)
   @EventTarget
   private void onTick(TickEvent event) {
      if (!this.isXylitol() || mc.level == null) {
         return;
      }

      if (this.xyTimeMode.is("Static")) {
         setWorldTime(this.xyTime.getValue().longValue());
      } else {
         setWorldTime(this.timeCycle);
         this.timeCycle = this.timeCycle + (int)((this.xyReverseCycle.get() ? -this.xyCycleSpeed.getValue() : this.xyCycleSpeed.getValue()) * 10.0);
         if (this.timeCycle > 24000) {
            this.timeCycle = 0;
         } else if (this.timeCycle < 0) {
            this.timeCycle = 24000;
         }
      }

      if (this.xyWeatherMode.is("Clear")) {
         mc.level.setRainLevel(0.0F);
      } else {
         // 原版 (float)rainstrength.longValue() 恒为 0（雨量滑条无效），这里按滑条原意直接用浮点值
         mc.level.setRainLevel(this.xyRainStrength.getValue());
      }
   }

   @EventTarget
   private void onUpdate(UpdateEvent event) {
      if (!this.isDefault()) {
         return;
      }

      if (this.time.get()) {
         setWorldTime(this.timeValue.getValue().longValue());
      }

      if (this.weather.get()) {
         String var2 = this.weatherValue.getValue();
         switch (var2) {
            case "Rain":
               mc.level.setRainLevel(1.0F);
               mc.level.setThunderLevel(0.0F);
               break;
            case "Thunder":
               mc.level.setRainLevel(1.0F);
               mc.level.setThunderLevel(1.0F);
               break;
            default:
               mc.level.setRainLevel(0.0F);
               mc.level.setThunderLevel(0.0F);
         }
      }
   }

   @EventTarget
   private void onPacket(PacketEvent event) {
      // Xylitol 模式下无条件拦截时间包
      if ((this.isXylitol() || this.time.get()) && event.getPacket() instanceof ClientboundSetTimePacket) {
         event.setCancelled(true);
      }
   }

   /**
    * 1.8 World.setWorldTime. 26.2 has no day time in the level data: the sky follows the dimension's default
    * {@code WorldClock}, so the client clock is set the way a server time packet sets it.
    */
   private static void setWorldTime(long time) {
      if (mc.level == null) {
         return;
      }

      mc.level.dimensionType().defaultClock().ifPresent(clock -> {
         mc.level.clockManager().handleUpdates(mc.level.getGameTime(),
            java.util.Map.of(clock, new net.minecraft.world.clock.ClockNetworkState(time, 0.0F, 1.0F)));
         mc.level.environmentAttributes().invalidateTickCache();
      });
   }

   // ------------------------------------------------------------------
   // 1.8 applied World Color / World Fog inside EntityRenderer (updateLightmap, setupFog); the 1.21 hooks call these.

   /** 1.8 updateLightmap: true = every lightmap texel is replaced by {@link #getWorldColor()} (1.21 LightTexture.updateLightTexture). */
   public boolean isWorldColor() {
      return this.isEnabled() && this.worldColor.get();
   }

   /** ARGB colour of the whole lightmap when {@link #isWorldColor()}. */
   public int getWorldColor() {
      return this.worldColorRGB.getValue().getRGB();
   }

   /** 1.8 setupFog: true = fog start distance and fog colour are overridden (1.21 FogRenderer.setupFog). */
   public boolean isWorldFog() {
      return this.isEnabled() && this.worldFog.get();
   }

   /** 1.8 setupFog: fog start = far plane * this factor (vanilla OptiFine Config.getFogStart(), 0.8 by default). */
   public float getFogStart(float vanillaFactor) {
      return this.isWorldFog() ? this.worldFogDistance.getValue() : vanillaFactor;
   }

   /** ARGB fog colour when {@link #isWorldFog()} (1.8 fogColorRed/Green/Blue). */
   public int getFogColor() {
      return this.worldFogRGB.getValue().getRGB();
   }
}
