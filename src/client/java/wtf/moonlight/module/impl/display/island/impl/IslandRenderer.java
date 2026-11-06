package wtf.moonlight.module.impl.display.island.impl;
import wtf.moonlight.util.misc.GameTimer;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import wtf.moonlight.util.render.ScaledResolution;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import wtf.moonlight.util.render.legacy.Gui;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.OpenGlHelper;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.util.render.legacy.RenderHelper;
import wtf.moonlight.Client;
import wtf.moonlight.gui.click.dropdown.DropdownGUI;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.notification.Notification;
import wtf.moonlight.gui.notification.NotificationManager;
import wtf.moonlight.gui.notification.NotificationType;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.display.island.impl.music.IslandMusicContent;
import wtf.moonlight.music.core.player.PlaybackState;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.visual.ClickGUI;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.player.ScaffoldUtil;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.StencilUtil;
import wtf.moonlight.util.render.animations.advanced.Direction;

/**
 * 仿 iPhone 灵动岛。
 *
 * <pre>
 *  空闲：      ( ◐ Moonlight          Steve  120 FPS )         胶囊，贴顶居中，中间留出"摄像头"空隙
 *  Scaffold：  ( ▣ 64 Blocks            ● 5.21 BPS )          方块数按位滚动，0 时变红
 *  单个开关：  ( (●○)               KillAura )
 *  多个开关：  ╭─────────────────────────╮
 *              │ (○●)        ChestStealer │                   上下堆叠，最多 3 行，更早的折成 "+N"
 *              │ (●○)          InvManager │
 *              ╰─────────────────────────╯
 *  其他通知：  图标 + 标题/描述 + 剩余时间条的卡片
 * </pre>
 *
 * 尺寸用帧率无关的弹簧驱动：宽高各自一根弹簧（宽更快、回弹更明显），形变时有"果冻"感；回弹可关。
 * 内容跟随形状缩放，旧内容淡出缩小、新内容放大淡入；尺寸几乎不变的切换会给弹簧一个初速度，让岛"呼吸"一下。
 * 本土化：有 Boss 血条时自动下移避让；按住 Tab 看玩家列表时淡出让位；可选主题底色（原 Island 外观）。
 */
public class IslandRenderer implements InstanceAccess {
   public static IslandRenderer INSTANCE = new IslandRenderer();

   private static final float COMPACT_HEIGHT = 18.0F;
   private static final float CARD_HEIGHT = 34.0F;
   private static final float MAX_RADIUS = 15.0F;
   private static final float PAD = 7.0F;
   /** 紧凑态左右内容之间留给"摄像头"的空隙。 */
   private static final float CUTOUT_GAP = 16.0F;
   /** 空闲态玩家名与左右两组之间的最小间距。 */
   private static final float IDLE_GAP = 10.0F;
   /** 有 Boss 血条时岛顶部至少下移到这里（血条文字 y≈2，条 y=12..17）。 */
   private static final float BOSS_BAR_CLEARANCE = 21.0F;
   /** 旧内容淡出 / 新内容淡入时长（毫秒），新内容在旧内容淡出一半后开始。 */
   private static final float FADE_OUT_MS = 110.0F;
   private static final float FADE_IN_MS = 230.0F;
   private static final float FADE_IN_DELAY_MS = 45.0F;
   /** 收起时新内容的等待时间：岛收回约一半、旧内容基本淡完后再淡入。 */
   private static final float SHRINK_FADE_IN_DELAY_MS = 130.0F;
   /** 整体显隐（Tab 让位、关闭元素）时长。 */
   private static final float VISIBILITY_MS = 150.0F;

   private final Identifier logo = wtf.moonlight.Client.id("texture/logo/edmoonlightlogo.png");
   // 宽高用不同的弹簧：宽度更快、回弹更明显，高度稍慢，形变时不再是整块矩形同步缩放
   // 回弹幅度按位移量封顶：小切换保持明显的弹性，Tab 列表这种大幅展开也只过冲几像素（宽 ≤5px，高 ≤3px）
   private final Spring springWidth = new Spring(0.42F, 0.62F, 5.0F);
   private final Spring springHeight = new Spring(0.50F, 0.70F, 3.0F);
   private final Spring springTop = new Spring(0.40F, 1.0F);
   private long lastFrame;
   private float visibility;
   private double averageBPS = 0.0;
   private Content current;
   private Content previous;
   /** 当前内容进入的时间、上一个内容开始淡出的时间。 */
   private long currentSince;
   private long previousSince;
   private float fadeInDelay;
   /** 开关行每个模块的动画状态（按模块名，保持插入顺序）；跨帧保留，开关之间位移/滑块/淡入淡出都是连续的。 */
   private final Map<String, ChipAnim> chipAnims = new LinkedHashMap<>();
   /** Scaffold 胶囊里疾跑状态点的颜色过渡（0 = 未疾跑，1 = 疾跑）。 */
   private final Spring sprintKnob = new Spring(0.32F, 1.0F);
   /** 方块数滚动：从 rollFrom 滚到 rollTo，按位翻动。 */
   private int rollFrom = -1;
   private int rollTo = -1;
   private long rollStart;
   private ScaledResolution sr;

   // 以下字段保留给外部读取（与旧版 API 一致）
   public float x;
   public float y;
   public float width;
   public float height;
   public String title = "";
   public String description = "";
   public FontRenderer largest = Fonts.interBold.get(20.0F);
   public FontRenderer titleFont = Fonts.interSemiBold.get(16.0F);
   public FontRenderer medium = Fonts.interMedium.get(15.0F);
   public FontRenderer small = Fonts.interRegular.get(13.0F);

   public void render(ScaledResolution sr, boolean shader) {
      this.render(sr, shader, false);
   }

   /**
    * 每帧调用两到三次（模糊遮罩、阴影、正常渲染）。弹簧和淡入淡出按真实时间推进，
    * 同一帧内的后续调用 dt≈0，不会被重复推进。
    */
   public void render(ScaledResolution sr, boolean shader, boolean blurPass) {
      this.sr = sr;
      Interface setting = Client.INSTANCE.getModuleManager().getModule(Interface.class);
      if (mc.level == null || mc.player == null) {
         this.resetShape();
         return;
      }

      long now = System.currentTimeMillis();
      float dt = this.lastFrame == 0L ? 0.0F : Math.min(0.1F, (now - this.lastFrame) / 1000.0F);
      this.lastFrame = now;

      // 接管 Tab 时岛展开成玩家列表；没接管（关了 Island Tab List）时仍按旧逻辑淡出给原版 Tab 让位
      boolean tabHeld = mc.options.keyPlayerList.isDown();
      if (!tabHeld && this.handlesTabList()) {
         this.prewarmTab();
      }

      boolean wantVisible = !tabHeld || hud().tabList.get();
      float visStep = dt * 1000.0F / VISIBILITY_MS;
      this.visibility = wantVisible ? Math.min(1.0F, this.visibility + visStep) : Math.max(0.0F, this.visibility - visStep);

      this.updateBPS(dt);
      this.pruneNotifications();
      Content target = this.pickContent();
      if (this.current == null || !this.current.sameAs(target)) {
         this.previous = this.current;
         this.previousSince = now;
         this.current = target;
         this.currentSince = now;
         // 有旧内容时等它淡出一部分再淡入，避免两层文字叠在一起；
         // 从大内容收回小内容（如松开 Tab）时旧内容跟着形状收起，新内容等它基本淡掉再出现
         this.fadeInDelay = this.previous == null ? 0.0F : shrinkRatio(this.previous, target, sr.getScaledWidth()) < 0.6F ? SHRINK_FADE_IN_DELAY_MS : FADE_IN_DELAY_MS;
         // 尺寸几乎不变的切换给背景一个向外的初速度，岛"呼吸"一下（文字固定不动，只有背景弹）
         // HUD 设置卡片之间切换不“呼吸”：卡片很大，横向初速度看起来像左右抽一下
         if (this.previous != null && hud().bounce.get()
            && target.kind != Kind.PANEL && this.previous.kind != Kind.PANEL
            && Math.abs(target.width - this.previous.width) < 12.0F && Math.abs(target.height - this.previous.height) < 4.0F) {
            this.springWidth.kick(70.0F);
            this.springHeight.kick(35.0F);
         }
      } else {
         this.current.refresh(target);
      }

      boolean bounceAll = hud().bounce.get();
      this.stepChips(dt, bounceAll);
      this.sprintKnob.step(this.current.kind == Kind.SCAFFOLD && this.current.flag ? 1.0F : 0.0F, dt, bounceAll);

      float screenW = sr.getScaledWidth();
      float targetW = Math.min(this.current.width, screenW - 20.0F);
      float targetH = this.current.height;
      float targetTop = hud().offset.getValue();
      if (!mc.gui.hud.getBossOverlay().events.isEmpty()) {
         targetTop = Math.max(targetTop, BOSS_BAR_CLEARANCE);
      }

      boolean bounce = hud().bounce.get();
      this.springWidth.step(targetW, dt, bounce);
      this.springHeight.step(targetH, dt, bounce);
      this.springTop.step(targetTop, dt, bounce);

      float h = Math.max(4.0F, this.springHeight.value);
      // 宽度不小于高度：保证从圆点长成胶囊的过程中形状始终合法
      float w = Math.max(h, this.springWidth.value);
      float top = this.springTop.value;
      float left = screenW / 2.0F - w / 2.0F;
      float radius = Math.min(h / 2.0F, MAX_RADIUS);
      this.x = screenW / 2.0F;
      this.y = top + h / 2.0F;
      this.width = w;
      this.height = h;
      this.targetRect = new float[]{screenW / 2.0F - targetW / 2.0F, targetTop, targetW, targetH};
      this.title = this.current.title;
      this.description = this.current.description;

      if (this.visibility <= 0.01F) {
         return;
      }

      Color bg = this.background(setting);
      if (shader) {
         // 模糊遮罩用不透明色（模板缓冲只认是否通过 alpha 测试）；阴影跟随底色与显隐
         RoundedUtil.drawRound(left, top, w, h, radius, blurPass ? Color.WHITE : ColorUtil.applyOpacity(bg, this.visibility));
         return;
      }

      RoundedUtil.drawRound(left, top, w, h, radius, ColorUtil.applyOpacity(bg, this.visibility));
      // 内容跟着形状一起缩放（而不是固定在最终位置被裁出来），裁剪只兜底防溢出
      RenderUtil.startGlScissor((int)Math.floor(left), (int)Math.floor(top), (int)Math.ceil(w) + 1, (int)Math.ceil(h) + 1);
      if (this.previous != null) {
         float prevW = Math.max(1.0F, Math.min(this.previous.width, screenW - 20.0F));
         float prevH = Math.max(1.0F, this.previous.height);
         float endRatio = Math.min(targetW / prevW, targetH / prevH);
         float exitA;
         float exitS;
         boolean done;
         if (endRatio < 0.95F) {
            // 收起（如松开 Tab）：退场由形状收缩的进度驱动，而不是固定时长——
            // 内容跟着岛一起往顶部收（缩到 0.55 为止），岛收到 70% 时正好淡完，
            // 所以在淡完之前内容始终在形状内，不会被裁剪框切掉一角
            float ratio = Math.min(w / prevW, h / prevH);
            float p = Math.max(0.0F, Math.min(1.0F, (1.0F - ratio) / (1.0F - endRatio)));
            float k = Math.min(1.0F, p / 0.7F);
            exitA = 1.0F - k * k * (3.0F - 2.0F * k);
            exitS = Math.max(0.55F, Math.min(1.0F, ratio));
            done = exitA <= 0.01F || now - this.previousSince > 600L;
         } else {
            // 尺寸相近或变大：旧内容淡出并略微缩小，像被岛"吸"回去
            float t = (now - this.previousSince) / FADE_OUT_MS;
            exitA = 1.0F - t;
            exitS = 1.0F - 0.04F * t;
            done = t >= 1.0F;
         }

         if (done) {
            this.previous = null;
         } else {
            this.drawContent(this.previous, setting, screenW / 2.0F, top, w, h, exitA * this.visibility, exitS, endRatio < 0.95F);
         }
      }

      float in = easeOut(Math.max(0.0F, Math.min(1.0F, (now - this.currentSince - this.fadeInDelay) / FADE_IN_MS)));
      // 新内容：从 0.96 放大到 1（easeOut，不过冲），同时淡入
      this.drawContent(this.current, setting, screenW / 2.0F, top, w, h, in * this.visibility, 0.96F + 0.04F * in, false);
      RenderUtil.stopGlScissor();
   }

   /**
    * 按"当前形状 / 内容目标尺寸"缩放内容，以岛顶部中心为锚点：
    * 紧凑态长成卡片时，卡片内容随形状一起从小变大；回弹超出的部分不放大文字（上限 1）。
    */
   /** 从 from 切到 to 时形状缩小到的比例（<1 表示收起）。 */
   private static float shrinkRatio(Content from, Content to, float screenW) {
      float fromW = Math.max(1.0F, Math.min(from.width, screenW - 20.0F));
      return Math.min(Math.min(to.width, screenW - 20.0F) / fromW, to.height / Math.max(1.0F, from.height));
   }

   private void drawContent(Content c, Interface setting, float centerX, float top, float w, float h, float alpha, float scale, boolean anchorTop) {
      if (alpha <= 0.02F) {
         return;
      }

      // 内容固定在目标布局上，只做淡入淡出 + 一次性的轻微缩放（按时间，不跟弹簧），
      // 形状的回弹只影响背景，不会让文字跟着弹；形状还没长到位时由裁剪把内容揭出来。
      // 收起时（anchorTop）锚在顶部，和岛往上收的方向一致
      float pivotY = anchorTop || c.kind == Kind.TOGGLES || c.kind == Kind.TAB ? top : top + c.height / 2.0F;
      GlStateManager.pushMatrix();
      GlStateManager.translate(centerX, pivotY, 0.0F);
      GlStateManager.scale(scale, scale, 1.0F);
      GlStateManager.translate(-centerX, -pivotY, 0.0F);

      // 缩放动画期间像素密度每帧都在变，FontRenderer 会为新密度重新生成高清副本并光栅化所有字形
      // （Tab 收起时 1 → 0.55，玩家名多时每 250ms 一次整页光栅化，表现为卡顿）。
      // 动画中直接用本体字形按矩阵缩放（线性过滤），停在 1 时再走精确的高清副本。
      boolean animating = Math.abs(scale - 1.0F) > 0.002F;
      boolean prevSelf = FontRenderer.selfRasterized;
      boolean prevLinear = FontRenderer.linearFilter;
      if (animating) {
         FontRenderer.selfRasterized = true;
         FontRenderer.linearFilter = true;
      }

      try {
         c.draw(this, setting, centerX, top, alpha);
      } finally {
         FontRenderer.selfRasterized = prevSelf;
         FontRenderer.linearFilter = prevLinear;
      }

      GlStateManager.popMatrix();
   }

   private void resetShape() {
      // 下次进入世界时从一颗小胶囊长出来
      this.springWidth.reset(60.0F);
      this.springHeight.reset(COMPACT_HEIGHT);
      this.springTop.initialized = false;
      this.lastFrame = 0L;
      this.visibility = 0.0F;
      this.current = null;
      this.previous = null;
      this.tabCache = null;
   }

   private void updateBPS(float dt) {
      double speed = Math.hypot(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().z) * 20.0 * GameTimer.getSpeed();
      // 按真实时间做指数平滑（原先按调用次数平滑，帧率越高越迟钝）
      if (dt > 0.0F) {
         this.averageBPS += (speed - this.averageBPS) * (1.0 - Math.exp(-dt / 0.8));
      }
   }

   private void pruneNotifications() {
      // Notification 元素关闭时只有岛在消费通知队列，这里负责推进和清理
      NotificationManager.notifications.removeIf(it -> {
         it.getAnimation().setDirection(it.isExpired() ? Direction.BACKWARDS : Direction.FORWARDS);
         return it.getAnimation().finished(Direction.BACKWARDS);
      });
   }

   /** GuiIngame 用：为 true 时不画原版 Tab，由岛展开成玩家列表。 */
   /** Lua 脚本样式的 ctx：当前该显示的内容（和内置岛选的一样）。 */
   public void scriptContext(org.luaj.vm2.LuaTable ctx) {
      if (mc.level == null || mc.player == null) {
         ctx.rawset("kind", org.luaj.vm2.LuaValue.valueOf("idle"));
         return;
      }

      Content c = this.pickContent();
      ctx.rawset("kind", org.luaj.vm2.LuaValue.valueOf(c.kind.name().toLowerCase()));
      ctx.rawset("title", org.luaj.vm2.LuaValue.valueOf(c.title == null ? "" : c.title));
      ctx.rawset("description", org.luaj.vm2.LuaValue.valueOf(c.description == null ? "" : c.description));
      ctx.rawset("extra", org.luaj.vm2.LuaValue.valueOf(c.extra == null ? "" : c.extra));
      ctx.rawset("progress", org.luaj.vm2.LuaValue.valueOf(c.progress));
      ctx.rawset("count", org.luaj.vm2.LuaValue.valueOf(c.count));
      ctx.rawset("flag", org.luaj.vm2.LuaValue.valueOf(c.flag));
      ctx.rawset("item", c.stack == null ? org.luaj.vm2.LuaValue.NIL : wtf.moonlight.script.HudStyleData.stackOf(c.stack));
      ctx.rawset("image", org.luaj.vm2.LuaValue.valueOf(c.image == null ? "" : c.image));
      org.luaj.vm2.LuaTable chips = new org.luaj.vm2.LuaTable();
      for (int i = 0; i < c.chips.size(); i++) {
         org.luaj.vm2.LuaTable chip = new org.luaj.vm2.LuaTable();
         chip.set("module", c.chips.get(i).module);
         chip.set("enabled", org.luaj.vm2.LuaValue.valueOf(c.chips.get(i).state));
         chips.set(i + 1, chip);
      }

      ctx.rawset("chips", chips);
      ctx.rawset("offset", org.luaj.vm2.LuaValue.valueOf(hud().offset.getValue()));
      ctx.rawset("bps", org.luaj.vm2.LuaValue.valueOf(this.getAverageBPS()));
      ctx.rawset("visibility", org.luaj.vm2.LuaValue.valueOf(mc.options.keyPlayerList.isDown() ? 0.0F : 1.0F));
      if (c.notification != null) {
         ctx.rawset("type", org.luaj.vm2.LuaValue.valueOf(c.notification.getNotificationType().getName()));
      } else {
         ctx.rawset("type", org.luaj.vm2.LuaValue.NIL);
      }
   }

   public boolean handlesTabList() {
      Interface setting = Client.INSTANCE.getModuleManager().getModule(Interface.class);
      // 脚本样式接管灵动岛时 Tab 交还给原版
      return hud().isEnabled() && hud().tabList.get() && !wtf.moonlight.script.HudStyles.active("island");
   }

   /** Dropdown ClickGUI 打开时岛固定为一颗胶囊（搜索框或空闲态），不被通知/Tab 撑大，面板排在它下面。 */
   public boolean inDropdown() {
      Interface setting = Client.INSTANCE.getModuleManager().getModule(Interface.class);
      return hud().isEnabled() && mc.gui.screen() != null && mc.gui.screen() == Client.INSTANCE.getDropdownGUI();
   }

   /** 岛是否充当 Dropdown 的搜索框。 */
   public boolean handlesSearch() {
      return this.inDropdown()
         && Client.INSTANCE.getDropdownGUI().getTab() == DropdownGUI.TAB_MODULES
         && Client.INSTANCE.getModuleManager().getModule(ClickGUI.class).dropdownSearch.get();
   }

   // 标题胶囊（HUD 编辑 / 配置页）：粗体标题 + 灰色说明
   private Content labelContent(String title, String description) {
      Content c = new Content();
      c.kind = Kind.LABEL;
      c.title = title;
      c.description = description;
      float w = SIDE + this.idleName().getStringWidth(title) + 10.0F + this.pillUnit().getStringWidth(description) + SIDE;
      c.width = Math.max(150.0F, w);
      c.height = PILL_H;
      return c;
   }

   private void drawLabel(Content c, float left, float top, float alpha) {
      if (alpha <= 0.1F) {
         return;
      }

      float w = Math.min(c.width, this.sr.getScaledWidth() - 20.0F);
      this.idleName().drawString(c.title, left + SIDE, textY(this.idleName(), top, PILL_H), argb(Color.WHITE, alpha));
      float dw = this.pillUnit().getStringWidth(c.description);
      this.pillUnit().drawString(c.description, left + w - SIDE - dw, textY(this.pillUnit(), top, PILL_H), argb(SUBTLE, alpha));
   }

   /** Dropdown 打开时岛的目标底边（ScaledResolution 坐标，不随弹簧抖动）；岛不显示时返回 -1。 */
   public float dropdownBottom() {
      if (!this.inDropdown()) {
         return -1.0F;
      }

      Interface setting = Client.INSTANCE.getModuleManager().getModule(Interface.class);
      float top = hud().offset.getValue();
      if (!mc.gui.hud.getBossOverlay().events.isEmpty()) {
         top = Math.max(top, BOSS_BAR_CLEARANCE);
      }

      // 按最高的胶囊算，切换页面时面板不会上下跳
      return top + PILL_H;
   }

   private float[] targetRect;

   /** 岛的目标形状 {x, y, w, h}（ScaledResolution 坐标，不随弹簧）；还没画过时为 null。 */
   public float[] targetRect() {
      return this.visibility > 0.01F ? this.targetRect : null;
   }

   /** 岛当前（弹簧中）的形状 {x, y, w, h}。 */
   public float[] liveRect() {
      return new float[]{this.x - this.width / 2.0F, this.y - this.height / 2.0F, this.width, this.height};
   }

   public float visibility() {
      return this.visibility;
   }

   /** 点击测试（ScaledResolution 坐标），按当前形状。 */
   public boolean hit(float sx, float sy) {
      return this.visibility > 0.5F
         && sx >= this.x - this.width / 2.0F
         && sx <= this.x + this.width / 2.0F
         && sy >= this.y - this.height / 2.0F
         && sy <= this.y + this.height / 2.0F;
   }

   private Content pickContent() {
      // Dropdown 打开：在面板里就能看到开关状态，岛不再弹通知，保持固定高度
      if (this.inDropdown()) {
         DropdownGUI gui = Client.INSTANCE.getDropdownGUI();
         if (gui.getTab() == DropdownGUI.TAB_HUD) {
            // 选中了 HUD：岛长成它的设置卡片（内容由 Dropdown 的 HudInspector 画在岛的形状里）
            float[] panel = gui.inspectorSize();
            if (panel != null) {
               Content c = new Content();
               c.kind = Kind.PANEL;
               c.title = gui.inspectorId();
               c.width = panel[0];
               c.height = panel[1];
               return c;
            }

            return this.labelContent("HUD Editor", "Click a HUD to edit · Right-click to add");
         }

         if (gui.getTab() == DropdownGUI.TAB_CONFIG) {
            return this.labelContent("Configs", gui.configLabel());
         }

         if (gui.getTab() == DropdownGUI.TAB_MUSIC) {
            // 音乐页：岛显示正在播放（迷你条本身就是播放状态）；没在放歌时显示标题胶囊
            Content music = this.musicContent();
            return music != null ? music : this.labelContent("Music", "网易云音乐");
         }

         return this.handlesSearch() ? this.searchContent() : this.idleContent();
      }

      // 按住 Tab 优先级最高：展开成玩家列表
      if (mc.options.keyPlayerList.isDown() && this.handlesTabList()) {
         return this.tabContent();
      }

      // 方块用完时也保持显示（红色 0 Blocks），而不是突然退回空闲态
      if (Client.INSTANCE.getModuleManager().getModule(Scaffold.class).isEnabled()) {
         return this.scaffoldContent();
      }

      Deque<Notification> notifications = NotificationManager.notifications;
      Iterator<Notification> it = notifications.descendingIterator();
      while (it.hasNext()) {
         Notification notification = it.next();
         if (!notification.isExpired()) {
            // 最新的是模块开关 → 把所有还没过期的开关合并成一行；否则按普通通知显示
            return notification.isToggle() ? this.toggleContent() : this.notificationContent(notification);
         }
      }

      // 正在放歌：迷你播放条取代默认内容；通知只是临时盖住它，过期后自动回到音乐态
      Content music = this.musicContent();
      return music != null ? music : this.idleContent();
   }

   /** 最近一次换歌的时间（trackSerial 变化时更新）：AUTO_CARD 模式下换歌后先弹大卡片几秒，再收回迷你态。 */
   private long musicSerial = -1L;
   private long musicChangedAt;

   private Content musicContent() {
      PlaybackState s = IslandMusicContent.visibleState();
      if (s == null) {
         return null;
      }

      if (s.trackSerial() != this.musicSerial) {
         this.musicSerial = s.trackSerial();
         this.musicChangedAt = System.currentTimeMillis();
      }

      boolean card = IslandMusicContent.wantsCard(this.musicChangedAt);
      Content c = new Content();
      c.kind = Kind.MUSIC;
      c.title = s.song().name();
      c.description = s.song().artistText();
      c.image = s.song().album().picUrl();
      c.serial = s.trackSerial();
      c.progress = s.progress();
      c.flag = card;
      c.width = IslandMusicContent.width(card);
      c.height = IslandMusicContent.height(card);
      return c;
   }

   private void drawMusic(Content c, Interface setting, float left, float top, float alpha) {
      float w = Math.min(c.width, this.sr.getScaledWidth() - 20.0F);
      IslandMusicContent.draw(c.flag, c.title, c.description, c.image, c.serial, c.progress, left, top, w, alpha, accent(setting).getRGB());
   }

   private static wtf.moonlight.module.impl.display.IslandHud hud() {
      return Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.IslandHud.class);
   }

   private Color background(Interface setting) {
      // Black：接近 iPhone 的纯黑（略透一点，和游戏画面的边缘不至于生硬）；Theme：旧版跟随 Interface 底色
      return hud().style.is("Theme") ? new Color(setting.bgColor(), true) : new Color(0, 0, 0, 238);
   }

   private static float easeOut(float t) {
      float f = 1.0F - t;
      return 1.0F - f * f * f;
   }

   private static int argb(Color color, float alpha) {
      return ColorUtil.applyOpacity(color, alpha).getRGB();
   }

   private static int argb(int rgb, float alpha) {
      return ColorUtil.applyOpacity(new Color(rgb), alpha).getRGB();
   }

   /** 单行文字在 [rowTop, rowTop+rowH] 内垂直居中（与 Default 通知同一换算）。 */
   private static float textY(FontRenderer font, float rowTop, float rowH) {
      return rowTop + font.getMiddleOfBox(rowH) + 2.0F;
   }

   private void drawLogo(float x, float y, int size, float alpha) {
      GlStateManager.enableBlend();
      OpenGlHelper.glBlendFunc(770, 771, 1, 0);
      GlStateManager.color(1.0F, 1.0F, 1.0F, alpha);
      RenderUtil.bindTexture(this.logo);
      // 64px 贴图缩到 10px：线性过滤，否则最近邻采样会把月牙边缘吃成锯齿
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
      GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
      Gui.drawModalRectWithCustomSizedTexture(x, y, 0.0F, 0.0F, size, size, size, size);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   private static int lerpColor(Color a, Color b, float t, float alpha) {
      t = Math.max(0.0F, Math.min(1.0F, t));
      Color c = new Color(
         (int)(a.getRed() + (b.getRed() - a.getRed()) * t),
         (int)(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
         (int)(a.getBlue() + (b.getBlue() - a.getBlue()) * t),
         (int)(a.getAlpha() + (b.getAlpha() - a.getAlpha()) * t)
      );
      return ColorUtil.applyOpacity(c, alpha).getRGB();
   }

   // ---------------------------------------------------------------- 滑动开关

   private static final float SWITCH_W = 22.0F;
   private static final float SWITCH_H = 13.0F;
   private static final float KNOB = 11.0F;
   /** 单个开关 / Scaffold 方块计数：同一高度的胶囊。 */
   private static final float PILL_H = 22.0F;
   /** 多个开关时每行的高度，和上下内边距。 */
   private static final float ROW_H = 17.0F;
   private static final float ROWS_PAD = 5.0F;
   private static final float SIDE = 9.0F;
   private static final int MAX_ROWS = 3;
   /** iOS 系统绿 / 系统红；关闭态轨道接近 iOS 深色模式的 #39393D。 */
   private static final Color IOS_GREEN = new Color(52, 199, 89);
   private static final Color IOS_RED = new Color(255, 69, 58);
   private static final Color TRACK_OFF = new Color(255, 255, 255, 58);
   private static final Color SUBTLE = new Color(255, 255, 255, 140);
   /** 关闭的模块名：比 SUBTLE 稍亮，保证小字号下仍清晰。 */
   private static final Color NAME_OFF = new Color(255, 255, 255, 165);

   /** 开关/状态点的强调色：Black 风格用 iOS 绿，Theme 风格跟随 Interface 主题色。 */
   private static Color accent(Interface setting) {
      return hud().style.is("Theme") ? new Color(setting.color()) : IOS_GREEN;
   }

   /**
    * iOS 滑动开关：开 = 强调色轨道，关 = 深灰轨道，滑块始终白色。
    * knob 为 0..1（弹簧值，可能略微越界）：越界的部分不让滑块出轨，而是把它"压扁"拉宽，像 iOS 拨动开关时的形变。
    */
   private static void drawSwitch(float x, float y, float knob, Color on, float alpha) {
      float t = Math.max(0.0F, Math.min(1.0F, knob));
      RoundedUtil.drawRound(x, y, SWITCH_W, SWITCH_H, SWITCH_H / 2.0F, new Color(lerpColor(TRACK_OFF, on, t, alpha), true));
      float inset = (SWITCH_H - KNOB) / 2.0F;
      float travel = SWITCH_W - KNOB - inset * 2.0F;
      float over = Math.min(0.25F, Math.max(0.0F, Math.max(knob - 1.0F, -knob)));
      float knobW = KNOB + over * 10.0F;
      float knobX = x + inset + travel * t - (knob > 1.0F ? knobW - KNOB : 0.0F);
      RoundedUtil.drawRound(knobX, y + inset, knobW, KNOB, KNOB / 2.0F, ColorUtil.applyOpacity(Color.WHITE, alpha));
   }

   private static final class ChipAnim {
      // 行位移临界阻尼：文字平移到位，不过冲
      final Spring y = new Spring(0.36F, 1.0F);
      final Spring knob = new Spring(0.32F, 0.62F);
      final Spring alpha = new Spring(0.30F, 1.0F);
      boolean present;
      boolean state;
      String suffix = "";
   }

   private FontRenderer chipFont() {
      return Fonts.interSemiBold.get(14.0F);
   }

   /**
    * 模块开关上下堆叠：单个时是胶囊（左开关、右模块名），多个时长成卡片，每行一个，最多 MAX_ROWS 行，
    * 更早的折叠成最后一行的 "+N"。同一模块以最新状态为准，最新的在最下面。
    */
   private Content toggleContent() {
      Content c = new Content();
      c.kind = Kind.TOGGLES;
      Set<String> seen = new HashSet<>();
      List<Chip> all = new ArrayList<>();
      Iterator<Notification> it = NotificationManager.notifications.descendingIterator();
      while (it.hasNext()) {
         Notification n = it.next();
         if (n.isToggle() && !n.isExpired() && seen.add(n.getToggleModule())) {
            all.add(new Chip(n.getToggleModule(), n.getToggleState()));
         }
      }

      int hidden = Math.max(0, all.size() - MAX_ROWS);
      c.chips = new ArrayList<>(all.subList(0, Math.min(MAX_ROWS, all.size())));
      Collections.reverse(c.chips);
      if (hidden > 0) {
         // 最旧的一行（最上面）带上被折叠的数量，和 iOS 的 "Cleaner +1" 一样
         c.chips.get(0).suffix = " +" + hidden;
      }

      boolean single = c.chips.size() == 1;
      float rowTop = single ? (PILL_H - ROW_H) / 2.0F : ROWS_PAD;
      float maxName = 0.0F;
      StringBuilder names = new StringBuilder();
      for (Chip chip : c.chips) {
         chip.y = rowTop;
         rowTop += ROW_H;
         maxName = Math.max(maxName, this.chipFont().getStringWidth(chip.module + chip.suffix));
         names.append(names.length() == 0 ? "" : ", ").append(chip.module).append(chip.state ? " on" : " off");
      }

      c.title = "Modules";
      c.description = names.toString();
      c.width = Math.max(single ? 110.0F : 140.0F, SIDE + SWITCH_W + 28.0F + maxName + SIDE);
      c.height = single ? PILL_H : ROWS_PAD * 2.0F + ROW_H * c.chips.size();
      return c;
   }

   private void stepChips(float dt, boolean bounce) {
      List<Chip> chips = this.current != null && this.current.kind == Kind.TOGGLES ? this.current.chips : Collections.emptyList();
      for (ChipAnim anim : this.chipAnims.values()) {
         anim.present = false;
      }

      for (Chip chip : chips) {
         ChipAnim anim = this.chipAnims.get(chip.module);
         if (anim == null) {
            anim = new ChipAnim();
            // 新出现的开关：从下方一点滑入行位，滑块从相反状态拨过去，并从透明淡入
            anim.y.reset(chip.y + 6.0F);
            anim.knob.reset(chip.state ? 0.0F : 1.0F);
            anim.alpha.reset(0.0F);
            this.chipAnims.put(chip.module, anim);
         }

         anim.present = true;
         anim.state = chip.state;
         anim.suffix = chip.suffix;
         anim.y.step(chip.y, dt, bounce);
         anim.knob.step(chip.state ? 1.0F : 0.0F, dt, bounce);
         anim.alpha.step(1.0F, dt, false);
      }

      Iterator<ChipAnim> it = this.chipAnims.values().iterator();
      while (it.hasNext()) {
         ChipAnim anim = it.next();
         if (!anim.present) {
            anim.alpha.step(0.0F, dt, false);
            if (anim.alpha.value <= 0.01F) {
               it.remove();
            }
         }
      }
   }

   /** 开关贴左、模块名贴右，以目标宽度为准（不跟形状弹簧走，文字不会随回弹晃动）。 */
   private void drawToggles(Content c, Interface setting, float left, float top, float alpha) {
      FontRenderer font = this.chipFont();
      Color on = accent(setting);
      float right = left + Math.min(c.width, this.sr.getScaledWidth() - 20.0F);
      for (Map.Entry<String, ChipAnim> entry : this.chipAnims.entrySet()) {
         ChipAnim anim = entry.getValue();
         float a = alpha * Math.max(0.0F, Math.min(1.0F, anim.alpha.value));
         if (a <= 0.02F) {
            continue;
         }

         float rowY = top + anim.y.value;
         drawSwitch(left + SIDE, rowY + (ROW_H - SWITCH_H) / 2.0F, anim.knob.value, on, a);
         if (a > 0.1F) {
            float nameW = font.getStringWidth(entry.getKey());
            float suffixW = font.getStringWidth(anim.suffix);
            float x = right - SIDE - nameW - suffixW;
            // 名字亮度跟着滑块走：开 = 白，关 = 次级灰，一眼区分开关状态（不额外加颜色）
            font.drawString(entry.getKey(), x, textY(font, rowY, ROW_H), lerpColor(NAME_OFF, Color.WHITE, anim.knob.value, a));
            if (!anim.suffix.isEmpty()) {
               font.drawString(anim.suffix, x + nameW, textY(font, rowY, ROW_H), argb(SUBTLE, a));
            }
         }
      }
   }

   // ---------------------------------------------------------------- 玩家列表（Tab）

   // 与岛的其他内容同一套视觉语言：
   //   - 左右贴边（左：头像 + 名字，右：粗体白色数值 + 灰色单位，和 "5.21 BPS" 一样）
   //   - 白 / 灰两级文字，iOS 红只用于状态（延迟过高），不再有黄色分数、居中的头尾文字和信号格
   //   - 圆形头像、和开关列表同高的行，自己那一行用开关行同款的胶囊高亮
   private static final float TAB_SIDE = SIDE;
   private static final float TAB_TOP = 8.0F;
   private static final float TAB_TITLE_H = 16.0F;
   private static final float TAB_SUB_H = 10.0F;
   private static final float TAB_ROW_H = 16.0F;
   private static final float TAB_AVATAR = 11.0F;
   private static final float TAB_COL_GAP = 14.0F;
   private static final int TAB_MAX_ROWS = 20;
   private static final int TAB_MAX_COLS = 4;
   private static final int TAB_MAX_TEXT_LINES = 2;
   /** 延迟达到这个值时数值变红（原版 Tab 从这一档开始只剩 1~2 格信号）。 */
   private static final int TAB_BAD_PING = 600;
   /** 行依次淡入的间隔与总时长上限（毫秒）。 */
   private static final float TAB_STAGGER_MS = 12.0F;
   private static final float TAB_STAGGER_CAP_MS = 220.0F;
   private static final float TAB_ROW_FADE_MS = 140.0F;
   private static final long TAB_REBUILD_MS = 50L;

   /** 一个玩家条目；位置相对内容左上角。 */
   private static final class TabEntry {
      PlayerInfo info;
      String name;
      String score;
      String ping;
      boolean badPing;
      boolean spectator;
      boolean self;
      boolean hat;
      float x;
      float y;
      int index;
   }

   private static final class TabLayout {
      String server;
      String count;
      List<String> header = new ArrayList<>();
      List<String> footer = new ArrayList<>();
      List<TabEntry> entries = new ArrayList<>();
      int hidden;
      float colW;
      /** 右侧分数槽 / 延迟槽的宽度（数值 + 单位），整列对齐。 */
      float scoreSlot;
      float pingSlot;
      String scoreUnit = "";
      float gridTop;
      float gridH;
   }

   private Content tabCache;
   private long tabBuilt;

   /** 名字与开关列表的模块名同款字体。 */
   private FontRenderer tabName() {
      return this.chipFont();
   }

   private FontRenderer tabValue() {
      return this.pillValue();
   }

   private FontRenderer tabUnit() {
      return this.pillUnit();
   }

   /** 按宽度截断带 § 颜色的文本，不在颜色码中间截断。 */
   private static String fit(FontRenderer font, String text, float maxW) {
      if (font.getStringWidth(text) <= maxW) {
         return text;
      }

      String ellipsis = "…";
      float budget = maxW - font.getStringWidth(ellipsis);
      StringBuilder out = new StringBuilder();
      for (int i = 0; i < text.length(); i++) {
         char ch = text.charAt(i);
         if (ch == '§' && i + 1 < text.length()) {
            out.append(ch).append(text.charAt(++i));
            continue;
         }

         if (font.getStringWidth(out.toString() + ch) > budget) {
            break;
         }

         out.append(ch);
      }

      return out + ellipsis;
   }

   private static List<String> textLines(Component component) {
      List<String> lines = new ArrayList<>();
      if (component == null) {
         return lines;
      }

      // 服务器头尾文字去掉颜色当作灰色副标题（彩色大标题和岛的单色风格冲突），最多 2 行
      for (String line : component.getString().split("\n")) {
         String plain = ChatFormatting.stripFormatting(line);
         if (plain != null && !plain.trim().isEmpty() && lines.size() < TAB_MAX_TEXT_LINES) {
            lines.add(plain.trim());
         }
      }

      return lines;
   }

   /** 已预热过的玩家（按 PlayerInfo 实例；换服/重进后是新实例，自然重新预热）。 */
   private final Set<PlayerInfo> tabWarmed = Collections.newSetFromMap(new java.util.WeakHashMap<>());
   private static final int TAB_WARM_PER_FRAME = 2;

   /**
    * 人多的服务器第一次按 Tab 会卡一下：所有玩家的皮肤在同一帧第一次被请求（getLocationSkin），
    * 下载/读缓存的回调全部挤在同一个 tick 里同步解码 PNG + 上传贴图；名字里没见过的字符（Rank 符号、中文）
    * 也要在那一帧现场光栅化整页字形。没按 Tab 时每帧预热两个玩家，把这些开销摊到平时。
    */
   private void prewarmTab() {
      if (mc.getConnection() == null) {
         return;
      }

      PlayerTabOverlay overlay = mc.gui.hud.getTabList();
      FontRenderer name = this.tabName();
      int budget = TAB_WARM_PER_FRAME;
      for (PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
         if (budget <= 0) {
            break;
         }

         if (this.tabWarmed.add(info)) {
            info.getSkin().body().texturePath();
            name.preload(overlay.getNameForDisplay(info).getString());
            budget--;
         }
      }
   }

   /** 每 50ms 重建一次（每帧会被调用 2~3 次，玩家多时排序和测宽不便宜）。 */
   private Content tabContent() {
      long now = System.currentTimeMillis();
      if (this.tabCache != null && now - this.tabBuilt < TAB_REBUILD_MS) {
         return this.tabCache;
      }

      this.tabBuilt = now;
      this.tabCache = this.buildTab();
      return this.tabCache;
   }

   private Content buildTab() {
      TabLayout tab = new TabLayout();
      Interface setting = Client.INSTANCE.getModuleManager().getModule(Interface.class);
      FontRenderer name = this.tabName();
      FontRenderer value = this.tabValue();
      FontRenderer unit = this.tabUnit();
      PlayerTabOverlay overlay = mc.gui.hud.getTabList();
      Scoreboard scoreboard = mc.level.getScoreboard();
      Objective objective = scoreboard.getDisplayObjective(net.minecraft.world.scores.DisplaySlot.LIST);
      boolean hearts = objective != null && objective.getRenderType() == net.minecraft.world.scores.criteria.ObjectiveCriteria.RenderType.HEARTS;
      // 分数单位：血量计分板显示 "HP"，其他计分板只显示数值
      tab.scoreUnit = hearts ? "HP" : "";
      List<PlayerInfo> players = overlay.getPlayerInfos();
      ServerData server = mc.getCurrentServer();
      tab.server = mc.hasSingleplayerServer() || server == null ? "Singleplayer" : server.ip;
      tab.count = String.valueOf(players.size());
      tab.header = textLines(overlay.header);
      tab.footer = textLines(overlay.footer);

      // 行列：每列最多 20 行、最多 4 列（与原版 80 人上限一致），并且不超过屏幕高度能放下的行数
      float textH = (tab.header.size() + tab.footer.size()) * TAB_SUB_H + (tab.footer.isEmpty() ? 0.0F : 4.0F);
      int fitRows = (int)((this.sr.getScaledHeight() - 40.0F - TAB_TOP * 2.0F - TAB_TITLE_H - textH - TAB_ROW_H) / TAB_ROW_H);
      int maxRows = Math.max(4, Math.min(TAB_MAX_ROWS, fitRows));
      int capacity = maxRows * TAB_MAX_COLS;
      int shown = Math.min(players.size(), capacity);
      tab.hidden = players.size() - shown;
      int cols = Math.max(1, (shown + maxRows - 1) / maxRows);
      int rows = Math.max(1, (shown + cols - 1) / cols);

      float maxName = 0.0F;
      float maxScore = 0.0F;
      float maxPing = 0.0F;
      boolean colors = hud().tabColors.get();
      for (int i = 0; i < shown; i++) {
         PlayerInfo info = players.get(i);
         TabEntry e = new TabEntry();
         e.info = info;
         e.index = i;
         String display = wtf.moonlight.util.render.RenderUtil.legacyText(overlay.getNameForDisplay(info));
         // 默认去掉队伍/Rank 颜色，名字统一白色；需要分辨队伍时可在 Interface 里打开 Tab Name Colors
         e.name = colors ? display : ChatFormatting.stripFormatting(display);
         e.spectator = info.getGameMode() == net.minecraft.world.level.GameType.SPECTATOR;
         e.self = info.getProfile().id() != null && info.getProfile().id().equals(mc.player.getUUID());
         int ping = info.getLatency();
         e.ping = ping < 0 ? "--" : String.valueOf(ping);
         e.badPing = ping >= TAB_BAD_PING;
         Player entity = mc.level.getPlayerByUUID(info.getProfile().id());
         e.hat = entity == null || entity.isModelPartShown(net.minecraft.world.entity.player.PlayerModelPart.HAT);
         if (objective != null && !e.spectator) {
            net.minecraft.world.scores.ReadOnlyScoreInfo scoreInfo = scoreboard.getPlayerScoreInfo(net.minecraft.world.scores.ScoreHolder.fromGameProfile(info.getProfile()), objective);
            int points = scoreInfo == null ? 0 : scoreInfo.value();
            e.score = hearts ? (points % 2 == 0 ? String.valueOf(points / 2) : (points / 2) + ".5") : String.valueOf(points);
            maxScore = Math.max(maxScore, stableWidth(value, e.score));
         }

         maxPing = Math.max(maxPing, stableWidth(value, e.ping));
         maxName = Math.max(maxName, name.getStringWidth(e.name));
         tab.entries.add(e);
      }

      // 右侧两个槽：[分数 单位] [延迟 ms]，宽度按整列最大值对齐，数字跳动时不会左右挪
      float unitGap = 2.0F;
      tab.scoreSlot = maxScore > 0.0F ? maxScore + (tab.scoreUnit.isEmpty() ? 0.0F : unitGap + unit.getStringWidth(tab.scoreUnit)) : 0.0F;
      tab.pingSlot = maxPing + unitGap + unit.getStringWidth("ms");
      // 列宽：头像 + 名字 + 分数槽 + 延迟槽；整体不超过屏幕，放不下时截断名字
      float fixed = TAB_AVATAR + 6.0F + 14.0F + (tab.scoreSlot > 0.0F ? tab.scoreSlot + 10.0F : 0.0F) + tab.pingSlot;
      float maxGrid = this.sr.getScaledWidth() - 40.0F - TAB_SIDE * 2.0F;
      float nameW = Math.min(maxName, Math.max(40.0F, (maxGrid - TAB_COL_GAP * (cols - 1)) / cols - fixed));
      tab.colW = fixed + nameW;
      for (TabEntry e : tab.entries) {
         e.name = fit(name, e.name, nameW);
      }

      float gridW = tab.colW * cols + TAB_COL_GAP * (cols - 1);
      float y = TAB_TOP + TAB_TITLE_H + tab.header.size() * TAB_SUB_H + 3.0F;
      tab.gridTop = y;
      // 竖排填充（与原版一致：先填满第一列再换列）
      for (TabEntry e : tab.entries) {
         int col = e.index / rows;
         int row = e.index % rows;
         e.x = TAB_SIDE + col * (tab.colW + TAB_COL_GAP);
         e.y = y + row * TAB_ROW_H;
      }

      tab.gridH = rows * TAB_ROW_H;
      y += tab.gridH;
      if (tab.hidden > 0) {
         y += TAB_ROW_H;
      }

      if (!tab.footer.isEmpty()) {
         y += 4.0F + tab.footer.size() * TAB_SUB_H;
      }

      float textW = 0.0F;
      for (String s : tab.header) {
         textW = Math.max(textW, unit.getStringWidth(s));
      }

      for (String s : tab.footer) {
         textW = Math.max(textW, unit.getStringWidth(s));
      }

      float titleW = name.getStringWidth(tab.server) + 24.0F + value.getStringWidth(tab.count) + unitGap + unit.getStringWidth("online");
      Content c = new Content();
      c.kind = Kind.TAB;
      c.tab = tab;
      c.title = tab.server;
      c.description = tab.count + " online";
      c.width = Math.min(this.sr.getScaledWidth() - 20.0F, Math.max(190.0F, TAB_SIDE * 2.0F + Math.max(gridW, Math.max(titleW, Math.min(textW, maxGrid)))));
      c.height = y + TAB_TOP;
      return c;
   }

   private void drawTab(Content c, float left, float top, float alpha) {
      TabLayout tab = c.tab;
      FontRenderer name = this.tabName();
      FontRenderer value = this.tabValue();
      FontRenderer unit = this.tabUnit();
      float w = Math.min(c.width, this.sr.getScaledWidth() - 20.0F);
      float right = left + w - TAB_SIDE;
      float maxText = w - TAB_SIDE * 2.0F;
      long since = System.currentTimeMillis() - this.currentSince;

      // 标题行：服务器（与模块名同款） ········ 12 online（与 "5.21 BPS" 同款：粗体白数值 + 灰单位）
      float titleTop = top + TAB_TOP;
      if (alpha > 0.1F) {
         float ty = textY(name, titleTop, TAB_TITLE_H);
         float onlineW = unit.getStringWidth("online");
         float countW = value.getStringWidth(tab.count);
         name.drawString(fit(name, tab.server, maxText - onlineW - countW - 24.0F), left + TAB_SIDE, ty, argb(Color.WHITE, alpha));
         unit.drawString("online", right - onlineW, ty + 0.5F, argb(SUBTLE, alpha));
         value.drawString(tab.count, right - onlineW - 2.0F - countW, ty, argb(Color.WHITE, alpha));
      }

      // 服务器头部文字：灰色副标题，左对齐在标题下方
      float y = titleTop + TAB_TITLE_H;
      for (String line : tab.header) {
         this.drawSubtitle(unit, fit(unit, line, maxText), left + TAB_SIDE, y, alpha);
         y += TAB_SUB_H;
      }

      // 只有展开时行依次淡入；松开 Tab 收起时（作为旧内容）整体淡出
      boolean stagger = c == this.current;
      List<TabEntry> avatars = new ArrayList<>();
      List<Float> avatarAlpha = new ArrayList<>();
      for (TabEntry e : tab.entries) {
         // 行依次淡入，像列表从岛里"倒"出来
         float delay = Math.min(TAB_STAGGER_CAP_MS, e.index * TAB_STAGGER_MS);
         float rowA = stagger ? alpha * easeOut(Math.max(0.0F, Math.min(1.0F, (since - delay) / TAB_ROW_FADE_MS))) : alpha;
         if (rowA <= 0.02F) {
            continue;
         }

         float x = left + e.x;
         float ry = top + e.y;
         float colRight = x + tab.colW;
         if (e.self) {
            // 自己那一行：和开关行同样的胶囊形状，淡淡的白
            RoundedUtil.drawRound(x - 4.0F, ry, tab.colW + 8.0F, TAB_ROW_H, TAB_ROW_H / 2.0F, ColorUtil.applyOpacity(Color.WHITE, rowA * 0.08F));
         }

         avatars.add(e);
         avatarAlpha.add(rowA * (e.spectator ? 0.5F : 1.0F));
         if (rowA > 0.1F) {
            float textY = textY(name, ry, TAB_ROW_H);
            // 旁观者变暗（原版是灰色斜体）
            name.drawString(e.name, x + TAB_AVATAR + 6.0F, textY, argb(e.spectator ? SUBTLE : Color.WHITE, rowA));
            // 延迟：粗体数值 + 灰色 ms，过高时数值变成 iOS 红
            float msW = unit.getStringWidth("ms");
            unit.drawString("ms", colRight - msW, textY + 0.5F, argb(SUBTLE, rowA));
            value.drawString(e.ping, colRight - msW - 2.0F - value.getStringWidth(e.ping), textY, argb(e.badPing ? IOS_RED : Color.WHITE, rowA));
            if (e.score != null) {
               float scoreRight = colRight - tab.pingSlot - 10.0F;
               float unitW = tab.scoreUnit.isEmpty() ? 0.0F : unit.getStringWidth(tab.scoreUnit);
               if (unitW > 0.0F) {
                  unit.drawString(tab.scoreUnit, scoreRight - unitW, textY + 0.5F, argb(SUBTLE, rowA));
               }

               value.drawString(e.score, scoreRight - unitW - (unitW > 0.0F ? 2.0F : 0.0F) - value.getStringWidth(e.score), textY, argb(Color.WHITE, rowA));
            }
         }
      }

      this.drawAvatars(avatars, avatarAlpha, left, top);
      y = top + tab.gridTop + tab.gridH;
      if (tab.hidden > 0) {
         this.drawSubtitle(unit, "+" + tab.hidden + " more", left + TAB_SIDE, textY(unit, y, TAB_ROW_H), alpha);
         y += TAB_ROW_H;
      }

      if (!tab.footer.isEmpty()) {
         y += 4.0F;
         for (String line : tab.footer) {
            this.drawSubtitle(unit, fit(unit, line, maxText), left + TAB_SIDE, y, alpha);
            y += TAB_SUB_H;
         }
      }
   }

   private void drawSubtitle(FontRenderer font, String text, float x, float y, float alpha) {
      if (alpha > 0.1F) {
         font.drawString(text, x, y, argb(SUBTLE, alpha));
      }
   }

   /**
    * 圆形头像（脸 + 帽子层，与原版 Tab 取同样的贴图区域）。
    * 先把所有头像的圆写进模板缓冲，再一次性按模板画头像，避免每个头像都清一次模板。
    */
   private void drawAvatars(List<TabEntry> entries, List<Float> alphas, float left, float top) {
      if (entries.isEmpty()) {
         return;
      }

      StencilUtil.initStencilToWrite();
      for (TabEntry e : entries) {
         float ax = left + e.x;
         float ay = top + e.y + (TAB_ROW_H - TAB_AVATAR) / 2.0F;
         RoundedUtil.drawRound(ax, ay, TAB_AVATAR, TAB_AVATAR, TAB_AVATAR / 2.0F, Color.WHITE);
      }

      StencilUtil.readStencilBuffer(1);
      GlStateManager.enableTexture2D();
      GlStateManager.enableBlend();
      OpenGlHelper.glBlendFunc(770, 771, 1, 0);
      for (int i = 0; i < entries.size(); i++) {
         TabEntry e = entries.get(i);
         float a = alphas.get(i);
         if (a <= 0.05F) {
            continue;
         }

         float ax = left + e.x;
         float ay = top + e.y + (TAB_ROW_H - TAB_AVATAR) / 2.0F;
         GlStateManager.color(1.0F, 1.0F, 1.0F, a);
         RenderUtil.bindTexture(e.info.getSkin().body().texturePath());
         Gui.drawScaledCustomSizeModalRect(ax, ay, 8.0F, 8.0F, 8, 8, TAB_AVATAR, TAB_AVATAR, 64.0F, 64.0F);
         if (e.hat) {
            Gui.drawScaledCustomSizeModalRect(ax, ay, 40.0F, 8.0F, 8, 8, TAB_AVATAR, TAB_AVATAR, 64.0F, 64.0F);
         }
      }

      StencilUtil.uninitStencilBuffer();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   // ---------------------------------------------------------------- 内容

   private enum Kind {
      IDLE,
      SCAFFOLD,
      NOTIFICATION,
      TOGGLES,
      TAB,
      SEARCH,
      LABEL,
      PANEL,
      MUSIC;
   }

   /** 开关列表里的一行：模块名 + 状态，y 为相对岛顶部的目标位置。 */
   private static final class Chip {
      final String module;
      final boolean state;
      float y;
      String suffix = "";

      Chip(String module, boolean state) {
         this.module = module;
         this.state = state;
      }
   }

   /** 一帧要显示的内容快照；旧内容淡出时仍按快照绘制，不会跳成新数据。 */
   private static final class Content {
      Kind kind;
      Notification notification;
      String title = "";
      String description = "";
      String extra = "";
      float progress;
      boolean flag;
      float width;
      float height;
      List<Chip> chips = new ArrayList<>();
      int count;
      ItemStack stack;
      TabLayout tab;
      /** MUSIC：trackSerial（换歌即换内容，触发淡入淡出）与封面地址。 */
      long serial;
      String image = "";

      boolean sameAs(Content other) {
         // 开关行按种类认同：再开关别的模块只是往这一行里加开关，不会整块换掉
         return other != null && this.kind == other.kind && (this.kind == Kind.TOGGLES || this.kind == Kind.TAB || this.kind == Kind.SEARCH
            || (this.kind == Kind.LABEL || this.kind == Kind.PANEL) && this.title.equals(other.title)
            || this.kind == Kind.MUSIC && this.serial == other.serial && this.flag == other.flag
            || this.kind != Kind.LABEL && this.kind != Kind.PANEL && this.kind != Kind.MUSIC && this.notification == other.notification);
      }

      void refresh(Content other) {
         this.title = other.title;
         this.description = other.description;
         this.extra = other.extra;
         this.progress = other.progress;
         this.flag = other.flag;
         this.width = other.width;
         this.height = other.height;
         this.chips = other.chips;
         this.count = other.count;
         this.stack = other.stack;
         this.tab = other.tab;
         this.serial = other.serial;
         this.image = other.image;
      }

      void draw(IslandRenderer r, Interface setting, float centerX, float top, float alpha) {
         if (alpha <= 0.02F) {
            return;
         }

         float left = centerX - Math.min(this.width, r.sr.getScaledWidth() - 20.0F) / 2.0F;
         switch (this.kind) {
            case IDLE -> r.drawIdle(this, setting, left, top, alpha);
            case SCAFFOLD -> r.drawScaffold(this, setting, left, top, alpha);
            case NOTIFICATION -> r.drawNotification(this, setting, left, top, alpha);
            case TOGGLES -> r.drawToggles(this, setting, left, top, alpha);
            case TAB -> r.drawTab(this, left, top, alpha);
            case SEARCH -> r.drawSearch(this, left, top, alpha);
            case LABEL -> r.drawLabel(this, left, top, alpha);
            case MUSIC -> r.drawMusic(this, setting, left, top, alpha);
            default -> {
            }
         }
      }
   }

   private FontRenderer idleName() {
      return Fonts.interSemiBold.get(14.0F);
   }

   private FontRenderer idleInfo() {
      return Fonts.interMedium.get(14.0F);
   }

   private FontRenderer cardTitle() {
      return Fonts.interSemiBold.get(15.0F);
   }

   private FontRenderer cardBody() {
      return Fonts.interRegular.get(12.0F);
   }

   /** 数字统一按 0 的宽度测量：FPS/BPS 跳动时岛宽只在位数变化时才变，不会每帧抖动。 */
   private static float stableWidth(FontRenderer font, String text) {
      return font.getStringWidth(text.replaceAll("[0-9]", "0"));
   }

   // 紧凑态：左 logo + 客户端名，右 玩家名 + FPS，中间留出摄像头空隙
   /** FPS 槽宽：固定按 "000 FPS" 预留（数字按等宽 0 测量），只有到 4 位数时才变宽。粗体数值 + 灰色单位，与 "5.21 BPS" 同款。 */
   private float fpsSlot(String fps) {
      return Math.max(stableWidth(this.pillValue(), "000"), stableWidth(this.pillValue(), fps)) + 2.0F + this.pillUnit().getStringWidth("FPS");
   }

   private Content idleContent() {
      Content c = new Content();
      c.kind = Kind.IDLE;
      c.title = Client.getCustomClientName();
      c.description = mc.player.getName().getString();
      c.extra = String.valueOf(mc.getFps());
      // 三段式：左 logo + 客户端名，右 FPS，玩家名放在两者之间的正中（左右间距相等）
      float leading = 10.0F + 4.0F + this.idleName().getStringWidth(c.title);
      float trailing = this.fpsSlot(c.extra);
      c.width = PAD + leading + IDLE_GAP + this.idleInfo().getStringWidth(c.description) + IDLE_GAP + trailing + PAD;
      c.height = COMPACT_HEIGHT;
      return c;
   }

   private FontRenderer pillValue() {
      return Fonts.interBold.get(14.0F);
   }

   private FontRenderer pillUnit() {
      return Fonts.interMedium.get(13.0F);
   }

   /** 手持的方块；没拿方块时取快捷栏第一个可用方块（只读，不改 Scaffold 的选槽状态）。 */
   private static ItemStack blockStack() {
      ItemStack held = mc.player.getMainHandItem();
      if (held != null && ScaffoldUtil.isBlockValid(held)) {
         return held;
      }

      for (int i = 36; i < 45; i++) {
         ItemStack stack = mc.player.inventoryMenu.getSlot(i).getItem();
         if (stack != null && ScaffoldUtil.isBlockValid(stack)) {
            return stack;
         }
      }

      return null;
   }

   // 胶囊：[方块图标] 64 Blocks ············ ● 5.21 BPS   （方块数按位滚动，0 时变红；圆点 = 疾跑状态）
   private Content scaffoldContent() {
      Content c = new Content();
      c.kind = Kind.SCAFFOLD;
      c.title = "Scaffold";
      c.flag = mc.player.isSprinting();
      c.count = ScaffoldUtil.getBlockCount();
      c.stack = blockStack();
      c.extra = String.format("%.2f", this.averageBPS);
      c.description = c.count + " Blocks  " + c.extra + " BPS";
      float leftGroup = 12.0F + 5.0F + stableWidth(this.pillValue(), String.valueOf(c.count)) + 3.0F + this.pillUnit().getStringWidth("Blocks");
      float rightGroup = 4.0F + 4.0F + stableWidth(this.pillValue(), c.extra) + 2.0F + this.pillUnit().getStringWidth("BPS");
      c.width = Math.max(150.0F, SIDE + leftGroup + 24.0F + rightGroup + SIDE);
      c.height = PILL_H;
      return c;
   }

   private static final float SEARCH_W = 190.0F;

   // 搜索胶囊：[放大镜] 查询文本|           12 results   （宽度固定，输入时不抖动）
   private Content searchContent() {
      DropdownGUI gui = Client.INSTANCE.getDropdownGUI();
      Content c = new Content();
      c.kind = Kind.SEARCH;
      c.title = gui.getSearchQuery();
      c.flag = gui.isSearching();
      c.count = gui.isFiltering() ? gui.matchTotal() : -1;
      c.width = SEARCH_W;
      c.height = PILL_H;
      return c;
   }

   private void drawSearch(Content c, float left, float top, float alpha) {
      float w = Math.min(c.width, this.sr.getScaledWidth() - 20.0F);
      float cy = top + PILL_H / 2.0F;
      boolean active = c.flag || !c.title.isEmpty();
      DropdownStyle.drawMagnifier(left + SIDE + 4.0F, cy, 8.0F, ColorUtil.applyOpacity(active ? Color.WHITE : SUBTLE, alpha), this.sr.getScaleFactor());
      if (alpha <= 0.1F) {
         return;
      }

      float textX = left + SIDE + 13.0F;
      float right = left + w - SIDE - 2.0F;
      // 右侧：匹配数（粗体数字 + 灰色单位，与 Tab 列表同一写法），未输入时显示快捷键提示
      if (c.count >= 0) {
         String unit = c.count == 1 ? "result" : "results";
         float unitW = this.pillUnit().getStringWidth(unit);
         String num = String.valueOf(c.count);
         float numW = this.pillValue().getStringWidth(num);
         this.pillUnit().drawString(unit, right - unitW, textY(this.pillUnit(), top, PILL_H), argb(SUBTLE, alpha));
         this.pillValue().drawString(num, right - unitW - 3.0F - numW, textY(this.pillValue(), top, PILL_H), argb(c.count == 0 ? IOS_RED : Color.WHITE, alpha));
         right -= unitW + 3.0F + numW + 8.0F;
      } else if (!c.flag) {
         float hintW = this.pillUnit().getStringWidth("Ctrl+F");
         this.pillUnit().drawString("Ctrl+F", right - hintW, textY(this.pillUnit(), top, PILL_H), argb(SUBTLE, alpha));
         right -= hintW + 8.0F;
      }

      FontRenderer font = this.idleInfo();
      float textY = textY(font, top, PILL_H);
      if (c.title.isEmpty() && !c.flag) {
         font.drawString(fit(font, "Search modules", right - textX), textX, textY, argb(SUBTLE, alpha));
         return;
      }

      // 过长时保留末尾，光标始终可见
      String shown = c.title;
      while (!shown.isEmpty() && font.getStringWidth(shown) > right - textX - 2.0F) {
         shown = shown.substring(1);
      }

      font.drawString(shown, textX, textY, argb(Color.WHITE, alpha));
      if (c.flag && System.currentTimeMillis() / 530L % 2L == 0L) {
         float caretX = textX + font.getStringWidth(shown) + 0.5F;
         RenderUtil.drawRect(caretX, cy - 4.5F, 0.75F, 9.0F, argb(Color.WHITE, alpha));
      }
   }

   // 展开态：左侧类型色圆形图标，右侧标题/描述，底部剩余时间条
   private Content notificationContent(Notification notification) {
      Content c = new Content();
      c.kind = Kind.NOTIFICATION;
      c.notification = notification;
      c.title = notification.getTitle();
      c.description = notification.getDescription();
      c.progress = Math.min((float)notification.getTimerUtil().getTime() / notification.getTime(), 1.0F);
      float text = Math.max(this.cardTitle().getStringWidth(c.title), this.cardBody().getStringWidth(c.description));
      c.width = Math.max(136.0F, SIDE + 20.0F + 7.0F + text + SIDE + 4.0F);
      c.height = CARD_HEIGHT;
      return c;
   }

   private void drawIdle(Content c, Interface setting, float left, float top, float alpha) {
      float w = Math.min(c.width, this.sr.getScaledWidth() - 20.0F);
      float x = left + PAD;
      this.drawLogo(x, top + (COMPACT_HEIGHT - 10.0F) / 2.0F, 10, alpha);
      x += 10.0F + 4.0F;
      // 字体渲染器把 alpha≈0 当作不透明，低透明度时跳过文字
      if (alpha > 0.1F) {
         // 三段文字同字号、共用一条基线（原先玩家名小一号还额外下移 0.5，看起来没对齐）
         float textY = textY(this.idleName(), top, COMPACT_HEIGHT);
         this.idleName().drawString(c.title, x, textY, argb(Color.WHITE, alpha));
         float right = left + w - PAD;
         // FPS 在固定宽度的槽里右对齐：粗体白色数值 + 灰色单位
         float unitW = this.pillUnit().getStringWidth("FPS");
         this.pillUnit().drawString("FPS", right - unitW, textY + 0.5F, argb(SUBTLE, alpha));
         this.pillValue().drawString(c.extra, right - unitW - 2.0F - this.pillValue().getStringWidth(c.extra), textY, argb(Color.WHITE, alpha));
         float nameW = this.idleInfo().getStringWidth(c.description);
         // 以"客户端名结尾"和"FPS 槽开头"的中点居中：槽宽固定，FPS 数字怎么跳名字都不动
         float leadEnd = x + this.idleName().getStringWidth(c.title);
         float trailStart = right - this.fpsSlot(c.extra);
         this.idleInfo().drawString(c.description, (leadEnd + trailStart) / 2.0F - nameW / 2.0F, textY, argb(SUBTLE, alpha));
      }
   }

   private void drawScaffold(Content c, Interface setting, float left, float top, float alpha) {
      float w = Math.min(c.width, this.sr.getScaledWidth() - 20.0F);
      float x = left + SIDE;
      float right = left + w - SIDE;
      float iconY = top + (PILL_H - 12.0F) / 2.0F;
      if (c.count > 0 && c.stack != null) {
         drawItem(c.stack, x, iconY, 12.0F, alpha);
      } else {
         // 没有方块：红色空槽提示
         RoundedUtil.drawRound(x + 1.0F, iconY + 1.0F, 10.0F, 10.0F, 2.5F, ColorUtil.applyOpacity(IOS_RED, alpha * 0.35F));
      }

      FontRenderer value = this.pillValue();
      FontRenderer unit = this.pillUnit();
      // 所有文字共用同一条基线，避免不同字号上下错开
      float textY = textY(value, top, PILL_H);
      float cx = x + 12.0F + 5.0F;
      float slotW = this.drawRollingCount(c.count, cx, textY, c.count == 0 ? IOS_RED : Color.WHITE, alpha);
      if (alpha > 0.1F) {
         unit.drawString("Blocks", cx + slotW + 3.0F, textY + 0.5F, argb(SUBTLE, alpha));
         float bpsW = unit.getStringWidth("BPS");
         float valueW = value.getStringWidth(c.extra);
         unit.drawString("BPS", right - bpsW, textY + 0.5F, argb(SUBTLE, alpha));
         value.drawString(c.extra, right - bpsW - 2.0F - valueW, textY, argb(Color.WHITE, alpha));
         // 疾跑状态点：疾跑 = 强调色，否则暗灰
         float dotX = right - bpsW - 2.0F - valueW - 4.0F - 4.0F;
         RoundedUtil.drawRound(dotX, top + (PILL_H - 4.0F) / 2.0F, 4.0F, 4.0F, 2.0F, new Color(lerpColor(TRACK_OFF, accent(setting), this.sprintKnob.value, alpha), true));
      }
   }

   private static final float ROLL_MS = 220.0F;
   private static final float ROLL_DIST = 6.0F;

   /**
    * 方块数按位滚动（等宽数字槽）：只有变化的那一位翻动，增加时新数字从下方滚上来，减少时从上方落下。
    * 返回数字槽总宽度。
    */
   private float drawRollingCount(int count, float x, float y, Color color, float alpha) {
      if (count != this.rollTo) {
         this.rollFrom = this.rollTo < 0 ? count : this.rollTo;
         this.rollTo = count;
         this.rollStart = System.currentTimeMillis();
      }

      FontRenderer font = this.pillValue();
      float digitW = font.getStringWidth("0");
      String to = String.valueOf(this.rollTo);
      String from = String.valueOf(this.rollFrom);
      float t = Math.min(1.0F, (System.currentTimeMillis() - this.rollStart) / ROLL_MS);
      if (t >= 1.0F) {
         from = to;
      }

      int len = Math.max(to.length(), from.length());
      float e = easeOut(t);
      float dir = this.rollTo >= this.rollFrom ? 1.0F : -1.0F;
      for (int i = 0; i < len; i++) {
         // 右对齐逐位比较
         char ct = i - (len - to.length()) >= 0 ? to.charAt(i - (len - to.length())) : ' ';
         char cf = i - (len - from.length()) >= 0 ? from.charAt(i - (len - from.length())) : ' ';
         float slotX = x + i * digitW;
         if (ct == cf) {
            this.drawDigit(font, ct, slotX, digitW, y, color, alpha);
         } else {
            this.drawDigit(font, cf, slotX, digitW, y - dir * e * ROLL_DIST, color, alpha * (1.0F - e));
            this.drawDigit(font, ct, slotX, digitW, y + dir * (1.0F - e) * ROLL_DIST, color, alpha * e);
         }
      }

      return len * digitW;
   }

   private void drawDigit(FontRenderer font, char ch, float slotX, float slotW, float y, Color color, float alpha) {
      if (ch == ' ' || alpha <= 0.1F) {
         return;
      }

      String s = String.valueOf(ch);
      font.drawString(s, slotX + (slotW - font.getStringWidth(s)) / 2.0F, y, argb(color, alpha));
   }

   /** 物品图标（16px 原尺寸按 size 缩放）。物品渲染不支持半透明，淡入淡出时低透明度直接不画。 */
   private static void drawItem(ItemStack stack, float x, float y, float size, float alpha) {
      if (alpha < 0.6F) {
         return;
      }

      GlStateManager.pushMatrix();
      GlStateManager.translate(x, y, 0.0F);
      GlStateManager.scale(size / 16.0F, size / 16.0F, 1.0F);
      wtf.moonlight.util.render.engine.RenderContext.graphics().item(stack, 0, 0);
      GlStateManager.popMatrix();
      GlStateManager.enableBlend();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
   }

   // 34px 卡片（iOS 横幅通知样式，没有进度条）：标题行 6..18，描述行 18..28，图标 20px 7..27，三者共同垂直居中
   // 左右内边距与胶囊同为 SIDE；图标圆心 (19,17) 离左上圆角圆心 (15,15) 约 4.5px，半径 10 + 4.5 ≤ 15，圆不会碰到圆角
   private void drawNotification(Content c, Interface setting, float left, float top, float alpha) {
      float iconSize = 20.0F;
      float iconX = left + SIDE;
      float iconY = top + (CARD_HEIGHT - iconSize) / 2.0F;
      NotificationType type = c.notification.getNotificationType();
      // 与开关同一套单色白：浅白圆底 + 白色图标，类型靠图标形状区分
      RoundedUtil.drawRound(iconX, iconY, iconSize, iconSize, iconSize / 2.0F, ColorUtil.applyOpacity(Color.WHITE, alpha * 0.14F));
      float x = iconX + iconSize + 7.0F;
      if (alpha > 0.1F) {
         float cx = iconX + iconSize / 2.0F;
         float cy = iconY + iconSize / 2.0F;
         int glyphColor = argb(Color.WHITE, alpha);
         // 字形偏移沿用 Default 通知里按墨迹中心实测的值，按 16/20 的字号等比缩小
         if (type == NotificationType.INFO) {
            Fonts.noti.get(16.0F).drawStringNoFormat("B", cx - 1.6F, cy - 0.8F, glyphColor);
         } else if (type == NotificationType.NOTIFY) {
            Fonts.noti.get(16.0F).drawStringNoFormat("A", cx - 1.6F, cy - 0.8F, glyphColor);
         } else if (type == NotificationType.WARNING) {
            Fonts.Icon.get(16.0F).drawStringNoFormat("q", cx - 3.2F, cy - 1.6F, glyphColor);
         } else {
            Fonts.Icon.get(16.0F).drawStringNoFormat("X", cx - 3.2F, cy - 1.6F, glyphColor);
         }

         this.cardTitle().drawString(c.title, x, textY(this.cardTitle(), top + 6.0F, 12.0F), argb(Color.WHITE, alpha));
         // 描述保留 § 颜色（如 "enabled" 的绿色），底色用次级灰
         this.cardBody().drawString(c.description, x, textY(this.cardBody(), top + 18.0F, 10.0F), argb(new Color(200, 200, 200), alpha));
      }
   }

   // ---------------------------------------------------------------- 弹簧

   /**
    * 帧率无关的阻尼弹簧（半隐式欧拉，按 4ms 子步积分），参数与 SwiftUI 的 spring(response:dampingFraction:) 同义：
    * k=(2π/response)²，c=2ζ√k。关闭回弹时 ζ=1（临界阻尼，无过冲）。
    * 回弹幅度封顶（maxOvershoot，像素）：欠阻尼弹簧的过冲比例只由 ζ 决定 f=exp(-ζπ/√(1-ζ²))，
    * 所以位移越大过冲越大。目标变化时按位移反解出让过冲 ≤ maxOvershoot 的 ζ，取 max(基础 ζ, 它)：
    * 小切换保持基础弹性，大幅展开自动收紧。实测（144fps）：Scaffold 宽 +45 过冲 3.5px，Tab 展开宽 +170 / 高 +228 过冲 4.2 / 2.3px。
    */
   private static final class Spring {
      private final float stiffness;
      private final float zeta;
      private final float maxOvershoot;
      /** 当前这段运动使用的 ζ（目标变化时重算）。 */
      private float activeZeta;
      private float lastTarget = Float.NaN;
      float value;
      float velocity;
      boolean initialized;

      Spring(float response, float zeta) {
         this(response, zeta, Float.MAX_VALUE);
      }

      Spring(float response, float zeta, float maxOvershoot) {
         this.stiffness = (float)Math.pow(2.0 * Math.PI / response, 2.0);
         this.zeta = zeta;
         this.maxOvershoot = maxOvershoot;
         this.activeZeta = zeta;
      }

      private void retarget(float target) {
         float distance = Math.abs(target - this.value);
         float zeta = this.zeta;
         if (this.maxOvershoot < Float.MAX_VALUE && distance > 0.01F && zeta < 1.0F) {
            double base = Math.exp(-zeta * Math.PI / Math.sqrt(1.0 - zeta * zeta));
            double wanted = this.maxOvershoot / distance;
            if (wanted < base) {
               double l = Math.log(wanted);
               zeta = (float)Math.max(zeta, Math.min(1.0, -l / Math.sqrt(Math.PI * Math.PI + l * l)));
            }
         }

         this.activeZeta = zeta;
         this.lastTarget = target;
      }

      void reset(float v) {
         this.value = v;
         this.velocity = 0.0F;
         this.initialized = true;
         this.lastTarget = Float.NaN;
      }

      /** 给一个初速度；用基础 ζ（不沿用上一段大位移收紧后的 ζ），保证"呼吸"的弹性一致。 */
      void kick(float v) {
         this.velocity += v;
         this.activeZeta = this.zeta;
      }

      void step(float target, float dt, boolean bounce) {
         if (!this.initialized) {
            this.reset(target);
            this.lastTarget = target;
            return;
         }

         // 目标明显变化才重算 ζ（FPS 跳一位这种 1~2px 的抖动不重算，保持当前运动连贯）
         if (Float.isNaN(this.lastTarget) || Math.abs(target - this.lastTarget) > 2.0F) {
            this.retarget(target);
         }

         float damping = 2.0F * (bounce ? this.activeZeta : 1.0F) * (float)Math.sqrt(this.stiffness);
         while (dt > 0.0F) {
            float h = Math.min(dt, 0.004F);
            this.velocity += (-this.stiffness * (this.value - target) - damping * this.velocity) * h;
            this.value += this.velocity * h;
            dt -= h;
         }

         if (Math.abs(this.value - target) < 0.05F && Math.abs(this.velocity) < 0.5F) {
            this.value = target;
            this.velocity = 0.0F;
         }
      }
   }

   // ---------------------------------------------------------------- 旧版 API

   public Identifier getLogo() {
      return this.logo;
   }

   public float getX() {
      return this.x;
   }

   public float getY() {
      return this.y;
   }

   public float getWidth() {
      return this.width;
   }

   public float getHeight() {
      return this.height;
   }

   public double getAverageBPS() {
      return this.averageBPS;
   }

   public ScaledResolution getSr() {
      return this.sr;
   }

   public String getTitle() {
      return this.title;
   }

   public String getDescription() {
      return this.description;
   }
}
