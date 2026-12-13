package wtf.moonlight.module.impl.visual.quiet;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.impl.visual.NameTags;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.player.InventoryUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.legacy.GlStateManager;

/** OpenQuiet's Opal / Simple tags, drawn through the backend-independent NextGen renderer. */
public final class QuietNameTags implements InstanceAccess {
   private static final String DISTANCE = "\uE55C";
   private static final String PERSON = "\uE7FF";
   private static final String HEART = "\uE87D";
   private static final int GRAY = 0xFFC0C0C0;
   private static final int WHITE = 0xFFFFFFFF;
   private static final int RED = 0xFFFF5555;
   private static final int GOLD = 0xFFFFD700;
   private static final Color BOX = new Color(0, 0, 0, 120);
   private final NameTags settings;
   private final Map<Player, Artifacts> artifacts = new HashMap<>();

   public QuietNameTags(NameTags settings) {
      this.settings = settings;
   }

   public boolean shouldRender(Player player) {
      return mc.player != null && player != mc.player && player.isAlive() && !player.isRemoved()
         && player.distanceToSqr(mc.player) <= this.settings.quietRange.getValue() * this.settings.quietRange.getValue()
         && !player.getName().getString().startsWith("CIT-")
         && (!player.isInvisible() || this.settings.quietInvisibles.get())
         && (!this.settings.quietHideTeammates.get() || !mc.player.isAlliedTo(player));
   }

   public void clear() {
      this.artifacts.clear();
   }

  /** Only visible players and their two hands are inspected, at most four times per second. */
   public void update(Set<Player> visible) {
      this.artifacts.keySet().retainAll(visible);
      if (!this.settings.quietArtifacts.get()) {
         this.clear();
         return;
      }
      long now = System.nanoTime();
      for (Player player : visible) {
         Artifacts state = this.artifacts.computeIfAbsent(player, p -> new Artifacts());
         if (now - state.checked < 250_000_000L) {
            continue;
         }
         state.checked = now;
         for (ItemStack stack : new ItemStack[]{player.getMainHandItem(), player.getOffhandItem()}) {
            if (special(stack)) {
  // One snapshot per item type keeps changing durability/counts from growing the cache.
               state.items.put(stack.getItem(), stack.copy());
            }
         }
      }
   }

   private static boolean special(ItemStack stack) {
      if (stack.isEmpty()) {
         return false;
      }
      return stack.is(Items.ENCHANTED_GOLDEN_APPLE) || stack.is(Items.END_CRYSTAL)
         || stack.getHoverName().getString().contains("一刀")
         || stack.is(Items.GOLDEN_AXE) && InventoryUtil.enchantLevel(stack, Enchantments.SHARPNESS) > 100
         || (stack.is(Items.SLIME_BALL) || stack.is(Items.STICK)) && InventoryUtil.enchantLevel(stack, Enchantments.KNOCKBACK) > 1
         || stack.getItem() instanceof BowItem && (InventoryUtil.enchantLevel(stack, Enchantments.PUNCH) > 2
            || InventoryUtil.enchantLevel(stack, Enchantments.POWER) > 3);
   }

   private List<ItemStack> items(Player player) {
      Artifacts state = this.artifacts.get(player);
      return this.settings.quietArtifacts.get() && state != null ? new ArrayList<>(state.items.values()) : List.of();
   }

  /** Quiet's own scale (NameTags.scaleSetting, default 0.3); the NextGen Scale slider multiplies it. */
   private float quietScale() {
      return 0.3F * this.settings.scale.getValue();
   }

  /** Size in GUI units of the tag drawn above the anchor (ClickGUI preview). */
   public float[] size(Player player) {
      float s = this.quietScale();
      if (this.settings.quietStyle.is("Simple")) {
         return new float[]{this.simple(player).width * s, SIMPLE_HEIGHT * s};
      }
      return new float[]{this.opal(player).width * s, OPAL_HEIGHT * s};
   }

  /**
  * box = {left, top, right, bottom}; in game all four are the projected point 0.5 above the head (minus 2, rounded),
  * Quiet's ProjectionUtil anchor. Everything is drawn in Quiet's local units under translate(anchor) + scale(s).
  */
   public void render(Player player, float[] box, boolean shader) {
      float ax = (box[0] + box[2]) / 2.0F;
      float ay = box[1];
      float s = this.quietScale();
      if (this.settings.quietStyle.is("Simple")) {
         this.renderSimple(player, ax, ay, s, shader);
      } else if (!shader) {
  // Opal has no blur pass
         this.renderOpal(player, ax, ay, s);
      }
   }

  // ---- Opal (nametag/OpalNameTag.java) ----
  // Fonts are 28 (14 GUI px). Quiet's FontMetrics report ascent = 14 / descent = 0, so the row is 14 + 2 * 4 - 4 = 18 high and
  // DrawContext.drawString(y) puts the baseline at y - 15 + realAscent; NextGen's drawString(y) at y - 3 + realAscent,
  // so a Quiet y becomes y - 12. Quiet's text y is originY + 17 (+1 icons, -1 numbers, -3 name, +0 absorption).
   private static final float OPAL_HEIGHT = 18.0F;
   private static final float PAD = 4.0F;
   private static final float GAP = 4.0F;

   private Opal opal(Player player) {
      FontRenderer main = Fonts.quietName.get(28.0F);
      FontRenderer number = Fonts.quietNumber.get(28.0F);
      FontRenderer icon = Fonts.quietIcon.get(28.0F);
      int distance = mc.player == null ? 0 : (int)mc.player.distanceTo(player);
      String distanceText = distance + "m";
      String name = player.getDisplayName().getString();
      String healthText = String.valueOf(Math.round(health(player)));
      int absorb = Math.round(nonNegative(player.getAbsorptionAmount()));
      String absorbText = absorb > 0 ? String.valueOf(absorb) : "";
      float distW = icon.getStringWidth(DISTANCE) + 2.0F + number.getStringWidth(distanceText) + PAD * 2.0F;
      float nameW = icon.getStringWidth(PERSON) + 6.0F + main.getStringWidth(name) + PAD * 2.0F;
      float healthW = icon.getStringWidth(HEART) + 2.0F + number.getStringWidth(healthText) + PAD * 2.0F;
      float absorbW = absorbText.isEmpty() ? 0.0F : icon.getStringWidth(HEART) + 2.0F + number.getStringWidth(absorbText) + PAD * 2.0F;
      List<ItemStack> items = this.items(player);
      int count = items.size();
      int boxes = 3 + (absorbText.isEmpty() ? 0 : 1) + count;
      float itemsW = OPAL_HEIGHT * count + (count > 0 ? GAP * (count - 1) : 0.0F);
      float width = distW + nameW + healthW + absorbW + itemsW + GAP * (boxes - 1);
      return new Opal(main, number, icon, distanceText, name, healthText, absorbText, distW, nameW, healthW, absorbW, items, width);
   }

   private void renderOpal(Player player, float ax, float ay, float s) {
      Opal l = this.opal(player);
      float originX = -l.width / 2.0F;
      float originY = -OPAL_HEIGHT;
      float text = originY + 5.0F;
      List<float[]> itemSpots = new ArrayList<>();
      GlStateManager.pushMatrix();
      GlStateManager.translate(ax, ay, 0.0F);
      GlStateManager.scale(s, s, 1.0F);
      try {
         float x = originX;
         RoundedUtil.drawRound(x, originY, l.distW, OPAL_HEIGHT, 6.0F, BOX);
         float iconW = l.icon.getStringWidth(DISTANCE);
         l.icon.drawString(DISTANCE, x + PAD, text + 1.0F, GRAY);
         l.number.drawString(l.distanceText, x + PAD + iconW + 2.0F, text - 1.0F, GRAY);
         x += l.distW + GAP;

  // the name box is drawn 2 wider than it advances
         RoundedUtil.drawRound(x, originY, l.nameW + 2.0F, OPAL_HEIGHT, 6.0F, BOX);
         iconW = l.icon.getStringWidth(PERSON);
         l.icon.drawString(PERSON, x + PAD, text, WHITE);
         l.main.drawString(l.name, x + PAD + iconW + 6.0F, text - 3.0F, WHITE);
         x += l.nameW + GAP;

         RoundedUtil.drawRound(x, originY, l.healthW, OPAL_HEIGHT, 6.0F, BOX);
         iconW = l.icon.getStringWidth(HEART);
         l.icon.drawString(HEART, x + PAD, text + 1.0F, RED);
         l.number.drawString(l.healthText, x + PAD + iconW + 2.5F, text - 1.0F, WHITE);
         x += l.healthW;

         if (!l.absorbText.isEmpty()) {
            x += GAP;
            RoundedUtil.drawRound(x, originY, l.absorbW, OPAL_HEIGHT, 6.0F, BOX);
            l.icon.drawString(HEART, x + PAD, text + 1.0F, GOLD);
            l.number.drawString(l.absorbText, x + PAD + iconW + 2.5F, text, WHITE);
            x += l.absorbW;
         }

         for (ItemStack ignored : l.items) {
            x += GAP;
            RoundedUtil.drawRound(x, originY, OPAL_HEIGHT, OPAL_HEIGHT, 6.0F, BOX);
            itemSpots.add(new float[]{ax + (x + OPAL_HEIGHT / 2.0F) * s - 5.0F, ay + (originY + OPAL_HEIGHT / 2.0F) * s - 5.0F});
            x += OPAL_HEIGHT;
         }
      } finally {
         GlStateManager.popMatrix();
      }
  // Quiet renders the items afterwards in screen space: top left at the box centre - 5, scaled by s
      for (int i = 0; i < itemSpots.size(); i++) {
         quietItem(l.items.get(i), itemSpots.get(i)[0], itemSpots.get(i)[1], s);
      }
   }

  // ---- Simple (nametag/SimpleNameTag.java) ----
  // Font 16 (8 GUI px): box = 8 + 2 * 4 high. Quiet's text y is originY + 4 - 8 + 35 = originY + 31, which is originY + 25
  // here (below the pill; Quiet draws it there too). The pill gets a blur (Quiet: radius 8, 0.6 opacity).
   private static final float SIMPLE_HEIGHT = 16.0F;

   private Simple simple(Player player) {
      FontRenderer font = Fonts.quietName.get(16.0F);
      String name = player.getName().getString() + " | ";
      String health = healthText(player);
      float textW = font.getStringWidth(name + health);
      List<ItemStack> items = this.items(player);
      float width = textW + PAD * 2.0F + (SIMPLE_HEIGHT + GAP) * items.size();
      return new Simple(font, name, health, textW, items, width);
   }

   private void renderSimple(Player player, float ax, float ay, float s, boolean shader) {
      Simple l = this.simple(player);
      float originX = -l.width / 2.0F;
      float originY = -SIMPLE_HEIGHT;
      if (shader) {
         RoundedUtil.drawRound(ax + originX * s, ay + originY * s, l.width * s, SIMPLE_HEIGHT * s,
            Math.min(8.0F, SIMPLE_HEIGHT * s / 2.0F), Color.BLACK);
         return;
      }
      List<float[]> itemSpots = new ArrayList<>();
      GlStateManager.pushMatrix();
      GlStateManager.translate(ax, ay, 0.0F);
      GlStateManager.scale(s, s, 1.0F);
      try {
         Color shade = new Color(0, 0, 0, 80);
         RoundedUtil.drawRound(originX, originY, l.width, SIMPLE_HEIGHT, 6.0F, shade);
         float ratio = ratio(player);
         if (ratio > 0.0F) {
            float w = l.width * ratio;
            RoundedUtil.drawRound(originX, originY, w, SIMPLE_HEIGHT, Math.min(6.0F, w / 2.0F), shade);
         }
         float text = originY + 25.0F;
         l.font.drawString(l.name, originX + PAD, text, WHITE);
         l.font.drawString(l.health, originX + PAD + l.font.getStringWidth(l.name), text, healthColor(ratio));
         float x = originX + l.textW + PAD * 2.0F + GAP;
         for (ItemStack ignored : l.items) {
            RoundedUtil.drawRound(x, originY, SIMPLE_HEIGHT, SIMPLE_HEIGHT, 6.0F, BOX);
            itemSpots.add(new float[]{
               Math.round(ax + (x + SIMPLE_HEIGHT / 2.0F) * s - 8.0F), Math.round(ay + (originY + SIMPLE_HEIGHT / 2.0F) * s - 8.0F)
            });
            x += SIMPLE_HEIGHT + GAP;
         }
      } finally {
         GlStateManager.popMatrix();
      }
  // full size (16 px) items in screen space, as Quiet does
      for (int i = 0; i < itemSpots.size(); i++) {
         quietItem(l.items.get(i), itemSpots.get(i)[0], itemSpots.get(i)[1], 1.0F);
      }
   }

  /** GuiGraphics.renderItem + renderItemDecorations under translate/scale, as Quiet draws its artifacts. */
   private static void quietItem(ItemStack stack, float x, float y, float scale) {
      var g = wtf.moonlight.util.render.engine.RenderContext.graphics();
      if (g == null) {
         return;
      }
      g.pose().pushMatrix();
      g.pose().translate(x, y);
      g.pose().scale(scale, scale);
      g.item(stack, 0, 0);
      g.itemDecorations(mc.font, stack, 0, 0, null);
      g.pose().popMatrix();
   }

   private static float nonNegative(float value) {
      return Float.isFinite(value) ? Math.max(0.0F, value) : 0.0F;
   }

   private static float health(Player player) {
      return nonNegative(player.getHealth());
   }

   private static float ratio(Player player) {
      float max = nonNegative(player.getMaxHealth());
      return max > 0.0F ? Math.min(1.0F, Math.min(health(player), 20.0F) / max) : 0.0F;
   }

   private static String healthText(Player player) {
      int absorb = Math.round(nonNegative(player.getAbsorptionAmount()));
      return Math.round(Math.min(health(player), 20.0F)) + (absorb > 0 ? "+" + absorb : "") + "HP";
   }

   private static int healthColor(float ratio) {
      if (ratio >= 0.6F) {
         return new Color((int)(255.0F * (1.0F - (ratio - 0.6F) / 0.4F)), 255, 0).getRGB();
      }
      if (ratio >= 0.3F) {
         return new Color(255, (int)(255.0F * (ratio - 0.3F) / 0.3F), 0).getRGB();
      }
      return new Color((int)(128.0F + 127.0F * ratio / 0.3F), 0, 0).getRGB();
   }

   private static final class Artifacts {
      long checked;
      final Map<Item, ItemStack> items = new LinkedHashMap<>();
   }

   private record Opal(FontRenderer main, FontRenderer number, FontRenderer icon, String distanceText, String name,
                       String healthText, String absorbText, float distW, float nameW, float healthW, float absorbW,
                       List<ItemStack> items, float width) {
   }

   private record Simple(FontRenderer font, String name, String health, float textW, List<ItemStack> items, float width) {
   }
}
