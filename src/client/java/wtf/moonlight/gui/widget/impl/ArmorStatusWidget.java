package wtf.moonlight.gui.widget.impl;
import wtf.moonlight.util.player.InventoryUtil;

import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import java.awt.Color;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;

public class ArmorStatusWidget extends Widget {
   public ArmorStatusWidget() {
      super("Armor HUD");
      this.x = 20.0F;
      this.y = 200.0F;
      this.width = 65.0F;
      this.height = 81.0F;
   }

   @Override
   public void render() {
      if (wtf.moonlight.script.HudStyles.drawWidget("armor", this, wtf.moonlight.script.HudStyleData::armor)) {
         return;
      }

      this.ArmorDisplay(false);
   }

   @Override
   public void onShader(Shader2DEvent event) {
      if (wtf.moonlight.script.HudStyles.active("armor")) {
         return;
      }

      this.ArmorDisplay(true);
   }

   @Override
   public boolean shouldRender() {
      return INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.ArmorHud.class).isEnabled();
   }

   public void ArmorDisplay(boolean shadow) {
      ItemStack[] armorInventory = InventoryUtil.armor(mc.player);
      this.width = 65.0F;
      this.height = 81.0F;
      if (!shadow) {
         RoundedUtil.drawRound(this.renderX, this.renderY, this.width, this.height, 6.0F, new Color(this.setting.bgColor(), true));
      } else {
         RoundedUtil.drawRound(this.renderX, this.renderY, this.width, this.height, 6.0F, new Color(this.setting.color(), true));
  // 阴影/模糊遮罩只需要底板形状，文字、图标、耐久条只在正常渲染时画
         return;
      }

      Fonts.interSemiBold.get(15.0F).drawString("Armor Status", this.renderX + 8.0F, this.renderY + 7.0F, this.setting.color());
      float offset = this.renderY + 80.0F;
      FontRenderer protFont = Fonts.interMedium.get(12.0F);
      FontRenderer durabilityFont = Fonts.interMedium.get(16.0F);

      for (ItemStack itemStack : armorInventory) {
         offset -= 16.0F;
         if (itemStack != null && !itemStack.isEmpty()) {
  // 南瓜/头颅等没有耐久的头盔只画图标，避免 0/0 得到 NaN 的耐久条
            boolean damageable = itemStack.getMaxDamage() > 0;
            if (damageable) {
               float damageRate = Mth.clamp((float)(itemStack.getMaxDamage() - itemStack.getDamageValue()) / itemStack.getMaxDamage(), 0.0F, 1.0F);
               RoundedUtil.drawRound(this.renderX + 26.0F, offset + 2.0F, 1.0F, 12.0F, 1.0F, false, new Color(255, 255, 255, 100));
               RoundedUtil.drawRound(
                  this.renderX + 26.0F,
                  offset + 2.0F + (1.0F - damageRate) * 12.0F,
                  1.0F,
                  damageRate * 12.0F,
                  1.0F,
                  false,
                  new Color(255, (int)(255.0F * damageRate), (int)(255.0F * damageRate), 255)
               );
            }

  // 带物品光照和附魔光效绘制（原先无光照，盔甲图标偏暗发灰）
            RenderUtil.renderItemStack(itemStack, (int)(this.renderX + 4.0F), (int)offset, 1.0F);
            int protection = InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(0), itemStack);
            if (protection != 0) {
               String protectionText = "P" + protection;
  // 角标贴着图标右上角、和耐久条留 1px（原先用字符数当像素做偏移，位置随文字长度乱跳）
               protFont.drawString(protectionText, this.renderX + 25.0F - protFont.getStringWidth(protectionText), offset + 1.0F, -1);
            }

            if (damageable) {
               String damageText = String.valueOf(itemStack.getMaxDamage() - itemStack.getDamageValue());
  // 耐久数字在耐久条右侧区域内居中，三位/四位数对齐一致
               float textAreaX = this.renderX + 29.0F;
               float textAreaW = this.width - 29.0F - 4.0F;
               durabilityFont.drawString(
                  damageText, textAreaX + (textAreaW - durabilityFont.getStringWidth(damageText)) / 2.0F, offset + 6.0F, -1
               );
            }
         }
      }
   }
}
