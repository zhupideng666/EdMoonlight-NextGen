package wtf.moonlight.module.impl.visual.xylitol;
import wtf.moonlight.util.player.InventoryUtil;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.awt.Color;
import java.text.DecimalFormat;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.Client;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.impl.combat.AntiBot;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;

/**
 * Xylitol（shop.xiaoda.module.modules.render.NameTags）的两种名字标签，逐行照搬绘制：
 * Shit = 主题色顶条 + 深色底；Neon = 半透明圆角底。名字前带 [You]/[Target]/[Team]/[Strength]/[Regen]/[GodAxe]/[KBBall]/[GApple] 标记。
 * 原版按 HUD 模式选样式，这里做成 NameTags 的两个模式。FontManager.arial20/16 → Fonts.xylitol.get(20/16)；HUD.color(8) → Interface color(0)。
 * Teams 模块 → KillAura 的 Teams 过滤 + PlayerUtil.isInTeam；HYTUtils 的判断私有移植。
 */
public final class XylitolNameTags implements InstanceAccess {
   private static final DecimalFormat DF_1 = new DecimalFormat("0.0");

   private XylitolNameTags() {
   }

   // 原版 shouldRender：死亡 / 隐身 / 服务器假人 / NPC 不画，自己只在第三人称画
   public static boolean shouldRender(Entity entity) {
      if (entity.isRemoved() || entity.isInvisible()) {
         return false;
      } else {
         AntiBot antiBot = Client.INSTANCE.getModuleManager().getModule(AntiBot.class);
         if (antiBot != null && entity instanceof Player && antiBot.isBot((Player)entity)) {
            return false;
         } else if (!(entity instanceof Player)) {
            return false;
         } else {
            return entity == mc.player ? !mc.options.getCameraType().isFirstPerson() : !entity.getDisplayName().getString().contains("[NPC");
         }
      }
   }

   /** pos = {左, 上, 右, 下}（GUI 坐标） */
   public static void render(String mode, Player entity, float[] pos, boolean blur) {
      float x = pos[0];
      float y = pos[1];
      float right = pos[2];
      if (mode.equals("Shit (Xylitol)")) {
         drawShit(entity, x, y, right, blur);
      } else if (mode.equals("Neon (Xylitol)")) {
         drawNeon(entity, x, y, right, blur);
      }

      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   private static String rank(Player renderingEntity) {
      String rank = "";
      if (renderingEntity == mc.player) {
         rank = "§a[You] ";
      }

      KillAura aura = Client.INSTANCE.getModuleManager().getModule(KillAura.class);
      boolean teams = aura != null && aura.filter.isEnabled("Teams");
      boolean sameTeam = PlayerUtil.isInTeam(renderingEntity);
      if (aura != null && renderingEntity == aura.target) {
         rank = "§4[Target] ";
      } else if (teams && sameTeam) {
         rank = "§a[Team]";
      } else if (isStrength(renderingEntity) > 0 && renderingEntity != mc.player && !sameTeam) {
         rank = "§4[Strength] ";
      } else if (isRegen(renderingEntity) > 0 && renderingEntity != mc.player && !sameTeam) {
         rank = "§4[Regen]";
      } else if (isHoldingGodAxe(renderingEntity) && renderingEntity != mc.player && !sameTeam) {
         rank = "§4[GodAxe] ";
      } else if (isKBBall(renderingEntity.getMainHandItem()) && renderingEntity != mc.player && !sameTeam) {
         rank = "§4[KBBall] ";
      } else if (hasEatenGoldenApple(renderingEntity) > 0 && renderingEntity != mc.player && !sameTeam) {
         rank = "§4[GApple] ";
      }

      return rank;
   }

   private static void drawShit(Player renderingEntity, float x, float y, float right, boolean blur) {
      FontRenderer font = Fonts.xylitol.get(20.0F);
      String name = RenderUtil.legacyText(renderingEntity.getDisplayName());
      StringBuilder text = new StringBuilder(rank(renderingEntity) + "§f" + name + " " + DF_1.format(renderingEntity.getHealth()));
      double fontScale = 0.8;
      float middle = x + (right - x) / 2.0F;
      double fontHeight = font.getHeight() * fontScale;
      float textWidth = font.getStringWidth(text.toString());
      middle -= (float)(textWidth * fontScale / 2.0);
      GlStateManager.pushMatrix();
      GlStateManager.translate(middle, y - (fontHeight + 2.0), 0.0);
      GlStateManager.scale(fontScale, fontScale, 1.0);
      GlStateManager.translate(-middle, -(y - (fontHeight + 2.0)), 0.0);
      RoundedUtil.drawRound(middle - 3.0F - 2.0F, (float)(y - (fontHeight + 7.0)) - 2.0F, textWidth + 6.0F + 6.0F, 1.0F, 1.0F, new Color(color(0)));
      RoundedUtil.drawRound(middle - 3.0F - 2.0F, (float)(y - (fontHeight + 7.0)), textWidth + 6.0F + 6.0F, (float)(fontHeight / fontScale), 1.0F, new Color(19, 19, 19, 200));
      RenderUtil.resetColor();
      GlStateManager.popMatrix();
      if (!blur) {
         Fonts.xylitol.get(16.0F).drawStringWithShadow(text.toString(), middle, (float)(y - (fontHeight + 4.5)) + 1.0F, -1);
      }
   }

   private static void drawNeon(Player renderingEntity, float x, float y, float right, boolean blur) {
      FontRenderer font = Fonts.xylitol.get(20.0F);
      String name = RenderUtil.legacyText(renderingEntity.getDisplayName());
      StringBuilder text = new StringBuilder(rank(renderingEntity) + "§f" + name + " " + DF_1.format(renderingEntity.getHealth()));
      double fontScale = 0.8;
      float middle = x + (right - x) / 2.0F;
      double fontHeight = font.getHeight() * fontScale;
      float textWidth = font.getStringWidth(text.toString());
      middle -= (float)(textWidth * fontScale / 2.0);
      GlStateManager.pushMatrix();
      GlStateManager.translate(middle, y - (fontHeight + 2.0), 0.0);
      GlStateManager.scale(fontScale, fontScale, 1.0);
      GlStateManager.translate(-middle, -(y - (fontHeight + 2.0)), 0.0);
      Color backgroundTagColor = new Color(0, 0, 0, 100);
      RoundedUtil.drawRound(middle - 3.0F - 15.0F, (float)(y - (fontHeight + 7.0)), textWidth + 6.0F + 30.0F, (float)(fontHeight / fontScale), 4.0F, backgroundTagColor);
      RenderUtil.resetColor();
      GlStateManager.popMatrix();
      if (!blur) {
         Fonts.xylitol.get(16.0F).drawStringWithShadow(text.toString(), middle, (float)(y - (fontHeight + 5.0)) + 1.0F, -1);
      }
   }

   private static int color(int counter) {
      Interface hud = Client.INSTANCE.getModuleManager().getModule(Interface.class);
      return hud != null ? hud.color(counter) : -1;
   }

   // ---- HYTUtils ----

   private static boolean isHoldingGodAxe(Player player) {
      ItemStack holdingItem = InventoryUtil.equipment(player, 0);
      return isGodAxe(holdingItem);
   }

   private static boolean isGodAxe(ItemStack stack) {
      if (stack == null || stack.getItem() != Items.GOLDEN_AXE) {
         return false;
      }

      int durability = stack.getMaxDamage() - stack.getDamageValue();
      if (durability > 2) {
         return false;
      }

      // 1.8 遍历附魔 NBT 找 id == 16 且 lvl >= 666；1.21 附魔是数据组件
      return InventoryUtil.enchantLevel(stack, InventoryUtil.legacyEnchantment(16)) >= 666;
   }

   private static boolean isKBBall(ItemStack stack) {
      if (stack == null || stack.getItem() != Items.SLIME_BALL) {
         return false;
      }

      // 1.8 遍历附魔 NBT 找 id == 19 且 lvl >= 2；1.21 附魔是数据组件
      return InventoryUtil.enchantLevel(stack, InventoryUtil.legacyEnchantment(19)) >= 2;
   }

   private static int hasEatenGoldenApple(Player player) {
      MobEffectInstance regenPotion = player.getEffect(MobEffects.REGENERATION);
      if (regenPotion == null) {
         return -1;
      } else {
         return regenPotion.getAmplifier() < 4 ? -1 : regenPotion.getDuration();
      }
   }

   private static int isRegen(Player player) {
      MobEffectInstance regenPotion = player.getEffect(MobEffects.REGENERATION);
      return regenPotion == null ? -1 : regenPotion.getDuration();
   }

   private static int isStrength(Player player) {
      MobEffectInstance strengthPotion = player.getEffect(MobEffects.STRENGTH);
      return strengthPotion == null ? -1 : strengthPotion.getDuration();
   }
}
