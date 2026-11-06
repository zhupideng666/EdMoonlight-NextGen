package wtf.moonlight.gui.widget.impl;
import wtf.moonlight.util.render.EffectUtil;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import wtf.moonlight.util.render.legacy.Gui;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.RenderHelper;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.click.neverlose.NeverLose;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.animations.advanced.ContinualAnimation;

public class PotionHUDWidget extends Widget {
   private final ContinualAnimation widthAnimation = new ContinualAnimation();
   private final ContinualAnimation heightAnimation = new ContinualAnimation();

   private wtf.moonlight.module.impl.display.PotionHud hud() {
      return INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.PotionHud.class);
   }

   public PotionHUDWidget() {
      super("Potion HUD");
      this.x = 10.0F;
      this.y = 20.0F;
      // Xylitol 样式追加到 Potion HUD 的 Mode 末尾（WidgetManager 先于 ConfigManager 创建，读配置时已包含）
      java.util.List<String> modes = new ArrayList<>(java.util.Arrays.asList(this.hud().mode.modes));
      for (String mode : XylitolPotions.MODES) {
         if (!modes.contains(mode)) {
            modes.add(mode);
         }
      }

      this.hud().mode.modes = modes.toArray(new String[0]);
   }

   @Override
   public void render() {
      if (wtf.moonlight.script.HudStyles.drawWidget("potion", this, wtf.moonlight.script.HudStyleData::potion)) {
         return;
      }

      this.PotionDisplay(false);
   }

   @Override
   public void onShader(Shader2DEvent event) {
      if (wtf.moonlight.script.HudStyles.active("potion")) {
         return;
      }

      this.PotionDisplay(true);
   }

   @Override
   public boolean shouldRender() {
      return this.hud().isEnabled() && !this.hud().mode.is("Exhi");
   }

   public void PotionDisplay(boolean shadow) {
      ArrayList<MobEffectInstance> potions = new ArrayList<>(mc.player.getActiveEffects());
      String var3 = this.hud().mode.getValue();
      if (XylitolPotions.is(var3)) {
         if (shadow) {
            XylitolPotions.shader(this.renderX, this.renderY);
         } else {
            XylitolPotions.render(var3, this.renderX, this.renderY);
         }

         float[] size = XylitolPotions.size();
         this.width = size[0];
         this.height = size[1];
         return;
      }

      switch (var3) {
         case "Sexy":
            this.width = 92.0F;
            this.height = this.heightAnimation.getOutput();
            if (!shadow) {
               RoundedUtil.drawRound(this.renderX, this.renderY, this.width, this.height, 6.0F, new Color(this.setting.bgColor(), true));
            } else {
               RoundedUtil.drawRound(this.renderX, this.renderY, this.width, this.height, 6.0F, new Color(this.setting.color(), true));
            }

            Fonts.interSemiBold.get(13.0F).drawString("Potions", this.renderX + 8.0F, this.renderY + 7.0F + 2.0F, -1);
            Fonts.nursultan.get(14.0F).drawString("E", this.renderX + this.width - 16.0F, this.renderY + 9.0F, this.setting.color(0));
            float offset = this.renderY + 21.0F;
            // 把列表裁剪到动画中的背景范围内，新出现的药水行会随背景长高被柔和地"揭开"，
            // 而不是先完整显示在面板外、背景再追上来
            RenderUtil.startGlScissor((int)this.renderX, (int)this.renderY, (int)this.width, (int)Math.max(0.0F, this.height) + 2);

            for (MobEffectInstance potion : potions) {
               String namex = EffectUtil.name(potion)
                  + " "
                  + (potion.getAmplifier() > 0 ? I18n.get("enchantment.level." + (potion.getAmplifier() + 1)) : "");
               String duration = EffectUtil.duration(potion);
               Fonts.Bold.get(11.0F).drawString(namex, this.renderX + 8.0F, offset, -1);
               Fonts.psBold.get(11.0F).drawString(duration, this.renderX + this.width - 8.0F - Fonts.psBold.get(11.0F).getStringWidth(duration), offset, -1);
               offset += 10.0F;
            }

            RenderUtil.stopGlScissor();

            this.heightAnimation.animate(20 + potions.size() * 10, 20);
            break;
         case "Type 1":
            float posX = this.renderX;
            float posY = this.renderY;
            float fontSize = 13.0F;
            float padding = 5.0F;
            float iconSizeX = 10.0F;
            String name = "Potions";
            if (!shadow) {
               RoundedUtil.drawRound(posX, posY, this.width, this.height, 4.0F, new Color(this.setting.bgColor(), true));
            } else {
               RoundedUtil.drawRound(posX, posY, this.width, this.height, 4.0F, new Color(this.setting.color(), true));
            }

            Fonts.interMedium.get(fontSize).drawCenteredString(name, posX - 22.0F + this.width / 2.0F, posY + padding + 0.5F + 2.0F, -1);
            float imagePosX = posX + this.width - iconSizeX - padding;
            Fonts.nursultan.get(fontSize).drawString("E", imagePosX + 2.0F, posY + 7.0F + 2.0F, this.setting.color());
            posY += Fonts.interMedium.get(fontSize).getHeight() + padding * 2.0F;
            float maxWidth = Fonts.interMedium.get(fontSize).getStringWidth(name) + padding * 2.0F;
            float baseHeight = Fonts.interMedium.get(fontSize).getHeight() + padding * 2.0F;
            if (!shadow) {
               RoundedUtil.drawRound(posX + 0.5F, posY + 1.5F, this.width - 1.0F, 1.25F, 3.0F, new Color(ColorUtil.darker(this.setting.color(), 0.4F)));
            } else {
               RoundedUtil.drawRound(posX + 0.5F, posY + 1.5F, this.width - 1.0F, 1.25F, 3.0F, new Color(ColorUtil.darker(this.setting.bgColor(), 0.4F)));
            }

            posY += 7.5F;
            float potionHeight = 0.0F;
            float bgHeight = this.height;

            for (MobEffectInstance ignored : potions) {
               potionHeight += Fonts.interMedium.get(fontSize).getHeight() + padding;
            }

            this.heightAnimation.animate(baseHeight + potionHeight + 4.5F + 1.25F, 20);
            this.height = this.heightAnimation.getOutput();
            // 裁剪到本帧背景实际使用的范围（动画步进前的高度），新增药水行随背景长高被逐渐揭开
            RenderUtil.startGlScissor((int)posX, (int)this.renderY, (int)this.width, (int)Math.max(0.0F, bgHeight) + 2);

            for (MobEffectInstance effect : potions) {
               MobEffectInstance potion = effect;
               String potionName = EffectUtil.name(potion);
               String durationText = EffectUtil.duration(effect);
               String nameText = potionName + " " + (effect.getAmplifier() > 0 ? I18n.get("enchantment.level." + (effect.getAmplifier() + 1)) : "");
               float nameWidth = Fonts.interMedium.get(fontSize).getStringWidth(nameText);
               float bindWidth = Fonts.interMedium.get(fontSize).getStringWidth(durationText);
               float localWidth = nameWidth + bindWidth + padding * 3.0F;
               Fonts.interMedium.get(fontSize).drawString(nameText, posX + padding, posY + 2.0F, -1);
               Fonts.interMedium.get(fontSize).drawString(durationText, posX + this.width - padding - bindWidth, posY + 2.0F, -1);
               if (localWidth > maxWidth) {
                  maxWidth = localWidth;
               }

               posY += Fonts.interMedium.get(fontSize).getHeight() + padding;
            }

            RenderUtil.stopGlScissor();
            this.width = Math.max(maxWidth, 80.0F);
            break;
         case "Type 2":
            this.widthAnimation.animate(this.width, 18);
            potions.sort(
               Comparator.comparingDouble(
                  effectx -> -Fonts.interRegular
                     .get(16.0F)
                     .getStringWidth(Objects.requireNonNull(EffectUtil.name(effectx)))
               )
            );
            float yOffsetx = 0.0F;
            this.heightAnimation.animate(potions.size() * 13 - 14, 18);
            float adjustedRenderXx = this.renderX + 1.0F;
            float panelHeight = Fonts.interBold.get(15.0F).getHeight() + 12.0F + this.heightAnimation.getOutput() + 4.0F + 2.0F;
            if (!shadow) {
               RoundedUtil.drawRound(
                  adjustedRenderXx,
                  this.renderY + yOffsetx,
                  this.widthAnimation.getOutput(),
                  panelHeight,
                  4.0F,
                  new Color(this.setting.bgColor(), true)
               );
            } else {
               RoundedUtil.drawRound(
                  adjustedRenderXx,
                  this.renderY + yOffsetx,
                  this.widthAnimation.getOutput(),
                  panelHeight,
                  4.0F,
                  new Color(this.setting.color(), true)
               );
            }

            Fonts.interBold.get(15.0F).drawString("Potions Status", (double)(adjustedRenderXx + 4.0F), this.renderY + 4.5, this.setting.color());
            this.width = Mth.clamp(
               !potions.isEmpty()
                  ? Fonts.interRegular
                        .get(16.0F)
                        .getStringWidth(
                           Objects.requireNonNull(
                                 potions.stream()
                                    .max(
                                       Comparator.comparingDouble(
                                          effectx -> Fonts.interRegular
                                             .get(16.0F)
                                             .getStringWidth(Objects.requireNonNull(EffectUtil.name(effectx)))
                                       )
                                    )
                                    .stream()
                                    .findFirst()
                                    .orElse(null)
                              )
                              .getEffect().value().getDisplayName().getString()
                        )
                     + 20
                  : -5,
               62,
               999
            );
            this.height = Fonts.interRegular.get(15.0F).getHeight() + 8 + (12.0F + this.heightAnimation.getOutput());
            // 裁剪到动画中的面板范围（宽高都在动画），新增行随面板展开被柔和揭开
            RenderUtil.startGlScissor(
               (int)adjustedRenderXx, (int)(this.renderY + yOffsetx), (int)this.widthAnimation.getOutput(), (int)Math.max(0.0F, panelHeight) + 2
            );

            for (MobEffectInstance potion : potions) {
               String potionString = EffectUtil.name(potion)
                  + " "
                  + (potion.getAmplifier() > 0 ? I18n.get("enchantment.level." + (potion.getAmplifier() + 1)) : "");
               String durationString = EffectUtil.duration(potion);
               if (true) {
                  GlStateManager.pushMatrix();
                  RenderUtil.resetColor();
                  RenderHelper.enableGUIStandardItemLighting();
                  // EdMoonlight: 1.21 效果图标是 GUI 图集精灵
                  GlStateManager.scale(0.5, 0.5, 0.5);
                  EffectUtil.drawIcon(potion, (adjustedRenderXx + 3.0F) * 9.0F / 4.5F, (6 + Fonts.interRegular.get(15.0F).getHeight() + this.renderY + yOffsetx + 0.5F + potions.indexOf(potion) * 13) * 9.0F / 4.5F, 18);
                  GlStateManager.scale(2.0, 2.0, 2.0);
                  RenderHelper.disableStandardItemLighting();
                  GlStateManager.popMatrix();
                  RenderUtil.resetColor();
               }

               Fonts.interRegular
                  .get(16.0F)
                  .drawString(
                     potionString,
                     adjustedRenderXx + 15.0F,
                     Fonts.interRegular.get(15.0F).getHeight() + this.renderY + yOffsetx + 4.0F + 2.0F + 3.0F + potions.indexOf(potion) * 13,
                     -1
                  );
               Fonts.interRegular
                  .get(14.0F)
                  .drawCenteredString(
                     durationString,
                     1.0F
                        + adjustedRenderXx
                        - 6.0F
                        + this.widthAnimation.getOutput()
                        - Fonts.interRegular.get(16.0F).getStringWidth(durationString)
                        + Fonts.interRegular.get(16.0F).getStringWidth(durationString) / 2.0F
                        + 3.0F,
                     this.renderY + yOffsetx + 4.0F + Fonts.interBold.get(15.0F).getHeight() + 2.0F + 2.0F + 2.0F + potions.indexOf(potion) * 13,
                     -1
                  );
            }

            RenderUtil.stopGlScissor();
            break;
         case "NeverLose":
            // 宽度按实际绘制内容测：图标 + 本地化名字(含等级) + 间距 + 时长。
            // 原先量的是未翻译的 effect key、不含等级和时长，长名字会和右侧时长挤在一起
            float nlWidth = 80.0F;

            for (MobEffectInstance potion : potions) {
               String nameStr = EffectUtil.name(potion)
                  + " "
                  + (potion.getAmplifier() > 0 ? I18n.get("enchantment.level." + (potion.getAmplifier() + 1)) : "");
               float rowWidth = 15.0F
                  + Fonts.interSemiBold.get(16.0F).getStringWidth(nameStr)
                  + 8.0F
                  + Fonts.interSemiBold.get(14.0F).getStringWidth(EffectUtil.duration(potion))
                  + 5.0F;
               nlWidth = Math.max(nlWidth, rowWidth);
            }

            this.width = Math.min(nlWidth, 999.0F);
            this.widthAnimation.animate(this.width, 18);
            potions.sort(
               Comparator.comparingDouble(
                  effectx -> -Fonts.interSemiBold
                     .get(16.0F)
                     .getStringWidth(Objects.requireNonNull(EffectUtil.name(effectx)))
               )
            );
            float adjustedRenderX = this.renderX + 1.0F;
            float yOffset = 18.0F;
            if (!shadow) {
               RoundedUtil.drawRound(
                  adjustedRenderX, this.renderY, this.widthAnimation.getOutput(), 14.0F, 4.0F, ColorUtil.applyOpacity(NeverLose.bgColor, 1.0F)
               );
               Fonts.nursultan.get(15.0F).drawString("E ", adjustedRenderX + 4.0F, this.renderY + 6.0F, NeverLose.iconRGB);
               Fonts.interSemiBold
                  .get(15.0F)
                  .drawString("Potions Status", (double)(adjustedRenderX + Fonts.nursultan.get(15.0F).getStringWidth("E ")), this.renderY + 5.5, NeverLose.textRGB);
            } else {
               RoundedUtil.drawRound(adjustedRenderX, this.renderY, this.widthAnimation.getOutput(), 14.0F, 4.0F, NeverLose.bgColor);
            }

            // 没有药水时列表面板收到 0 高并不再绘制（原先目标高度是 -14，面板会画成负高度的残影）
            this.heightAnimation.animate(potions.isEmpty() ? -12.0F : potions.size() * 13 - 14, 18);
            float listHeight = 12.0F + this.heightAnimation.getOutput();
            if (listHeight > 1.0F) {
               if (!shadow) {
                  RoundedUtil.drawRound(adjustedRenderX, this.renderY + yOffset, this.widthAnimation.getOutput(), listHeight, 4.0F, ColorUtil.applyOpacity(NeverLose.bgColor, 1.0F));
               } else {
                  RoundedUtil.drawRound(adjustedRenderX, this.renderY + yOffset, this.widthAnimation.getOutput(), listHeight, 4.0F, NeverLose.bgColor);
               }
            }

            // 拖拽/悬停框覆盖标题 + 列表（原先固定 15，只框住标题）
            this.height = listHeight > 1.0F ? yOffset + listHeight : 14.0F;
            // 阴影/模糊遮罩只需要底板形状，文字和图标只在正常渲染时画
            if (shadow || listHeight <= 1.0F) {
               break;
            }

            // 裁剪到动画中的列表面板范围，新增行随面板展开被柔和揭开
            RenderUtil.startGlScissor((int)adjustedRenderX, (int)(this.renderY + yOffset), (int)this.widthAnimation.getOutput(), (int)listHeight + 2);
            int row = 0;

            for (MobEffectInstance potion : potions) {
               String potionString = EffectUtil.name(potion)
                  + " "
                  + (potion.getAmplifier() > 0 ? I18n.get("enchantment.level." + (potion.getAmplifier() + 1)) : "");
               String durationString = EffectUtil.duration(potion);
               float rowY = this.renderY + yOffset + row * 13;
               if (true) {
                  GlStateManager.pushMatrix();
                  RenderUtil.resetColor();
                  RenderHelper.disableStandardItemLighting();
                  GlStateManager.enableBlend();
                  GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
                  // EdMoonlight: 1.21 效果图标是 GUI 图集精灵
                  GlStateManager.scale(0.5, 0.5, 0.5);
                  float scaledX = (adjustedRenderX + 2.5F) * 2.0F;
                  float scaledY = (rowY + 1.0F) * 2.0F;
                  EffectUtil.drawIcon(potion, scaledX, scaledY, 18);
                  GlStateManager.scale(2.0, 2.0, 2.0);
                  GlStateManager.popMatrix();
               }

               Fonts.interSemiBold.get(16.0F).drawString(potionString, adjustedRenderX + 15.0F, rowY + 4.0F, NeverLose.textRGB);
               // 时长右对齐到面板内边距（原先用 16 号字测宽、14 号字居中绘制，右边距随数字长短漂移）；
               // 剩余不足 10 秒时渐变为柔和的红色，提示即将失效
               float urgency = Mth.clamp(1.0F - potion.getDuration() / 200.0F, 0.0F, 1.0F);
               int durationColor = urgency > 0.0F
                  ? ColorUtil.interpolateColor2(new Color(this.setting.color()), new Color(255, 95, 95), urgency)
                  : this.setting.color();
               FontRenderer durationFont = Fonts.interSemiBold.get(14.0F);
               durationFont.drawString(
                  durationString,
                  adjustedRenderX + this.widthAnimation.getOutput() - 5.0F - durationFont.getStringWidth(durationString),
                  rowY + 4.0F,
                  durationColor
               );
               row++;
            }

            RenderUtil.stopGlScissor();
      }
   }

   private int calculateMaxPotionWidth() {
      List<MobEffectInstance> potions = new ArrayList<>(mc.player.getActiveEffects());
      int maxWidth = 80;

      for (MobEffectInstance effect : potions) {
         MobEffectInstance potion = effect;
         String potionName = EffectUtil.name(potion);
         int amplifier = effect.getAmplifier();
         String potionNameWithLevel = amplifier > 0 ? potionName + " " + (amplifier + 1) : potionName;
         float nameWidth = Fonts.interSemiBold.get(13.0F).getStringWidth(potionNameWithLevel);
         float iconWidth = 16.0F;
         float totalWidth = nameWidth + iconWidth + 30.0F;
         if (totalWidth > maxWidth) {
            maxWidth = (int)totalWidth;
         }
      }

      return maxWidth;
   }

   private int calculatePotionOffset() {
      List<MobEffectInstance> potions = new ArrayList<>(mc.player.getActiveEffects());
      return potions.isEmpty() ? -1 : potions.size() * 12;
   }
}
