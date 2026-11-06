package wtf.moonlight.gui.widget.impl;

import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.cubk.EventTarget;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.OpenGlHelper;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.widget.Widget;
import wtf.moonlight.module.impl.misc.ItemDetector;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;

/**
 * 附近玩家 "Radar" 卡片：一整块圆角卡片，标题左侧是一个跟着视角转的迷你雷达（每个点是一个玩家），
 * 每行 = 带血量环的圆形头像 + 名字 + 指向该玩家的方向箭头 + 距离；最近的玩家用主题色胶囊高亮，换人时胶囊滑过去。
 * 布局只在正常渲染时算一次，阴影/模糊遮罩直接复用上一帧的几何。
 */
public class PlayerListWidget extends Widget {
   private static final float PAD = 6.0F;
   private static final float HEADER_H = 18.0F;
   private static final float ROW_H = 16.0F;
   private static final float BOTTOM_PAD = 3.0F;
   private static final float RADIUS = 6.0F;
   private static final float MIN_W = 110.0F;
   /** 头像列：环半径 / 环粗 / 脸直径，列宽 16（与标题里的雷达同宽，左边缘对齐） */
   private static final float RING_R = 5.6F;
   private static final float RING_STROKE = 1.2F;
   private static final float FACE = 8.4F;
   private static final float LEAD_W = 16.0F;
   private static final float DIAL_R = 6.0F;
   /** 雷达半径代表的距离（格），更远的点贴在边缘 */
   private static final float DIAL_RANGE = 48.0F;
   private static final float ARROW = 3.0F;
   private static final float ARROW_COL = 12.0F;
   private static final float DANGER_DIST = 6.0F;
   private static final Color SOFT_RED = new Color(255, 95, 95);
   private static final Color IOS_GREEN = new Color(48, 209, 88);
   private static final Color IOS_ORANGE = new Color(255, 159, 10);
   private static final Color IOS_RED = new Color(255, 69, 58);
   private static final int SECONDARY = 150;
   // 动画收敛速度（1/s），约 130ms 走完 90%
   private static final float SPEED = 18.0F;
   // Inter 字形度量（相对 drawString 的 y）：capTop = -3.01 + 0.131*size，baseline = -3.02 + 0.507*size
   private static final float CAP_OFFSET_15 = textOffset(15.0F);
   private static final float CAP_OFFSET_13 = textOffset(13.0F);

   private final Map<String, Row> rows = new HashMap<>();
   private final List<Row> ordered = new ArrayList<>();
   private ItemStack gapple;
   private ItemStack enchGapple;
   private long lastFrame;
   private float panelW = MIN_W;
   private float panelH;
   private float scroll;
   private int scrollTarget;
   private int maxScroll;
   private int visibleRows;
   private float rowsContent;
   private int aliveCount;
   private float distColW;
   private float gapColW;
   private boolean showGapples;
   private Row nearest;
   private float focusSlot;
   private float focusAlpha;
   private float pixel = 0.5F;

   private wtf.moonlight.module.impl.display.PlayerListHud hud() {
      return INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.PlayerListHud.class);
   }

   public PlayerListWidget() {
      super("PlayerList");
      this.x = 0.5F;
      this.y = 0.3F;
   }

   /** 让一行 cap 高度在给定中线上垂直居中时 drawString 需要的 y 偏移（y = centerY + 返回值）。 */
   private static float textOffset(float size) {
      float capTop = -3.01F + 0.131F * size;
      float baseline = -3.02F + 0.507F * size;
      return -(baseline - capTop) / 2.0F - capTop;
   }

   @Override
   public void render() {
      if (wtf.moonlight.script.HudStyles.drawWidget("playerlist", this, wtf.moonlight.script.HudStyleData::playerlist)) {
         return;
      }

      this.layout();
      this.draw(false);
   }

   @Override
   public void onShader(Shader2DEvent event) {
      if (wtf.moonlight.script.HudStyles.active("playerlist")) {
         return;
      }

      this.draw(true);
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.rows.clear();
      this.ordered.clear();
      this.nearest = null;
      this.scroll = 0.0F;
      this.scrollTarget = 0;
   }

   @Override
   public boolean shouldRender() {
      return this.hud().isEnabled();
   }

   /** 聊天栏打开时，鼠标悬停在列表上滚轮按行滚动；返回 true 表示已消费，聊天记录不再滚。 */
   public boolean handleScroll(int mouseX, int mouseY, int wheel) {
      if (!this.shouldRender() || this.maxScroll <= 0 || wheel == 0) {
         return false;
      }

      float scale = this.getScale();
      if (mouseX < this.renderX || mouseX > this.renderX + this.width * scale || mouseY < this.renderY || mouseY > this.renderY + this.height * scale) {
         return false;
      }

      this.scrollTarget = Math.max(0, Math.min(this.maxScroll, this.scrollTarget + (wheel > 0 ? -1 : 1)));
      return true;
   }

   private float frameFactor() {
      long now = System.nanoTime();
      float dt = this.lastFrame == 0L ? 0.0F : Math.min(0.1F, (now - this.lastFrame) / 1.0E9F);
      this.lastFrame = now;
      // 关闭动画时直接到位
      return this.hud().animations.get() ? 1.0F - (float)Math.exp(-SPEED * dt) : 1.0F;
   }

   private static float approach(float current, float target, float k) {
      float next = current + (target - current) * k;
      return Math.abs(target - next) < 0.01F ? target : next;
   }

   private static float clamp01(float v) {
      return Math.max(0.0F, Math.min(1.0F, v));
   }

   private void layout() {
      float k = this.frameFactor();
      float pt = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
      boolean byName = this.hud().sort.is("Name");
      this.pixel = 1.0F / Math.max(1, this.sr != null ? this.sr.getScaleFactor() : 2);
      double selfX = mc.player.xOld + (mc.player.getX() - mc.player.xOld) * pt;
      double selfZ = mc.player.zOld + (mc.player.getZ() - mc.player.zOld) * pt;
      Set<String> alive = new HashSet<>();
      Row closest = null;
      for (Player player : mc.level.players()) {
         if (player == null || player.isRemoved() || player == mc.player) {
            continue;
         }

         String name = player.getName().getString();
         alive.add(name);
         Row row = this.rows.get(name);
         if (row == null) {
            row = new Row(name);
            row.fresh = true;
            this.rows.put(name, row);
         }

         // 重生/换维度后实体对象会换，每帧按名字刷新引用
         row.player = player;
         row.distance = mc.player.distanceTo(player);
         // 距离排序带 1 格迟滞，两人距离相近时不会每帧来回换位
         if (row.fresh || Math.abs(row.distance - row.sortKey) > 1.0F) {
            row.sortKey = row.distance;
         }

         // 相对视角的方位：0 = 正前方，正值在右侧；位置按 partialTicks 插值，箭头不会按 tick 一跳一跳
         double dx = player.xOld + (player.getX() - player.xOld) * pt - selfX;
         double dz = player.zOld + (player.getZ() - player.zOld) * pt - selfZ;
         float yawTo = (float)Math.toDegrees(Math.atan2(dz, dx)) - 90.0F;
         row.bearing = Mth.wrapDegrees(yawTo - mc.player.yRot);
         float hp = clamp01(player.getHealth() / Math.max(1.0F, player.getMaxHealth()));
         row.health = row.fresh ? hp : approach(row.health, hp, k);
         if (closest == null || row.distance < closest.distance) {
            closest = row;
         }
      }

      this.aliveCount = alive.size();
      this.ordered.clear();
      this.rows.values().removeIf(r -> {
         r.alive = alive.contains(r.name);
         r.weight = approach(r.weight, r.alive ? 1.0F : 0.0F, k);
         return !r.alive && r.weight <= 0.0F;
      });
      this.ordered.addAll(this.rows.values());
      this.ordered.sort(byName ? Comparator.comparing((Row r) -> r.name, String.CASE_INSENSITIVE_ORDER)
         : Comparator.comparingDouble((Row r) -> r.sortKey).thenComparing(r -> r.name, String.CASE_INSENSITIVE_ORDER));

      // 每行的目标位置 = 前面所有行权重之和：淡出的行让出空间时，后面的行平滑补位；排序变化时平滑换位
      float acc = 0.0F;
      for (Row row : this.ordered) {
         if (row.fresh) {
            row.slot = acc;
            row.fresh = false;
         } else {
            row.slot = approach(row.slot, acc, k);
         }

         acc += row.weight;
      }

      // 最近玩家的高亮胶囊：换人时从旧位置滑到新位置，没人时淡出
      boolean hadFocus = this.nearest != null && this.focusAlpha > 0.01F;
      this.nearest = closest;
      if (closest != null) {
         this.focusSlot = hadFocus ? approach(this.focusSlot, closest.slot, k) : closest.slot;
      }

      this.focusAlpha = approach(this.focusAlpha, closest != null ? 1.0F : 0.0F, k);
      this.rowsContent = acc;
      // 可显示行数：用户上限，同时不超出屏幕底部（按控件原始位置算，避免列表变长把保存的位置顶上去）
      float scale = this.getScale();
      float anchorY = this.sr != null ? this.y * this.sr.getScaledHeight() : this.renderY;
      float screenH = this.sr != null ? this.sr.getScaledHeight() : 1000.0F;
      int fit = (int)((screenH / scale - anchorY / scale - HEADER_H - BOTTOM_PAD - 4.0F) / ROW_H);
      this.visibleRows = Math.max(1, Math.min(this.hud().rows.getValue().intValue(), fit));
      this.maxScroll = Math.max(0, (int)Math.ceil(acc - 0.001F) - this.visibleRows);
      // 聊天栏关闭后回到最上面（最近的玩家）
      if (!(mc.gui.screen() instanceof ChatScreen)) {
         this.scrollTarget = 0;
      }

      this.scrollTarget = Math.min(this.scrollTarget, this.maxScroll);
      this.scroll = approach(this.scroll, this.scrollTarget, k);
      float shown = Math.min(acc, this.visibleRows);
      this.panelH = approach(this.panelH, shown > 0.0F ? shown * ROW_H + BOTTOM_PAD : 0.0F, k);

      // 宽度：标题行（雷达 + 标题 + 人数）与最宽的一行取大；数字列宽按 0 量，人数/距离变化不抖动
      this.showGapples = ItemDetector.getGappleState();
      FontRenderer nameFont = Fonts.interMedium.get(15.0F);
      FontRenderer smallFont = Fonts.interMedium.get(13.0F);
      float maxName = 0.0F;
      for (Row row : this.ordered) {
         maxName = Math.max(maxName, nameFont.getStringWidth(row.name));
      }

      this.distColW = smallFont.getStringWidth("000m");
      this.gapColW = this.showGapples ? 2.0F * (8.0F + 2.0F + smallFont.getStringWidth("00")) + 6.0F : 0.0F;
      float lead = this.leadWidth();
      float rowW = PAD + lead + maxName + 10.0F + this.gapColW + (this.showGapples ? 6.0F : 0.0F) + ARROW_COL + this.distColW + PAD;
      float headerW = PAD + LEAD_W + Fonts.interSemiBold.get(15.0F).getStringWidth("Nearby") + 12.0F + this.countPillWidth() + PAD;
      float targetW = Math.max(MIN_W, Math.max(rowW, headerW));
      this.panelW = this.ordered.isEmpty() && this.panelH <= 0.0F ? targetW : approach(this.panelW, targetW, k);
      this.width = this.panelW;
      this.height = HEADER_H + this.panelH;
   }

   private float leadWidth() {
      return this.hud().avatars.get() ? LEAD_W : 0.0F;
   }

   private float countPillWidth() {
      return Fonts.interBold.get(13.0F).getStringWidth(String.valueOf(this.aliveCount)) + 7.0F;
   }
   private void draw(boolean shadow) {
      float x = this.renderX;
      float y = this.renderY;
      // 一整块卡片；Interface 背景色去掉透明度保持不透明观感（None 模式仍然透明）
      int bg = this.setting.bgColor();
      Color base = shadow ? Color.BLACK : new Color(bg >>> 24 == 0 ? bg : bg | 0xFF000000, true);
      RoundedUtil.drawRound(x, y, this.panelW, HEADER_H + this.panelH, RADIUS, base);
      // 遮罩只要底板形状
      if (shadow) {
         return;
      }

      int accent = ColorUtil.swapAlpha(this.setting.color(), 255.0F);
      float midY = y + HEADER_H / 2.0F + 1.0F;
      this.drawDial(x + PAD + LEAD_W / 2.0F - 2.0F, midY, accent);
      Fonts.interSemiBold.get(15.0F).drawString("Nearby", x + PAD + LEAD_W, midY + CAP_OFFSET_15, -1);
      // 人数胶囊：主题色淡底 + 偏亮的主题色数字
      FontRenderer countFont = Fonts.interBold.get(13.0F);
      String count = String.valueOf(this.aliveCount);
      float pillW = this.countPillWidth();
      float pillX = x + this.panelW - PAD - pillW;
      RoundedUtil.drawRound(pillX, midY - 4.5F, pillW, 9.0F, 4.5F, new Color(ColorUtil.swapAlpha(accent, 60.0F), true));
      countFont.drawString(count, pillX + 3.5F, midY + CAP_OFFSET_13, ColorUtil.interpolateColor2(new Color(accent), Color.WHITE, 0.6F));
      if (this.panelH <= 0.5F) {
         return;
      }

      // 行内容裁剪到卡片内：滚动、展开/收起、宽度变化时都不会画到卡片外
      float top = y + HEADER_H;
      float bottom = top + Math.max(0.0F, this.panelH - BOTTOM_PAD);
      float scale = this.getScale();
      int factor = this.sr != null ? this.sr.getScaleFactor() : 1;
      float sx = this.renderX + (x - this.renderX) * scale;
      float sy = this.renderY + (top - this.renderY) * scale;
      float sw = this.panelW * scale;
      float sh = (bottom - top) * scale;
      RenderUtil.startGlScissorPhysical(
         (int)Math.floor(sx * factor), (int)Math.floor(mc.getWindow().getHeight() - (sy + sh) * factor), (int)Math.ceil(sw * factor), (int)Math.ceil(sh * factor)
      );

      try {
         if (this.nearest != null && this.focusAlpha > 0.02F) {
            float fy = top + (this.focusSlot - this.scroll) * ROW_H;
            float a = this.focusAlpha * this.nearest.weight;
            RoundedUtil.drawRound(x + 3.0F, fy + 0.5F, this.panelW - 6.0F, ROW_H - 1.0F, (ROW_H - 1.0F) / 2.0F, new Color(ColorUtil.swapAlpha(accent, 38.0F * a), true));
         }

         for (Row row : this.ordered) {
            float rowY = top + (row.slot - this.scroll) * ROW_H;
            // 字体渲染器把 alpha=0 当不透明，权重很低时整行跳过，避免淡出最后一帧闪一下
            if (row.weight < 0.05F || rowY + ROW_H < top || rowY > bottom) {
               continue;
            }

            this.drawRow(row, x, rowY, row == this.nearest, accent);
         }

         // 只有放不下时才显示的细滚动条
         if (this.maxScroll > 0 && this.rowsContent > this.visibleRows) {
            float trackH = bottom - top;
            float thumbH = Math.max(6.0F, trackH * this.visibleRows / this.rowsContent);
            float thumbY = top + (trackH - thumbH) * Math.min(1.0F, this.scroll / this.maxScroll);
            RoundedUtil.drawRound(x + this.panelW - 2.5F, thumbY, 1.5F, thumbH, 0.75F, new Color(255, 255, 255, 70));
         }
      } finally {
         RenderUtil.stopGlScissor();
      }
   }

   private void drawRow(Row row, float x, float rowY, boolean focused, int accent) {
      float a = row.weight;
      float cy = rowY + ROW_H / 2.0F;
      float textX = x + PAD;
      if (this.hud().avatars.get()) {
         float cx = x + PAD + LEAD_W / 2.0F - 2.0F;
         drawArc(cx, cy, RING_R, RING_STROKE, 1.0F, new Color(255, 255, 255, (int)(40 * a)), this.pixel);
         if (row.health > 0.005F) {
            Color ring = ringColor(row.health);
            drawArc(cx, cy, RING_R, RING_STROKE, row.health, new Color(ring.getRed(), ring.getGreen(), ring.getBlue(), (int)(255 * a)), this.pixel);
         }

         drawFace(row.player, cx - FACE / 2.0F, cy - FACE / 2.0F, FACE, row.player.hurtTime / 10.0F, a, this.pixel);
         textX += LEAD_W;
      }

      boolean axe = row.player instanceof RemotePlayer && ItemDetector.isSuperAxePlayer((RemotePlayer)row.player);
      Fonts.interMedium.get(15.0F).drawString(row.name, textX, cy + CAP_OFFSET_15, ColorUtil.swapAlpha(axe ? SOFT_RED.getRGB() : -1, 255.0F * a));
      // 距离右对齐；贴身距离标红，其余次级灰
      FontRenderer smallFont = Fonts.interMedium.get(13.0F);
      float right = x + this.panelW - PAD;
      String dist = Math.min(999, (int)row.distance) + "m";
      int distColor = row.distance <= DANGER_DIST ? ColorUtil.swapAlpha(SOFT_RED.getRGB(), 255.0F * a) : ColorUtil.swapAlpha(-1, SECONDARY * a);
      smallFont.drawString(dist, right - smallFont.getStringWidth(dist), cy + CAP_OFFSET_13, distColor);
      // 方向箭头：指向该玩家相对视角的方位，最近的玩家用主题色
      float arrowX = right - this.distColW - ARROW_COL / 2.0F;
      int arrowColor = focused ? ColorUtil.swapAlpha(accent, 255.0F * a) : ColorUtil.swapAlpha(-1, 190.0F * a);
      drawArrow(arrowX, cy, row.bearing, ARROW, arrowColor, this.pixel);
      if (this.showGapples && row.player instanceof RemotePlayer other) {
         this.drawGapples(other, right - this.distColW - ARROW_COL - 6.0F - this.gapColW, rowY + 1.5F, a, smallFont);
      }
   }

   /** 迷你雷达：上方为视线方向，点按方位/距离摆放（超出量程的贴边），最近的玩家用主题色大点。 */
   private void drawDial(float cx, float cy, int accent) {
      drawArc(cx, cy, DIAL_R, 1.0F, 1.0F, new Color(255, 255, 255, 45), this.pixel);
      drawArc(cx, cy, DIAL_R / 2.0F, 1.0F, 1.0F, new Color(255, 255, 255, 22), this.pixel);
      dot(cx, cy - DIAL_R, 0.9F, new Color(255, 255, 255, 160));
      for (Row row : this.ordered) {
         if (row == this.nearest || row.weight < 0.05F) {
            continue;
         }

         this.dialDot(row, cx, cy, 0.9F, new Color(255, 255, 255, (int)(200 * row.weight)));
      }

      // 最近的点最后画，不会被其他点盖住
      if (this.nearest != null && this.nearest.weight >= 0.05F) {
         this.dialDot(this.nearest, cx, cy, 1.3F, new Color(ColorUtil.swapAlpha(accent, 255.0F * this.nearest.weight), true));
      }

      dot(cx, cy, 0.7F, new Color(255, 255, 255, 120));
   }

   private void dialDot(Row row, float cx, float cy, float r, Color color) {
      float dist = Math.min(1.0F, row.distance / DIAL_RANGE) * (DIAL_R - 1.0F);
      double angle = Math.toRadians(row.bearing - 90.0F);
      dot(cx + (float)Math.cos(angle) * dist, cy + (float)Math.sin(angle) * dist, r, color);
   }

   private static void dot(float cx, float cy, float r, Color color) {
      RoundedUtil.drawRound(cx - r, cy - r, r * 2.0F, r * 2.0F, r, color);
   }

   /** 金苹果 / 附魔金苹果：图标 + 数量；数量为 0 时降为次级灰度，列位置固定不随数字跳动。 */
   private void drawGapples(RemotePlayer player, float left, float rowY, float a, FontRenderer font) {
      if (this.gapple == null) {
         this.gapple = new ItemStack(Items.GOLDEN_APPLE, 1);
         this.enchGapple = new ItemStack(Items.ENCHANTED_GOLDEN_APPLE);
      }

      int[] counts = {ItemDetector.getGappleFromPlayer(player), ItemDetector.getEnchGappleFromPlayer(player)};
      ItemStack[] stacks = {this.gapple, this.enchGapple};
      float cell = 8.0F + 2.0F + font.getStringWidth("00");
      for (int i = 0; i < 2; i++) {
         float cx = left + i * (cell + 6.0F);
         // 物品渲染没法跟着淡入淡出，只在基本不透明时画，避免出现/消失时突兀
         if (a > 0.6F) {
            RenderUtil.renderItemStack(stacks[i], cx, rowY + 2.5F, 0.5F);
         }

         font.drawString(String.valueOf(counts[i]), cx + 10.0F, rowY + ROW_H / 2.0F - 1.5F + CAP_OFFSET_13, ColorUtil.swapAlpha(-1, (counts[i] > 0 ? 255 : SECONDARY) * a));
      }
   }
   /** 与 NameTags 血量环同一套三段色：不做渐变，避免中间出现发灰的黄绿色。 */
   private static Color ringColor(float pct) {
      return pct > 0.5F ? IOS_GREEN : (pct > 0.25F ? IOS_ORANGE : IOS_RED);
   }

   /** 飞镖形箭头，绕中心按 deg 顺时针旋转（0 = 朝上）；实心三角 + 一圈平滑线做边缘抗锯齿。 */
   private static void drawArrow(float cx, float cy, float deg, float s, int color, float pixel) {
      float[][] pts = {{0.0F, -s}, {0.8F * s, 0.75F * s}, {0.0F, 0.35F * s}, {-0.8F * s, 0.75F * s}};
      double rad = Math.toRadians(deg);
      float cos = (float)Math.cos(rad);
      float sin = (float)Math.sin(rad);
      float[] xs = new float[4];
      float[] ys = new float[4];
      for (int i = 0; i < 4; i++) {
         xs[i] = cx + pts[i][0] * cos - pts[i][1] * sin;
         ys[i] = cy + pts[i][0] * sin + pts[i][1] * cos;
      }

      GlStateManager.enableBlend();
      GlStateManager.disableTexture2D();
      GlStateManager.disableCull();
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
      GL11.glColor4f((color >> 16 & 255) / 255.0F, (color >> 8 & 255) / 255.0F, (color & 255) / 255.0F, (color >>> 24) / 255.0F);
      GL11.glBegin(GL11.GL_TRIANGLES);
      GL11.glVertex2f(xs[0], ys[0]);
      GL11.glVertex2f(xs[1], ys[1]);
      GL11.glVertex2f(xs[2], ys[2]);
      GL11.glVertex2f(xs[0], ys[0]);
      GL11.glVertex2f(xs[2], ys[2]);
      GL11.glVertex2f(xs[3], ys[3]);
      GL11.glEnd();
      GL11.glEnable(GL11.GL_LINE_SMOOTH);
      GL11.glHint(GL11.GL_LINE_SMOOTH_HINT, GL11.GL_NICEST);
      GL11.glLineWidth(1.0F);
      GL11.glBegin(GL11.GL_LINE_LOOP);
      for (int i = 0; i < 4; i++) {
         GL11.glVertex2f(xs[i], ys[i]);
      }

      GL11.glEnd();
      GL11.glDisable(GL11.GL_LINE_SMOOTH);
      GlStateManager.enableTexture2D();
      GlStateManager.enableCull();
      GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.resetColor();
   }

   /**
    * Activity 风格圆环（同 NameTags）：从 12 点方向顺时针扫过 progress，两端圆头。
    * 三圈三角带（内羽化 / 实心 / 外羽化），边缘约 0.75 物理像素渐隐做抗锯齿。
    */
   private static void drawArc(float cx, float cy, float r, float stroke, float progress, Color color, float pixel) {
      float sweep = 360.0F * clamp01(progress);
      int segments = Math.max(8, (int)Math.ceil(sweep / 6.0F));
      float half = stroke / 2.0F;
      float feather = pixel * 0.75F;
      float[] radii = new float[]{r - half - feather, r - half, r + half, r + half + feather};
      float[] alphas = new float[]{0.0F, 1.0F, 1.0F, 0.0F};
      float red = color.getRed() / 255.0F;
      float green = color.getGreen() / 255.0F;
      float blue = color.getBlue() / 255.0F;
      float alpha = color.getAlpha() / 255.0F;
      GlStateManager.enableBlend();
      GlStateManager.disableTexture2D();
      GlStateManager.disableCull();
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
      GlStateManager.shadeModel(GL11.GL_SMOOTH);

      for (int band = 0; band < 3; band++) {
         GL11.glBegin(GL11.GL_TRIANGLE_STRIP);

         for (int i = 0; i <= segments; i++) {
            double angle = Math.toRadians(-90.0 + sweep * i / segments);
            float cos = (float)Math.cos(angle);
            float sin = (float)Math.sin(angle);
            GL11.glColor4f(red, green, blue, alpha * alphas[band]);
            GL11.glVertex2f(cx + cos * radii[band], cy + sin * radii[band]);
            GL11.glColor4f(red, green, blue, alpha * alphas[band + 1]);
            GL11.glVertex2f(cx + cos * radii[band + 1], cy + sin * radii[band + 1]);
         }

         GL11.glEnd();
      }

      GlStateManager.shadeModel(GL11.GL_FLAT);
      GlStateManager.enableTexture2D();
      GlStateManager.enableCull();
      GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.resetColor();
      if (sweep < 359.0F) {
         double start = Math.toRadians(-90.0);
         double end = Math.toRadians(-90.0 + sweep);
         RoundedUtil.drawRound(cx + (float)Math.cos(start) * r - half, cy + (float)Math.sin(start) * r - half, stroke, stroke, half, color);
         RoundedUtil.drawRound(cx + (float)Math.cos(end) * r - half, cy + (float)Math.sin(end) * r - half, stroke, stroke, half, color);
      }
   }

   /**
    * 圆形头像（脸 + 帽子层），受伤时短暂偏红。带 UV 的三角扇画圆，外缘 alpha 渐隐做抗锯齿；
    * 不走模板缓冲（这条渲染路径上模板裁剪不生效，头像会是方的）。
    */
   private static void drawFace(Player player, float x, float y, float size, float hurt, float alpha, float pixel) {
      if (!(player instanceof AbstractClientPlayer)) {
         return;
      }

      float tint = 1.0F - 0.45F * clamp01(hurt);
      GlStateManager.enableTexture2D();
      GlStateManager.enableBlend();
      GlStateManager.disableCull();
      GlStateManager.disableAlpha();
      OpenGlHelper.glBlendFunc(770, 771, 1, 0);
      GlStateManager.shadeModel(GL11.GL_SMOOTH);
      RenderUtil.bindTexture(((AbstractClientPlayer)player).getSkin().body().texturePath());
      drawFaceLayer(x, y, size, 8.0F, tint, alpha, pixel);
      if (player.isModelPartShown(net.minecraft.world.entity.player.PlayerModelPart.HAT)) {
         drawFaceLayer(x, y, size, 40.0F, tint, alpha, pixel);
      }

      GlStateManager.shadeModel(GL11.GL_FLAT);
      GlStateManager.enableAlpha();
      GlStateManager.enableCull();
      GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.resetColor();
   }

   /** 把皮肤贴图上 (u, 8) 起的 8x8 区域映射到圆内；u=8 为脸，u=40 为帽子层。 */
   private static void drawFaceLayer(float x, float y, float size, float u, float tint, float alpha, float pixel) {
      int segments = 32;
      float r = size / 2.0F;
      float cx = x + r;
      float cy = y + r;
      float feather = Math.min(pixel, r * 0.25F);
      float inner = r - feather;
      float k = inner / r;
      float u0 = u / 64.0F;
      float v0 = 8.0F / 64.0F;
      float span = 8.0F / 64.0F;
      GL11.glBegin(GL11.GL_TRIANGLE_FAN);
      GL11.glColor4f(1.0F, tint, tint, alpha);
      GL11.glTexCoord2f(u0 + span * 0.5F, v0 + span * 0.5F);
      GL11.glVertex2f(cx, cy);

      for (int i = 0; i <= segments; i++) {
         double angle = Math.PI * 2.0 * i / segments;
         float cos = (float)Math.cos(angle);
         float sin = (float)Math.sin(angle);
         GL11.glTexCoord2f(u0 + span * (0.5F + cos * 0.5F * k), v0 + span * (0.5F + sin * 0.5F * k));
         GL11.glVertex2f(cx + cos * inner, cy + sin * inner);
      }

      GL11.glEnd();
      GL11.glBegin(GL11.GL_TRIANGLE_STRIP);

      for (int i = 0; i <= segments; i++) {
         double angle = Math.PI * 2.0 * i / segments;
         float cos = (float)Math.cos(angle);
         float sin = (float)Math.sin(angle);
         GL11.glColor4f(1.0F, tint, tint, alpha);
         GL11.glTexCoord2f(u0 + span * (0.5F + cos * 0.5F * k), v0 + span * (0.5F + sin * 0.5F * k));
         GL11.glVertex2f(cx + cos * inner, cy + sin * inner);
         GL11.glColor4f(1.0F, tint, tint, 0.0F);
         GL11.glTexCoord2f(u0 + span * (0.5F + cos * 0.5F), v0 + span * (0.5F + sin * 0.5F));
         GL11.glVertex2f(cx + cos * r, cy + sin * r);
      }

      GL11.glEnd();
   }

   private static class Row {
      final String name;
      Player player;
      float distance;
      float sortKey;
      float slot;
      float weight;
      float bearing;
      float health;
      boolean alive;
      boolean fresh;

      Row(String name) {
         this.name = name;
      }
   }
}
