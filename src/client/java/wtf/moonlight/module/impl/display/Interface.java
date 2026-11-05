// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.display;
import wtf.moonlight.util.render.EffectUtil;
import wtf.moonlight.util.render.RenderUtil;

import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import wtf.moonlight.util.render.ScaledResolution;

import com.cubk.EventTarget;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import wtf.moonlight.util.render.legacy.Gui;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.OpenGlHelper;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.click.neverlose.NeverLose;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.notification.NotificationManager;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.display.island.impl.IslandRenderer;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.module.values.impl.StringValue;
import wtf.moonlight.util.render.ColorUtil;

@ModuleInfo(
   name = "Interface",
   category = Categor.Display
)
public class Interface extends Module {
   public final StringValue clientName = new StringValue("Client Name", "EdMoonlight", this);
   public final MultiBoolValue elements = new MultiBoolValue(
      "Elements",
      Arrays.asList(
         new BoolValue("Island", false),
         new BoolValue("Key Bind", false),
         new BoolValue("PlayerList", true),
         new BoolValue("Potion HUD", true),
         new BoolValue("Armor HUD", true),
         new BoolValue("Notification", true)
      ),
      this
   );
   public final ListValue islandStyle = new ListValue("Island Style", new String[]{"Black", "Theme"}, "Black", this, () -> this.elements.isEnabled("Island"));
   public final BoolValue islandBounce = new BoolValue("Island Bounce", true, this, () -> this.elements.isEnabled("Island"));
   public final BoolValue islandTabList = new BoolValue("Island Tab List", true, this, () -> this.elements.isEnabled("Island"));
   public final BoolValue islandTabColors = new BoolValue(
      "Tab Name Colors", false, this, () -> this.elements.isEnabled("Island") && this.islandTabList.get()
   );
   public final SliderValue islandOffset =new SliderValue("Island Offset", 6.0F, 0.0F, 60.0F, 1.0F, this, () -> this.elements.isEnabled("Island"));
   // PlayerList：最多显示行数（超出部分在聊天栏里悬停滚轮滚动）、排序、头像、动画
   public final SliderValue playerListRows = new SliderValue("PlayerList Rows", 8.0F, 3.0F, 20.0F, 1.0F, this, () -> this.elements.isEnabled("PlayerList"));
   public final ListValue playerListSort = new ListValue(
      "PlayerList Sort", new String[]{"Distance", "Name"}, "Distance", this, () -> this.elements.isEnabled("PlayerList")
   );
   public final BoolValue playerListAvatars = new BoolValue("PlayerList Avatars", true, this, () -> this.elements.isEnabled("PlayerList"));
   public final BoolValue playerListAnimations = new BoolValue("PlayerList Animations", true, this, () -> this.elements.isEnabled("PlayerList"));
   public ListValue soundMode =new ListValue("Sound Mode", new String[]{"None", "Default", "Sigma", "Augustus"}, "Default", this);
   public final ListValue keyBindMode = new ListValue("Key Bind Mode", new String[]{"Type 1"}, "Type 1", this, () -> this.elements.isEnabled("Key Bind"));
   public final ListValue potionHudMode = new ListValue(
      "Potion Mode",
      new String[]{"Default", "Exhi", "Moon", "Sexy", "Type 1", "Type 2", "NeverLose"},
      "NeverLose",
      this,
      () -> this.elements.isEnabled("Potion HUD")
   );
   public final ListValue notificationMode = new ListValue(
      "Notification Mode",
      new String[]{"Default", "Test", "Type 2", "Type 3", "Type 4", "Type 5", "Test2", "Exhi", "Lettuce (Xylitol)"},
      "Default",
      this,
      () -> this.elements.isEnabled("Notification")
   );
   public final SliderValue maxNotifications = new SliderValue(
      "Max Notifications", 5.0F, 1.0F, 10.0F, 1.0F, this, () -> this.elements.isEnabled("Notification")
   );
   public final BoolValue typedNotifIcon = new BoolValue(
      "Typed Notification Icon", true, this, () -> this.elements.isEnabled("Notification") && this.notificationMode.is("Default")
   );
   public final BoolValue centerNotif =new BoolValue("Center Notification", true, this, () -> this.notificationMode.is("Exhi"));
   public final ListValue colorMode = new ListValue("Color Mode", new String[]{"Custom", "Fade", "Rainbow", "Astolfo", "Dynamic", "NeverLose"}, "Dynamic", this);
   public final SliderValue speedValue = new SliderValue("Speed", 2.0F, 1.0F, 10.0F, 0.5F, this, () -> !this.colorMode.is("Custom"));
   public final ColorValue mainColor = new ColorValue("Main Color", new Color(128, 128, 255), this, () -> !this.colorMode.is("NeverLose"));
   private final ColorValue secondColor = new ColorValue("Second Color", new Color(128, 255, 255), this, () -> this.colorMode.is("Fade"));
   public final SliderValue astolfoOffsetValue = new SliderValue("Offset", 5.0F, 0.0F, 20.0F, this, () -> this.colorMode.is("Astolfo"));
   public final SliderValue astolfoIndexValue = new SliderValue("Index", 107.0F, 0.0F, 200.0F, this, () -> this.colorMode.is("Astolfo"));
   public final ListValue bgColor = new ListValue("Background Color, Mode", new String[]{"None", "Custom", "Dark", "Synced", "NeverLose"}, "NeverLose", this);
   private final ColorValue bgCustomColor = new ColorValue(
      "Background Custom Color", new Color(32, 32, 64), this, () -> this.bgColor.canDisplay() && this.bgColor.is("Custom")
   );
   private final SliderValue bgAlpha = new SliderValue("Background Alpha", 100.0F, 1.0F, 255.0F, 1.0F, this);
   public final BoolValue chatCombine = new BoolValue("Chat Combine", true, this);
   public final BoolValue cape = new BoolValue("Cape", true, this);
   public final ListValue capeMode = new ListValue("Cape Mode", new String[]{"Default", "Sexy", "Sexy 2"}, "Default", this);
   public final BoolValue wavey = new BoolValue("Wavey Cape", true, this);
   public final BoolValue enchanted = new BoolValue("Enchanted", true, this, () -> this.cape.get() && !this.wavey.get());

   /** 通知区域在 HUD 编辑器里可以拖动、缩放：以原来的出现位置为锚点套一层变换。 */
   private void beginNotifications(ScaledResolution sr) {
      float[] a = wtf.moonlight.gui.hud.NotificationAnchor.anchor(this, sr);
      wtf.moonlight.gui.hud.HudManager.get().notifications.begin(a[0], a[1], sr.getScaledWidth(), sr.getScaledHeight());
   }

   @EventTarget
   public void onShader2D(Shader2DEvent event) {
      if (this.elements.isEnabled("Island")) {
         IslandRenderer.INSTANCE.render(new ScaledResolution(mc), true, event.getShaderType() == Shader2DEvent.ShaderType.BLUR);
      }

      if (this.elements.isEnabled("Notification")) {
         ScaledResolution sr = new ScaledResolution(mc);
         this.beginNotifications(sr);
         try {
            NotificationManager.publish(sr, true, event.getShaderType() == Shader2DEvent.ShaderType.BLUR);
         } finally {
            wtf.moonlight.gui.hud.HudManager.get().notifications.end();
         }
      }
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      if (this.elements.isEnabled("Island")) {
         IslandRenderer.INSTANCE.render(event.scaledResolution(), false);
      }

      if (this.elements.isEnabled("Notification")) {
         ScaledResolution sr = new ScaledResolution(mc);
         this.beginNotifications(sr);
         try {
            NotificationManager.publish(sr, false);
         } finally {
            wtf.moonlight.gui.hud.HudManager.get().notifications.end();
         }
      }

      if (this.elements.isEnabled("Potion HUD")) {
         if (this.potionHudMode.is("Default")) {
            GlStateManager.pushMatrix();
            GlStateManager.translate(25.0F, event.scaledResolution().getScaledHeight() / 2.0F, 0.0F);
            float yPos = -75.0F;
            float width = 0.0F;

            for (MobEffectInstance effect : mc.player.getActiveEffects()) {
               MobEffectInstance potion = effect;
               String number = this.intToRomanByGreedy(effect.getAmplifier());
               String name = EffectUtil.name(potion) + " " + number;
               float stringWidth = mc.font.width(name) + mc.font.width("§f" + EffectUtil.duration(effect));
               if (width < stringWidth) {
                  width = stringWidth;
               }

               RenderUtil.drawVanillaString(mc.font, name, 2.0F, yPos - 7.0F, Color.white.getRGB(), true);
               RenderUtil.drawVanillaShadow(mc.font, "§f" + EffectUtil.duration(effect), 2.0F, yPos + 4.0F, -1);
               // EdMoonlight: 1.21 效果图标是 GUI 图集里的精灵
               EffectUtil.drawIcon(effect, -20.0F, yPos - 5.0F, 18);

               yPos += mc.font.lineHeight + 15;
            }

            GlStateManager.popMatrix();
         }

         if (this.potionHudMode.is("Exhi")) {
            ArrayList<MobEffectInstance> potions = new ArrayList<>(mc.player.getActiveEffects());
            potions.sort(
               Comparator.comparingDouble(effect -> -mc.font.width(EffectUtil.name(effect)))
            );
            float y = mc.gui.screen() instanceof ChatScreen ? -14.0F : -3.0F;

            for (MobEffectInstance potionEffect : potions) {
               MobEffectInstance potionType = potionEffect;
               String potionName = EffectUtil.name(potionType);
               String type = "";
               if (potionEffect.getAmplifier() == 1) {
                  potionName = potionName + " II";
               } else if (potionEffect.getAmplifier() == 2) {
                  potionName = potionName + " III";
               } else if (potionEffect.getAmplifier() == 3) {
                  potionName = potionName + " IV";
               }

               if (potionEffect.getDuration() < 600 && potionEffect.getDuration() > 300) {
                  type = type + " §6" + EffectUtil.duration(potionEffect);
               } else if (potionEffect.getDuration() < 300) {
                  type = type + " §c" + EffectUtil.duration(potionEffect);
               } else if (potionEffect.getDuration() > 600) {
                  type = type + " §7" + EffectUtil.duration(potionEffect);
               }

               GlStateManager.pushMatrix();
               RenderUtil.drawVanillaString(mc.font, 
                     potionName,
                     (float)event.scaledResolution().getScaledWidth() - mc.font.width(type + potionName) - 1.0F,
                     event.scaledResolution().getScaledHeight() - 9 + y,
                     EffectUtil.color(potionType),
                     true
                  );
               RenderUtil.drawVanillaString(mc.font, 
                     type,
                     (float)event.scaledResolution().getScaledWidth() - mc.font.width(type) - 1.0F,
                     event.scaledResolution().getScaledHeight() - 9 + y,
                     new Color(255, 255, 255).getRGB(),
                     true
                  );
               GlStateManager.popMatrix();
               y -= 9.0F;
            }
         }

         if (this.potionHudMode.is("Moon")) {
            ArrayList<MobEffectInstance> potions = new ArrayList<>(mc.player.getActiveEffects());
            potions.sort(
               Comparator.comparingDouble(
                  effect -> -Fonts.interMedium.get(19.0F).getStringWidth(EffectUtil.name(effect))
               )
            );
            float y = mc.gui.screen() instanceof ChatScreen ? -14.0F : -3.0F;

            for (MobEffectInstance potionEffect : potions) {
               MobEffectInstance potionTypex = potionEffect;
               String potionNamex = EffectUtil.name(potionTypex);
               String typex = " §7-";
               if (potionEffect.getAmplifier() == 1) {
                  potionNamex = potionNamex + " 2";
               } else if (potionEffect.getAmplifier() == 2) {
                  potionNamex = potionNamex + " 3";
               } else if (potionEffect.getAmplifier() == 3) {
                  potionNamex = potionNamex + " 4";
               }

               if (potionEffect.getDuration() < 600 && potionEffect.getDuration() > 300) {
                  typex = typex + " §f" + EffectUtil.duration(potionEffect);
               } else if (potionEffect.getDuration() < 300) {
                  typex = typex + " §f" + EffectUtil.duration(potionEffect);
               } else if (potionEffect.getDuration() > 600) {
                  typex = typex + " §f" + EffectUtil.duration(potionEffect);
               }

               GlStateManager.pushMatrix();
               Fonts.interMedium
                  .get(17.0F)
                  .drawStringWithShadow(
                     potionNamex,
                     (float)event.scaledResolution().getScaledWidth() - Fonts.interSemiBold.get(17.0F).getStringWidth(typex + potionNamex) - 2.0F,
                     event.scaledResolution().getScaledHeight() - 9 + y,
                     EffectUtil.color(potionTypex)
                  );
               Fonts.interMedium
                  .get(17.0F)
                  .drawStringWithShadow(
                     typex,
                     (float)event.scaledResolution().getScaledWidth() - Fonts.interMedium.get(17.0F).getStringWidth(typex) - 2.0F,
                     event.scaledResolution().getScaledHeight() - 9 + y,
                     new Color(255, 255, 255).getRGB()
                  );
               GlStateManager.popMatrix();
               y -= 9.5F;
            }
         }
      }
   }

   private String intToRomanByGreedy(int num) {
      int[] values = new int[]{1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
      String[] symbols = new String[]{"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};
      StringBuilder stringBuilder = new StringBuilder();

      for (int i = 0; i < values.length && num >= 0; i++) {
         while (values[i] <= num) {
            num -= values[i];
            stringBuilder.append(symbols[i]);
         }
      }

      return stringBuilder.toString();
   }

   public Color getMainColor() {
      return this.mainColor.getValue();
   }

   public Color getSecondColor() {
      return this.secondColor.getValue();
   }

   public int bgColor() {
      return this.bgColor(0);
   }

   public int bgColor(int counter) {
      return this.bgColor(counter, this.bgAlpha.getValue().intValue());
   }

   public int bgColor(int counter, int alpha) {
      int colors = this.getMainColor().getRGB();
      String var4 = this.bgColor.getValue();

      return switch (var4) {
         case "None" -> new Color(0, 0, 0, 0).getRGB();
         case "Custom" -> ColorUtil.swapAlpha(this.bgCustomColor.getValue().getRGB(), alpha);
         case "Dark" -> new Color(21, 21, 21, alpha).getRGB();
         case "Synced" -> ColorUtil.swapAlpha(this.color(counter), alpha);
         case "NeverLose" -> ColorUtil.swapAlpha(NeverLose.bgColor.getRGB(), alpha);
         default -> colors;
      };
   }

   public int color() {
      return this.color(0);
   }

   public int color(int counter) {
      return this.color(counter, this.mainColor.getAlpha());
   }

   public int color(int counter, float opacity) {
      long ms = this.speedValue.getValue().longValue() * 1000L;
      float progress = (float)(System.currentTimeMillis() % ms) / (float)ms;
      int color = this.getMainColor().getRGB();
      String var7 = this.colorMode.getValue();

      return switch (var7) {
         case "Custom" -> ColorUtil.applyOpacity(this.getMainColor().getRGB(), opacity);
         case "Fade" -> ColorUtil.fadeBetween(
            this.getMainColor().getRGB(), this.getSecondColor().getRGB(), (float)((System.currentTimeMillis() + counter * 100L) % ms) / ((float)ms / 2.0F)
         );
         case "Rainbow" -> ColorUtil.swapAlpha(ColorUtil.getRainbow(counter), opacity);
         case "Astolfo" -> ColorUtil.applyOpacity(
            new Color(
                  ColorUtil.astolfoRainbow(
                     (int)(counter + progress * 100.0F), this.astolfoOffsetValue.getValue().intValue(), this.astolfoIndexValue.getValue().intValue()
                  )
               )
               .getRGB(),
            opacity
         );
         case "Dynamic" -> ColorUtil.fadeBetween(
            this.mainColor.getValue().getRGB(),
            ColorUtil.darker(this.getMainColor().getRGB(), 0.3F),
            (float)((System.currentTimeMillis() + ms + counter * 100L) % ms) / ((float)ms / 2.0F)
         );
         case "NeverLose" -> ColorUtil.swapAlpha(NeverLose.iconRGB, opacity);
         default -> color;
      };
   }
}
