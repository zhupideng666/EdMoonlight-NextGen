package wtf.moonlight.module.impl.visual;
import wtf.moonlight.util.render.engine.Draw3D;
import wtf.moonlight.util.player.InventoryUtil;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PlayerHeadItem;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import com.cubk.EventTarget;
import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.render.GLUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;

/**
 * 掉落物标签，与 NameTags（Apple）同一套视觉：黑色全圆角胶囊 + 左侧稀有度色圆盘里的物品图标 + Inter 字体。
 * <ul>
 *    <li>稀有度色：附魔金苹果/金头 金色、附魔物品与附魔书 紫色、钻石装备与珍珠 青色、金苹果/锭 绿色，药水取药水本身的颜色。</li>
 *    <li>附魔写成缩写（Sharp II · Prot III），最多 3 条；附近同种物品合并为一个标签并累加数量。</li>
 *    <li>标签在屏幕空间排版：重叠时往上推（近处优先），出现时缩放淡入，接近范围边缘时淡出。</li>
 *    <li>地面柔光：物品脚下一摊稀有度色的径向渐变光（无边线、无波纹），带深度测试，只当地面装饰。</li>
 *    <li>防拥挤：世界里挤在一起的多种掉落物（如死亡掉落）收成一个“堆”（一排圆环 + 数量角标 + 剩余 +N）；
 *    同一列被往上推超过 Max Stack 层的远处标签直接隐藏。</li>
 *    <li>Expand On Aim：平时每组物品只是一个圆环（图标 + 数量角标，外圈是耐久弧），没有文字；
 *    准星注视的那一个（单组或整堆）才展开成完整标签。</li>
 * </ul>
 */
@ModuleInfo(
   name = "ItemESP",
   category = Categor.Visual
)
public class ItemESP extends Module {
   public final ListValue filter = new ListValue("Items", new String[]{"Useful", "All"}, "Useful", this);
   public final SliderValue scale = new SliderValue("Scale", 1.0F, 0.5F, 2.0F, 0.05F, this);
   public final SliderValue range = new SliderValue("Range", 64.0F, 8.0F, 256.0F, 4.0F, this);
   public final BoolValue merge = new BoolValue("Merge Stacks", true, this);
   public final BoolValue enchants = new BoolValue("Enchants", true, this);
   public final BoolValue distance = new BoolValue("Distance", false, this);
   public final BoolValue groundRing = new BoolValue("Ground Ring", true, this);
   public final BoolValue background = new BoolValue("Background", true, this);
   public final SliderValue backgroundAlpha = new SliderValue("Background Alpha", 200.0F, 60.0F, 255.0F, 5.0F, this, this.background::get);
   public final BoolValue compact = new BoolValue("Compact Piles", true, this);
   public final SliderValue pileRadius = new SliderValue("Pile Radius", 2.5F, 1.0F, 6.0F, 0.25F, this, this.compact::get);
   public final SliderValue pileMin = new SliderValue("Pile Min", 3.0F, 2.0F, 8.0F, 1.0F, this, this.compact::get);
   public final BoolValue expandOnAim = new BoolValue("Expand On Aim", true, this);
   public final SliderValue maxStack = new SliderValue("Max Stack", 5.0F, 1.0F, 20.0F, 1.0F, this);

   // 稀有度色：与 NameTags / 灵动岛同一套 iOS 系统色
   private static final Color GOLD = new Color(255, 196, 0);
   private static final Color PURPLE = new Color(191, 90, 242);
   private static final Color CYAN = new Color(100, 210, 255);
   private static final Color GREEN = new Color(52, 199, 89);
   private static final Color WHITE = new Color(235, 235, 245);
   private static final Color ORANGE = new Color(255, 159, 10);
   private static final Color RED = new Color(255, 69, 58);
   private static final int TEXT_PRIMARY = 0xFFFFFF;
   private static final float MERGE_RADIUS = 1.25F;
   private static final float MAX_NAME_WIDTH = 120.0F;
   /** 堆标签最多画几个图标，其余记 +N */
   private static final int MAX_PILE_ICONS = 6;
   private static final float PILE_GAP = 2.5F;
   /** 附魔显示顺序：越靠前越重要 */
   private static final int[] ENCHANT_ORDER = {16, 0, 48, 20, 19, 49, 50, 51, 4, 3, 1, 2, 7, 34, 32, 8, 5, 6, 17, 18, 21, 33, 35, 61, 62};

   private record Cell(int x, int y, int z) {
   }

   private final List<ItemESP.Group> groups = new ArrayList<>();
   private final List<ItemESP.Group> piles = new ArrayList<>();
   private final List<ItemESP.Group> layout = new ArrayList<>();
   private final Map<Integer, ItemESP.State> states = new HashMap<>();
   private boolean layoutDirty = true;
   private float screenWidth;
   private float screenHeight;
   private float pixel = 0.5F;
   private int frame;

   /** 一个标签：附近同种物品合并后的一组 */
   private static final class Group {
      final ItemStack stack;
      final List<ItemEntity> members = new ArrayList<>();
      int key;
      int order;
      int count;
      double x;
      double y;
      double z;
      float distance;
      float screenX;
      float screenY;
      boolean visible;
      ItemESP.State state;
      Color tier;
      // ---- 排版结果 ----
      float s;
      float alpha;
      FontRenderer nameFont;
      FontRenderer countFont;
      FontRenderer infoFont;
      String name;
      String countText;
      String infoText;
      float nameWidth;
      float countWidth;
      float infoWidth;
      float width;
      float height;
      float inset;
      float disk;
      float left;
      float naturalTop;
      // ---- 堆标签 ----
      /** 非空即为堆标签：按重要程度排好的子标签 */
      List<ItemESP.Group> children;
      /** 所属的堆（没有则为 null） */
      ItemESP.Group parent;
      int shown;
      int hidden;
      /** 堆未被注视：只画一排圆环，不画距离 */
      boolean token;
      /** 圆盘以锚点居中、卡片往右长（Expand On Aim）；否则整张标签以锚点居中 */
      boolean leftAnchored;
      /** 完整卡片宽度；width 是按展开进度从圆（= height）插值出来的当前宽度 */
      float fullWidth;
      float expand;
      FontRenderer badgeFont;

      Group(ItemEntity first) {
         this.stack = first.getItem();
         this.key = first.getId();
      }

      /** ClickGUI 预览用：没有实体的假标签。 */
      Group(ItemStack stack, int key) {
         this.stack = stack;
         this.key = key;
      }

      float drawX() {
         return this.leftAnchored ? this.screenX - this.height / 2.0F : this.screenX - this.width / 2.0F;
      }

      float drawY() {
         return this.naturalTop + this.state.offset;
      }
   }

   /** 跨帧状态（按组内最小实体 id 记）：淡入进度、推开偏移 */
   private static final class State {
      float alpha;
      float offset;
      boolean placed;
      int seen;
      /** 卡片展开进度：0 = 只有圆环，1 = 完整卡片 */
      float expand;
      // ---- 堆：是否展开，以及上一帧的准星判定区域 ----
      boolean expanded;
      boolean hasBounds;
      float bx0;
      float by0;
      float bx1;
      float by1;
   }

   @Override
   public void onDisable() {
      this.groups.clear();
      this.piles.clear();
      this.layout.clear();
      this.states.clear();
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.onDisable();
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      this.groups.clear();
      this.piles.clear();
      this.layoutDirty = true;
      if (mc.player == null || mc.level == null) {
         return;
      }

      this.frame++;
      this.screenWidth = event.scaledResolution().getScaledWidth();
      this.screenHeight = event.scaledResolution().getScaledHeight();
      int scaleFactor = event.scaledResolution().getScaleFactor();
      this.pixel = 1.0F / Math.max(1, scaleFactor);
      float pt = event.partialTicks();
      double vx = Draw3D.cameraPos().x;
      double vy = Draw3D.cameraPos().y;
      double vz = Draw3D.cameraPos().z;
      float maxRange = this.range.getValue();
      boolean all = this.filter.is("All");
      Map<Cell, List<ItemESP.Group>> mergeBuckets = this.merge.get() ? new HashMap<>() : null;

      for (Entity entity : mc.level.entitiesForRendering()) {
         if (!(entity instanceof ItemEntity item) || item.isRemoved() || item.getItem() == null) {
            continue;
         }

         ItemStack stack = item.getItem();
         if (!all && !isUseful(stack)) {
            continue;
         }

         double x = MathUtil.interpolate(item.xo, item.getX(), pt);
         double y = MathUtil.interpolate(item.yo, item.getY(), pt);
         double z = MathUtil.interpolate(item.zo, item.getZ(), pt);
         double dx = x - vx;
         double dy = y - vy;
         double dz = z - vz;
         if (dx * dx + dy * dy + dz * dz > maxRange * maxRange) {
            continue;
         }

         ItemESP.Group target = null;
         if (this.merge.get()) {
            Cell cell = cell(x, y, z, MERGE_RADIUS);
            int targetOrder = Integer.MAX_VALUE;
            for (int ox = -1; ox <= 1; ox++) {
               for (int oy = -1; oy <= 1; oy++) {
                  for (int oz = -1; oz <= 1; oz++) {
                     List<ItemESP.Group> candidates = mergeBuckets.get(new Cell(cell.x + ox, cell.y + oy, cell.z + oz));
                     if (candidates == null) {
                        continue;
                     }

                     for (ItemESP.Group candidate : candidates) {
                        if (candidate.order >= targetOrder || !sameKind(candidate.stack, stack)) {
                           continue;
                        }

                        ItemEntity first = candidate.members.get(0);
                        double mx = MathUtil.interpolate(first.xo, first.getX(), pt) - x;
                        double my = MathUtil.interpolate(first.yo, first.getY(), pt) - y;
                        double mz = MathUtil.interpolate(first.zo, first.getZ(), pt) - z;
                        if (mx * mx + my * my + mz * mz <= MERGE_RADIUS * MERGE_RADIUS) {
                           target = candidate;
                           targetOrder = candidate.order;
                        }
                     }
                  }
               }
            }
         }

         if (target == null) {
            target = new ItemESP.Group(item);
            target.order = this.groups.size();
            this.groups.add(target);
            if (mergeBuckets != null) {
               mergeBuckets.computeIfAbsent(cell(x, y, z, MERGE_RADIUS), ignored -> new ArrayList<>()).add(target);
            }
         }

         target.members.add(item);
         target.key = Math.min(target.key, item.getId());
         target.count += Math.max(1, stack.getCount());
         target.x += x;
         target.y += y;
         target.z += z;
      }

      boolean ring = this.groundRing.get();
      // 标签锚点都按相机矩阵投影，整帧共用一份矩阵（不再每个组 3 次同步 glGet）
      GLUtil.beginProjectionBatch();
      try {
         this.projectGroups(ring, vx, vy, vz, scaleFactor);
      } finally {
         GLUtil.endProjectionBatch();
      }

      this.states.values().removeIf(s -> s.seen != this.frame);
   }

   private static Cell cell(double x, double y, double z, double size) {
      return new Cell((int)Math.floor(x / size), (int)Math.floor(y / size), (int)Math.floor(z / size));
   }

   private void projectGroups(boolean ring, double vx, double vy, double vz, int scaleFactor) {
      for (ItemESP.Group g : this.groups) {
         int n = g.members.size();
         g.x /= n;
         g.y /= n;
         g.z /= n;
         double rx = g.x - vx;
         double ry = g.y - vy;
         double rz = g.z - vz;
         g.distance = (float)Math.sqrt(rx * rx + ry * ry + rz * rz);
         g.tier = tierColor(g.stack);
         g.state = this.states.computeIfAbsent(g.key, k -> new ItemESP.State());
         g.state.seen = this.frame;
         // 锚点在物品上方 0.55 格（不跟随浮动动画，标签稳定）；project2D 共用缓冲区，立即取出
         float[] p = GLUtil.project2D((float)rx, (float)(ry + 0.55), (float)rz, scaleFactor);
         if (p != null && p[2] >= 0.0F && p[2] < 1.0F) {
            g.screenX = p[0];
            g.screenY = p[1];
            g.visible = true;
         }

         if (ring) {
            this.drawGroundRing(g, rx, ry, rz);
         }
      }

      if (this.compact.get()) {
         this.buildPiles(vx, vy, vz, scaleFactor);
      }
   }

   /** 世界里互相挨着（单链，Pile Radius 内）的组聚成堆；够 Pile Min 个才收成一个堆标签。 */
   private void buildPiles(double vx, double vy, double vz, int scaleFactor) {
      int n = this.groups.size();
      int min = Math.round(this.pileMin.getValue());
      if (n < min) {
         return;
      }

      double radius = this.pileRadius.getValue();
      double r2 = radius * radius;
      Map<Cell, List<Integer>> buckets = new HashMap<>();
      for (int i = 0; i < n; i++) {
         ItemESP.Group group = this.groups.get(i);
         buckets.computeIfAbsent(cell(group.x, group.y, group.z, radius), ignored -> new ArrayList<>()).add(i);
      }

      boolean[] used = new boolean[n];
      List<ItemESP.Group> cluster = new ArrayList<>();
      for (int i = 0; i < n; i++) {
         if (used[i]) {
            continue;
         }

         used[i] = true;
         cluster.clear();
         cluster.add(this.groups.get(i));
         for (int c = 0; c < cluster.size(); c++) {
            ItemESP.Group a = cluster.get(c);
            Cell cell = cell(a.x, a.y, a.z, radius);
            for (int ox = -1; ox <= 1; ox++) {
               for (int oy = -1; oy <= 1; oy++) {
                  for (int oz = -1; oz <= 1; oz++) {
                     List<Integer> candidates = buckets.get(new Cell(cell.x + ox, cell.y + oy, cell.z + oz));
                     if (candidates == null) {
                        continue;
                     }

                     for (int j : candidates) {
                        if (used[j]) {
                           continue;
                        }

                        ItemESP.Group b = this.groups.get(j);
                        double dx = a.x - b.x;
                        double dy = a.y - b.y;
                        double dz = a.z - b.z;
                        if (dx * dx + dy * dy + dz * dz <= r2) {
                           used[j] = true;
                           cluster.add(b);
                        }
                     }
                  }
               }
            }
         }

         if (cluster.size() < min) {
            continue;
         }

         cluster.sort(ItemESP::compareImportance);
         ItemESP.Group pile = new ItemESP.Group(cluster.get(0).stack, 0);
         pile.children = new ArrayList<>(cluster);
         pile.tier = cluster.get(0).tier;
         pile.distance = Float.MAX_VALUE;
         int key = Integer.MAX_VALUE;
         double top = -Double.MAX_VALUE;
         for (ItemESP.Group g : cluster) {
            g.parent = pile;
            key = Math.min(key, g.key);
            pile.x += g.x;
            pile.z += g.z;
            pile.count += g.count;
            pile.distance = Math.min(pile.distance, g.distance);
            top = Math.max(top, g.y);
         }

         pile.x /= cluster.size();
         pile.z /= cluster.size();
         pile.y = top;
         // 堆和普通组共用 states：实体 id 非负，取反后落在负数区，互不冲突
         pile.key = ~key;
         pile.state = this.states.computeIfAbsent(pile.key, k -> new ItemESP.State());
         pile.state.seen = this.frame;
         float[] p = GLUtil.project2D((float)(pile.x - vx), (float)(pile.y - vy + 0.55), (float)(pile.z - vz), scaleFactor);
         if (p != null && p[2] >= 0.0F && p[2] < 1.0F) {
            pile.screenX = p[0];
            pile.screenY = p[1];
            pile.visible = true;
         }

         this.piles.add(pile);
      }
   }

   /** 堆内排序：稀有度高的在前，同稀有度数量多的在前。 */
   private static int compareImportance(ItemESP.Group a, ItemESP.Group b) {
      int r = Integer.compare(tierRank(a.tier), tierRank(b.tier));
      if (r != 0) {
         return r;
      }

      r = Integer.compare(b.count, a.count);
      return r != 0 ? r : Integer.compare(a.key, b.key);
   }

   private static int tierRank(Color c) {
      if (c == GOLD) {
         return 0;
      } else if (c == PURPLE) {
         return 1;
      } else if (c == CYAN) {
         return 2;
      } else if (c == GREEN) {
         return 3;
      } else {
         // 药水色（新建的 Color）排在白色前
         return c == WHITE ? 5 : 4;
      }
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      this.ensureLayout();
      // 列表近 → 远，倒序画让近处的压在上面
      // 注视模式下正在展开 / 收起的卡片最后画，盖在旁边的圆环上面
      boolean aim = this.expandOnAim.get();
      for (int pass = 0; pass < (aim ? 2 : 1); pass++) {
         for (int i = this.layout.size() - 1; i >= 0; i--) {
            ItemESP.Group g = this.layout.get(i);
            if (!aim || (pass == 1) == (g.children == null && g.expand > 0.0F)) {
               this.renderLabel(g);
            }
         }
      }

      GlStateManager.enableTexture2D();
      GlStateManager.enableBlend();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   @EventTarget
   public void onShader2D(Shader2DEvent event) {
      if (!this.background.get()) {
         return;
      }

      this.ensureLayout();
      // 模糊/阴影遮罩必须不透明；还在淡入的标签先不画遮罩，避免半透明标签下面压着一块实心阴影
      for (ItemESP.Group g : this.layout) {
         if (g.alpha > 0.6F) {
            RoundedUtil.drawRound(g.drawX(), g.drawY(), g.width, g.height, g.height / 2.0F, Color.BLACK);
         }
      }
   }

   /** 每帧只排版一次（Shader2D 的两遍和 Render2D 共用），淡入/推开的缓动也只推进一次。 */
   private void ensureLayout() {
      if (!this.layoutDirty) {
         return;
      }

      this.layoutDirty = false;
      this.layout.clear();
      // 准星注视：只有一个目标（单个组或整个堆）展开成完整卡片，其余都是圆环；
      // 卡片从圆环里往右延展出来 / 缩回去；堆切换时堆标签重新淡入
      boolean aim = this.expandOnAim.get();
      List<ItemESP.Group> tops = new ArrayList<>();
      for (ItemESP.Group g : this.groups) {
         if (g.parent == null) {
            tops.add(g);
         }
      }

      tops.addAll(this.piles);
      ItemESP.Group focus = aim ? this.pickFocus(tops) : null;
      for (ItemESP.Group t : tops) {
         // 不开 Expand On Aim：单个组一直是完整标签，堆一直是收起的堆标签
         boolean expanded = aim ? t == focus : t.children == null;
         ItemESP.State st = t.state;
         if (expanded != st.expanded) {
            st.expanded = expanded;
            if (t.children != null) {
               st.alpha = 0.0F;
               st.placed = false;
               if (expanded) {
                  for (ItemESP.Group c : t.children) {
                     c.state.alpha = 0.0F;
                     c.state.placed = false;
                     c.state.expand = 0.0F;
                  }
               }
            }
         }

         st.hasBounds = false;
         t.token = aim && !expanded;
      }

      // 卡片展开进度：不开 Expand On Aim 时恒为 1；否则注视目标（或被注视的堆的子项）趋向 1，其余趋向 0
      for (ItemESP.Group g : this.groups) {
         g.leftAnchored = aim;
         ItemESP.State st = g.state;
         if (!aim) {
            st.expand = 1.0F;
         } else {
            float target = (g.parent == null ? st.expanded : g.parent.state.expanded) ? 1.0F : 0.0F;
            st.expand = RenderUtil.animate(st.expand, target, 12.0F);
            if (Math.abs(st.expand - target) < 0.005F) {
               st.expand = target;
            }
         }
      }

      List<ItemESP.Group> visible = new ArrayList<>();
      for (ItemESP.Group g : this.groups) {
         // 收起的堆里，子卡片缩回圆环之前继续画
         if (g.visible && (g.parent == null || g.parent.state.expanded || g.state.expand > 0.0F)) {
            this.prepare(g, visible);
         }
      }

      for (ItemESP.Group p : this.piles) {
         if (!p.visible) {
            continue;
         }

         boolean shrinking = false;
         for (ItemESP.Group c : p.children) {
            shrinking |= c.state.expand > 0.0F;
         }

         if (p.state.expanded || shrinking) {
            // 展开时（或子卡片还在缩回）不画堆标签，但仍按它的尺寸算判定区域
            this.buildLabel(p);
         } else {
            this.prepare(p, visible);
         }
      }

      // 近处优先占位；距离按 1 格分桶再按 id，避免两个差不多远的标签每帧互换
      visible.sort((a, b) -> {
         int bucket = Integer.compare((int)a.distance, (int)b.distance);
         return bucket != 0 ? bucket : Integer.compare(a.key, b.key);
      });
      List<float[]> placed = new ArrayList<>();
      float spacing = 1.5F * this.scale.getValue();
      int maxStack = Math.round(this.maxStack.getValue());

      for (ItemESP.Group g : visible) {
         // 单个组按圆环占位：注视时卡片往右长出来直接盖在旁边的圆环上，不把它们推开；堆和展开的堆子项仍按整张卡片占位
         float w = aim && g.parent == null && g.children == null ? g.height : g.width;
         float x = g.drawX();
         float top = g.naturalTop;
         boolean moved = true;
         int guard = 0;
         int pushes = 0;

         while (moved && guard++ < 64) {
            moved = false;
            for (float[] o : placed) {
               if (x < o[0] + o[2] && x + w > o[0] && top < o[1] + o[3] && top + g.height > o[1]) {
                  top = o[1] - g.height - spacing;
                  moved = true;
                  pushes++;
               }
            }
         }

         // 被往上推太多层的（更远的）标签不画，也不占位；正在注视的目标是主动要看的，不受限制
         boolean focused = focus != null && (g == focus || g.parent == focus);
         if (pushes >= maxStack && !focused) {
            g.state.alpha = 0.0F;
            g.state.placed = false;
            continue;
         }

         placed.add(new float[]{x, top, w, g.height});
         ItemESP.State st = g.state;
         float targetOffset = top - g.naturalTop;
         if (!st.placed) {
            st.offset = targetOffset;
            st.placed = true;
         } else {
            st.offset = RenderUtil.animate(st.offset, targetOffset, 14.0F);
            if (Math.abs(st.offset - targetOffset) < 0.25F) {
               st.offset = targetOffset;
            }
         }

         float drawTop = g.drawY();
         if (x + g.width >= 0.0F && x <= this.screenWidth && drawTop + g.height >= 0.0F && drawTop <= this.screenHeight) {
            this.layout.add(g);
         }
      }

      if (!aim) {
         return;
      }

      // 判定区域：圆环 / 标签本身（展开的堆再并上所有子标签），外扩一圈；展开后留更大余量，准星往上移也不会立刻收起
      for (ItemESP.Group t : tops) {
         if (!t.visible) {
            continue;
         }

         ItemESP.State st = t.state;
         float y0 = st.placed ? t.drawY() : t.naturalTop;
         float x0 = t.drawX();
         float x1 = x0 + t.width;
         float y1 = y0 + t.height;
         if (st.expanded && t.children != null) {
            for (ItemESP.Group c : t.children) {
               if (c.visible && c.state.placed) {
                  x0 = Math.min(x0, c.drawX());
                  y0 = Math.min(y0, c.drawY());
                  x1 = Math.max(x1, c.drawX() + c.width);
                  y1 = Math.max(y1, c.drawY() + c.height);
               }
            }
         }

         float margin = (st.expanded ? 8.0F : 4.0F) * this.scale.getValue();
         st.bx0 = x0 - margin;
         st.by0 = y0 - margin;
         st.bx1 = x1 + margin;
         st.by1 = y1 + margin;
         st.hasBounds = true;
      }
   }

   /** 准星落在谁的判定区域（上一帧）里就选谁；已展开的优先保持，否则取区域中心离准星最近的。 */
   private ItemESP.Group pickFocus(List<ItemESP.Group> tops) {
      float ax = this.screenWidth / 2.0F;
      float ay = this.screenHeight / 2.0F;
      ItemESP.Group best = null;
      float bestDist = Float.MAX_VALUE;
      for (ItemESP.Group t : tops) {
         ItemESP.State st = t.state;
         if (!t.visible || !st.hasBounds || ax < st.bx0 || ax > st.bx1 || ay < st.by0 || ay > st.by1) {
            continue;
         }

         if (st.expanded) {
            return t;
         }

         float dx = (st.bx0 + st.bx1) / 2.0F - ax;
         float dy = (st.by0 + st.by1) / 2.0F - ay;
         float d = dx * dx + dy * dy;
         if (d < bestDist) {
            bestDist = d;
            best = t;
         }
      }

      return best;
   }

   /** 推进淡入并排版；还看得见的放进候选列表。 */
   private void prepare(ItemESP.Group g, List<ItemESP.Group> out) {
      ItemESP.State st = g.state;
      st.alpha = RenderUtil.animate(st.alpha, 1.0F, 10.0F);
      if (st.alpha > 0.995F) {
         st.alpha = 1.0F;
      }

      this.buildLabel(g);
      if (g.alpha > 0.02F) {
         out.add(g);
      }
   }

   /**
    * 胶囊：[稀有度圆盘 + 图标] 名字  x数量  附魔/距离。
    * 远处整体缩小到 0.75，出现时从 0.85 放大到 1；字体按目标像素尺寸取（GL_NEAREST，不能 glScale）。
    */
   private void buildLabel(ItemESP.Group g) {
      float s = this.fit(g);
      if (g.children != null) {
         this.buildPile(g, s);
         return;
      }

      g.badgeFont = font(Fonts.interBold, 8.0F, s);
      g.nameFont = font(Fonts.interSemiBold, 12.0F, s);
      g.countFont = font(Fonts.interBold, 12.0F, s);
      g.infoFont = font(Fonts.interMedium, 10.0F, s);
      g.name = this.trim(g.nameFont, g.stack.getDisplayName().getString(), MAX_NAME_WIDTH * s);
      g.nameWidth = g.nameFont.getStringWidth(g.name);
      g.countText = g.count > 1 ? "x" + g.count : null;
      g.countWidth = g.countText != null ? g.countFont.getStringWidth(g.countText) : 0.0F;
      String info = this.enchants.get() ? describe(g.stack) : null;
      if (this.distance.get()) {
         String d = Math.round(g.distance) + "m";
         info = info == null ? d : info + "  " + d;
      }

      g.infoText = info;
      g.infoWidth = info != null ? g.infoFont.getStringWidth(info) : 0.0F;
      g.height = 21.0F * s;
      g.inset = 2.0F * s;
      g.disk = g.height - g.inset * 2.0F;
      g.left = g.inset + g.disk + 5.0F * s;
      float content = g.nameWidth;
      if (g.countText != null) {
         content += 3.5F * s + g.countWidth;
      }

      if (g.infoText != null) {
         content += 5.0F * s + g.infoWidth;
      }

      g.fullWidth = g.left + content + 7.5F * s;
      // 展开进度 0 时就是一个圆（宽 = 高），卡片从圆里往右长出来
      g.expand = g.state.expand;
      g.width = g.height + (g.fullWidth - g.height) * easeInOut(g.expand);
      g.naturalTop = g.screenY - g.height;
   }

   /** 远处整体缩小到 0.75，出现时从 0.85 放大到 1，范围最后 15% 淡出；写入 g.s / g.alpha 并返回 s。 */
   private float fit(ItemESP.Group g) {
      float range = this.range.getValue();
      float far = 1.0F - 0.25F * clamp01((g.distance - 6.0F) / Math.max(1.0F, range * 0.6F));
      float pop = 0.85F + 0.15F * easeOut(g.state.alpha);
      float s = this.scale.getValue() * far * pop;
      g.s = s;
      float edge = clamp01((range - g.distance) / Math.max(1.0F, range * 0.15F));
      g.alpha = g.state.alpha * edge;
      return s;
   }

   /** 堆标签：[圆盘 圆盘 圆盘 …] +N  距离。每个圆盘右下角是该种物品的数量。 */
   private void buildPile(ItemESP.Group p, float s) {
      p.height = 21.0F * s;
      p.inset = 2.0F * s;
      p.disk = p.height - p.inset * 2.0F;
      p.shown = Math.min(MAX_PILE_ICONS, p.children.size());
      p.hidden = p.children.size() - p.shown;
      p.nameFont = font(Fonts.interBold, 11.0F, s);
      p.countFont = font(Fonts.interBold, 8.0F, s);
      p.infoFont = font(Fonts.interMedium, 10.0F, s);
      p.name = p.hidden > 0 ? "+" + p.hidden : null;
      p.nameWidth = p.name != null ? p.nameFont.getStringWidth(p.name) : 0.0F;
      p.infoText = this.distance.get() && !p.token ? Math.round(p.distance) + "m" : null;
      p.infoWidth = p.infoText != null ? p.infoFont.getStringWidth(p.infoText) : 0.0F;
      float icons = p.inset + p.shown * p.disk + (p.shown - 1) * PILE_GAP * s;
      p.left = icons + 5.0F * s;
      float text = p.nameWidth;
      if (p.infoText != null) {
         text += (p.name != null ? 5.0F * s : 0.0F) + p.infoWidth;
      }

      p.width = text > 0.0F ? p.left + text + 7.5F * s : icons + p.inset;
      p.naturalTop = p.screenY - p.height;
   }

   private void renderLabel(ItemESP.Group g) {
      float s = g.s;
      float a = g.alpha;
      float x = g.drawX();
      float y = g.drawY();
      if (this.background.get()) {
         RoundedUtil.drawRound(x, y, g.width, g.height, g.height / 2.0F, new Color(0, 0, 0, (int)(this.backgroundAlpha.getValue() * a)));
      }

      if (g.children != null) {
         this.renderPile(g, x, y, s, a);
         return;
      }

      Color t = g.tier;
      float e = g.expand;
      this.drawDisk(g.stack, t, x + g.inset, y + g.inset, g.disk, s, a, g.state.alpha);
      // 圆环状态的数量角标，卡片展开时淡出（卡片里有 x 数量）
      float badge = a * (1.0F - clamp01(e * 2.5F));
      if (badge > 0.02F) {
         this.drawCount(g.badgeFont, g.count, x + g.inset, y + g.inset, g.disk, s, badge);
      }

      // ---- 文字：名字白色带阴影；数量粗体略灰；附魔 / 距离用稀有度色小字 ----
      // 展开中：文字裁剪在圆盘右侧到卡片当前右端之间，并从左边稍微滑入，像从圆环里抽出来
      float ta = a * clamp01((e - 0.1F) / 0.6F);
      if (ta <= 0.02F) {
         return;
      }

      boolean clip = e < 1.0F;
      if (clip) {
         this.startClip(x + g.inset + g.disk, y, g.width - g.inset - g.disk - g.height * 0.25F, g.height);
      }

      float capH = capBottom(g.nameFont) - capTop(g.nameFont);
      float textY = y + (g.height - capH) / 2.0F - capTop(g.nameFont);
      float baseline = textY + capBottom(g.nameFont);
      float tx = x + g.left - (1.0F - easeOut(e)) * 8.0F * s;
      g.nameFont.drawStringWithShadow(g.name, tx, textY, argb(TEXT_PRIMARY, ta));
      tx += g.nameWidth;
      if (g.countText != null) {
         tx += 3.5F * s;
         g.countFont.drawString(g.countText, tx, baseline - capBottom(g.countFont), argb(TEXT_PRIMARY, 0.7F * ta));
         tx += g.countWidth;
      }

      if (g.infoText != null) {
         tx += 5.0F * s;
         int infoColor = g.tier == WHITE ? argb(0xFFFFFF, 0.55F * ta) : argb(soften(t).getRGB() & 0xFFFFFF, 0.95F * ta);
         g.infoFont.drawString(g.infoText, tx, baseline - capBottom(g.infoFont), infoColor);
      }

      if (clip) {
         RenderUtil.stopGlScissor();
      }
   }

   /** HUD 坐标的矩形裁剪（换算成物理像素，Y 轴翻转）。 */
   private void startClip(float x, float y, float w, float h) {
      float sf = 1.0F / this.pixel;
      int px = (int)Math.floor(x * sf);
      int right = (int)Math.ceil((x + Math.max(0.0F, w)) * sf);
      int top = (int)Math.floor(y * sf);
      int bottom = (int)Math.ceil((y + h) * sf);
      RenderUtil.startGlScissorPhysical(px, mc.getWindow().getHeight() - bottom, Math.max(0, right - px), bottom - top);
   }

   private void renderPile(ItemESP.Group p, float x, float y, float s, float a) {
      float gap = PILE_GAP * s;
      float dx = x + p.inset;
      float dy = y + p.inset;
      for (int i = 0; i < p.shown; i++) {
         ItemESP.Group c = p.children.get(i);
         this.drawDisk(c.stack, c.tier, dx, dy, p.disk, s, a, p.state.alpha);
         this.drawCount(p.countFont, c.count, dx, dy, p.disk, s, a);
         dx += p.disk + gap;
      }

      float capH = capBottom(p.nameFont) - capTop(p.nameFont);
      float textY = y + (p.height - capH) / 2.0F - capTop(p.nameFont);
      float baseline = textY + capBottom(p.nameFont);
      float tx = x + p.left;
      if (p.name != null) {
         p.nameFont.drawStringWithShadow(p.name, tx, textY, argb(TEXT_PRIMARY, 0.85F * a));
         tx += p.nameWidth + 5.0F * s;
      }

      if (p.infoText != null) {
         p.infoFont.drawString(p.infoText, tx, baseline - capBottom(p.infoFont), argb(0xFFFFFF, 0.55F * a));
      }
   }

   /** 数量角标：圆盘右下角，压在图标上面。 */
   private void drawCount(FontRenderer font, int count, float dx, float dy, float disk, float s, float a) {
      if (count > 1 && a > 0.2F) {
         String n = count > 99 ? "99+" : String.valueOf(count);
         float w = font.getStringWidth(n);
         font.drawStringWithShadow(n, dx + disk - w + 0.5F * s, dy + disk + 0.5F * s - capBottom(font), argb(TEXT_PRIMARY, a));
      }
   }

   /**
    * 稀有度圆盘：淡色底 + 外圈，物品图标居中。
    * 外圈：有耐久的物品是从 12 点顺时针的耐久弧（绿 / 橙 / 红），其余是整圈稀有度色细环。
    */
   private void drawDisk(ItemStack stack, Color t, float x, float y, float disk, float s, float a, float appear) {
      float cx = x + disk / 2.0F;
      float cy = y + disk / 2.0F;
      RoundedUtil.drawRound(x, y, disk, disk, disk / 2.0F, new Color(t.getRed(), t.getGreen(), t.getBlue(), (int)(46 * a)));
      float durability = durability(stack);
      float stroke;
      if (durability < 0.0F) {
         stroke = Math.max(this.pixel * 1.5F, 1.0F * s);
         this.drawArc(cx, cy, (disk - stroke) / 2.0F, stroke, clamp01(appear), t, 0.9F * a);
      } else {
         stroke = Math.max(this.pixel * 2.0F, 1.5F * s);
         float r = (disk - stroke) / 2.0F;
         this.drawArc(cx, cy, r, stroke, 1.0F, Color.WHITE, 0.16F * a);
         this.drawArc(cx, cy, r, stroke, durability * clamp01(appear), durabilityColor(durability), 0.95F * a);
      }

      // 物品图标不吃透明度：淡入时改为跟着放大，几乎透明时不画
      if (a > 0.2F) {
         // 图标是正方形，要整个落在环内圆里：边长取内径的 0.7（内接正方形 ≈ 0.707）
         float inner = disk - stroke * 2.0F;
         float icon = inner * 0.7F * (0.6F + 0.4F * a);
         RenderUtil.renderItemStack(stack, cx - icon / 2.0F, cy - icon / 2.0F, icon / 16.0F);
         GlStateManager.disableDepth();
         GlStateManager.disableLighting();
         GlStateManager.enableBlend();
      }
   }

   // ---------------------------------------------------------------- ClickGUI 预览

   /** 稀有度色（预览画地面光圈用）。 */
   public static Color previewTier(ItemStack stack) {
      return tierColor(stack);
   }

   /**
    * ClickGUI 预览：用与游戏内相同的排版（buildLabel、近处优先往上推开）和绘制（renderLabel）画几张假标签。
    * 坐标为 HUD 坐标；anchors[i] = 第 i 个物品上方 0.55 格处的屏幕点，distances 为假的距离（排序、远处缩小、Distance 文字用）。
    * 整组超出 maxW × maxH 时绕 (pivotX, pivotY) 等比缩小。不碰 groups / layout / states，模块的真实标签不受影响。
    */
   public void drawPreview(ItemStack[] stacks, int[] counts, float[] distances, float[][] anchors, float pixel, float maxW, float maxH, float pivotX, float pivotY) {
      float oldPixel = this.pixel;
      this.pixel = pixel;
      try {
         List<ItemESP.Group> list = new ArrayList<>();
         for (int i = 0; i < stacks.length; i++) {
            ItemESP.Group g = new ItemESP.Group(stacks[i], -1 - i);
            g.count = counts[i];
            g.distance = distances[i];
            g.screenX = anchors[i][0];
            g.screenY = anchors[i][1];
            g.visible = true;
            g.tier = tierColor(stacks[i]);
            g.state = new ItemESP.State();
            g.state.alpha = 1.0F;
            g.state.placed = true;
            g.state.expand = 1.0F;
            this.buildLabel(g);
            list.add(g);
         }

         list.sort((a, b) -> Float.compare(a.distance, b.distance));
         List<float[]> placed = new ArrayList<>();
         float spacing = 1.5F * this.scale.getValue();
         float[] bounds = {Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
         for (ItemESP.Group g : list) {
            float x = g.drawX();
            float top = g.naturalTop;
            boolean moved = true;
            int guard = 0;
            while (moved && guard++ < 64) {
               moved = false;
               for (float[] o : placed) {
                  if (x < o[0] + o[2] && x + g.width > o[0] && top < o[1] + o[3] && top + g.height > o[1]) {
                     top = o[1] - g.height - spacing;
                     moved = true;
                  }
               }
            }

            placed.add(new float[]{x, top, g.width, g.height});
            g.state.offset = top - g.naturalTop;
            bounds[0] = Math.min(bounds[0], x);
            bounds[1] = Math.min(bounds[1], top);
            bounds[2] = Math.max(bounds[2], x + g.width);
            bounds[3] = Math.max(bounds[3], top + g.height);
         }

         float k = Math.min(1.0F, Math.min(maxW / Math.max(1.0F, bounds[2] - bounds[0]), maxH / Math.max(1.0F, pivotY - bounds[1])));
         GlStateManager.pushMatrix();
         GlStateManager.translate(pivotX, pivotY, 0.0F);
         GlStateManager.scale(k, k, 1.0F);
         GlStateManager.translate(-pivotX, -pivotY, 0.0F);
         try {
            // 近 → 远排好，倒序画让近处的压在上面（同 onRender2D）
            for (int i = list.size() - 1; i >= 0; i--) {
               this.renderLabel(list.get(i));
            }
         } finally {
            GlStateManager.popMatrix();
         }
      } finally {
         this.pixel = oldPixel;
         GlStateManager.enableTexture2D();
         GlStateManager.enableBlend();
         GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      }
   }

   // ---------------------------------------------------------------- 地面光圈

   /** 贴地柔光每圈的半径（相对 r）与 alpha（相对峰值）：中心最亮，按 (1 - t)² 平滑衰减到 0，没有边线。 */
   private static final float[] GLOW_STOPS = {0.0F, 0.2F, 0.4F, 0.6F, 0.8F, 1.0F};

   /** 物品脚下贴地的一摊稀有度色柔光：像物品自己照在地上的光，无亮边、无波纹。 */
   private void drawGroundRing(ItemESP.Group g, double rx, double ry, double rz) {
      float range = this.range.getValue();
      float fade = clamp01((range - g.distance) / Math.max(1.0F, range * 0.15F)) * Math.max(0.15F, g.state.alpha);
      if (fade <= 0.01F) {
         return;
      }

      Color c = g.tier;
      double r = 0.42 + Math.min(0.2, (g.members.size() - 1) * 0.07);
      float peak = 0.3F * fade;
      double oy = ry + 0.02;
      GlStateManager.pushMatrix();
      GlStateManager.disableTexture2D();
      GlStateManager.disableLighting();
      GlStateManager.disableCull();
      GlStateManager.disableAlpha();
      GlStateManager.enableBlend();
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
      GlStateManager.shadeModel(GL11.GL_SMOOTH);
      GlStateManager.enableDepth();
      Draw3D.depthTest(true);
      GlStateManager.depthMask(false);
      for (int i = 0; i < GLOW_STOPS.length - 1; i++) {
         float t0 = GLOW_STOPS[i];
         float t1 = GLOW_STOPS[i + 1];
         band3D(rx, oy, rz, r * t0, r * t1, c, peak * glowFalloff(t0), peak * glowFalloff(t1));
      }

      GlStateManager.depthMask(true);
      Draw3D.depthTest(false);
      GlStateManager.shadeModel(GL11.GL_FLAT);
      GlStateManager.enableAlpha();
      GlStateManager.enableCull();
      GlStateManager.enableTexture2D();
      GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.resetColor();
      GlStateManager.popMatrix();
   }

   /** 贴地柔光的径向衰减（t = 0 中心 → 1 边缘），预览共用。 */
   public static float glowFalloff(float t) {
      float k = 1.0F - clamp01(t);
      return k * k;
   }

   /** 贴地柔光的圈分割点，预览共用。 */
   public static float[] glowStops() {
      return GLOW_STOPS;
   }

   /** 水平环带 [r0, r1]，内外边缘 alpha 分别为 a0 / a1（平滑插值）。 */
   private static void band3D(double cx, double y, double cz, double r0, double r1, Color c, float a0, float a1) {
      float red = c.getRed() / 255.0F;
      float green = c.getGreen() / 255.0F;
      float blue = c.getBlue() / 255.0F;
      GL11.glBegin(GL11.GL_TRIANGLE_STRIP);
      // 32 segments: the ring is under half a block wide (48 cost a third more vertices for every item group)
      for (int i = 0; i <= 32; i++) {
         double t = Math.PI * 2.0 * i / 32.0;
         double cos = Math.cos(t);
         double sin = Math.sin(t);
         GL11.glColor4f(red, green, blue, a0);
         GL11.glVertex3d(cx + cos * r0, y, cz + sin * r0);
         GL11.glColor4f(red, green, blue, a1);
         GL11.glVertex3d(cx + cos * r1, y, cz + sin * r1);
      }

      GL11.glEnd();
   }

   // ---------------------------------------------------------------- 2D 绘制工具

   /**
    * 圆环 / 圆弧：从 12 点方向顺时针扫过 progress，不满一圈时两端圆头（同 NameTags 血量环）。
    * 三圈三角带（内羽化 / 实心 / 外羽化），边缘约 0.75 物理像素渐隐做抗锯齿。
    */
   private void drawArc(float cx, float cy, float r, float stroke, float progress, Color color, float alpha) {
      float sweep = 360.0F * clamp01(progress);
      if (sweep <= 0.0F) {
         return;
      }

      float half = stroke / 2.0F;
      int a = Math.max(0, Math.min(255, (int)(alpha * 255.0F)));
      // one SDF ring quad (Draw2D MODE_ARC, anti-aliased edges, same as NameTags) instead of 3 feathered triangle-strip
      // bands: with many items on the ground the strips were thousands of legacy-GL triangles every frame
      if (a > 0) {
         wtf.moonlight.util.render.engine.Draw2D.arc(cx, cy, r + half, stroke, 0.0F, sweep, a << 24 | color.getRGB() & 0xFFFFFF);
      }

      if (sweep < 359.0F) {
         Color cap = new Color(color.getRed(), color.getGreen(), color.getBlue(), a);
         double end = Math.toRadians(-90.0 + sweep);
         RoundedUtil.drawRound(cx - half, cy - r - half, stroke, stroke, half, cap);
         RoundedUtil.drawRound(cx + (float)Math.cos(end) * r - half, cy + (float)Math.sin(end) * r - half, stroke, stroke, half, cap);
      }
   }

   /** 剩余耐久 0..1；不可损坏的物品返回 -1。 */
   private static float durability(ItemStack stack) {
      if (!stack.isDamageableItem() || stack.getMaxDamage() <= 0) {
         return -1.0F;
      }

      return clamp01(1.0F - (float)stack.getDamageValue() / stack.getMaxDamage());
   }

   private static Color durabilityColor(float durability) {
      if (durability > 0.5F) {
         return GREEN;
      }

      return durability > 0.25F ? ORANGE : RED;
   }

   /** 名字过长时截断加省略号（保留颜色代码）。 */
   private String trim(FontRenderer font, String text, float maxWidth) {
      if (font.getStringWidth(text) <= maxWidth) {
         return text;
      }

      String dots = "...";
      float limit = maxWidth - font.getStringWidth(dots);
      int end = text.length();
      while (end > 1 && font.getStringWidth(text.substring(0, end)) > limit) {
         end--;
      }

      if (end > 0 && text.charAt(end - 1) == 167) {
         end--;
      }

      return text.substring(0, end) + dots;
   }

   // ---------------------------------------------------------------- 物品分类

   /** 附近两堆能否合并：同物品、同耐久/数据值、同 NBT（附魔、名字）。 */
   private static boolean sameKind(ItemStack a, ItemStack b) {
      return a.getItem() == b.getItem() && a.getDamageValue() == b.getDamageValue() && ItemStack.isSameItemSameComponents(a, b);
   }

   public static boolean isUseful(ItemStack stack) {
      Item item = stack.getItem();
      if (item == null) {
         return false;
      }

      if (stack.isEnchanted() || stack.is(Items.ENCHANTED_BOOK)) {
         return true;
      }

      if (InventoryUtil.isArmor(stack)) {
         return !isLeather(item);
      }

      return InventoryUtil.isSword(stack)
         || item instanceof BowItem
         || InventoryUtil.isGoldenApple(stack)
         || InventoryUtil.isPotion(stack)
         || stack.is(Items.MILK_BUCKET)
         || item instanceof EnderpearlItem
         || item instanceof PlayerHeadItem
         || item == Items.ARROW
         || item == Items.APPLE
         || item == Items.DIAMOND
         || item == Items.EMERALD
         || item == Items.GOLD_INGOT
         || item == Items.GOLD_NUGGET
         || item == Items.IRON_INGOT;
   }

   private static boolean isLeather(Item item) {
      return item == Items.LEATHER_HELMET || item == Items.LEATHER_CHESTPLATE || item == Items.LEATHER_LEGGINGS || item == Items.LEATHER_BOOTS;
   }

   private static Color tierColor(ItemStack stack) {
      Item item = stack.getItem();
      if (InventoryUtil.isPotion(stack)) {
         PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
         return contents != null ? soften(new Color(contents.getColor())) : WHITE;
      }

      if (InventoryUtil.isGoldenApple(stack)) {
         return stack.is(Items.ENCHANTED_GOLDEN_APPLE) ? GOLD : GREEN;
      }

      if (item instanceof PlayerHeadItem) {
         return GOLD;
      }

      if (stack.isEnchanted() || stack.is(Items.ENCHANTED_BOOK)) {
         return isDiamond(item) ? GOLD : PURPLE;
      }

      if (isDiamond(item) || item == Items.DIAMOND || item instanceof EnderpearlItem) {
         return CYAN;
      }

      if (item == Items.GOLD_INGOT || item == Items.GOLD_NUGGET || item == Items.IRON_INGOT || item == Items.EMERALD || InventoryUtil.isArmor(stack) || InventoryUtil.isSword(stack) || item instanceof BowItem) {
         return GREEN;
      }

      return WHITE;
   }

   private static boolean isDiamond(Item item) {
      return item == Items.DIAMOND_SWORD || item == Items.DIAMOND_SHOVEL || item == Items.DIAMOND_PICKAXE || item == Items.DIAMOND_AXE || item == Items.DIAMOND_HOE
         || item == Items.DIAMOND_HELMET || item == Items.DIAMOND_CHESTPLATE || item == Items.DIAMOND_LEGGINGS || item == Items.DIAMOND_BOOTS;
   }

   /** 附魔缩写：Sharp II · Prot III，按重要程度排序，最多 3 条，多出的记 +N。 */
   private static String describe(ItemStack stack) {
      if (stack.is(Items.ENCHANTED_GOLDEN_APPLE)) {
         return "Enchanted";
      }

      Map<Integer, Integer> map = new HashMap<>();
      for (int id : ENCHANT_ORDER) {
         int level = enchantLevel(stack, id);
         if (level > 0) {
            map.put(id, level);
         }
      }

      if (map.isEmpty()) {
         return null;
      }

      List<Map.Entry<Integer, Integer>> list = new ArrayList<>(map.entrySet());
      list.sort((a, b) -> Integer.compare(order(a.getKey()), order(b.getKey())));
      StringBuilder sb = new StringBuilder();
      int shown = Math.min(3, list.size());
      for (int i = 0; i < shown; i++) {
         if (i > 0) {
            sb.append(" · ");
         }

         int id = list.get(i).getKey();
         int level = list.get(i).getValue();
         sb.append(shortName(id));
         Enchantment ench = mc.level == null ? null : mc.level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
            .get(InventoryUtil.legacyEnchantment(id)).map(net.minecraft.core.Holder::value).orElse(null);
         if (ench == null || ench.getMaxLevel() > 1 || level > 1) {
            sb.append(' ').append(roman(level));
         }
      }

      if (list.size() > shown) {
         sb.append("  +").append(list.size() - shown);
      }

      return sb.toString();
   }

   private static int enchantLevel(ItemStack stack, int id) {
      if (mc.level == null) {
         return 0;
      }

      return mc.level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT).get(InventoryUtil.legacyEnchantment(id))
         .map(holder -> EnchantmentHelper.getEnchantmentsForCrafting(stack).getLevel(holder)).orElse(0);
   }

   private static int order(int id) {
      for (int i = 0; i < ENCHANT_ORDER.length; i++) {
         if (ENCHANT_ORDER[i] == id) {
            return i;
         }
      }

      return 99;
   }

   private static String shortName(int id) {
      return switch (id) {
         case 0 -> "Prot";
         case 1 -> "Fire Prot";
         case 2 -> "Feather";
         case 3 -> "Blast";
         case 4 -> "Proj";
         case 5 -> "Resp";
         case 6 -> "Aqua";
         case 7 -> "Thorns";
         case 8 -> "Depth";
         case 16 -> "Sharp";
         case 17 -> "Smite";
         case 18 -> "Bane";
         case 19 -> "KB";
         case 20 -> "Fire";
         case 21 -> "Loot";
         case 32 -> "Eff";
         case 33 -> "Silk";
         case 34 -> "Unb";
         case 35 -> "Fort";
         case 48 -> "Power";
         case 49 -> "Punch";
         case 50 -> "Flame";
         case 51 -> "Inf";
         case 61 -> "Luck";
         case 62 -> "Lure";
         default -> "#" + id;
      };
   }

   private static String roman(int n) {
      return switch (n) {
         case 1 -> "I";
         case 2 -> "II";
         case 3 -> "III";
         case 4 -> "IV";
         case 5 -> "V";
         default -> String.valueOf(n);
      };
   }

   // ---------------------------------------------------------------- 小工具

   private static FontRenderer font(Fonts family, float baseSize, float scale) {
      return family.get(Math.max(6.0F, Math.round(baseSize * scale)));
   }

   // Inter 在本项目 FontRenderer 下实测的大写字母顶部 / 基线（相对 drawString 的 y），同 NameTags
   private static float capTop(FontRenderer font) {
      return -3.01F + 0.131F * font.getSize();
   }

   private static float capBottom(FontRenderer font) {
      return -3.02F + 0.507F * font.getSize();
   }

   /** FontRenderer 把 alpha=0 当作不透明，这里最低给 4。 */
   private static int argb(int rgb, float alpha) {
      int a = Math.max(4, Math.min(255, (int)(alpha * 255.0F)));
      return a << 24 | rgb & 0xFFFFFF;
   }

   /** 往白色提 25%，深色药水 / 稀有度色在黑底上也看得清。 */
   private static Color soften(Color c) {
      return new Color(c.getRed() + (255 - c.getRed()) / 4, c.getGreen() + (255 - c.getGreen()) / 4, c.getBlue() + (255 - c.getBlue()) / 4);
   }

   private static float easeInOut(float t) {
      float k = clamp01(t);
      return k * k * (3.0F - 2.0F * k);
   }

   private static float easeOut(float t) {
      float k = 1.0F - clamp01(t);
      return 1.0F - k * k * k;
   }

   private static float clamp01(float value) {
      return Math.min(1.0F, Math.max(0.0F, value));
   }
}
