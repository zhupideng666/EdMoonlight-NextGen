// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.display.island;

import net.minecraft.client.Minecraft;
import wtf.moonlight.util.render.ScaledResolution;

import wtf.moonlight.Client;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.util.TimerUtil;

public abstract class Island {
   private final String name;
   private final IslandType type;
   private final TimerUtil timerUtil = new TimerUtil();
   public long delay;
   public final float x;
   public final float y;
   public final float width;
   public final float height;
   protected final Module module;
   protected Interface setting = Client.INSTANCE.getModuleManager().getModule(Interface.class);

   public Island(String name, IslandType type, long delay, float x, float y, float width, float height) {
      this.name = name;
      this.type = type;
      this.delay = delay;
      this.x = x;
      this.y = y;
      this.width = width;
      this.height = height;
      this.module = null;
   }

   public Island(String name, IslandType type, long delay, float x, float y, float width, int height, Module module) {
      this.name = name;
      this.type = type;
      this.delay = delay;
      this.x = x;
      this.y = y;
      this.width = width;
      this.height = height;
      this.module = module;
   }

   public abstract boolean shouldRender();

   public abstract void render();

   public abstract void onShader(Shader2DEvent var1);

   public int getThemeColor() {
      return this.setting.color();
   }

   public int getBackgroundColor() {
      return this.setting.bgColor();
   }

   public int getThemeColor(int counter) {
      return this.setting.color(counter);
   }

   public int getBackgroundColor(int counter) {
      return this.setting.bgColor(counter);
   }

   public static float getMiddleX() {
      ScaledResolution sr = new ScaledResolution(Minecraft.getInstance());
      return (float)sr.getScaledWidth_double();
   }

   public String getName() {
      return this.name;
   }

   public IslandType getType() {
      return this.type;
   }

   public TimerUtil getTimerUtil() {
      return this.timerUtil;
   }

   public long getDelay() {
      return this.delay;
   }

   public float getX() {
      return this.x;
   }

   public float getY() {
      return this.y;
   }

   public float getWidth() {
      return this.width;
   }

   public float getHeight() {
      return this.height;
   }

   public Module getModule() {
      return this.module;
   }

   public Interface getSetting() {
      return this.setting;
   }

   public void setDelay(long delay) {
      this.delay = delay;
   }

   public void setSetting(Interface setting) {
      this.setting = setting;
   }
}
