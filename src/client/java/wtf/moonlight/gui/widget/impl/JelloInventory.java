package wtf.moonlight.gui.widget.impl;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.jello.JelloTheme;
import wtf.moonlight.module.impl.display.InventoryHud;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw2D;

/**
 * Sigma 5 Jello 的 InventoryHUD（Sigma-CN module/impl/gui/jello/InventoryHUD）。
 * 卡片坐标：格子 18、间距 19、内边距 4；第一行护甲（头→脚）+ 右端副手，下面隔 4 是 3×9 背包。
 * Sigma 默认 Scale 1.3（Sigma 像素），换成 GUI 单位就是 × 0.65；HUD 编辑器里的缩放再乘在外面。
 * 卡片 #14141F（模糊 0.52 / 不模糊 0.93），上下 1 单位 0x17FFFFFF 细线，格子 0x0DFFFFFF，
 * 耐久条 16×2（底 0x73000000，绿 #57D98B / 黄 #F2C14E / 红 #E05A5A），数量 9 号字带 0.5 偏移黑影。
 */
final class JelloInventory implements InstanceAccess {
   private static final int COLS = 9;
   private static final int ROWS = 3;
   private static final float CELL = 18.0F;
   private static final float PITCH = 19.0F;
   private static final float PAD = 4.0F;
   private static final float ARMOR_GAP = 4.0F;
   private static final float CARD_W = COLS * PITCH - 1.0F + PAD * 2.0F;
   private static final float K = 0.65F;
   private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

   private JelloInventory() {
   }

   private static float gridTop(InventoryHud hud) {
      return PAD + (hud.jelloArmor.get() || hud.jelloOffhand.get() ? CELL + ARMOR_GAP : 0.0F);
   }

   private static float cardH(InventoryHud hud) {
      return gridTop(hud) + ROWS * PITCH - 1.0F + PAD;
   }

   static float[] size(InventoryHud hud) {
      return new float[]{CARD_W * K, cardH(hud) * K};
   }

   private record Slot(ItemStack stack, float x, float y) {
   }

   static void render(InventoryHud hud, float x, float y) {
      if (mc.player == null) {
         return;
      }

      float h = cardH(hud);
      boolean blur = hud.jelloBlur.get();
      if (blur) {
         Draw2D.blur(x, y, CARD_W * K, h * K, 0.0F, 1.0F);
      }

      RenderUtil.scaleStart(x, y, K);
      try {
         Draw2D.rect(x, y, CARD_W, h, JelloTheme.withAlpha(0x14141F, blur ? 0.52F : 0.93F));
         Draw2D.rect(x, y, CARD_W, 1.0F, 0x17FFFFFF);
         Draw2D.rect(x, y + h - 1.0F, CARD_W, 1.0F, 0x17FFFFFF);
         List<Slot> slots = new ArrayList<>(COLS * ROWS + 5);
         float top = gridTop(hud);
         for (int i = 0; i < COLS * ROWS; i++) {
            slots.add(new Slot(mc.player.getInventory().getItem(9 + i), x + PAD + i % COLS * PITCH, y + top + i / COLS * PITCH));
         }

         if (hud.jelloArmor.get()) {
            for (int i = 0; i < ARMOR.length; i++) {
               slots.add(new Slot(mc.player.getItemBySlot(ARMOR[i]), x + PAD + i * PITCH, y + PAD));
            }
         }

         if (hud.jelloOffhand.get()) {
            slots.add(new Slot(mc.player.getOffhandItem(), x + CARD_W - PAD - CELL, y + PAD));
         }

         for (Slot s : slots) {
            Draw2D.rect(s.x, s.y, CELL, CELL, 0x0DFFFFFF);
         }

         for (Slot s : slots) {
            if (!s.stack.isEmpty()) {
               RenderUtil.renderItemStack(s.stack, s.x + 1.0F, s.y + 1.0F, 1.0F);
            }
         }

         FontRenderer font = JelloTheme.medium(18.0F);
         for (Slot s : slots) {
            overlay(hud, s, font);
         }
      } finally {
         RenderUtil.scaleEnd();
      }
   }

   private static void overlay(InventoryHud hud, Slot s, FontRenderer font) {
      ItemStack stack = s.stack;
      if (stack.isEmpty()) {
         return;
      }

      boolean damaged = hud.durability.get() && stack.isDamageableItem() && stack.getMaxDamage() > 0 && stack.getDamageValue() > 0;
      if (damaged) {
         float ratio = Math.max(0.0F, Math.min(1.0F, (stack.getMaxDamage() - (float)stack.getDamageValue()) / stack.getMaxDamage()));
         int color = ratio > 0.5F ? 0xFF57D98B : ratio > 0.25F ? 0xFFF2C14E : 0xFFE05A5A;
         Draw2D.rect(s.x + 1.0F, s.y + CELL - 3.0F, 16.0F, 2.0F, 0x73000000);
         if (ratio > 0.0F) {
            Draw2D.rect(s.x + 1.0F, s.y + CELL - 3.0F, 16.0F * ratio, 2.0F, color);
         }
      }

      if (stack.getCount() > 1) {
         String count = Integer.toString(stack.getCount());
         float cx = s.x + CELL - 1.0F - font.getStringWidth(count);
         float bottom = s.y + CELL - (damaged ? 4.0F : 1.0F);
         float cy = bottom - font.getHeight();
         font.drawStringNoFormat(count, cx + 0.5F, cy + 0.5F, 0xCC000000, false);
         font.drawStringNoFormat(count, cx, cy, 0xFFFFFFFF, false);
      }
   }
}
