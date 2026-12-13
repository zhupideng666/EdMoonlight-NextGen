package wtf.moonlight.gui.loadout;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import org.lwjgl.glfw.GLFW;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.click.dropdown.modules.Widgets;
import wtf.moonlight.module.impl.player.loadout.tree.Matcher;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw2D;

/**
 * 选物品的小窗：按名字或 ID 搜原版物品，空查询时先列身上带的物品。
 * 药水、喷溅、滞留、药箭按药水种类各列一格（"healing"、"Splash Potion of Strength" 都能搜到），选中后按种类匹配。
 * 以 {@code #} 开头回车 = 加物品标签；查询是完整 ID 但本客户端不认识时，回车按 ID 原样加入（服务器自定义物品）。
 */
final class ItemSearch {
   private static final int COLS = 10;
   private static final float CELL = 22.0F;
   private static final int MAX = 120;

   private Consumer<Matcher> onPick;
   private long openedAt;
   /** 关闭的时刻；之后 CLOSE_MS 内继续画淡出（不接收输入）。 */
   private long closedAt;
   private static final float OPEN_MS = 160.0F;
   private static final float CLOSE_MS = 120.0F;
   private String query = "";
   private List<ItemStack> results = List.of();
   private float scroll;
   /** 滚轮只改目标，显示值逐帧逼近。 */
   private float scrollTarget;
   private String hovered;

   boolean isOpen() {
      return this.onPick != null;
   }

   void open(Consumer<Matcher> onPick) {
      this.onPick = onPick;
      this.openedAt = System.currentTimeMillis();
      this.query = "";
      this.scroll = 0.0F;
      this.scrollTarget = 0.0F;
      this.refresh();
   }

   void close() {
      if (this.onPick != null) {
         this.closedAt = System.currentTimeMillis();
      }
      this.onPick = null;
   }

   private void pick(Matcher m) {
      Consumer<Matcher> c = this.onPick;
      this.close();
      if (c != null && m != null) {
         c.accept(m);
      }
   }

   /** 带药水种类的物品：搜索时按种类展开。 */
   private static final List<Item> POTION_ITEMS = List.of(Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION, Items.TIPPED_ARROW);

   private void refresh() {
      this.results = search(this.query);
   }

   /** 去重键：物品 ID，带药水种类时再加种类。 */
   private static String key(ItemStack stack) {
      String potion = Matcher.potionId(stack);
      return BuiltInRegistries.ITEM.getKey(stack.getItem()) + (potion == null ? "" : "/" + potion);
   }

   private static void add(Map<String, ItemStack> out, ItemStack stack) {
      if (out.size() < MAX && !stack.isEmpty()) {
         out.putIfAbsent(key(stack), stack.copyWithCount(1));
      }
   }

   static List<ItemStack> search(String query) {
      String q = query.trim().toLowerCase(Locale.ROOT);
      Map<String, ItemStack> out = new LinkedHashMap<>();
      if (q.isEmpty()) {
         var player = Minecraft.getInstance().player;
         if (player != null) {
            for (int i = 0; i < 41; i++) {
               // 身上的物品原样列出（药水带种类）
               add(out, player.getInventory().getItem(i));
            }
         }
         for (Item item : List.of(Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE)) {
            add(out, new ItemStack(item));
         }
         add(out, PotionContents.createItemStack(Items.SPLASH_POTION, Potions.HEALING));
         add(out, PotionContents.createItemStack(Items.SPLASH_POTION, Potions.STRONG_HEALING));
         add(out, PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS));
         add(out, PotionContents.createItemStack(Items.POTION, Potions.STRENGTH));
         add(out, PotionContents.createItemStack(Items.POTION, Potions.FIRE_RESISTANCE));
         for (Item item : List.of(Items.ENDER_PEARL, Items.WATER_BUCKET, Items.COBWEB, Items.DIAMOND_SWORD, Items.BOW, Items.ARROW,
            Items.FISHING_ROD, Items.SNOWBALL, Items.EGG, Items.WIND_CHARGE, Items.TOTEM_OF_UNDYING, Items.SHIELD, Items.COOKED_BEEF,
            Items.OAK_PLANKS, Items.COBBLESTONE)) {
            add(out, new ItemStack(item));
         }
      } else if (!q.startsWith("#")) {
         for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.AIR) {
               continue;
            }
            ItemStack stack = new ItemStack(item);
            if (matches(stack, q)) {
               add(out, stack);
            }
            if (POTION_ITEMS.contains(item)) {
               for (var potion : BuiltInRegistries.POTION.listElements().toList()) {
                  ItemStack variant = PotionContents.createItemStack(item, potion);
                  if (matches(variant, q)) {
                     add(out, variant);
                  }
               }
            }
            if (out.size() >= MAX) {
               break;
            }
         }
      }
      return new ArrayList<>(out.values());
   }

   /** 查询命中：显示名、物品 ID 或药水种类 ID 包含查询（空格不计，"strong healing" 也能搜到 strong_healing）。 */
   private static boolean matches(ItemStack stack, String q) {
      String name = stack.getHoverName().getString().toLowerCase(Locale.ROOT);
      String k = key(stack);
      String flat = q.replace(' ', '_');
      return name.contains(q) || k.contains(q) || k.contains(flat);
   }

   private float[] frame(int sw, int sh) {
      float w = COLS * CELL + 16.0F;
      float h = Math.min(250.0F, sh - 16.0F);
      return new float[]{(sw - w) / 2.0F, (sh - h) / 2.0F, w, h};
   }

   void draw(MapUi ui, int sw, int sh) {
      long now = System.currentTimeMillis();
      boolean interactive = this.isOpen();
      float p;
      if (interactive) {
         p = Math.min(1.0F, (now - this.openedAt) / OPEN_MS);
      } else {
         float from = Math.min(1.0F, (this.closedAt - this.openedAt) / OPEN_MS);
         p = from * (1.0F - (now - this.closedAt) / CLOSE_MS);
         if (p <= 0.01F) {
            return;
         }
      }
      p = 1.0F - (1.0F - p) * (1.0F - p) * (1.0F - p);
      float prev = DropdownStyle.alpha();
      DropdownStyle.setAlpha(prev * p);
      var pose = wtf.moonlight.util.render.engine.RenderContext.graphics().pose();
      pose.pushMatrix();
      try {
         this.drawFrame(ui, sw, sh, p, interactive, pose);
      } finally {
         pose.popMatrix();
         DropdownStyle.setAlpha(prev);
      }
   }

   private void drawFrame(MapUi ui, int sw, int sh, float p, boolean interactive, org.joml.Matrix3x2fStack pose) {
      // 遮罩按窗口圆角画，不需要外面再裁一次
      Draw2D.round(0, 0, sw, sh, DropdownStyle.RADIUS + 2.0F, DropdownStyle.fade(0x60000000));
      if (interactive) {
         ui.hit(0, 0, sw, sh, this::close);
      }
      float[] f = this.frame(sw, sh);
      // 弹窗从中心轻微放大（0.96 → 1）
      float scale = 0.96F + 0.04F * p;
      float ccx = f[0] + f[2] / 2.0F;
      float cy0 = f[1] + f[3] / 2.0F;
      pose.translate(ccx, cy0);
      pose.scale(scale, scale);
      pose.translate(-ccx, -cy0);
      // 同编辑器窗口：面板色卡片 + 两行标题 + StringComponent 样式的搜索框
      MapUi.dropShadow(f[0], f[1], f[2], f[3], DropdownStyle.RADIUS + 2.0F, 1.0F);
      Draw2D.round(f[0], f[1], f[2], f[3], DropdownStyle.RADIUS + 2.0F, MapUi.panel());
      if (interactive) {
         ui.hit(f[0], f[1], f[2], f[3], () -> { });
      }

      DropdownFont title = DropdownStyle.header();
      DropdownFont small = DropdownStyle.small();
      float hc = f[1] + 15.0F;
      title.drawString("Pick Item", f[0] + 9.0F, DropdownStyle.textY(title, hc - 5.0F), MapUi.TEXT);
      small.drawString("Name, ID or potion  ·  #tag  ·  Enter to add", f[0] + 9.0F, DropdownStyle.textY(small, hc + 7.0F), MapUi.FAINT);
      float qy = f[1] + 40.0F;
      float qh = MapUi.FIELD_H;
      DropdownStyle.round(f[0] + 8.0F, qy - qh / 2.0F, f[2] - 16.0F, qh, 3.0F, DropdownStyle.white(this.query.isEmpty() ? 20 : 26));
      String shown = this.query.isEmpty() ? "Search items" : this.query;
      small.drawString(DropdownStyle.trim(small, shown, f[2] - 24.0F), f[0] + 12.0F, DropdownStyle.textY(small, qy),
         this.query.isEmpty() ? MapUi.FAINT : MapUi.TEXT);
      if (interactive && (System.currentTimeMillis() / 530L) % 2L == 0L) {
         float cx = f[0] + 12.0F + (this.query.isEmpty() ? 0.0F : small.getStringWidth(this.query)) + 0.5F;
         DropdownStyle.rect(cx, qy - qh / 2.0F + 3.5F, 0.75F, qh - 7.0F, MapUi.TEXT);
      }

      float gx = f[0] + 8.0F;
      float gy = qy + qh / 2.0F + 6.0F;
      float gh = f[1] + f[3] - 22.0F - gy;
      this.scroll = Widgets.approach(this.scroll, this.scrollTarget, 18.0F, 0.05F);
      Draw2D.pushClip(gx, gy, COLS * CELL, gh, 0.0F);
      this.hovered = null;
      if (this.query.startsWith("#")) {
         ui.label("Enter: add tag " + this.query, gx + 2.0F, gy + 10.0F, MapUi.DIM);
      }
      for (int i = 0; i < this.results.size(); i++) {
         ItemStack stack = this.results.get(i);
         float x = gx + (i % COLS) * CELL;
         float y = gy + (i / COLS) * CELL - this.scroll;
         if (y + CELL < gy || y > gy + gh) {
            continue;
         }
         boolean hover = interactive && ui.hover(x, y, CELL, CELL) && ui.mouseY >= gy && ui.mouseY <= gy + gh;
         DropdownStyle.round(x + 1.0F, y + 1.0F, CELL - 2.0F, CELL - 2.0F, 3.0F, hover ? Widgets.accent(80) : DropdownStyle.white(9));
         if (DropdownStyle.alpha() > 0.55F) {
            // 物品图标不吃透明度：淡入 / 淡出到一半以下时不画
            RenderUtil.renderItemStack(stack, x + 3.0F, y + 3.0F, 1.0F);
         }
         if (hover) {
            this.hovered = Matcher.of(stack).label() + "  " + key(stack);
         }
         if (interactive && y >= gy - CELL && y <= gy + gh) {
            ui.hit(Math.max(x, gx), Math.max(y, gy), CELL, Math.min(CELL, gy + gh - Math.max(y, gy)), () -> this.pick(Matcher.of(stack)));
         }
      }
      Draw2D.popClip();
      String foot = this.hovered != null ? this.hovered : this.results.size() + " results";
      small.drawString(DropdownStyle.trim(small, foot, f[2] - 18.0F), f[0] + 9.0F, DropdownStyle.textY(small, f[1] + f[3] - 11.0F),
         this.hovered != null ? MapUi.DIM : MapUi.FAINT);
   }

   void scroll(int sw, int sh, float delta) {
      int rows = (this.results.size() + COLS - 1) / COLS;
      float[] f = this.frame(sw, sh);
      float gh = f[1] + f[3] - 22.0F - (f[1] + 40.0F + MapUi.FIELD_H / 2.0F + 6.0F);
      float max = Math.max(0.0F, rows * CELL - gh);
      this.scrollTarget = Math.max(0.0F, Math.min(max, this.scrollTarget - delta * CELL * 1.5F));
   }

   /** 返回 true = 已处理。 */
   boolean key(char c, int code) {
      if (!this.isOpen()) {
         return false;
      }
      if (code == 0) {
         if (c >= ' ' && c != 127 && this.query.length() < 48) {
            this.query += c;
            this.scroll = 0.0F;
      this.scrollTarget = 0.0F;
            this.refresh();
         }
         return true;
      }
      switch (code) {
         case GLFW.GLFW_KEY_ESCAPE -> this.close();
         case GLFW.GLFW_KEY_BACKSPACE -> {
            if (!this.query.isEmpty()) {
               this.query = this.query.substring(0, this.query.length() - 1);
               this.scroll = 0.0F;
      this.scrollTarget = 0.0F;
               this.refresh();
            }
         }
         case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> {
            String q = this.query.trim();
            if (q.startsWith("#") && q.length() > 1) {
               this.pick(new Matcher(Matcher.Kind.TAG, q));
            } else if (this.results.size() == 1) {
               this.pick(Matcher.of(this.results.get(0)));
            } else if (q.contains(":") || !q.isEmpty() && this.results.isEmpty()) {
               this.pick(new Matcher(Matcher.Kind.ID, q));
            }
         }
         default -> {
         }
      }
      return true;
   }
}
