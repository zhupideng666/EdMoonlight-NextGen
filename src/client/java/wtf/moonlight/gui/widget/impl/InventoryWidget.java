package wtf.moonlight.gui.widget.impl;

import wtf.moonlight.util.render.MoonDraw;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.module.impl.display.InventoryHud;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import static wtf.moonlight.util.render.animations.Ease.easeOutBack;

/**
 * Display → Inventory HUD：背包物品面板。
 *
 * <pre>
 *  ▦ Inventory  [14/27]
 *  ─────────────────────────────────────
 *  ▢ ▢ ▢ ▢ ▢ ▢ ▢ ▢ ▢
 *  ▢ ▢ ▢ ▢ ▢ ▢ ▢ ▢ ▢
 *  ▢ ▢ ▢ ▢ ▢ ▢ ▢ ▢ ▢
 *  · · · · · · · · · · · · · · · · · ·  (Hotbar 打开时)
 *  ▣ ▢ ▢ ▢ ▢ ▢ ▢ ▢ ▢
 * </pre>
 *
 * 标题带沿用 HudCard（与 Keybinds / Potions 卡片一致）；格子是低透明度圆角方块，有物品的格子略亮。
 * 数量用 Inter 粗体画在右下角，耐久条贴格子底边。外观跟随 Interface 的背景色与主题色。
 *
 * <p>动画（Animations 开关）：每帧把 36 格与上一帧比较——
 * <ul>
 *  <li>物品换了格子（移动 / 交换）：从旧格沿弧线飞到新格，途中略微放大并带主题色光晕，新格在落地前不画静态图标；</li>
 *  <li>合并 / 拆分（同种物品一格减少、另一格增加）：飞过去的是移动的那部分，目标格落地时弹一下；</li>
 *  <li>新物品（捡起、合成）：回弹式放大出现；数量增加：弹一下；</li>
 *  <li>物品消失（丢弃、用完）：在原格缩小消失；</li>
 *  <li>快捷栏选中框在格子之间平滑滑动。</li>
 * </ul>
 * 源或目标格不可见（Hotbar 关闭时的快捷栏）时退化为出现 / 消失动画。
 */
public class InventoryWidget extends Widget {
   private static final int COLUMNS = 9;
   private static final int SLOTS = 36;
   private static final float PAD = HudCard.PAD;
   private static final float SLOT = 18.0F;
   private static final float GAP = 2.0F;
   private static final float SLOT_RADIUS = 3.5F;
  /** 标题分隔线到第一行格子的距离。 */
   private static final float GRID_TOP = 5.0F;
  /** 背包与快捷栏之间的间距（中间画分隔线）。 */
   private static final float HOTBAR_GAP = 7.0F;
   private static final float WIDTH = PAD * 2.0F + COLUMNS * SLOT + (COLUMNS - 1) * GAP;

   private static final float FLASH_MS = 450.0F;
   private static final float MOVE_MS = 320.0F;
   private static final float POP_MS = 280.0F;
   private static final float BUMP_MS = 220.0F;
   private static final float VANISH_MS = 200.0F;

   private static final float COUNT_SIZE = 12.0F;
   private static final float COUNT_OFF = MoonDraw.textOffset(COUNT_SIZE);

  /** 上一帧各格内容（只在变化时复制）。 */
   private final ItemStack[] last = new ItemStack[SLOTS];
   private final long[] flashAt = new long[SLOTS];
   private final long[] popAt = new long[SLOTS];
   private final long[] bumpAt = new long[SLOTS];
  /** 有物品正飞向该格且该格原本为空时，落地前不画静态图标。 */
   private final long[] hiddenUntil = new long[SLOTS];
   private final List<Flyer> flyers = new ArrayList<>();
   private final List<Ghost> ghosts = new ArrayList<>();
   private boolean primed;
   private Object lastPlayer;
  /** 选中框的局部 x（相对 renderX），平滑跟随。 */
   private float selX = -1.0F;
   private final long[] selFrame = new long[1];

   public InventoryWidget() {
      super("Inventory HUD");
      this.x = 0.01F;
      this.y = 0.42F;
      this.width = WIDTH;
      this.height = this.computeHeight(false);
      for (int i = 0; i < SLOTS; i++) {
         this.last[i] = ItemStack.EMPTY;
      }
   }

   private InventoryHud hud() {
      return INSTANCE.getModuleManager().getModule(InventoryHud.class);
   }

   @Override
   public boolean shouldRender() {
      return this.hud().isEnabled();
   }

   private float computeHeight(boolean hotbar) {
      float grid = 3.0F * SLOT + 2.0F * GAP;
      float h = HudCard.HEADER_H + GRID_TOP + grid + PAD;
      return hotbar ? h + HOTBAR_GAP + SLOT : h;
   }

   @Override
   protected void updateSize() {
      if (this.hud().mode.is("Jello")) {
         float[] size = JelloInventory.size(this.hud());
         this.width = size[0];
         this.height = size[1];
         return;
      }

      this.width = WIDTH;
      this.height = this.computeHeight(this.hud().hotbar.get());
   }

  // ---------------------------------------------------------------- 布局

   private static float gridTop() {
      return HudCard.HEADER_H + GRID_TOP;
   }

   private static float hotbarTop() {
      return gridTop() + 3.0F * SLOT + 2.0F * GAP + HOTBAR_GAP;
   }

  /** 格子左上角（相对 renderX/renderY）；不可见返回 null。 */
   private static float[] slotPos(int index, boolean hotbar) {
      if (index < 9) {
         return hotbar ? new float[]{PAD + index * (SLOT + GAP), hotbarTop()} : null;
      }

      int i = index - 9;
      return new float[]{PAD + (i % COLUMNS) * (SLOT + GAP), gridTop() + (i / COLUMNS) * (SLOT + GAP)};
   }

   private static boolean visible(int index, boolean hotbar) {
      return hotbar || index >= 9;
   }

  // ---------------------------------------------------------------- 绘制

   @Override
   public void render() {
      if (mc.player == null) {
         return;
      }

      InventoryHud hud = this.hud();
      if (hud.mode.is("Jello")) {
         JelloInventory.render(hud, this.renderX, this.renderY);
         return;
      }

      boolean hotbar = hud.hotbar.get();
      boolean animate = hud.animations.get();
      Inventory inv = mc.player.getInventory();
      float x = this.renderX;
      float y = this.renderY;
      int accent = this.setting.color(0);
      long now = System.currentTimeMillis();

      this.trackChanges(inv, now, hotbar, animate);

      RoundedUtil.drawRound(x, y, this.width, this.height, HudCard.RADIUS, new Color(this.setting.bgColor(), true));

      int used = 0;
      int total = hotbar ? SLOTS : 27;
      for (int i = hotbar ? 0 : 9; i < SLOTS; i++) {
         if (!inv.getItem(i).isEmpty()) {
            used++;
         }
      }

      this.drawIcon(HudCard.iconCenterX(x), y + HudCard.HEADER_H / 2.0F, accent);
      HudCard.header(x, y, this.width, 1.0F, "Inventory", used + "/" + total, accent);

      if (hotbar) {
         float lineY = y + hotbarTop() - HOTBAR_GAP / 2.0F - 0.25F;
         RoundedUtil.drawRound(x + PAD + 2.0F, lineY, this.width - PAD * 2.0F - 4.0F, 0.5F, 0.0F, new Color(255, 255, 255, 18));
      }

  // 第一遍：格子底板、闪光、选中框、静态图标
      for (int i = 0; i < SLOTS; i++) {
         float[] p = slotPos(i, hotbar);
         if (p != null) {
            this.drawSlotBase(inv.getItem(i), i, x + p[0], y + p[1], accent, now, hud);
         }
      }

      if (hotbar) {
         this.updateSelection(inv.getSelectedSlot(), animate);
         RoundedUtil.drawRound(x + this.selX, y + hotbarTop(), SLOT, SLOT, SLOT_RADIUS, new Color(ColorUtil.swapAlpha(accent, 40.0F), true));
      } else {
         this.selX = -1.0F;
      }

      for (int i = 0; i < SLOTS; i++) {
         float[] p = slotPos(i, hotbar);
         ItemStack stack = inv.getItem(i);
         if (p != null && !stack.isEmpty() && now >= this.hiddenUntil[i]) {
            this.drawStack(stack, x + p[0], y + p[1], this.slotScale(i, now), hud);
         }
      }

  // 物品图标在同一层里会盖住之后提交的形状，选中框描边要另起一层才能压在图标上面
      if (hotbar) {
         net.minecraft.client.gui.GuiGraphicsExtractor g = wtf.moonlight.util.render.engine.RenderContext.graphics();
         if (g != null) {
            g.nextStratum();
         }

         RoundedUtil.drawRoundOutline(
            x + this.selX, y + hotbarTop(), SLOT, SLOT, SLOT_RADIUS, 0.6F, new Color(0, 0, 0, 0), new Color(accent | 0xFF000000)
         );
      }

  // 第二遍：消失中的残影、飞行中的物品（画在最上层）
      this.drawGhosts(now, hotbar, hud);
      this.drawFlyers(now, hotbar, accent, hud);
   }

  /** 标题图标：2×2 圆角小方块，对角两块实色、另两块半透明。 */
   private void drawIcon(float cx, float cy, int accent) {
      float s = 3.6F;
      float g = 1.2F;
      float left = cx - s - g / 2.0F;
      float top = cy - s - g / 2.0F;
      Color solid = new Color(accent | 0xFF000000);
      Color soft = new Color(ColorUtil.swapAlpha(accent, 110.0F), true);
      RoundedUtil.drawRound(left, top, s, s, 1.0F, solid);
      RoundedUtil.drawRound(left + s + g, top, s, s, 1.0F, soft);
      RoundedUtil.drawRound(left, top + s + g, s, s, 1.0F, soft);
      RoundedUtil.drawRound(left + s + g, top + s + g, s, s, 1.0F, solid);
   }

   private void drawSlotBase(ItemStack stack, int index, float sx, float sy, int accent, long now, InventoryHud hud) {
      RoundedUtil.drawRound(sx, sy, SLOT, SLOT, SLOT_RADIUS, new Color(255, 255, 255, stack.isEmpty() ? 10 : 20));

      if (hud.flash.get() && this.flashAt[index] != 0L) {
         float t = (now - this.flashAt[index]) / FLASH_MS;
         if (t >= 1.0F) {
            this.flashAt[index] = 0L;
         } else if (t >= 0.0F) {
            float f = 1.0F - t;
            RoundedUtil.drawRound(sx, sy, SLOT, SLOT, SLOT_RADIUS, new Color(ColorUtil.swapAlpha(accent, 110.0F * f * f), true));
         }
      }
   }

  /** 选中框位置平滑跟随（相对 renderX）。 */
   private void updateSelection(int selected, boolean animate) {
      float target = PAD + selected * (SLOT + GAP);
      float k = HudCard.factor(this.selFrame, animate);
      this.selX = this.selX < 0.0F ? target : HudCard.approach(this.selX, target, k);
   }


  /** 出现（回弹放大）与数量增加（弹一下）的缩放。 */
   private float slotScale(int index, long now) {
      float scale = 1.0F;
      if (this.popAt[index] != 0L) {
         float t = (now - this.popAt[index]) / POP_MS;
         if (t >= 1.0F) {
            this.popAt[index] = 0L;
         } else {
            scale = t <= 0.0F ? 0.0F : easeOutBack(t);
         }
      }

      if (this.bumpAt[index] != 0L) {
         float t = (now - this.bumpAt[index]) / BUMP_MS;
         if (t >= 1.0F) {
            this.bumpAt[index] = 0L;
         } else if (t >= 0.0F) {
            scale *= 1.0F + 0.2F * (float)Math.sin(Math.PI * t);
         }
      }

      return scale;
   }

  /** 以格子中心为原点按 scale 画图标；scale≈1 时画数量和耐久条。 */
   private void drawStack(ItemStack stack, float sx, float sy, float scale, InventoryHud hud) {
      if (scale <= 0.02F) {
         return;
      }

      float cx = sx + SLOT / 2.0F;
      float cy = sy + SLOT / 2.0F;
      RenderUtil.renderItemStack(stack, cx - 8.0F * scale, cy - 8.0F * scale, scale);
      if (scale < 0.85F) {
         return;
      }

      if (hud.durability.get() && stack.isDamageableItem() && stack.isDamaged()) {
         float frac = Math.max(0.0F, Math.min(1.0F, 1.0F - (float)stack.getDamageValue() / stack.getMaxDamage()));
         float bx = sx + 3.0F;
         float by = sy + SLOT - 3.0F;
         float bw = SLOT - 6.0F;
         RoundedUtil.drawRound(bx, by, bw, 1.5F, 0.75F, new Color(0, 0, 0, 140));
         RoundedUtil.drawRound(bx, by, Math.max(1.5F, bw * frac), 1.5F, 0.75F, Color.getHSBColor(frac / 3.0F, 0.7F, 1.0F));
      }

      int count = stack.getCount();
      if (count > 1) {
         FontRenderer font = Fonts.interBold.get(COUNT_SIZE);
         String text = String.valueOf(count);
         float tx = sx + SLOT - 1.5F - font.getStringWidth(text);
         float ty = sy + SLOT - 4.0F + COUNT_OFF;
         font.drawString(text, tx + 0.5F, ty + 0.5F, 0xA0000000);
         font.drawString(text, tx, ty, -1);
      }
   }

   private void drawGhosts(long now, boolean hotbar, InventoryHud hud) {
      Iterator<Ghost> it = this.ghosts.iterator();
      while (it.hasNext()) {
         Ghost g = it.next();
         float t = (now - g.start) / VANISH_MS;
         float[] p = slotPos(g.slot, hotbar);
         if (t >= 1.0F || p == null) {
            it.remove();
            continue;
         }

         float f = 1.0F - t;
         this.drawStack(g.stack, this.renderX + p[0], this.renderY + p[1], f * f * f, hud);
      }
   }

   private void drawFlyers(long now, boolean hotbar, int accent, InventoryHud hud) {
      Iterator<Flyer> it = this.flyers.iterator();
      while (it.hasNext()) {
         Flyer fl = it.next();
         float t = (now - fl.start) / MOVE_MS;
         float[] from = slotPos(fl.from, hotbar);
         float[] to = slotPos(fl.to, hotbar);
         if (t >= 1.0F || from == null || to == null) {
            it.remove();
            continue;
         }

         float e = easeInOutCubic(Math.max(0.0F, t));
         float dist = (float)Math.hypot(to[0] - from[0], to[1] - from[1]);
  // 弧线：向上抬起，高度随距离增加（最多 10px）
         float lift = (float)Math.sin(Math.PI * e) * Math.min(10.0F, 3.0F + dist * 0.12F);
         float sx = this.renderX + from[0] + (to[0] - from[0]) * e;
         float sy = this.renderY + from[1] + (to[1] - from[1]) * e - lift;
         float bump = (float)Math.sin(Math.PI * e);
         float scale = 1.0F + 0.14F * bump;

         float glow = 4.0F + 3.0F * bump;
         RoundedUtil.drawRound(
            sx - glow / 2.0F, sy - glow / 2.0F, SLOT + glow, SLOT + glow, SLOT_RADIUS + glow / 2.0F,
            true, new Color(ColorUtil.swapAlpha(accent, 70.0F * bump), true)
         );
         this.drawStack(fl.stack, sx, sy, scale, hud);
      }
   }

  // ---------------------------------------------------------------- 变化检测

   private void trackChanges(Inventory inv, long now, boolean hotbar, boolean animate) {
      if (mc.player != this.lastPlayer) {
         this.lastPlayer = mc.player;
         this.primed = false;
         this.flyers.clear();
         this.ghosts.clear();
      }

      if (!this.primed) {
         for (int i = 0; i < SLOTS; i++) {
            this.last[i] = inv.getItem(i).copy();
            this.flashAt[i] = this.popAt[i] = this.bumpAt[i] = this.hiddenUntil[i] = 0L;
         }

         this.primed = true;
         return;
      }

  // 本帧变化：sources = 失去物品的格（消失/换种/数量减少），arrivals = 得到物品的格（新种/数量增加）
      List<Integer> sources = null;
      List<Integer> arrivals = null;
      for (int i = 0; i < SLOTS; i++) {
         ItemStack cur = inv.getItem(i);
         ItemStack old = this.last[i];
         boolean sameKind = !cur.isEmpty() && !old.isEmpty() && ItemStack.isSameItem(cur, old);
         if (sameKind && cur.getCount() == old.getCount()) {
            continue;
         }

         if (cur.isEmpty() && old.isEmpty()) {
            continue;
         }

         if (!old.isEmpty() && (!sameKind || cur.getCount() < old.getCount())) {
            (sources == null ? sources = new ArrayList<>() : sources).add(i);
         }

         if (!cur.isEmpty() && (!sameKind || cur.getCount() > old.getCount())) {
            (arrivals == null ? arrivals = new ArrayList<>() : arrivals).add(i);
         }
      }

      if (sources != null || arrivals != null) {
         this.animateChanges(inv, sources, arrivals, now, hotbar, animate);
         for (int i = 0; i < SLOTS; i++) {
            ItemStack cur = inv.getItem(i);
            if (!ItemStack.matches(cur, this.last[i])) {
               this.last[i] = cur.copy();
            }
         }
      }
   }

   private void animateChanges(Inventory inv, List<Integer> sources, List<Integer> arrivals, long now, boolean hotbar, boolean animate) {
      boolean[] sourceUsed = new boolean[SLOTS];
      if (arrivals != null) {
         for (int dest : arrivals) {
            ItemStack cur = inv.getItem(dest);
            ItemStack old = this.last[dest];
            boolean merge = !old.isEmpty() && ItemStack.isSameItem(cur, old);
            this.flashAt[dest] = now;
            if (!animate) {
               continue;
            }

            int src = this.findSource(sources, sourceUsed, cur, dest, hotbar);
            if (src >= 0 && visible(dest, hotbar)) {
               sourceUsed[src] = true;
  // 飞过去的是移动的那部分：合并时 = 增加的数量，整格移动时 = 目标格的全部
               ItemStack moving = cur.copy();
               if (merge) {
                  moving.setCount(cur.getCount() - old.getCount());
                  this.bumpAt[dest] = now + (long)MOVE_MS;
               } else {
                  this.hiddenUntil[dest] = now + (long)MOVE_MS;
                  this.popAt[dest] = 0L;
               }

               this.flashAt[dest] = now + (long)(MOVE_MS * 0.7F);
               this.flyers.add(new Flyer(moving, src, dest, now));
            } else if (merge) {
               this.bumpAt[dest] = now;
            } else {
               this.popAt[dest] = now;
               this.hiddenUntil[dest] = 0L;
            }
         }
      }

      if (sources != null && animate) {
         for (int src : sources) {
            ItemStack old = this.last[src];
            ItemStack cur = inv.getItem(src);
            boolean emptied = cur.isEmpty() || !ItemStack.isSameItem(cur, old);
  // 整格离开且没有飞走（丢弃、用完、去了不可见的格）：原地缩小消失
            if (emptied && !sourceUsed[src] && visible(src, hotbar)) {
               this.ghosts.add(new Ghost(old.copy(), src, now));
            }
         }
      }
   }

  /** 找失去同种物品的格；优先未被占用、距离最近的；源和目标都必须在面板上可见。 */
   private int findSource(List<Integer> sources, boolean[] used, ItemStack stack, int dest, boolean hotbar) {
  // Hotbar 关闭时目标快捷栏格没有坐标，不能参与飞行动画的距离计算。
      if (sources == null || !visible(dest, hotbar)) {
         return -1;
      }

      float[] d = slotPos(dest, hotbar);
      int best = -1;
      float bestScore = Float.MAX_VALUE;
      for (int src : sources) {
         if (src == dest || !visible(src, hotbar) || !ItemStack.isSameItem(this.last[src], stack)) {
            continue;
         }

         float[] s = slotPos(src, hotbar);
         float score = (float)Math.hypot(s[0] - d[0], s[1] - d[1]) + (used[src] ? 10000.0F : 0.0F);
         if (score < bestScore) {
            bestScore = score;
            best = src;
         }
      }

      return best;
   }

  // ---------------------------------------------------------------- 缓动

   private static float easeInOutCubic(float t) {
      return t < 0.5F ? 4.0F * t * t * t : 1.0F - (float)Math.pow(-2.0F * t + 2.0F, 3.0) / 2.0F;
   }

   private record Flyer(ItemStack stack, int from, int to, long start) {
   }

   private record Ghost(ItemStack stack, int slot, long start) {
   }

   @Override
   public void onShader(Shader2DEvent event) {
      if (this.hud().mode.is("Jello")) {
         return;
      }

      if (event.getShaderType() == Shader2DEvent.ShaderType.BLUR) {
         RoundedUtil.drawRound(this.renderX, this.renderY, this.width, this.height, HudCard.RADIUS, Color.WHITE);
      } else if (event.getShaderType() == Shader2DEvent.ShaderType.SHADOW) {
  // Shadow strength must not inherit the panel's configurable background alpha.
         RoundedUtil.drawRound(this.renderX, this.renderY, this.width, this.height, HudCard.RADIUS, Color.BLACK);
      }
   }
}
