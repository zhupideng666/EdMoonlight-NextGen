// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.widget.impl;
import wtf.moonlight.module.values.ModeNames;
import wtf.moonlight.util.render.EffectUtil;

import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import wtf.moonlight.util.render.legacy.Gui;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.Client;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.animations.advanced.ContinualAnimation;
import wtf.moonlight.util.render.animations.advanced.Direction;
import wtf.moonlight.util.render.animations.advanced.impl.EaseBackIn;

/**
 * Classic的药水列表，按同样的绘制顺序实现；HUDmode Neon / Shit 拆成两个样式。
 * 图标直接用原版 inventory.png（Classic 也是），不需要额外贴图。potionMaxDurations 原版只记录不绘制，省略。
 */
final class ClassicPotions implements InstanceAccess {
   static final String[] MODES = {"Neon (Classic)", "Shit (Classic)"};
   private static final Identifier INVENTORY = Identifier.parse("textures/gui/container/inventory.png");
   private static final ContinualAnimation widthanimation = new ContinualAnimation();
   private static final ContinualAnimation heightanimation = new ContinualAnimation();
   private static final EaseBackIn animation = new EaseBackIn(200, 1.0, 1.3F);
   private static List<MobEffectInstance> effects = new ArrayList<>();

   private ClassicPotions() {
   }

   static boolean is(String mode) {
      return ModeNames.hasTag(mode, ModeNames.TAG_CLASSIC);
   }

   private static FontRenderer arial18() {
      return Fonts.classic.get(18.0F);
   }

   private static String get(MobEffectInstance potioneffect) {
      MobEffectInstance potion = potioneffect;
      String s1 = EffectUtil.name(potion);
      return s1 + " " + intToRomanByGreedy(potioneffect.getAmplifier() + 1);
   }

   private static String intToRomanByGreedy(int num) {
      int[] values = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
      String[] symbols = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};
      StringBuilder stringBuilder = new StringBuilder();

      for (int i = 0; i < values.length && num >= 0; i++) {
         while (values[i] <= num) {
            num -= values[i];
            stringBuilder.append(symbols[i]);
         }
      }

      return stringBuilder.toString();
   }

  /** 编辑器命中尺寸 {w, h}：有药水时跟随动画背景，没有时是 "Potion Example" 占位框 100x30。 */
   static float[] size() {
      return effects.isEmpty() ? new float[]{100.0F, 30.0F} : new float[]{Math.max(1.0F, widthanimation.getOutput()), Math.max(1.0F, heightanimation.getOutput())};
   }

  /** onShader：占位框（随聊天栏弹出缩放）+ 背景。 */
   static void shader(float x0, float y0) {
      if (effects.isEmpty() && animation.getOutput() > 0.01) {
         RenderUtil.scaleStart(x0 + 50.0F, y0 + 15.0F, (float)animation.getOutput());
         RoundedUtil.drawRound(x0, y0, 100.0F, 30.0F, 0.0F, Color.BLACK);
         RenderUtil.scaleEnd();
      }
      int x = (int)x0;
      int y = (int)y0;
      Gui.drawRect2(x, y, (int)widthanimation.getOutput(), (int)heightanimation.getOutput(), new Color(0, 0, 0, 255).getRGB());
   }

  /** Prepare both drawing and masks before Widget alignment is applied. */
   static void update() {
      effects = mc.player.getActiveEffects().stream().sorted(Comparator.comparingInt(it -> arial18().getStringWidth(get(it)))).collect(Collectors.toList());
      float width = effects.isEmpty()
         ? 0.0F
         : (float)Math.max(50 + arial18().getStringWidth(get(effects.get(effects.size() - 1))), 60 + arial18().getStringWidth(get(effects.get(effects.size() - 1))));
      float height = effects.size() * 25;
      widthanimation.animate(width, 20);
      heightanimation.animate(height, 20);
      if ((mc.gui.screen() instanceof ChatScreen || wtf.moonlight.gui.click.dropdown.HudEditor.isEditing()) && effects.isEmpty()) {
         animation.setDirection(Direction.FORWARDS);
      } else {
         animation.setDirection(Direction.BACKWARDS);
      }
   }

  /** onRender2D。 */
   static void render(String mode, float x0, float y0) {
      Interface hud = Client.INSTANCE.getModuleManager().getModule(Interface.class);
      int x = (int)x0;
      int y = (int)y0;
      int offsetX = 21;
      int offsetY = 14;
      int i2 = 16;
      if (effects.isEmpty() && animation.getOutput() > 0.01) {
         RenderUtil.scaleStart(x + 50, y + 15, (float)animation.getOutput());
         arial18().drawStringWithShadow(
            "Potion Example", x + 52.0F - arial18().getStringWidth("Potion Example") / 2, (float)(y + 18 - arial18().getHeight() / 2), new Color(255, 255, 255, 60).getRGB()
         );
         RenderUtil.scaleEnd();
      }
      if (!effects.isEmpty()) {
         GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
         GlStateManager.disableLighting();
         int l = 24;
         switch (mode) {
            case "Shit (Classic)":
               RoundedUtil.drawRound(x, y - 1, widthanimation.getOutput(), 1.0F, 1.0F, new Color(hud.color(0)));
               Gui.drawRect2(x, y, (int)widthanimation.getOutput(), (int)heightanimation.getOutput(), new Color(19, 19, 19, 230).getRGB());
               break;
            case "Neon (Classic)":
               RoundedUtil.drawRound(x, y, widthanimation.getOutput(), heightanimation.getOutput(), 0.0F, new Color(0, 0, 0, 100));
         }

  // Classic 的 startGlScissor 会把高度多加 14（向上延伸）
         RenderUtil.startGlScissor(x, y - 14, (int)widthanimation.getOutput(), (int)heightanimation.getOutput() + 14);

         for (MobEffectInstance potioneffect : effects) {
            MobEffectInstance potion = potioneffect;
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            EffectUtil.drawIcon(potion, x + offsetX - 17, y + i2 - offsetY + 2, 18);

            String s = EffectUtil.duration(potioneffect);
            String s2 = get(potioneffect);
            arial18().drawStringWithShadow(s2, (float)(x + offsetX + 3), (float)(y + i2 - offsetY + 2), -1);
            arial18().drawStringWithShadow(s, (float)(x + offsetX + 3), (float)(y + i2 + 11 - offsetY + 2), -1);
            i2 += l;
         }

         RenderUtil.stopGlScissor();
      }

      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }
}
