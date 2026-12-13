package wtf.moonlight.module.impl.visual;
import wtf.moonlight.module.values.ModeNames;
import wtf.moonlight.util.render.engine.Draw3D;
import wtf.moonlight.util.player.InventoryUtil;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import wtf.moonlight.util.render.EffectUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import wtf.moonlight.util.render.ScaledResolution;

import com.cubk.EventTarget;
import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import wtf.moonlight.util.render.legacy.OpenGlHelper;
import wtf.moonlight.util.render.legacy.Gui;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.events.render.RenderNameTagEvent;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.misc.ItemDetector;
import wtf.moonlight.module.impl.visual.classic.ClassicNameTags;
import wtf.moonlight.module.impl.visual.quiet.QuietNameTags;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.render.GLUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import static wtf.moonlight.util.MathUtil.clamp01;
import static wtf.moonlight.util.render.MoonDraw.capTop;
import static wtf.moonlight.util.render.MoonDraw.capBottom;

@ModuleInfo(
   name = "NameTags",
   category = Categor.Visual
)
public class NameTags extends Module {
  // ---- General ----
   private final LabelValue groupGeneral = this.group("General");
  // Apple：iOS 胶囊样式（新）；Modern：第一次改动前的原版样式，原样保留
  // Shit / Neon (Classic)：Classic 的两种标签（ClassicNameTags），没有可调设置
   public final ListValue mode = new ListValue("Mode", new String[]{"Apple", "Modern", "Shit (Classic)", "Neon (Classic)", "Quiet"}, "Apple", this);
   public final SliderValue scale = new SliderValue("Scale", 1.0F, 0.3F, 2.5F, 0.05F, this, () -> !this.isClassic());
   public final BoolValue preventOverlap = new BoolValue("Prevent Overlap", true, this, () -> this.isApple() || this.isModern());

  // ---- Targeting ----
   private final LabelValue groupTargeting = this.group("Targeting");
   public final ListValue quietStyle = new ListValue("Quiet Style", new String[]{"Opal", "Simple"}, "Opal", this, this::isQuiet);
   public final SliderValue quietRange = new SliderValue("Max Distance", 64.0F, 8.0F, 256.0F, 1.0F, this, this::isQuiet);
   public final BoolValue quietInvisibles = new BoolValue("Invisibles", false, this, this::isQuiet);
   public final BoolValue quietArtifacts = new BoolValue("Show Artifacts", true, this, this::isQuiet);
   public final BoolValue quietHideTeammates = new BoolValue("Hide Teammates", false, this, this::isQuiet);

  // ---- Elements ----
   private final LabelValue groupElements = this.group("Elements");
   public final BoolValue avatar = new BoolValue("Avatar", true, this, this::isApple);
  // 头像外圈的 Activity 风格血量环
   public final BoolValue healthRing = new BoolValue("Health Ring", true, this, this::isApple);
   public final BoolValue teamColors = new BoolValue("Team Colors", true, this, this::isApple);
   public final BoolValue distance = new BoolValue("Distance", false, this, this::isApple);
   public final BoolValue background = new BoolValue("Background", true, this, this::isApple);
   public final SliderValue backgroundAlpha = new SliderValue(
      "Background Alpha", 215.0F, 60.0F, 255.0F, 5.0F, this, () -> this.isApple() && this.background.get()
   );
  // Modern 默认不铺背景板（与参考图一致），需要时可打开
   public final BoolValue panel = new BoolValue("Panel", false, this, this::isModern);

  // ---- Info ----
   private final LabelValue groupInfo = this.group("Info");
   public final BoolValue armor = new BoolValue("Armor", true, this, () -> this.isApple() || this.isModern());
   public final BoolValue heldItem = new BoolValue("Held Item", true, this, () -> this.isApple() && this.armor.get());
   public final BoolValue durability = new BoolValue("Durability", true, this, () -> (this.isApple() || this.isModern()) && this.armor.get());
   public final BoolValue enchantLevels = new BoolValue("Enchant Levels", true, this, () -> (this.isApple() || this.isModern()) && this.armor.get());
   public final BoolValue gapples = new BoolValue("Gapples", true, this, () -> (this.isApple() || this.isModern()) && this.armor.get());
  // 超出该距离只保留名字胶囊，避免远处一群人的装备胶囊堆成一片；当前 KillAura 目标不受限制
   public final SliderValue detailRange = new SliderValue("Detail Range", 40.0F, 8.0F, 256.0F, 4.0F, this, () -> this.isApple() && this.armor.get());
   public final BoolValue potions = new BoolValue("Potions", true, this, this::isModern);

  // ---- Render ----
   private final LabelValue groupRender = this.group("Render");
   public final BoolValue healthBar = new BoolValue("Health Bar", true, this, this::isModern);
   public final BoolValue armorBar = new BoolValue("Armor Bar", false, this, this::isModern);
  // 血量条跟随 Interface 主题色渐变（默认），关闭后用下面的固定颜色
   public final BoolValue healthBarSync = new BoolValue("Health Bar Sync Color", true, this, () -> this.isModern() && this.healthBar.get());
   public final ColorValue healthColor = new ColorValue("Health Color", new Color(190, 80, 80), this, () -> this.isModern() && this.healthBar.get() && !this.healthBarSync.get());
   public final ColorValue armorColor = new ColorValue("Armor Color", new Color(80, 180, 220), this, () -> this.isModern() && this.armorBar.get());

   private final Map<Player, float[]> barAnimMap = new HashMap<>();
   private final QuietNameTags quiet = new QuietNameTags(this);
  // 26.2: item components are bound with the registries (after client init), so the icons are created on first use
   private static ItemStack gappleIcon;
   private static ItemStack enchGappleIcon;
  // iOS 系统色：与灵动岛（IslandRenderer）同一套
   private static final Color IOS_GREEN = new Color(52, 199, 89);
   private static final Color IOS_ORANGE = new Color(255, 159, 10);
   private static final Color IOS_RED = new Color(255, 69, 58);
   private static final int TEXT_PRIMARY = 0xFFFFFFFF;
   private static final int TEXT_SECONDARY = new Color(255, 255, 255, 140).getRGB();
   private static final Color RING_TRACK = new Color(255, 255, 255, 40);
   private final Map<Player, float[]> entityPosMap = new HashMap<>();
   private final Map<Player, NameTags.TagState> stateMap = new HashMap<>();
   private final List<NameTags.Tag> layout = new ArrayList<>();
   private boolean layoutDirty = true;
   private float screenWidth;
   private float screenHeight;
  // 一个物理像素对应的 GUI 坐标长度，用于圆环边缘羽化
   private float pixel = 0.5F;

   private boolean isApple() {
      return this.mode.is("Apple");
   }

   private boolean isModern() {
      return this.mode.is("Modern");
   }

   private boolean isQuiet() {
      return this.mode.is("Quiet");
   }

   private boolean isClassic() {
      return ModeNames.hasTag(this.mode.getValue(), ModeNames.TAG_CLASSIC);
   }

   @Override
   public void onDisable() {
      this.quiet.clear();
      this.entityPosMap.clear();
      this.stateMap.clear();
      this.layout.clear();
      this.barAnimMap.clear();
   }

   @EventTarget
   public void onRenderNameTag(RenderNameTagEvent event) {
      Entity entity = event.getEntity();
      if (this.entityPosMap.containsKey(entity)) {
         event.setCancelled(true);
      }
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.quiet.clear();
      this.entityPosMap.clear();
      this.stateMap.clear();
      this.layout.clear();
      this.barAnimMap.clear();
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      if (this.isQuiet()) {
         for (Map.Entry<Player, float[]> entry : this.entityPosMap.entrySet()) {
            this.quiet.render(entry.getKey(), entry.getValue(), false);
         }
      } else if (this.isApple()) {
         this.ensureLayout();

  // 列表按优先级排列（KillAura 目标 > 近 > 远），倒序绘制让高优先级的标签压在最上层
         for (int i = this.layout.size() - 1; i >= 0; i--) {
            this.renderApple(this.layout.get(i));
         }
      } else if (this.isModern()) {
         this.barAnimMap.keySet().retainAll(this.entityPosMap.keySet());

         for (Map.Entry<Player, float[]> entry : this.computeLayout().entrySet()) {
            this.renderModern(entry.getKey(), entry.getValue());
         }
      } else if (this.isClassic()) {
         for (Map.Entry<Player, float[]> entry : this.entityPosMap.entrySet()) {
            if (ClassicNameTags.shouldRender(entry.getKey())) {
               ClassicNameTags.render(this.mode.getValue(), entry.getKey(), entry.getValue(), false);
            }
         }
      }
   }

   @EventTarget
   public void onShader2D(Shader2DEvent event) {
      if (this.isQuiet()) {
         for (Map.Entry<Player, float[]> entry : this.entityPosMap.entrySet()) {
            this.quiet.render(entry.getKey(), entry.getValue(), true);
         }
         return;
      }
      if (this.isClassic()) {
  // Classic EventShader：只画底板形状做模糊 / 阴影
         for (Map.Entry<Player, float[]> entry : this.entityPosMap.entrySet()) {
            if (ClassicNameTags.shouldRender(entry.getKey())) {
               ClassicNameTags.render(this.mode.getValue(), entry.getKey(), entry.getValue(), true);
            }
         }

         return;
      }

      if (this.panel.get() && this.isModern()) {
         float radius = 4.0F * this.scale.getValue();

         for (float[] bounds : this.computeLayout().values()) {
            RoundedUtil.drawRound(bounds[0], bounds[1], bounds[2], bounds[3], radius, Color.BLACK);
         }
      }

      if (this.background.get() && this.isApple()) {
         this.ensureLayout();
  // 模糊/阴影遮罩保持不透明，否则低 alpha 像素会被 alpha test 丢掉
         for (NameTags.Tag tag : this.layout) {
            float panelY = tag.drawPanelY();
            RoundedUtil.drawRound(tag.panelX, panelY, tag.panelWidth, tag.panelHeight, tag.panelHeight / 2.0F, Color.BLACK);
            if (tag.rowWidth > 0.0F) {
               RoundedUtil.drawRound(tag.rowX, panelY - tag.rowGap - tag.rowHeight, tag.rowWidth, tag.rowHeight, tag.rowHeight / 2.0F, Color.BLACK);
            }
         }
      }
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (!this.entityPosMap.isEmpty()) {
         this.entityPosMap.clear();
      }

      this.layoutDirty = true;
      this.screenWidth = event.scaledResolution().getScaledWidth();
      this.screenHeight = event.scaledResolution().getScaledHeight();
      this.pixel = 1.0F / Math.max(1, event.scaledResolution().getScaleFactor());
      float partialTicks = event.partialTicks();
      if (this.isQuiet()) {
         if (mc.player != null && mc.level != null) {
            for (Player player : mc.level.players()) {
               if (!this.quiet.shouldRender(player)) {
                  continue;
               }
               float[] point = wtf.moonlight.util.render.engine.Projection.project2D(
                  MathUtil.interpolate(player.xo, player.getX(), partialTicks),
                  MathUtil.interpolate(player.yo, player.getY(), partialTicks) + player.getBbHeight() + 0.5
                     + wtf.moonlight.accessory.AccessoryHooks.extraTop(player),
                  MathUtil.interpolate(player.zo, player.getZ(), partialTicks)
               );
               if (point != null && point[2] >= 0.0F && point[2] < 1.0F) {
                  float x = Math.round(point[0]);
                  float y = Math.round(point[1]) - 2.0F;
                  this.entityPosMap.put(player, new float[]{x, y, x, y});
               }
            }
         }
         this.quiet.update(this.entityPosMap.keySet());
         return;
      }
      this.quiet.clear();
      GLUtil.beginProjectionBatch();
      try {
         this.projectPlayers(event, partialTicks);
      } finally {
         GLUtil.endProjectionBatch();
      }
   }

   private void projectPlayers(Render3DEvent event, float partialTicks) {
      for (Player player : mc.level.players()) {
         double posX = MathUtil.interpolate(player.xo, player.getX(), partialTicks) - Draw3D.cameraPos().x;
         double posY = MathUtil.interpolate(player.yo, player.getY(), partialTicks) - Draw3D.cameraPos().y;
         double posZ = MathUtil.interpolate(player.zo, player.getZ(), partialTicks) - Draw3D.cameraPos().z;
         double halfWidth = player.getBbWidth() / 2.0;
         AABB bb = new AABB(
               posX - halfWidth, posY, posZ - halfWidth, posX + halfWidth, posY + player.getBbHeight() + (player.isShiftKeyDown() ? -0.2 : 0.1) + wtf.moonlight.accessory.AccessoryHooks.extraTop(player), posZ + halfWidth
            )
            .inflate(0.1, 0.1, 0.1);
         double[][] vectors = new double[][]{
            {bb.minX, bb.minY, bb.minZ},
            {bb.minX, bb.maxY, bb.minZ},
            {bb.minX, bb.maxY, bb.maxZ},
            {bb.minX, bb.minY, bb.maxZ},
            {bb.maxX, bb.minY, bb.minZ},
            {bb.maxX, bb.maxY, bb.minZ},
            {bb.maxX, bb.maxY, bb.maxZ},
            {bb.maxX, bb.minY, bb.maxZ}
         };
         float[] position = new float[]{Float.MAX_VALUE, Float.MAX_VALUE, -1.0F, -1.0F};
         boolean anyVisible = false;

         for (double[] vec : vectors) {
  // 1.8 gluProject 用相对相机的坐标（结果已是 GUI 坐标）
            float[] projection = GLUtil.project2D(
               (float)vec[0], (float)vec[1], (float)vec[2], event.scaledResolution().getScaleFactor()
            );
            if (projection != null && projection[2] >= 0.0F && projection[2] < 1.0F) {
               anyVisible = true;
               float pX = projection[0];
               float pY = projection[1];
               position[0] = Math.min(position[0], pX);
               position[1] = Math.min(position[1], pY);
               position[2] = Math.max(position[2], pX);
               position[3] = Math.max(position[3], pY);
            }
         }

         if (anyVisible) {
            this.entityPosMap.put(player, position);
         }
      }
   }

   private NameTags.TagState previewState;

  /**
  * ClickGUI 预览：按当前设置在 box（{左, 上, 右, 下}，当前坐标系）上方画 player 的名字标签，与游戏内同一套绘制代码。
  * 标签超过 maxW 宽或 maxH 高时以底边中点为锚整体缩小。只画前景（游戏内的模糊/阴影底由 Shader2D 另画，这里用普通背景代替）。
  */
   public void drawPreview(Player player, float[] box, float maxW, float maxH) {
      if (this.isQuiet()) {
         float[] size = this.quiet.size(player);
         float k = Math.min(1.0F, Math.min(maxW / Math.max(1.0F, size[0]), maxH / Math.max(1.0F, size[1] + 2.0F)));
         this.scaled(k, (box[0] + box[2]) / 2.0F, box[1], () -> this.quiet.render(player, box, false));
      } else if (this.isApple()) {
         if (this.previewState == null) {
            this.previewState = new NameTags.TagState(player);
         }

         NameTags.Tag tag = this.buildTag(player, box, this.previewState, false);
         tag.self = false;
         this.previewState.offset = 0.0F;
         float k = Math.min(1.0F, Math.min(maxW / Math.max(1.0F, tag.blockWidth), maxH / Math.max(1.0F, tag.blockHeight)));
         this.scaled(k, (box[0] + box[2]) / 2.0F, box[1], () -> this.renderApple(tag));
      } else if (this.isClassic()) {
         ClassicNameTags.render(this.mode.getValue(), player, box, false);
      } else if (this.isModern()) {
         float middle = (box[0] + box[2]) / 2.0F;
         float[] bounds = this.getPanelBounds(player, middle, box[1]);
         float k = Math.min(1.0F, Math.min(maxW / Math.max(1.0F, bounds[2]), maxH / Math.max(1.0F, bounds[3])));
         this.scaled(k, middle, box[1], () -> this.renderModern(player, bounds));
      }
   }

   private void scaled(float k, float ax, float ay, Runnable draw) {
      GlStateManager.pushMatrix();
      GlStateManager.translate(ax, ay, 0.0F);
      GlStateManager.scale(k, k, 1.0F);
      GlStateManager.translate(-ax, -ay, 0.0F);
      try {
         draw.run();
      } finally {
         GlStateManager.popMatrix();
      }
   }

  /**
  * 每帧只排版一次（Shader2D 的 BLUR/SHADOW 两遍和 Render2D 共用同一份结果），
  * 否则平滑动画会被一帧推进多次，三遍之间的位置也可能对不上。
  */
   private void ensureLayout() {
      if (!this.layoutDirty) {
         return;
      }

      this.layoutDirty = false;
      this.layout.clear();
      this.stateMap.keySet().retainAll(this.entityPosMap.keySet());
      KillAura aura = this.getModule(KillAura.class);
      Entity target = aura != null && aura.isEnabled() ? aura.target : null;
      List<NameTags.Tag> tags = new ArrayList<>();

      for (Map.Entry<Player, float[]> entry : this.entityPosMap.entrySet()) {
         Player player = entry.getKey();
         if ((player != mc.player || !mc.options.getCameraType().isFirstPerson()) && player.isAlive()) {
            NameTags.TagState state = this.stateMap.computeIfAbsent(player, p -> new NameTags.TagState(p));
            tags.add(this.buildTag(player, entry.getValue(), state, player == target));
         }
      }

  // 优先级：KillAura 目标 > 近处玩家 > 远处玩家 > 自己（第三人称）。
  // 距离按 2 格分桶再按实体 id 排，避免两个距离相近的人每帧互换顺序导致标签来回跳。
      tags.sort((a, b) -> {
         if (a.target != b.target) {
            return a.target ? -1 : 1;
         }

         if (a.self != b.self) {
            return a.self ? 1 : -1;
         }

         int bucket = Integer.compare((int)(a.distance / 2.0F), (int)(b.distance / 2.0F));
         return bucket != 0 ? bucket : Integer.compare(a.player.getId(), b.player.getId());
      });
      List<float[]> placed = new ArrayList<>();
      float spacing = 1.5F * this.scale.getValue();

      for (NameTags.Tag tag : tags) {
         NameTags.TagState state = tag.state;
         if (this.preventOverlap.get()) {
  // 重叠时只往上推（远离玩家身体），不再往下压住模型；推开后的位置做平滑过渡
            float top = tag.naturalTop;
            boolean moved = true;
            int guard = 0;

            while (moved && guard++ < 64) {
               moved = false;

               for (float[] other : placed) {
                  if (tag.blockX < other[0] + other[2] && tag.blockX + tag.blockWidth > other[0] && top < other[1] + other[3] && top + tag.blockHeight > other[1]) {
                     top = other[1] - tag.blockHeight - spacing;
                     moved = true;
                  }
               }
            }

            placed.add(new float[]{tag.blockX, top, tag.blockWidth, tag.blockHeight});
            float targetOffset = top - tag.naturalTop;
            if (!state.placed) {
               state.offset = targetOffset;
               state.placed = true;
            } else {
               state.offset = RenderUtil.animate(state.offset, targetOffset, 14.0F);
               if (Math.abs(state.offset - targetOffset) < 0.25F) {
                  state.offset = targetOffset;
               }
            }
         } else {
            state.offset = 0.0F;
            state.placed = false;
         }

         float drawTop = tag.naturalTop + state.offset;
         if (tag.blockX + tag.blockWidth >= 0.0F && tag.blockX <= this.screenWidth && drawTop + tag.blockHeight >= 0.0F && drawTop <= this.screenHeight) {
            this.layout.add(tag);
         }
      }
   }

   private NameTags.Tag buildTag(Player player, float[] box, NameTags.TagState state, boolean isTarget) {
      float s = this.scale.getValue();
      NameTags.Tag tag = new NameTags.Tag(player, state);
      tag.target = isTarget;
      tag.self = player == mc.player;
      tag.distance = tag.self ? 0.0F : mc.player.distanceTo(player);
      tag.nameFont = font(Fonts.interSemiBold, 13.0F, s);
      tag.valueFont = font(Fonts.interBold, 13.0F, s);
      tag.infoFont = font(Fonts.interMedium, 11.0F, s);
      String display = RenderUtil.legacyText(player.getDisplayName());
      tag.name = this.teamColors.get() ? display : ChatFormatting.stripFormatting(display);
      String ircPrefix = wtf.moonlight.module.impl.misc.IRC.prefix(player.getGameProfile().name());
      if (ircPrefix != null) {
         tag.name = ircPrefix + tag.name;
      }
      tag.nameWidth = tag.nameFont.getStringWidth(tag.name);
  // 环的缓动在这里推进，保证每帧只推进一次
      float maxHealth = Math.max(1.0F, player.getMaxHealth());
      state.health = RenderUtil.animate(state.health, player.getHealth(), 8.0F);
      tag.healthPct = clamp01(state.health / maxHealth);
      tag.livePct = clamp01(player.getHealth() / maxHealth);
      tag.hpText = String.valueOf((int)Math.ceil(Math.max(0.0F, player.getHealth())));
      tag.hpWidth = tag.valueFont.getStringWidth(tag.hpText);
      int absorption = (int)Math.ceil(player.getAbsorptionAmount());
      String info = absorption > 0 ? "+" + absorption : "";
      if (this.distance.get() && !tag.self) {
         info = info.isEmpty() ? Math.round(tag.distance) + "m" : info + "  " + Math.round(tag.distance) + "m";
      }

      tag.infoText = info.isEmpty() ? null : info;
      tag.infoWidth = tag.infoText != null ? tag.infoFont.getStringWidth(tag.infoText) : 0.0F;
      this.layoutPanel(tag, s);
      this.layoutItemRow(tag, player, state, s);
      float middle = box[0] + (box[2] - box[0]) / 2.0F;
      tag.panelX = middle - tag.panelWidth / 2.0F;
      tag.rowX = middle - tag.rowWidth / 2.0F;
      tag.blockWidth = Math.max(tag.panelWidth, tag.rowWidth);
      tag.blockX = middle - tag.blockWidth / 2.0F;
      tag.blockHeight = tag.panelHeight + (tag.rowWidth > 0.0F ? tag.rowHeight + tag.rowGap : 0.0F);
      tag.naturalTop = box[1] - 4.0F * s - tag.blockHeight;
      return tag;
   }

  /**
  * 名字胶囊（全圆角，高 20）：[头像 + 血量环] 名字 …… 血量 [+吸收 距离]。
  * 左侧头像与胶囊同心留 2px，右侧留白取半个高度，与灵动岛胶囊的边距比例一致。
  */
   private void layoutPanel(NameTags.Tag tag, float s) {
      tag.panelHeight = 20.0F * s;
      tag.inset = 2.0F * s;
      boolean showAvatar = this.avatar.get() || this.healthRing.get();
      tag.avatarSize = showAvatar ? tag.panelHeight - tag.inset * 2.0F : 0.0F;
      float left = showAvatar ? tag.inset + tag.avatarSize + 5.0F * s : 8.0F * s;
      float rightPad = 8.0F * s;
      float rightWidth = tag.hpWidth + (tag.infoText != null ? 3.0F * s + tag.infoWidth : 0.0F);
      tag.nameX = left;
      tag.panelWidth = Math.max(left + tag.nameWidth + 8.0F * s + rightWidth + rightPad, 56.0F * s);
      tag.rightPad = rightPad;
  // 大写字母在胶囊内垂直居中（按实测 Inter 字形度量换算 drawString 的 y）
      float capH = capBottom(tag.nameFont) - capTop(tag.nameFont);
      tag.textOffsetY = (tag.panelHeight - capH) / 2.0F - capTop(tag.nameFont);
   }

  /**
  * 装备胶囊（悬浮在名字胶囊上方）：手持物品 → 头盔 → 胸甲 → 护腿 → 靴子 → 金苹果。
  * 空槽位不占位、金苹果为 0 时不显示。
  */
   private void layoutItemRow(NameTags.Tag tag, Player player, NameTags.TagState state, float s) {
  // 带 2 格滞回，站在边界上时装备胶囊不会一帧有一帧没有
      boolean detail = tag.target || tag.self || tag.distance <= this.detailRange.getValue() + (state.detail ? 2.0F : 0.0F);
      state.detail = detail;
      if (!this.armor.get() || !detail) {
         return;
      }

      if (this.heldItem.get() && !player.getMainHandItem().isEmpty()) {
         tag.items.add(player.getMainHandItem());
      }

      for (int index = 3; index >= 0; index--) {
         ItemStack stack = InventoryUtil.armor(player)[index];
         if (stack != null && !stack.isEmpty()) {
            tag.items.add(stack);
         }
      }

      if (this.gapples.get()) {
         tag.gapples = getGappleCount(player);
         tag.enchGapples = player instanceof RemotePlayer ? ItemDetector.getEnchGappleFromPlayer((RemotePlayer)player) : 0;
      }

      int iconCount = tag.items.size() + (tag.gapples > 0 ? 1 : 0) + (tag.enchGapples > 0 ? 1 : 0);
      if (iconCount > 0) {
         tag.icon = 14.0F * s;
         tag.iconGap = 3.0F * s;
         tag.rowPad = 6.0F * s;
         tag.rowHeight = tag.icon + 6.0F * s;
         tag.rowWidth = tag.rowPad * 2.0F + iconCount * tag.icon + (iconCount - 1) * tag.iconGap;
         tag.rowGap = 2.5F * s;
      }
   }

   private void renderApple(NameTags.Tag tag) {
      float s = this.scale.getValue();
      float panelX = tag.panelX;
      float panelY = tag.drawPanelY();
      Color bg = new Color(0, 0, 0, this.backgroundAlpha.getValue().intValue());
      if (this.background.get()) {
         RoundedUtil.drawRound(panelX, panelY, tag.panelWidth, tag.panelHeight, tag.panelHeight / 2.0F, bg);
      }

  // ---- 头像 + 血量环 ----
      if (tag.avatarSize > 0.0F) {
         float ax = panelX + tag.inset;
         float ay = panelY + tag.inset;
         float cx = ax + tag.avatarSize / 2.0F;
         float cy = ay + tag.avatarSize / 2.0F;
         float stroke = 1.6F * s;
         float face = tag.avatarSize;
         if (this.healthRing.get()) {
            float ringR = (tag.avatarSize - stroke) / 2.0F;
            drawArc(cx, cy, ringR, stroke, 1.0F, RING_TRACK);
            if (tag.healthPct > 0.005F) {
               drawArc(cx, cy, ringR, stroke, tag.healthPct, ringColor(tag.livePct));
            }

            face = tag.avatarSize - (stroke + 1.2F * s) * 2.0F;
         }

         if (this.avatar.get() && face > 2.0F) {
            this.drawFace(tag.player, cx - face / 2.0F, cy - face / 2.0F, face, tag.player.hurtTime / 10.0F);
         }
      }

  // ---- 名字 / 血量：血量是粗体白字，低于 30% 变 iOS 红；吸收与距离为灰色小字 ----
      float textY = panelY + tag.textOffsetY;
      float right = panelX + tag.panelWidth - tag.rightPad;
      tag.nameFont.drawStringWithShadow(tag.name, panelX + tag.nameX, textY, TEXT_PRIMARY);
      if (tag.infoText != null) {
         right -= tag.infoWidth;
         float infoY = textY + capBottom(tag.nameFont) - capBottom(tag.infoFont);
         tag.infoFont.drawString(tag.infoText, right, infoY, TEXT_SECONDARY);
         right -= 3.0F * s;
      }

      int hpColor = tag.livePct <= 0.3F ? IOS_RED.getRGB() : TEXT_PRIMARY;
      tag.valueFont.drawStringWithShadow(tag.hpText, right - tag.hpWidth, textY, hpColor);
      if (tag.rowWidth > 0.0F) {
         float rowY = panelY - tag.rowGap - tag.rowHeight;
         if (this.background.get()) {
            RoundedUtil.drawRound(tag.rowX, rowY, tag.rowWidth, tag.rowHeight, tag.rowHeight / 2.0F, bg);
         }

         this.renderItemRow(tag, rowY, s);
      }
   }

   private void renderItemRow(NameTags.Tag tag, float rowY, float s) {
      FontRenderer badgeFont = font(Fonts.interBold, 9.0F, s);
      float itemScale = tag.icon / 16.0F;
      float iconY = rowY + (tag.rowHeight - tag.icon) / 2.0F;
      float step = tag.icon + tag.iconGap;
      float x = tag.rowX + tag.rowPad;

      for (ItemStack stack : tag.items) {
         RenderUtil.renderItemStack(stack, x, iconY, itemScale);
         GlStateManager.disableDepth();
         GlStateManager.disableLighting();
         if (this.enchantLevels.get()) {
            int level = getEnchantBadgeLevel(stack);
            if (level > 0) {
               this.drawBadge(badgeFont, String.valueOf(level), x + tag.icon, iconY + tag.icon, s);
            } else if (stack.getCount() > 1) {
               this.drawBadge(badgeFont, String.valueOf(stack.getCount()), x + tag.icon, iconY + tag.icon, s);
            }
         }

  // 只在有损耗时出现一道细线：满耐久时什么都不画，保持干净
         if (this.durability.get() && stack.isDamageableItem() && stack.getMaxDamage() > 0 && stack.getDamageValue() > 0) {
            float pct = clamp01((float)(stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage());
            float barW = tag.icon - 3.0F * s;
            float barX = x + 1.5F * s;
            float barY = iconY + tag.icon + 1.0F * s;
            float barH = Math.max(1.0F, 1.2F * s);
            RoundedUtil.drawRound(barX, barY, barW, barH, barH / 2.0F, new Color(255, 255, 255, 40));
            RoundedUtil.drawRound(barX, barY, Math.max(barW * pct, barH), barH, barH / 2.0F, durabilityColor(pct));
         }

         x += step;
      }

      if (tag.gapples > 0) {
         RenderUtil.renderItemStack(gappleIcon(), x, iconY, itemScale);
         GlStateManager.disableDepth();
         GlStateManager.disableLighting();
         this.drawBadge(badgeFont, String.valueOf(tag.gapples), x + tag.icon, iconY + tag.icon, s);
         x += step;
      }

      if (tag.enchGapples > 0) {
         RenderUtil.renderItemStack(enchGappleIcon(), x, iconY, itemScale);
         GlStateManager.disableDepth();
         GlStateManager.disableLighting();
         this.drawBadge(badgeFont, String.valueOf(tag.enchGapples), x + tag.icon, iconY + tag.icon, s);
      }
   }

  /** 图标右下角的白色粗体小数字，0.5px 深色描边保证压在任何贴图上都清晰。 */
   private void drawBadge(FontRenderer font, String text, float iconRight, float iconBottom, float s) {
      float x = iconRight - font.getStringWidth(text) + 1.0F * s;
  // 数字底边压在图标内 0.5px，给下方的耐久细线留出空隙
      float y = iconBottom - 0.5F * s - capBottom(font);
      int outline = new Color(0, 0, 0, 210).getRGB();
      font.drawString(text, x - 0.5F, y, outline);
      font.drawString(text, x + 0.5F, y, outline);
      font.drawString(text, x, y - 0.5F, outline);
      font.drawString(text, x, y + 0.5F, outline);
      font.drawString(text, x, y, TEXT_PRIMARY);
   }

  /**
  * Activity 风格圆环：从 12 点方向顺时针扫过 progress，两端圆头。
  * 用三圈三角带（内羽化 / 实心 / 外羽化）画，边缘约 0.75 物理像素的渐隐做抗锯齿，不依赖 MSAA。
  */
   private void drawArc(float cx, float cy, float r, float stroke, float progress, Color color) {
      float sweep = 360.0F * clamp01(progress);
      float half = stroke / 2.0F;
  // one SDF ring quad (Draw2D MODE_ARC, anti-aliased edges) instead of 3 feathered triangle-strip bands:
  // with many players the strips were hundreds of legacy-GL triangles per ring every frame
      if (sweep > 0.0F && color.getAlpha() > 0) {
         wtf.moonlight.util.render.engine.Draw2D.arc(cx, cy, r + half, stroke, 0.0F, sweep, color.getRGB());
      }

      if (sweep < 359.0F) {
         double start = Math.toRadians(-90.0);
         double end = Math.toRadians(-90.0 + sweep);
         RoundedUtil.drawRound(cx + (float)Math.cos(start) * r - half, cy + (float)Math.sin(start) * r - half, stroke, stroke, half, color);
         RoundedUtil.drawRound(cx + (float)Math.cos(end) * r - half, cy + (float)Math.sin(end) * r - half, stroke, stroke, half, color);
      }
   }

  /**
  * 圆形头像（脸 + 帽子层），受伤时短暂偏红。
  * 直接用带 UV 的三角扇画出圆形几何，外缘一圈顶点 alpha 渐隐到 0 做抗锯齿；
  * 不走模板缓冲（模板裁剪在这条渲染路径上没生效，头像是方的，而且边缘有锯齿）。
  */
   private void drawFace(Player player, float x, float y, float size, float hurt) {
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
      RenderUtil.bindHeadTexture(((AbstractClientPlayer)player).getSkin().body().texturePath());
      this.drawFaceLayer(x, y, size, 8.0F, tint);
      if (player.isModelPartShown(net.minecraft.world.entity.player.PlayerModelPart.HAT)) {
         this.drawFaceLayer(x, y, size, 40.0F, tint);
      }

      GlStateManager.shadeModel(GL11.GL_FLAT);
      GlStateManager.enableAlpha();
      GlStateManager.enableCull();
      GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
      GlStateManager.resetColor();
   }

  /** 把皮肤贴图上 (u, 8) 起的 8x8 区域映射到圆内；u=8 为脸，u=40 为帽子层。 */
   private void drawFaceLayer(float x, float y, float size, float u, float tint) {
      int segments = 40;
      float r = size / 2.0F;
      float cx = x + r;
      float cy = y + r;
      float feather = Math.min(this.pixel, r * 0.25F);
      float inner = r - feather;
  // 皮肤贴图 64x64：脸区域 [u, u+8] x [8, 16]
      float u0 = u / 64.0F;
      float v0 = 8.0F / 64.0F;
      float span = 8.0F / 64.0F;
      GL11.glBegin(GL11.GL_TRIANGLE_FAN);
      GL11.glColor4f(1.0F, tint, tint, 1.0F);
      GL11.glTexCoord2f(u0 + span * 0.5F, v0 + span * 0.5F);
      GL11.glVertex2f(cx, cy);

      for (int i = 0; i <= segments; i++) {
         double angle = Math.PI * 2.0 * i / segments;
         float cos = (float)Math.cos(angle);
         float sin = (float)Math.sin(angle);
         float k = inner / r;
         GL11.glTexCoord2f(u0 + span * (0.5F + cos * 0.5F * k), v0 + span * (0.5F + sin * 0.5F * k));
         GL11.glVertex2f(cx + cos * inner, cy + sin * inner);
      }

      GL11.glEnd();
      GL11.glBegin(GL11.GL_TRIANGLE_STRIP);

      for (int i = 0; i <= segments; i++) {
         double angle = Math.PI * 2.0 * i / segments;
         float cos = (float)Math.cos(angle);
         float sin = (float)Math.sin(angle);
         float k = inner / r;
         GL11.glColor4f(1.0F, tint, tint, 1.0F);
         GL11.glTexCoord2f(u0 + span * (0.5F + cos * 0.5F * k), v0 + span * (0.5F + sin * 0.5F * k));
         GL11.glVertex2f(cx + cos * inner, cy + sin * inner);
         GL11.glColor4f(1.0F, tint, tint, 0.0F);
         GL11.glTexCoord2f(u0 + span * (0.5F + cos * 0.5F), v0 + span * (0.5F + sin * 0.5F));
         GL11.glVertex2f(cx + cos * r, cy + sin * r);
      }

      GL11.glEnd();
   }

  /** 与 iOS 电池/活动环一致的三段色：不做渐变，避免中间出现发灰的黄绿色。 */
   private static Color ringColor(float pct) {
      return pct > 0.5F ? IOS_GREEN : (pct > 0.25F ? IOS_ORANGE : IOS_RED);
   }

   private static Color durabilityColor(float pct) {
      return pct > 0.5F ? new Color(255, 255, 255, 220) : (pct > 0.25F ? IOS_ORANGE : IOS_RED);
   }

  /**
  * 按目标像素尺寸直接取字体，而不是 13px 字体再 glScale：字形纹理是 GL_NEAREST 采样，
  * 非 1.0 缩放下会锯齿/发虚。尺寸取整到 1px，限制缓存的字体纹理数量。
  */
   private static FontRenderer font(Fonts family, float baseSize, float scale) {
      return family.get(Math.max(6.0F, Math.round(baseSize * scale)));
   }

  // 以下两式由 Inter（Medium/SemiBold/Bold 同度量）在本项目 FontRenderer 的绘制偏移下实测拟合：
  // 返回值是相对 drawString(y) 的大写字母顶部 / 基线位置（屏幕像素），10~26px 误差 < 0.1px

  /** 护甲看保护、剑/斧看锋利、弓看力量：只显示对战斗判断最有用的那一项。 */
   private static int getEnchantBadgeLevel(ItemStack stack) {
      if (InventoryUtil.isArmor(stack)) {
         return InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(0), stack);
      } else if (InventoryUtil.isSword(stack) || InventoryUtil.isAxe(stack)) {
         return InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(16), stack);
      } else {
         return stack.getItem() instanceof BowItem ? InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(48), stack) : 0;
      }
   }

   private static int getGappleCount(Player player) {
  // 其他玩家的背包不会同步到客户端，只能通过持物检测获取金苹果数量（与 PlayerList 实现一致）
      if (player instanceof RemotePlayer) {
         return ItemDetector.getGappleFromPlayer((RemotePlayer)player);
      }

      int count = 0;

      for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
         if (stack != null && stack.getItem() == Items.GOLDEN_APPLE && stack.getDamageValue() == 0) {
            count += stack.getCount();
         }
      }

      return count;
   }

  // ================================================================ Modern（原版样式，保持第一次改动前的实现）

   private Map<Player, float[]> computeLayout() {
      Map<Player, float[]> layout = new LinkedHashMap<>();
      List<Player> players = new ArrayList<>();

      for (Player player : this.entityPosMap.keySet()) {
         if ((player != mc.player || !mc.options.getCameraType().isFirstPerson()) && player.isAlive()) {
            players.add(player);
         }
      }

      players.sort(
         Comparator.comparingDouble((Player p) -> this.entityPosMap.get(p)[1])
            .thenComparingDouble(p -> this.entityPosMap.get(p)[0])
      );
      List<float[]> placed = new ArrayList<>();
      ScaledResolution sr = new ScaledResolution(mc);
      float screenWidth = sr.getScaledWidth();
      float screenHeight = sr.getScaledHeight();

      for (Player player : players) {
         float[] positions = this.entityPosMap.get(player);
         float middle = positions[0] + (positions[2] - positions[0]) / 2.0F;
         float[] bounds = this.getPanelBounds(player, middle, positions[1]);
         if (bounds[0] + bounds[2] < 0.0F || bounds[0] > screenWidth || bounds[1] + bounds[3] < 0.0F || bounds[1] > screenHeight) {
            continue;
         }

         if (this.preventOverlap.get()) {
            boolean moved = true;
            int guard = 0;

            while (moved && guard++ < 100) {
               moved = false;

               for (float[] other : placed) {
                  if (intersects(bounds, other)) {
                     bounds[1] = other[1] + other[3] + 1.0F;
                     moved = true;
                  }
               }
            }

            placed.add(bounds);
         }

         layout.put(player, bounds);
      }

      return layout;
   }

   private static boolean intersects(float[] a, float[] b) {
      return a[0] < b[0] + b[2] && a[0] + a[2] > b[0] && a[1] < b[1] + b[3] && a[1] + a[3] > b[1];
   }

   private float[] getPanelBounds(Player player, float middle, float top) {
      NameTags.ModernLayout l = this.modernLayout(player);
      return new float[]{middle - l.width / 2.0F, top - l.height - 3.0F * this.scale.getValue(), l.width, l.height};
   }

  /**
  * Modern 布局（自上而下，全部水平居中）：药水图标 → 护甲图标 + 耐久线 → "名字 HP: 7.0" → 渐变血量条。
  * 默认不铺背景板，靠文字阴影保证可读。字体按目标像素尺寸直接取（不再 glScale），避免锯齿。
  */
   private NameTags.ModernLayout modernLayout(Player player) {
      float s = this.scale.getValue();
      NameTags.ModernLayout l = new NameTags.ModernLayout();
      l.font = font(Fonts.interMedium, 18.0F, s);
      float health = Math.round(Math.max(0.0F, player.getHealth()) * 10.0F) / 10.0F;
      String ircPrefix = wtf.moonlight.module.impl.misc.IRC.prefix(player.getGameProfile().name());
      l.text = (ircPrefix == null ? "" : ircPrefix) + RenderUtil.legacyText(player.getDisplayName()) + " §fHP: " + health;
      l.textWidth = l.font.getStringWidth(l.text);
      l.icon = 16.0F * s;
      l.gap = 4.0F * s;
      if (this.potions.get()) {
         for (MobEffectInstance effect : player.getActiveEffects()) {
  // 1.8 Potion.hasStatusIcon → 1.21 效果实例的 showIcon
            MobEffectInstance potion = effect;
            if (potion != null && potion.showIcon() && l.potions.size() < 6) {
               l.potions.add(potion);
            }
         }
      }

      if (this.armor.get()) {
         for (int index = 3; index >= 0; index--) {
            ItemStack stack = InventoryUtil.armor(player)[index];
            if (stack != null && !stack.isEmpty()) {
               l.items.add(stack);
            }
         }

         if (this.gapples.get()) {
            l.gapples = getGappleCount(player);
         }
      }

      int itemCount = l.items.size() + (l.gapples > 0 ? 1 : 0);
      l.potionRowWidth = rowWidth(l.potions.size(), l.icon, l.gap);
      l.itemRowWidth = rowWidth(itemCount, l.icon, l.gap);
      float pad = this.panel.get() ? 4.0F * s : 0.0F;
      float content = Math.max(l.textWidth, Math.max(l.potionRowWidth, l.itemRowWidth));
      float cursor = pad;
      if (!l.potions.isEmpty()) {
         l.potionY = cursor;
         cursor += l.icon + 2.5F * s;
      }

      if (itemCount > 0) {
         l.itemY = cursor;
         cursor += l.icon + (this.durability.get() ? 3.0F * s : 0.0F) + 2.5F * s;
      }

  // 文字按大写字母顶部对齐到 cursor（实测 Inter 字形度量），下方给下伸字母留余量
      l.textY = cursor - capTop(l.font);
      cursor += capBottom(l.font) - capTop(l.font) + 0.11F * l.font.getSize();
      if (this.healthBar.get()) {
         cursor += 1.5F * s;
         l.healthBarY = cursor;
         cursor += 2.5F * s;
      }

      if (this.armorBar.get()) {
         cursor += this.healthBar.get() ? 1.0F * s : 1.5F * s;
         l.armorBarY = cursor;
         cursor += 1.5F * s;
      }

      l.barWidth = content;
      l.width = content + pad * 2.0F;
      l.height = cursor + pad;
      return l;
   }

   private static float rowWidth(int count, float icon, float gap) {
      return count <= 0 ? 0.0F : count * icon + (count - 1) * gap;
   }

   private static int getArmorValue(Player player) {
      int value = 0;

      for (int index = 0; index < 4; index++) {
         ItemStack stack = InventoryUtil.armor(player)[index];
         if (stack != null && InventoryUtil.isArmor(stack)) {
  // 1.8 ItemArmor.damageReduceAmount → 1.21 物品自带的 armor 属性修饰值
            for (ItemAttributeModifiers.Entry entry : stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers()) {
               if (entry.attribute().value() == Attributes.ARMOR.value()) {
                  value += (int)entry.modifier().amount();
               }
            }
         }
      }

      return value;
   }

   private void renderModern(Player player, float[] bounds) {
      NameTags.ModernLayout l = this.modernLayout(player);
      float s = this.scale.getValue();
      float x = bounds[0];
      float y = bounds[1];
      float middle = x + bounds[2] / 2.0F;
      if (this.panel.get()) {
         RoundedUtil.drawRound(x, y, bounds[2], bounds[3], 4.0F * s, new Color(13, 16, 23, 130));
      }

  // ---- 药水图标（原版背包贴图里的状态图标） ----
      if (!l.potions.isEmpty()) {
         float px = middle - l.potionRowWidth / 2.0F;
         GlStateManager.enableTexture2D();
         GlStateManager.enableBlend();
         OpenGlHelper.glBlendFunc(770, 771, 1, 0);
         GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);

         for (MobEffectInstance potion : l.potions) {
  // 1.8 从 inventoryBackground 贴图按 getStatusIconIndex 取 18x18 图标；1.21 每个效果是单独的 GUI sprite
            GlStateManager.pushMatrix();
            GlStateManager.translate(px, y + l.potionY, 0.0F);
            GlStateManager.scale(l.icon / 18.0F, l.icon / 18.0F, 1.0F);
            EffectUtil.drawIcon(potion, 0.0F, 0.0F, 18);
            GlStateManager.popMatrix();
            px += l.icon + l.gap;
         }
      }

  // ---- 护甲图标 + 白色耐久线 ----
      FontRenderer badgeFont = font(Fonts.interBold, 10.0F, s);
      float ix = middle - l.itemRowWidth / 2.0F;
      float iy = y + l.itemY;

      for (ItemStack stack : l.items) {
         RenderUtil.renderItemStack(stack, ix, iy, s);
         GlStateManager.disableDepth();
         GlStateManager.disableLighting();
         if (this.enchantLevels.get()) {
            int protection = InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(0), stack);
            if (protection > 0) {
               this.drawCornerBadge(badgeFont, String.valueOf(protection), ix + l.icon, iy + l.icon, s, getProtectionColor(protection));
            }
         }

         if (this.durability.get() && stack.getMaxDamage() > 0) {
            float pct = clamp01((float)(stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage());
            float barX = ix + 1.0F * s;
            float barW = l.icon - 2.0F * s;
            float barY = iy + l.icon + 1.5F * s;
            float barH = Math.max(1.0F, 1.5F * s);
            RenderUtil.drawRect(barX, barY, barW, barH, new Color(0, 0, 0, 120).getRGB());
            if (pct > 0.0F) {
               RenderUtil.drawRect(barX, barY, Math.max(barW * pct, 1.0F), barH, pct > 0.3F ? 0xFFFFFFFF : new Color(255, 95, 95).getRGB());
            }
         }

         ix += l.icon + l.gap;
      }

      if (l.gapples > 0) {
         RenderUtil.renderItemStack(gappleIcon(), ix, iy, s);
         GlStateManager.disableDepth();
         GlStateManager.disableLighting();
         this.drawCornerBadge(badgeFont, String.valueOf(l.gapples), ix + l.icon, iy + l.icon, s, 0xFFFFFFFF);
      }

  // ---- 名字 HP ----
      l.font.drawStringWithShadow(l.text, middle - l.textWidth / 2.0F, y + l.textY, -1);
  // ---- 血量条（默认跟随 Interface 主题色渐变） / 护甲条 ----
      int armorValue = getArmorValue(player);
      float[] barAnim = this.barAnimMap.computeIfAbsent(player, p -> new float[]{p.getHealth(), (float)getArmorValue(p)});
      barAnim[0] = RenderUtil.animate(barAnim[0], player.getHealth(), 8.0F);
      barAnim[1] = armorValue <= 0 ? 0.0F : RenderUtil.animate(barAnim[1], (float)armorValue, 8.0F);
      float barX = middle - l.barWidth / 2.0F;
      Color track = new Color(255, 255, 255, 45);
      if (this.healthBar.get()) {
         float h = 2.5F * s;
         float pct = clamp01(barAnim[0] / Math.max(1.0F, player.getMaxHealth()));
         RoundedUtil.drawRound(barX, y + l.healthBarY, l.barWidth, h, h / 2.0F, track);
         if (pct > 0.0F) {
            float fill = Math.max(l.barWidth * pct, h);
            if (this.healthBarSync.get()) {
               Interface ui = this.getModule(Interface.class);
               RoundedUtil.drawGradientHorizontal(barX, y + l.healthBarY, fill, h, h / 2.0F, new Color(ui.color(0)), new Color(ui.color(90)));
            } else {
               RoundedUtil.drawRound(barX, y + l.healthBarY, fill, h, h / 2.0F, this.healthColor.getValue());
            }
         }
      }

      if (this.armorBar.get()) {
         float h = 1.5F * s;
         float pct = armorValue <= 0 ? 0.0F : clamp01(barAnim[1] / 20.0F);
         RoundedUtil.drawRound(barX, y + l.armorBarY, l.barWidth, h, h / 2.0F, track);
         if (pct > 0.0F) {
            RoundedUtil.drawRound(barX, y + l.armorBarY, Math.max(l.barWidth * pct, h), h, h / 2.0F, this.armorColor.getValue());
         }
      }
   }

  /** 图标右下角的小数字（保护等级 / 金苹果数量），0.5px 深色描边，按像素尺寸取字不缩放。 */
   private void drawCornerBadge(FontRenderer font, String text, float iconRight, float iconBottom, float s, int fillColor) {
      float x = iconRight - font.getStringWidth(text) - 0.5F * s;
      float y = iconBottom - 0.5F * s - capBottom(font);
      int outline = new Color(0, 0, 0, 210).getRGB();
      font.drawString(text, x - 0.5F, y, outline);
      font.drawString(text, x + 0.5F, y, outline);
      font.drawString(text, x, y - 0.5F, outline);
      font.drawString(text, x, y + 0.5F, outline);
      font.drawString(text, x, y, fillColor);
   }

   private static int getProtectionColor(int level) {
      switch (level) {
         case 1:
            return new Color(255, 255, 255).getRGB();
         case 2:
            return new Color(85, 255, 85).getRGB();
         case 3:
            return new Color(85, 255, 255).getRGB();
         case 4:
            return new Color(255, 85, 85).getRGB();
         default:
            return new Color(255, 255, 85).getRGB();
      }
   }

   private static class ModernLayout {
      final List<MobEffectInstance> potions = new ArrayList<>(6);
      final List<ItemStack> items = new ArrayList<>(4);
      FontRenderer font;
      String text;
      float textWidth;
      float icon;
      float gap;
      int gapples;
      float potionRowWidth;
      float itemRowWidth;
      float potionY;
      float itemY;
      float textY;
      float healthBarY;
      float armorBarY;
      float barWidth;
      float width;
      float height;
   }

  /** 跨帧保留的每玩家状态：缓动中的血量、堆叠偏移、装备胶囊滞回。 */
   private static class TagState {
      float health;
      float offset;
      boolean placed;
      boolean detail = true;

      TagState(Player player) {
         this.health = 0.0F;
      }
   }

  /** 单帧排版结果，Shader2D 与 Render2D 共用。坐标均为屏幕像素，面板内的偏移相对胶囊左上角。 */
   private static class Tag {
      final Player player;
      final NameTags.TagState state;
      final List<ItemStack> items = new ArrayList<>(5);
      boolean target;
      boolean self;
      float distance;
      FontRenderer nameFont;
      FontRenderer valueFont;
      FontRenderer infoFont;
      String name;
      String hpText;
      String infoText;
      float nameWidth;
      float hpWidth;
      float infoWidth;
      float healthPct;
      float livePct;
      int gapples;
      int enchGapples;
      float inset;
      float avatarSize;
      float nameX;
      float rightPad;
      float textOffsetY;
      float panelX;
      float panelWidth;
      float panelHeight;
      float icon;
      float iconGap;
      float rowPad;
      float rowX;
      float rowWidth;
      float rowHeight;
      float rowGap;
      float blockX;
      float blockWidth;
      float blockHeight;
      float naturalTop;

      Tag(Player player, NameTags.TagState state) {
         this.player = player;
         this.state = state;
      }

  /** 名字胶囊在整块（装备胶囊 + 名字胶囊）的底部。 */
      float drawPanelY() {
         return this.naturalTop + this.state.offset + this.blockHeight - this.panelHeight;
      }
   }

   private static ItemStack gappleIcon() {
      if (gappleIcon == null) {
         gappleIcon = new ItemStack(Items.GOLDEN_APPLE);
      }
      return gappleIcon;
   }

   private static ItemStack enchGappleIcon() {
      if (enchGappleIcon == null) {
         enchGappleIcon = new ItemStack(Items.ENCHANTED_GOLDEN_APPLE);
      }
      return enchGappleIcon;
   }
}
