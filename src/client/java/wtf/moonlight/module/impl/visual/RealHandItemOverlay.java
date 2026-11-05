package wtf.moonlight.module.impl.visual;

import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.item.ItemStack;
import wtf.moonlight.util.render.ScaledResolution;

import com.cubk.EventTarget;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.RenderHelper;
import wtf.moonlight.util.input.Mouse;
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.render.ChatGUIEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.combat.NewArmorBreaker;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.MouseUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.StencilUtil;
import wtf.moonlight.util.render.animations.advanced.Direction;
import wtf.moonlight.util.render.animations.advanced.impl.DecelerateAnimation;

/**
 * 真实手持物品 HUD（Visuals 分类下的独立可开关模块）。
 *
 * <p>当 spoof/silent 机制使“视觉手持物品”和“真实手持物品”不一致时（例如 Scaffold 的 Switch Block = Spoof、
 * AutoProjectile/AutoRod 的静默切换、AutoTool 的静默换工具、ArmorBreaker Spoof 模式的换武器等），
 * 在屏幕上显示一个无边框、半透明的圆角底，中间绘制玩家当前“真实”持有的物品。
 * ArmorBreaker 来源（持续视觉覆盖）下 ripple 只在真实手持切换时播放，右键/C08 不触发；其余来源照旧。</p>
 *
 * <p><b>本项目中“真实/视觉”的定义（重要，命名与直觉相反）：</b></p>
 * <ul>
 *   <li>spoof 由 {@link SpoofSlotComponent} 统一实现：{@code startSpoofing(slot)} 会先把当前
 *       {@code inventory.currentItem} 存到 {@code prevSlot}，再把 {@code currentItem} 切换为 {@code slot}。</li>
 *   <li>因此 spoof 期间：{@code mc.player.getMainHandItem()} 返回的是被切换到的物品（真正参与交互、发往服务端的物品，
 *       本模块视为“真实手持物品”）；而第一人称手部渲染被 {@code ItemRenderer#updateEquippedItem} 用
 *       {@link SpoofSlotComponent#getSpoofedStack()} 冻结为切换前物品（本模块视为“视觉手持物品”）。</li>
 * </ul>
 *
 * <p><b>位置：</b>位置按屏幕归一化坐标存储（{@link #posX}/{@link #posY}，即背景中心点占屏幕宽高的比例，
 * 这两个值不在设置界面显示）。与 TargetHUD / PlayerList 等 HUD 元素一致：<b>打开聊天栏（ChatScreen）时可直接用鼠标拖拽本元素</b>，
 * 悬停会显示高亮描边。</p>
 *
 * <p><b>动画：</b>显示/隐藏用 ripple 式遮罩揭示背景：显示时圆角方块遮罩从中心放大展开、
 * 隐藏时向中心收回，同时背景透明度随进度渐变，运动铺满整个动画时长。物品大小固定、
 * 不随动画缩放，显示与隐藏是同一套处理：物品（含数量/耐久）始终完整绘制、只被遮罩裁剪，
 * 显示时随遮罩展开从中心揭开，隐藏时随遮罩收回从四周盖住。
 * 显示条件消失后会先<b>驻留 400ms</b>再开始关闭动画（Scaffold 的 spoof 是逐 tick 脉冲的，没有驻留的话
 * 关闭动画每次刚起播就被下一次显示打断，面板也只会闪一帧）。方向翻转从当前进度直接反向，
 * 时长按剩余距离等比缩短，中途打断不会拖慢。模糊/阴影 pass 按自己的时间点重新取进度，与面板同帧对齐。
 * 全部基于系统时间，帧率无关。</p>
 *
 * <p><b>外观管制（与 PotionHUD / ArmorHUD 等 Widget 一致）：</b>本模块只保留 Size（物品图标大小）与
 * Radius（圆角）两个尺寸设置——面板底色取自 Interface 的全局 Background Color / Background Alpha，
 * ripple 用 Interface 主题色；背景模糊与边缘阴影都由 PostProcessing 模块提供（Blur/Shadow 的开关与强度由它控制）。
 * 面板自身只有一层半透明底色，外扩宽度与动画时长均为固定值。</p>
 */
@ModuleInfo(
   name = "RealHandItemOverlay",
   category = Categor.Display
)
public class RealHandItemOverlay extends Module {

   // ==================== 位置 ====================

   /** 背景中心点的归一化 X（0 = 屏幕最左，1 = 屏幕最右）。不在设置界面显示，通过聊天栏拖拽修改。 */
   private final SliderValue posX = new SliderValue("X", 0.5F, 0.0F, 1.0F, 0.001F, this, () -> false);

   /** 背景中心点的归一化 Y（0 = 屏幕最上，1 = 屏幕最下）。不在设置界面显示，通过聊天栏拖拽修改。 */
   private final SliderValue posY = new SliderValue("Y", 0.9F, 0.0F, 1.0F, 0.001F, this, () -> false);

   // ==================== 外观设置（仅尺寸/圆角；颜色、模糊、阴影统一由 Interface / PostProcessing 管制） ====================

   /** 物品图标边长（图标按 1.8.9 原生 16px 等比缩放）。 */
   private final SliderValue size = new SliderValue("Size", 22.0F, 16.0F, 64.0F, 1.0F, this);

   /** 圆角半径。 */
   private final SliderValue radius = new SliderValue("Radius", 7.0F, 0.0F, 20.0F, 1.0F, this);

   /** 显示数量与耐久条（与快捷栏一致的原版样式），方便确认真实手持的是哪一组/哪一把。 */
   private final BoolValue itemInfo = new BoolValue("Item Info", true, this);

   /** 背景向物品区域外扩展一圈的像素数（固定值，不开放设置）。 */
   private static final float PANEL_SPREAD = 5.0F;

   // ==================== 动画常量 ====================

   /** 显示动画时长（毫秒）。显示时圆形遮罩从中心展开（EaseOutCubic，起步快、收尾缓）。 */
   private static final float FADE_IN_MS = 350.0F;

   /** 隐藏动画时长（毫秒）。显示条件消失后会先驻留 400ms，然后遮罩向中心收回并淡出（EaseOutCubic）。 */
   private static final float FADE_OUT_MS = 300.0F;

   /** 使用物品时 ripple 的持续时长（毫秒）。与 ChestStealer 的 CLICK_EFFECT_DURATION 完全一致。 */
   private static final float RIPPLE_DURATION_MS = 420.0F;

   /** 使用 ripple 最小间隔（毫秒）：略小于 ripple 时长，连续使用时同一时刻最多两层波纹在面板上。 */
   private static final long USE_RIPPLE_INTERVAL_MS = 320L;

   /** 使用 ripple 的强度（切换 ripple 为 1）：使用是高频事件，压低一些减少视觉干扰。 */
   private static final float USE_RIPPLE_STRENGTH = 0.6F;

   // ==================== 动画状态 ====================

   /**
    * 显示进度（0 = 完全隐藏，1 = 完全显示）。渲染时作为中心遮罩（圆角方块）的放大比例：
    * 显示时遮罩从中心展开、逐渐长成面板形状，隐藏时收回到中心。单区间插值，方向翻转直接从当前值反向，天然连续。
    */
   private float animValue;
   private float animStart;
   private float animDest;
   private long animStartTime;
   /** 本段插值的实际时长：完整时长 × 需要走的距离，中途反向时不会用满时长慢慢爬回去。 */
   private float animDuration;

   /** 显示条件最后一次满足的时间戳（毫秒）。显示驻留用，见 {@link #LINGER_MS}。 */
   private long lastShowTime;

   /** 显示驻留时长（毫秒）：显示条件消失后再保持这么久才开始关闭动画，保证关闭动画总能完整播放。 */
   private static final long LINGER_MS = 400L;

   /** 本帧计算出的背景位置 / 尺寸 / 圆角 / 中心点（供阴影 pass 复用）。 */
   private float lastPanelX;
   private float lastPanelY;
   private float lastPanelSize;
   private float lastPanelRadius;
   private float lastCenterX;
   private float lastCenterY;

   private final List<Ripple> ripples = new ArrayList<>();
   private ItemStack lastRealItem;

   /** 最近一次用于显示的物品，用于隐藏动画期间（真实物品已变空/一致）仍能平滑绘制。 */
   private ItemStack lastRenderStack;

   // 使用物品上升沿检测（触发 Material ripple）
   private boolean lastUseKey;
   private boolean lastUsingItem;

   // 聊天栏拖拽（与 Widget 的交互方式一致）
   private final DecelerateAnimation hoverAnimation = new DecelerateAnimation(250, 1.0, Direction.BACKWARDS);
   private boolean dragging;
   private int dragMouseX;
   private int dragMouseY;

   /** ripple 数据（随过期回收复用）。 */
   private static final class Ripple {
      long start;
      float strength;
      /** 只有真实手持切换的 ripple 才用扫入遮罩揭示图标；使用 ripple 不遮图标，避免连续右键时图标一直被裁成小圆。 */
      boolean revealIcon;

      void reset(long start, float strength, boolean revealIcon) {
         this.start = start;
         this.strength = strength;
         this.revealIcon = revealIcon;
      }
   }

   /** 预览/定位状态：原先是打开聊天栏，现在是 ClickGUI 的 HUD 编辑器（聊天栏不再显示预览，也不再能拖动）。 */
   private static boolean isChatOpen() {
      return wtf.moonlight.gui.click.dropdown.HudEditor.isEditing();
   }

   /** HUD 编辑器：当前面板的左上角与边长（ScaledResolution 坐标）。 */
   public float[] editorBounds() {
      ScaledResolution sr = new ScaledResolution(mc);
      float panelSize = this.panelSize();
      return new float[]{
         this.posX.getValue() * sr.getScaledWidth() - panelSize / 2.0F, this.posY.getValue() * sr.getScaledHeight() - panelSize / 2.0F, panelSize
      };
   }

   /** HUD 编辑器：把面板左上角移到 (left, top)。 */
   public void editorMoveTo(float left, float top) {
      ScaledResolution sr = new ScaledResolution(mc);
      float panelSize = this.panelSize();
      float halfW = panelSize / 2.0F / sr.getScaledWidth();
      float halfH = panelSize / 2.0F / sr.getScaledHeight();
      this.posX.setValue(clamp((left + panelSize / 2.0F) / sr.getScaledWidth(), halfW, 1.0F - halfW));
      this.posY.setValue(clamp((top + panelSize / 2.0F) / sr.getScaledHeight(), halfH, 1.0F - halfH));
   }

   // ==================== 生命周期 ====================

   @Override
   public void onEnable() {
      this.resetState();
   }

   @Override
   public void onDisable() {
      this.resetState();
   }

   // ==================== 事件入口 ====================

   /**
    * 后处理阶段：PostProcessing 在 GuiIngame.renderGameOverlay 末尾触发，先于 {@link Render2DEvent}。
    * 两个 pass 都把面板形状写进对应缓冲，效果完全由 PostProcessing 的设置控制：
    * BLUR pass——KawaseBlur 按形状模糊面板背后的游戏画面（总开关/半径/压缩 = PostProcessing 的
    * Blur / Blur Radius / Blur Compression），配合半透明底色就是毛玻璃，面板透明度感由此控制；
    * SHADOW pass——KawaseBloom 泛光成边缘阴影（总开关/半径/偏移 = PostProcessing 的 Shadow 设置）。
    * 面板较小，阴影 alpha 压低一些，避免辉光晕开比面板本身还大。展开/收回动画期间形状跟随当前遮罩。
    */
   @EventTarget
   public void onShader2D(Shader2DEvent event) {
      if (this.lastPanelSize <= 0.0F) {
         return;
      }

      // 本 pass 先于 Render2D 执行：按当前时间重新求进度，而不是沿用上一帧的遮罩，
      // 否则展开最快的阶段模糊/阴影会比面板小一圈（约 4px/帧）
      float progress = this.progressAt(System.currentTimeMillis());
      if (progress <= 0.01F) {
         return;
      }
      float clipSize = clipSize(progress, this.lastPanelSize);
      float clipCorner = clipCorner(progress, clipSize, this.lastPanelRadius);
      float scale = panelScale(progress);
      GlStateManager.pushMatrix();
      GlStateManager.translate(this.lastCenterX, this.lastCenterY, 0.0F);
      GlStateManager.scale(scale, scale, 1.0F);
      GlStateManager.translate(-this.lastCenterX, -this.lastCenterY, 0.0F);
      try {
         this.drawShaderShape(event, progress, clipSize, clipCorner);
      } finally {
         GlStateManager.popMatrix();
      }
   }

   private void drawShaderShape(Shader2DEvent event, float progress, float clipSize, float clipCorner) {
      if (event.getShaderType() == Shader2DEvent.ShaderType.BLUR) {
         // KawaseBlur 是模板测试，只认形状不认颜色，画白色即可
         if (clipSize > 0.0F) {
            float half = clipSize / 2.0F;
            RoundedUtil.drawRound(
               this.lastCenterX - half, this.lastCenterY - half, clipSize, clipSize,
               clipCorner, false, Color.WHITE
            );
         } else {
            RoundedUtil.drawRound(
               this.lastPanelX, this.lastPanelY, this.lastPanelSize, this.lastPanelSize, this.lastPanelRadius, false, Color.WHITE
            );
         }
      } else if (event.getShaderType() == Shader2DEvent.ShaderType.SHADOW) {
         // 阴影仍由 PostProcessing 统一管制（Shadow 开关 / Radius / Offset）。与 Armor HUD / MobEffects HUD 等
         // Widget 一致：形状用满 alpha 写入，强度完全交给后处理。此前用 0.55 × 背景 alpha 写入，而 drawRound
         // 以 SRC_ALPHA 混合，缓冲 alpha 会变成约 alpha²（0.55×0.39≈0.21 → ≈0.05），shadow shader 取到的
         // alpha 太小，最终表现为“没有阴影”。这里只随显示进度渐变，保证展开/收回时同步淡入淡出。
         Color bg = this.backgroundColor();
         Color color = new Color(bg.getRed(), bg.getGreen(), bg.getBlue(), clampAlpha(255.0F * progress));
         if (clipSize > 0.0F) {
            float half = clipSize / 2.0F;
            RoundedUtil.drawRound(
               this.lastCenterX - half, this.lastCenterY - half, clipSize, clipSize,
               clipCorner, false, color
            );
         } else {
            RoundedUtil.drawRound(
               this.lastPanelX, this.lastPanelY, this.lastPanelSize, this.lastPanelSize, this.lastPanelRadius, false, color
            );
         }
      }
   }

   /** 2D 渲染阶段：热键栏之后触发。 */
   @EventTarget
   public void onRender2D(Render2DEvent event) {
      long now = System.currentTimeMillis();

      if (!this.canRender()) {
         this.resetState();
         return;
      }

      boolean chat = isChatOpen();
      // ArmorBreaker 的持续视觉覆盖（visualOverride）也算 spoof：覆盖期间揭示真实手持
      boolean spoofing = SpoofSlotComponent.isSpoofing() || SpoofSlotComponent.hasVisualOverride();
      // ArmorBreaker × KillAura 联动：ArmorBreaker 开着且 KillAura 已锁定目标（开打中/即将开打）时
      // 面板常显（显示真实手持），不再要求真实 ≠ 视觉
      boolean killAuraLinked = this.isEnabled(NewArmorBreaker.class)
         && this.isEnabled(KillAura.class)
         && this.getModule(KillAura.class).target != null;

      // 聊天栏打开时强制显示（用当前手持物作预览），以便拖拽定位。
      ItemStack realStack = spoofing ? getRealHeldItem() : (chat || killAuraLinked ? mc.player.getMainHandItem() : null);
      ItemStack visualStack = spoofing ? SpoofSlotComponent.getSpoofedStack() : null;

      boolean rawShow = realStack != null && (chat || killAuraLinked || !sameItem(realStack, visualStack));
      if (rawShow) {
         this.lastShowTime = now;
      }
      // 显示驻留：显示条件消失后再保持 LINGER_MS 才真正开始关闭动画。Scaffold 的 spoof 是逐 tick 脉冲的，
      // 没有驻留的话面板会跟着闪烁、关闭动画每次刚起播就被下一次显示打断，看起来就是"没有关闭动画"。
      boolean shouldShow = rawShow || (now - this.lastShowTime < LINGER_MS && this.lastRenderStack != null);

      this.updateAppear(shouldShow, now);

      // 记录最近一次用于显示的物品（隐藏动画期间回退用）。
      // 切换检测只比较物品类型（sameItemType）：攻击会扣武器耐久（itemDamage 变化），
      // 若用 sameItem（areItemsEqual 比较 item + itemDamage）会把每次攻击误判成"换了物品"，
      // 导致 ripple 每次攻击都播放、白色波纹常驻盖满面板。
      if (!sameItemType(realStack, this.lastRealItem)) {
         if (rawShow) {
            this.lastRenderStack = realStack.copy();
            // ArmorBreaker 覆盖模式：右键/C08 的 ripple 触发源已屏蔽（见 updateUseRipple/onPacket），
            // 改为只在真实手持切换（换剑/换斧）时播放一次。从空面板出现不算切换。
            if (realStack != null && this.lastRealItem != null && this.isArmorBreakerMode()) {
               this.addRipple(now, true);
            }
         }
         this.lastRealItem = realStack == null ? null : realStack.copy();
      }

      this.updateRipples(now);
      this.updateUseRipple(now);

      this.render(event, realStack);
   }

   /**
    * 聊天栏内拖拽定位：与 {@code Widget#onChatGUI} 相同的交互——
    * 悬停高亮描边 + 按住左键拖动，位置按屏幕归一化写回 {@link #posX}/{@link #posY}。
    */
   @EventTarget
   public void onChatGUI(ChatGUIEvent event) {
      if (!isChatOpen()) {
         return;
      }

      ScaledResolution sr = new ScaledResolution(mc);
      float panelSize = this.panelSize();
      float cx = this.posX.getValue() * sr.getScaledWidth();
      float cy = this.posY.getValue() * sr.getScaledHeight();
      float x = cx - panelSize / 2.0F;
      float y = cy - panelSize / 2.0F;

      boolean hovering = MouseUtil.isHovered2(x, y, panelSize, panelSize, event.mouseX, event.mouseY);
      this.hoverAnimation.setDirection(hovering ? Direction.FORWARDS : Direction.BACKWARDS);

      if (hovering && Mouse.isButtonDown(0) && !this.dragging) {
         this.dragging = true;
         this.dragMouseX = event.mouseX;
         this.dragMouseY = event.mouseY;
      }

      if (!Mouse.isButtonDown(0)) {
         this.dragging = false;
      }

      if (this.dragging) {
         float halfW = panelSize / 2.0F / sr.getScaledWidth();
         float halfH = panelSize / 2.0F / sr.getScaledHeight();
         float newX = this.posX.getValue() + (event.mouseX - this.dragMouseX) / (float)sr.getScaledWidth();
         float newY = this.posY.getValue() + (event.mouseY - this.dragMouseY) / (float)sr.getScaledHeight();
         this.posX.setValue(clamp(newX, halfW, 1.0F - halfW));
         this.posY.setValue(clamp(newY, halfH, 1.0F - halfH));
         this.dragMouseX = event.mouseX;
         this.dragMouseY = event.mouseY;
      }

      // 悬停 / 拖拽时的高亮描边
      if (!this.hoverAnimation.isDone() || this.hoverAnimation.finished(Direction.FORWARDS)) {
         float outlineAlpha = (float)this.hoverAnimation.getOutput();
         float radius = Math.min(this.panelRadius(panelSize), panelSize / 2.0F) + 2.0F;
         RoundedUtil.drawRoundOutline(
            x - 2.0F,
            y - 2.0F,
            panelSize + 4.0F,
            panelSize + 4.0F,
            radius,
            0.05F,
            ColorUtil.applyOpacity(Color.WHITE, 0.0F),
            ColorUtil.applyOpacity(Color.WHITE, outlineAlpha)
         );
      }
   }

   // ==================== 状态更新 ====================

   /**
    * 显示/隐藏动画：进度在 0（隐藏）与 1（显示）之间插值，两个方向都用 EaseOutCubic——
    * 显示时遮罩快速展开后收尾，隐藏时立刻开始收回后缓缓消失，运动都集中在动画前段，肉眼可辨。
    * 方向翻转从当前进度重新起算，动画连续；时长按剩余距离等比缩短，速度感与完整播放一致。
    */
   private void updateAppear(boolean shouldShow, long now) {
      this.animDest = shouldShow ? 1.0F : 0.0F;
      this.animValue = this.progressAt(now);
   }

   // 弹簧参数（与 SwiftUI spring(response:dampingFraction:) 同义）：
   // 显示 response 0.34s / ζ 0.72，展开到位后轻微过冲（≈3%）再回落；隐藏 0.26s / ζ 1，临界阻尼、不回弹。
   // 原先是固定时长的 EaseOutCubic：终点速度突然归零、中途反向从速度 0 重新起步，看起来很僵硬。
   private static final float SHOW_STIFFNESS = (float)Math.pow(2.0 * Math.PI / 0.34, 2.0);
   private static final float SHOW_ZETA = 0.72F;
   private static final float HIDE_STIFFNESS = (float)Math.pow(2.0 * Math.PI / 0.26, 2.0);
   private float animVelocity;
   private long lastStep;

   /**
    * 推进弹簧到 now 并返回当前进度。Shader2D 和 Render2D 每帧都会调用，按真实时间推进，
    * 同一帧里的第二次调用 dt≈0，不会重复推进；中途反向时保留速度，动作连续。
    */
   private float progressAt(long now) {
      if (this.lastStep == 0L) {
         this.lastStep = now;
         return this.animValue;
      }

      float dt = Math.min(0.1F, (now - this.lastStep) / 1000.0F);
      this.lastStep = now;
      boolean showing = this.animDest > 0.5F;
      float k = showing ? SHOW_STIFFNESS : HIDE_STIFFNESS;
      float c = 2.0F * (showing ? SHOW_ZETA : 1.0F) * (float)Math.sqrt(k);
      float v = this.animValue;
      while (dt > 0.0F) {
         float h = Math.min(dt, 0.004F);
         this.animVelocity += (-k * (v - this.animDest) - c * this.animVelocity) * h;
         v += this.animVelocity * h;
         dt -= h;
      }

      // 隐藏不允许越过 0（越过就是"缩没了又弹出来"）
      if (v < 0.0F) {
         v = 0.0F;
         this.animVelocity = 0.0F;
      }

      if (Math.abs(v - this.animDest) < 0.001F && Math.abs(this.animVelocity) < 0.01F) {
         v = this.animDest;
         this.animVelocity = 0.0F;
      }

      this.animValue = v;
      return v;
   }

   /** 整体缩放：随进度从 0.92 长到 1，过冲部分（>1）让面板略微鼓起再回落。 */
   private static float panelScale(float progress) {
      return 0.92F + 0.08F * progress;
   }

   /** 显示/隐藏遮罩边长；完全展开（≥0.999，含过冲）时返回 0，表示不需要遮罩。 */
   private static float clipSize(float progress, float panelSize) {
      return progress >= 0.999F ? 0.0F : panelSize * progress;
   }

   /** 遮罩圆角：起步是正圆，随进度过渡到面板圆角。 */
   private static float clipCorner(float progress, float clipSize, float panelRadius) {
      return Math.min(clipSize / 2.0F, panelRadius + (clipSize / 2.0F - panelRadius) * (1.0F - progress));
   }

   private void updateRipples(long now) {
      Iterator<Ripple> iterator = this.ripples.iterator();
      while (iterator.hasNext()) {
         if (now - iterator.next().start >= RIPPLE_DURATION_MS) {
            iterator.remove();
         }
      }
   }

   /**
    * @param switchRipple true = 真实手持切换（满强度，带图标扫入）；false = 使用物品（弱一些，不遮图标）。
    *                     使用 ripple 限频 USE_RIPPLE_INTERVAL_MS：Scaffold 每 tick 发 C08，不限频会叠满 8 层、面板一直闪。
    */
   private void addRipple(long now, boolean switchRipple) {
      if (!this.ripples.isEmpty()) {
         long sinceLast = now - this.ripples.get(this.ripples.size() - 1).start;
         // 同一次使用可能同时命中按键上升沿和 C08 发包，50ms 内去重；使用 ripple 额外限频
         if (sinceLast < 50L || !switchRipple && sinceLast < USE_RIPPLE_INTERVAL_MS) {
            return;
         }
      }

      Ripple ripple;
      if (this.ripples.size() >= 4) {
         ripple = this.ripples.remove(0);
      } else {
         ripple = new Ripple();
      }
      ripple.reset(now, switchRipple ? 1.0F : USE_RIPPLE_STRENGTH, switchRipple);
      this.ripples.add(ripple);
   }

   /** 使用物品（右键上升沿 / 进入使用状态）时触发一次 Material ripple。ArmorBreaker 模式下不触发。 */
   private void updateUseRipple(long now) {
      boolean useKey = mc.options.keyUse.isDown();
      boolean usingItem = mc.player.isUsingItem();
      boolean useEdge = useKey && !this.lastUseKey || usingItem && !this.lastUsingItem;
      this.lastUseKey = useKey;
      this.lastUsingItem = usingItem;

      if (useEdge && !this.isArmorBreakerMode()) {
         this.addRipple(now, false);
      }
   }

   /** ArmorBreaker 的持续视觉覆盖生效中（且没有瞬时 spoof 盖在上面）：此时面板显示的是 ArmorBreaker 换武器，
    * ripple 只在切换时播放，右键使用与 C08（防砍/forceBlock 等高频包）不触发。 */
   private boolean isArmorBreakerMode() {
      return SpoofSlotComponent.hasVisualOverride() && !SpoofSlotComponent.isSpoofing();
   }

   /** Scaffold / AutoProjectile 等直接调用 playerController 的使用路径：C08 发包时同样触发一次 ripple。 */
   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getState() == PacketEvent.State.OUTGOING
         && (event.getPacket() instanceof ServerboundUseItemOnPacket || event.getPacket() instanceof net.minecraft.network.protocol.game.ServerboundUseItemPacket)
         && !this.isArmorBreakerMode()) {
         this.addRipple(System.currentTimeMillis(), false);
      }
   }

   private void resetState() {
      this.animValue = 0.0F;
      this.animStart = 0.0F;
      this.animDest = 0.0F;
      this.animStartTime = 0L;
      this.animDuration = 0.0F;
      this.animVelocity = 0.0F;
      this.lastStep = 0L;
      this.lastShowTime = 0L;
      this.lastPanelSize = 0.0F;
      this.ripples.clear();
      this.lastRealItem = null;
      this.lastRenderStack = null;
      this.lastUseKey = false;
      this.lastUsingItem = false;
      this.dragging = false;
   }

   // ==================== 渲染 ====================

   /** 背景（底色区域）的基准边长 = 物品区域 + 两侧外扩。 */
   private float panelSize() {
      return this.size.getValue() + PANEL_SPREAD * 2.0F;
   }

   private float panelRadius(float panelSize) {
      return Math.min(this.radius.getValue() + PANEL_SPREAD, panelSize / 2.0F);
   }

   /** 背景色：跟随 Interface 全局 Background Color / Background Alpha（与 PotionHUD / ArmorHUD 等 Widget 一致）。 */
   private Color backgroundColor() {
      return new Color(this.getModule(Interface.class).bgColor(), true);
   }

   /** ripple 颜色：跟随 Interface 主题色（与 Widget 的强调色一致），alpha 压到 160 避免盖死物品图标。 */
   private Color rippleColor() {
      Color accent = new Color(this.getModule(Interface.class).color(), true);
      return new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), Math.min(accent.getAlpha(), 120));
   }

   private void render(Render2DEvent event, ItemStack realStack) {
      float progress = this.animValue;

      if (progress <= 0.01F) {
         this.lastPanelSize = 0.0F;
         // 注意：不能在这里清空 lastRenderStack——显示动画第一帧 progress 恰为 0，
         // 会误删 onRender2D 刚写入的回退物品，导致隐藏动画期间 displayStack 为空、面板瞬间消失。
         return;
      }

      // 隐藏动画期间真实物品可能已为空/与视觉一致，回退到最近一次显示的物品，保证平滑消失。
      ItemStack displayStack = realStack != null ? realStack : this.lastRenderStack;
      if (displayStack == null) {
         this.lastPanelSize = 0.0F;
         return;
      }

      ScaledResolution sr = event.scaledResolution();
      float panelSize = this.panelSize();
      float panelRadius = this.panelRadius(panelSize);

      float wantedCenterX = this.posX.getValue() * sr.getScaledWidth();
      float wantedCenterY = this.posY.getValue() * sr.getScaledHeight();
      float x = clamp(wantedCenterX - panelSize / 2.0F, 0.0F, Math.max(0.0F, sr.getScaledWidth() - panelSize));
      float y = clamp(wantedCenterY - panelSize / 2.0F, 0.0F, Math.max(0.0F, sr.getScaledHeight() - panelSize));

      float centerX = x + panelSize / 2.0F;
      float centerY = y + panelSize / 2.0F;

      this.lastPanelX = x;
      this.lastPanelY = y;
      this.lastPanelSize = panelSize;
      this.lastPanelRadius = panelRadius;
      this.lastCenterX = centerX;
      this.lastCenterY = centerY;

      // 显示/隐藏动画：圆角方块遮罩从中心放大展开、隐藏时向中心收回，同时背景透明度随进度渐变。
      // 物品全程保持原始大小、位置不动，只被遮罩裁剪：没展开到的位置不渲染。
      // 完全显示后不启用遮罩：StencilUtil 每次 init 都会清空模板缓冲、无法嵌套，
      // 过渡期间因此跳过使用 ripple 的两层内层遮罩。
      boolean settled = progress >= 0.999F;
      float clipSize = clipSize(progress, panelSize);
      float clipCorner = clipCorner(progress, clipSize, panelRadius);

      // 整体（遮罩 + 底色 + 物品）以中心缩放：展开时从 0.92 长到 1、到位后随弹簧轻微鼓起回落，
      // 收起时边收边缩，比单纯的遮罩扩张更有"弹出"的体积感
      float scale = panelScale(progress);
      GlStateManager.pushMatrix();
      GlStateManager.translate(centerX, centerY, 0.0F);
      GlStateManager.scale(scale, scale, 1.0F);
      GlStateManager.translate(-centerX, -centerY, 0.0F);

      if (!settled) {
         StencilUtil.initStencilToWrite();
         RoundedUtil.drawRound(
            centerX - clipSize / 2.0F, centerY - clipSize / 2.0F, clipSize, clipSize, clipCorner, false, Color.WHITE
         );
         StencilUtil.readStencilBuffer(1);
      }

      // 1. 背景：半透明底色（无边框、无模糊），透明度随动画进度
      RoundedUtil.drawRound(x, y, panelSize, panelSize, panelRadius, false, withAlpha(this.backgroundColor(), progress));

      if (settled) {
         // 2. touch ripple：与 ChestStealer 的 Silent Chest View 点击特效一致——
         //    填充式圆角方块由小圆向外扩散，alpha 走 sin 包络（先亮后灭）。
         //    圆角不按固定公式收小，而是全程等比贴合面板圆角（panelRadius * rippleSize/panelSize）：
         //    ripple 始终是面板的同形缩放，波前到达直边和角的时间一致，铺满时与面板轮廓完全重合。
         //    用 stencil 把 ripple 裁进背景圆角范围内，避免圆角调大/调小时露出框外。
         if (!this.ripples.isEmpty()) {
            float unit = panelSize / 18.0F; // 以 ChestStealer 的 18px 槽位为基准等比缩放
            float duration = RIPPLE_DURATION_MS;
            Color rippleCol = this.rippleColor();
            long now = System.currentTimeMillis();

            StencilUtil.initStencilToWrite();
            RoundedUtil.drawRound(x, y, panelSize, panelSize, panelRadius, false, Color.WHITE);
            StencilUtil.readStencilBuffer(1);

            for (Ripple ripple : this.ripples) {
               float rippleProgress = clamp01((now - ripple.start) / duration);
               if (rippleProgress >= 1.0F) {
                  continue;
               }
               float easeOut = easeOutCubic(rippleProgress);
               float envelope = (float)Math.sin(Math.PI * Math.min(1.0F, rippleProgress * 1.12F));
               float rippleSize = Math.min(panelSize, (3.0F + 15.0F * easeOut) * unit);
               float rippleRadius = Math.min(rippleSize / 2.0F, panelRadius * (rippleSize / panelSize));
               int rippleAlpha = clampAlpha(rippleCol.getAlpha() * ripple.strength * envelope);
               if (rippleSize > 0.5F && rippleAlpha > 1) {
                  RoundedUtil.drawRound(
                     centerX - rippleSize / 2.0F,
                     centerY - rippleSize / 2.0F,
                     rippleSize,
                     rippleSize,
                     rippleRadius,
                     new Color(rippleCol.getRed(), rippleCol.getGreen(), rippleCol.getBlue(), rippleAlpha)
                  );
               }
            }

            StencilUtil.uninitStencilBuffer();
         }

         // 3. 物品图标（边长 = Size 设置值，居中、不显示数量/耐久）。
         //    ripple 播放期间用 stencil 把图标裁进 ripple 已扫过的圆形区域：波前还没扫到的部分被遮住，
         //    随扩散从中心揭开，有一种物品被"使用/激活"的扫入感。
         boolean iconClipped = false;
         Ripple latest = this.ripples.isEmpty() ? null : this.ripples.get(this.ripples.size() - 1);
         if (latest != null && latest.revealIcon) {
            float duration = RIPPLE_DURATION_MS;
            float unit = panelSize / 18.0F;
            float maskProgress = clamp01((System.currentTimeMillis() - latest.start) / duration);

            if (maskProgress < 1.0F) {
               float revealRadius = (3.0F + 15.0F * easeOutCubic(maskProgress)) * unit / 2.0F; // 与 ripple 扩散半径一致
               if (revealRadius > 0.5F) {
                  StencilUtil.initStencilToWrite();
                  RoundedUtil.drawRound(
                     centerX - revealRadius, centerY - revealRadius, revealRadius * 2.0F, revealRadius * 2.0F, revealRadius, Color.WHITE
                  );
                  StencilUtil.readStencilBuffer(1);
                  iconClipped = true;
               }
            }
         }

         this.drawIcon(displayStack, centerX, centerY);

         if (iconClipped) {
            StencilUtil.uninitStencilBuffer();
         }

         // 4. 数量 / 耐久条：在遮罩之外画，扫入动画期间也始终可读
         if (this.itemInfo.get()) {
            this.drawItemInfo(displayStack, centerX, centerY);
         }
      } else {
         // 过渡动画期间：物品与数量/耐久照常完整绘制，由外层遮罩裁剪——显示时随遮罩展开从中心揭开，
         // 隐藏时随遮罩收回从四周盖住，两个方向是同一套处理。
         this.drawIcon(displayStack, centerX, centerY);
         if (this.itemInfo.get()) {
            this.drawItemInfo(displayStack, centerX, centerY);
         }
      }

      if (!settled) {
         StencilUtil.uninitStencilBuffer();
      }

      GlStateManager.popMatrix();
   }

   /** ClickGUI 预览用：面板边长（HUD 坐标）。 */
   public float previewPanelSize() {
      return this.panelSize();
   }

   /**
    * ClickGUI 预览用：以 (centerX, centerY) 为中心画完全展开状态的面板（底色 + 一次 ripple + 物品 + Item Info），
    * 与 render 的 settled 分支同一套绘制。rippleProgress 0..1 为 ripple 播放进度，&lt;0 / &gt;=1 不画。
    * ripple 本身是面板的同形缩放、最大与面板重合，不会出框，这里省掉模板遮罩，也不做图标扫入。不修改模块状态。
    */
   public void drawPreview(ItemStack stack, float centerX, float centerY, float rippleProgress) {
      float panelSize = this.panelSize();
      float panelRadius = this.panelRadius(panelSize);
      float x = centerX - panelSize / 2.0F;
      float y = centerY - panelSize / 2.0F;
      RoundedUtil.drawRound(x, y, panelSize, panelSize, panelRadius, false, this.backgroundColor());
      if (rippleProgress >= 0.0F && rippleProgress < 1.0F) {
         float unit = panelSize / 18.0F;
         Color rippleCol = this.rippleColor();
         float envelope = (float)Math.sin(Math.PI * Math.min(1.0F, rippleProgress * 1.12F));
         float rippleSize = Math.min(panelSize, (3.0F + 15.0F * easeOutCubic(rippleProgress)) * unit);
         float rippleRadius = Math.min(rippleSize / 2.0F, panelRadius * (rippleSize / panelSize));
         int rippleAlpha = clampAlpha(rippleCol.getAlpha() * envelope);
         if (rippleSize > 0.5F && rippleAlpha > 1) {
            RoundedUtil.drawRound(
               centerX - rippleSize / 2.0F, centerY - rippleSize / 2.0F, rippleSize, rippleSize, rippleRadius,
               new Color(rippleCol.getRed(), rippleCol.getGreen(), rippleCol.getBlue(), rippleAlpha)
            );
         }
      }

      if (stack != null) {
         this.drawIcon(stack, centerX, centerY);
         if (this.itemInfo.get()) {
            this.drawItemInfo(stack, centerX, centerY);
         }
      }
   }

   /** 绘制物品图标（边长 = Size 设置值，以 centerX/centerY 为中心）。 */
   private void drawIcon(ItemStack stack, float centerX, float centerY) {
      float iconScale = this.size.getValue() / 16.0F;
      GlStateManager.pushMatrix();
      GlStateManager.translate(centerX, centerY, 0.0F);
      GlStateManager.scale(iconScale, iconScale, 1.0F);
      GlStateManager.enableRescaleNormal();
      GlStateManager.enableBlend();
      GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      RenderHelper.enableGUIStandardItemLighting();
      wtf.moonlight.util.render.engine.RenderContext.graphics().item(stack, -8, -8);
      RenderHelper.disableStandardItemLighting();
      GlStateManager.disableRescaleNormal();
      GlStateManager.disableBlend();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.popMatrix();
   }

   /**
    * 原版快捷栏样式的数量与耐久条，跟随图标同比缩放；只在有意义时出现（数量 > 1 / 已掉耐久），满耐久单件物品保持干净。
    */
   private void drawItemInfo(ItemStack stack, float centerX, float centerY) {
      if (stack.getCount() <= 1 && !stack.isDamaged()) {
         return;
      }

      float iconScale = this.size.getValue() / 16.0F;
      GlStateManager.pushMatrix();
      GlStateManager.translate(centerX, centerY, 0.0F);
      GlStateManager.scale(iconScale, iconScale, 1.0F);
      wtf.moonlight.util.render.engine.RenderContext.graphics().itemDecorations(mc.font, stack, -8, -8, null);
      GlStateManager.disableLighting();
      GlStateManager.enableBlend();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.popMatrix();
   }

   // ==================== 工具方法 ====================

   private boolean canRender() {
      return mc.player != null
         && mc.level != null
         && (mc.gui.screen() == null || isChatOpen())
         && !mc.gui.hud.isHidden()
         && !mc.debugEntries.isOverlayVisible()
         && mc.player.isAlive()
         && !mc.gameMode.isSpectator();
   }

   /** 真实手持物品：spoof 期间玩家真正持有/使用的物品（{@code inventory.currentItem} 对应的 ItemStack）。 */
   public static ItemStack getRealHeldItem() {
      return SpoofSlotComponent.getRealHeldItem();
   }

   /** 真实手持槽位。 */
   public static int getRealSlot() {
      return SpoofSlotComponent.getRealSlot();
   }

   /** 判断两个 ItemStack 是否“同一件物品”（比较物品与耐久，忽略数量与 NBT 差异）。
    * 注意：工具/武器的耐久（itemDamage）不同也视为不同物品，切换检测请用 {@link #sameItemType}。 */
   private static boolean sameItem(ItemStack a, ItemStack b) {
      return ItemStack.isSameItem(a, b);
   }

   /** 判断两个 ItemStack 是否为同一类型物品（只比较 Item，忽略耐久/数量/NBT）。
    * 用于真实手持的切换检测：攻击掉耐久不算切换。 */
   private static boolean sameItemType(ItemStack a, ItemStack b) {
      return a == null && b == null || a != null && b != null && a.getItem() == b.getItem();
   }

   private static float easeOutCubic(float x) {
      float f = 1.0F - x;
      return 1.0F - f * f * f;
   }

   private static float clamp01(float value) {
      if (value < 0.0F) {
         return 0.0F;
      }
      return value > 1.0F ? 1.0F : value;
   }

   private static float clamp(float value, float min, float max) {
      if (value < min) {
         return min;
      }
      return value > max ? max : value;
   }

   private static int clampAlpha(float value) {
      if (value < 0.0F) {
         return 0;
      }
      return value > 255.0F ? 255 : (int)value;
   }

   private static Color withAlpha(Color color, float alphaMultiplier) {
      return new Color(color.getRed(), color.getGreen(), color.getBlue(), clampAlpha(color.getAlpha() * alphaMultiplier));
   }
}
