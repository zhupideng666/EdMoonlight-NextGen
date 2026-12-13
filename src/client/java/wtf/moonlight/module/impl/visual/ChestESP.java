package wtf.moonlight.module.impl.visual;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.TrappedChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.BlendFactor;

import com.cubk.EventTarget;
import java.awt.Color;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import wtf.moonlight.module.values.ModeNames;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.player.ChestStealer;
import wtf.moonlight.module.impl.visual.classic.ClassicBlockESP;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.player.BlockUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.engine.Draw3D;
import wtf.moonlight.util.render.engine.PostFx;
import wtf.moonlight.util.render.engine.Projection;
import static wtf.moonlight.util.render.MoonDraw.capTop;
import static wtf.moonlight.util.render.MoonDraw.capBottom;

/**
 * Glass（默认）：只有 GlowESP 式轮廓辉光（剪影遮罩 → 双向高斯 → 只在剪影外叠加，按每个箱子自己的颜色，透视），
 * 可选纯色填充（默认关），
 * 头顶一枚毛玻璃胶囊（PostProcessing 的 Blur/Shadow 遮罩）：类型色圆点 + 名字 + 距离；
 * 大箱子合成一个框，末影箱紫色、陷阱箱橙红，开过的箱子整体变暗换 Opened Color。
 * 其余模式是旧版，保留给旧配置。
 */
@ModuleInfo(
   name = "ChestESP",
   category = Categor.Visual
)
public class ChestESP extends Module {
   public final ListValue mode = new ListValue("Mode", new String[]{"Glass", "Default", "Box (Classic)", "2D (Classic)", "Outline (Classic)"}, "Glass", this);
   public final BoolValue outline = new BoolValue("Outline", false, this, () -> this.mode.is("Default"));
   public final BoolValue filled = new BoolValue("Filled", true, this, () -> this.mode.is("Default"));
  // Classic BlockESP 的 Rainbow（只在 Classic 模式下显示）
   public final BoolValue rainbow = new BoolValue("Rainbow", false, this, () -> ModeNames.hasTag(this.mode.getValue(), ModeNames.TAG_CLASSIC));
   public final BoolValue fill = new BoolValue("Fill", false, this, this::glass);
   public final SliderValue fillAlpha = new SliderValue("Fill Alpha", 0.25F, 0.05F, 0.8F, 0.01F, this, () -> this.glass() && this.fill.get());
   public final BoolValue glow = new BoolValue("Glow", true, this, this::glass);
   public final SliderValue glowRadius = new SliderValue("Glow Radius", 8.0F, 2.0F, 20.0F, 1.0F, this, () -> this.glass() && this.glow.get());
   public final SliderValue glowExposure = new SliderValue("Glow Exposure", 1.8F, 0.5F, 3.5F, 0.1F, this, () -> this.glass() && this.glow.get());
   public final BoolValue labels = new BoolValue("Labels", true, this, this::glass);
   public final BoolValue blur = new BoolValue("Blur", true, this, () -> this.glass() && this.labels.get());
   public final SliderValue labelRange = new SliderValue("Label Range", 48.0F, 8.0F, 128.0F, 1.0F, this, () -> this.glass() && this.labels.get());
   public final BoolValue syncColor = new BoolValue("Sync Color", false, this);
   public final ColorValue color = new ColorValue("Color", new Color(255, 255, 128, 150), this, () -> !this.syncColor.get());
   public final ColorValue openedColor = new ColorValue("Opened Color", new Color(255, 0, 0, 50), this);

   private static final int ENDER = 0xB06CFF;
   private static final int TRAPPED = 0xFF6A3D;

  /** glBlendFunc(770, 771, 1, 0)，同 GlowESP */
   private static final BlendFunction BLEND = new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE_MINUS_SRC_ALPHA, BlendFactor.ONE, BlendFactor.ZERO);
   private static final RenderPipeline BLUR = PostFx.pipeline("chestesp_blur", "InSampler");
   private static final RenderPipeline COMPOSITE = PostFx.blended("chestesp_glow", BLEND, "InSampler", "MaskSampler");

   private final List<Target> targets = new ArrayList<>();
   private final List<AABB> glowBoxes = new ArrayList<>();
   private final List<Integer> glowColors = new ArrayList<>();
   private RenderTarget mask;
   private RenderTarget blurA;
   private RenderTarget blurB;

   private boolean glass() {
      return this.mode.is("Glass");
   }

   @Override
   public void onDisable() {
      this.targets.clear();
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      this.targets.clear();
      if (mc.player == null || mc.level == null) {
         return;
      }

      Set<BlockPos> openedChest = ChestStealer.getOpenedChest();
      if (this.glass()) {
         this.renderGlass(openedChest);
         return;
      }

      if (!this.mode.is("Default")) {
  // Classic BlockESP 的渲染方式，对象换成箱子 / 末影箱（BlockID / Radius 搜索不需要）
         Color base = this.rainbow.get() ? ClassicBlockESP.rainbow() : (this.syncColor.get() ? new Color(this.getModule(Interface.class).color(0), true) : this.color.getValue());

         for (BlockEntity tileEntity : BlockUtil.blockEntities()) {
            if ((tileEntity instanceof ChestBlockEntity || tileEntity instanceof EnderChestBlockEntity) && !tileEntity.isRemoved()) {
               ClassicBlockESP.render(this.mode.getValue(), tileEntity.getBlockPos(), openedChest.contains(tileEntity.getBlockPos()) ? this.openedColor.getValue() : base);
            }
         }

         return;
      }

      for (BlockEntity tileEntity : BlockUtil.blockEntities()) {
         if ((tileEntity instanceof ChestBlockEntity || tileEntity instanceof EnderChestBlockEntity)
            && !tileEntity.isRemoved()
            && mc.level.getBlockState(tileEntity.getBlockPos()) != null) {
            if (openedChest.contains(tileEntity.getBlockPos())) {
               RenderUtil.renderBlock(tileEntity.getBlockPos(), this.openedColor.getValue().getRGB(), this.outline.get(), this.filled.get());
            } else if (this.syncColor.get()) {
               RenderUtil.renderBlock(tileEntity.getBlockPos(), this.getModule(Interface.class).color(0), this.outline.get(), this.filled.get());
            } else {
               RenderUtil.renderBlock(tileEntity.getBlockPos(), this.color.getValue().getRGB(), this.outline.get(), this.filled.get());
            }
         }
      }
   }

  // ------------------------------------------------------------------ Glass: world

   private void renderGlass(Set<BlockPos> openedChest) {
      int themeRgb = (this.syncColor.get() ? this.getModule(Interface.class).color(0) : this.color.getValue().getRGB()) & 0xFFFFFF;
      int openedRgb = this.openedColor.getValue().getRGB() & 0xFFFFFF;
      Set<BlockPos> done = new HashSet<>();
      this.glowBoxes.clear();
      this.glowColors.clear();
      double px = mc.player.getX(), py = mc.player.getEyeY(), pz = mc.player.getZ();

      for (BlockEntity be : BlockUtil.blockEntities()) {
         if (be.isRemoved() || !(be instanceof ChestBlockEntity || be instanceof EnderChestBlockEntity)) {
            continue;
         }

         BlockPos pos = be.getBlockPos();
         if (!done.add(pos)) {
            continue;
         }

  // 箱子模型 1..15 × 0..14 像素
         AABB box = new AABB(pos.getX() + 0.0625, pos.getY(), pos.getZ() + 0.0625, pos.getX() + 0.9375, pos.getY() + 0.875, pos.getZ() + 0.9375);
         boolean opened = openedChest.contains(pos);
         boolean large = false;
         BlockPos partner = this.partner(pos);
         if (partner != null) {
            done.add(partner);
            opened |= openedChest.contains(partner);
            large = true;
            box = box.minmax(new AABB(partner.getX() + 0.0625, partner.getY(), partner.getZ() + 0.0625, partner.getX() + 0.9375, partner.getY() + 0.875, partner.getZ() + 0.9375));
         }

         String name;
         int rgb;
         if (be instanceof EnderChestBlockEntity) {
            name = "Ender Chest";
            rgb = ENDER;
         } else if (be instanceof TrappedChestBlockEntity) {
            name = large ? "Large Trapped Chest" : "Trapped Chest";
            rgb = TRAPPED;
         } else {
            name = large ? "Large Chest" : "Chest";
            rgb = themeRgb;
         }

         if (opened) {
            rgb = openedRgb;
         }

         double cx = (box.minX + box.maxX) / 2.0, cz = (box.minZ + box.maxZ) / 2.0;
         double dist = Math.sqrt((cx - px) * (cx - px) + (box.minY + 0.5 - py) * (box.minY + 0.5 - py) + (cz - pz) * (cz - pz));
         if (this.fill.get()) {
  // 可选：纯色半透明填充（不渐变、不描边）
            Draw3D.filledBox(box, argb(rgb, this.fillAlpha.getValue() * (opened ? 0.45F : 1.0F)));
         }
         this.glowBoxes.add(box);
  // 遮罩必须不透明（合成时据此挖掉箱子内部）；开过的箱子用更暗的颜色，光晕自然更弱
         this.glowColors.add(0xFF000000 | (opened ? darken(rgb) : rgb));
         this.targets.add(new Target(cx, box.maxY, cz, name, rgb, opened, dist));
      }

      Draw3D.additive(false);
      if (this.glow.get() && !this.glowBoxes.isEmpty()) {
         this.renderGlow();
      }
   }

  /** GlowESP 式辉光：箱子剪影画进遮罩，横竖两遍高斯，只在剪影外按各自颜色叠到画面上。 */
   private void renderGlow() {
      RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
      this.mask = PostFx.ensure(this.mask, "chestesp mask", main.width, main.height);
      this.blurA = PostFx.ensure(this.blurA, "chestesp blur a", main.width, main.height);
      this.blurB = PostFx.ensure(this.blurB, "chestesp blur b", main.width, main.height);
      PostFx.clear(this.mask);
      boolean depth = Draw3D.isDepthTest();
      Draw3D.depthTest(false);
      Draw3D.additive(false);
      Draw3D.target(this.mask);
      for (int i = 0; i < this.glowBoxes.size(); i++) {
         Draw3D.filledBox(this.glowBoxes.get(i), this.glowColors.get(i));
      }
      Draw3D.target(null);
      Draw3D.depthTest(depth);

      float r = this.glowRadius.getValue();
      PostFx.clear(this.blurA);
      PostFx.run(BLUR, this.blurA, new float[]{1.0F / main.width, 1.0F / main.height, 1.0F, 0.0F, r, 0, 0, 0}, false, "InSampler", this.mask.getColorTextureView());
      PostFx.clear(this.blurB);
      PostFx.run(BLUR, this.blurB, new float[]{1.0F / main.width, 1.0F / main.height, 0.0F, 1.0F, r, 0, 0, 0}, false, "InSampler", this.blurA.getColorTextureView());
      PostFx.run(COMPOSITE, main, new float[]{0, 0, 0, 0, this.glowExposure.getValue(), 0, 0, 0}, false,
         "InSampler", this.blurB.getColorTextureView(), "MaskSampler", this.mask.getColorTextureView());
   }

  /** 只认真正连在一起的另一半（同方块、同朝向、类型相反）。 */
   private BlockPos partner(BlockPos pos) {
      BlockState state = mc.level.getBlockState(pos);
      if (!(state.getBlock() instanceof ChestBlock) || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) {
         return null;
      }

      BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
      BlockState os = mc.level.getBlockState(other);
      return os.getBlock() == state.getBlock()
         && os.getValue(ChestBlock.FACING) == state.getValue(ChestBlock.FACING)
         && os.getValue(ChestBlock.TYPE) == state.getValue(ChestBlock.TYPE).getOpposite() ? other : null;
   }

  // ------------------------------------------------------------------ Glass: labels

   @EventTarget
   public void onShader2D(Shader2DEvent event) {
      if (!this.glass() || !this.labels.get() || !this.blur.get()) {
         return;
      }

      for (Label l : this.layout()) {
         if (l.alpha > 0.6F) {
            RoundedUtil.drawRound(l.x, l.y, l.w, l.h, l.h / 2.0F, Color.BLACK);
         }
      }
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      if (!this.glass() || !this.labels.get()) {
         return;
      }

      for (Label l : this.layout()) {
         float a = l.alpha;
         Target t = l.target;
  // 半透明深色玻璃底 + 顶部一条高光
         RoundedUtil.drawRound(l.x, l.y, l.w, l.h, l.h / 2.0F, new Color(12, 12, 18, (int) ((this.blur.get() ? 95 : 150) * a)));
         RoundedUtil.drawRound(l.x + l.h * 0.35F, l.y + 0.5F, l.w - l.h * 0.7F, 0.8F * l.s, 0.4F * l.s, new Color(255, 255, 255, (int) (28 * a)));

  // 类型色圆点（带一圈柔光）
         float dot = 5.0F * l.s;
         float dx = l.x + l.h / 2.0F - dot / 2.0F;
         float dy = l.y + (l.h - dot) / 2.0F;
         RoundedUtil.drawRound(dx - 2.0F * l.s, dy - 2.0F * l.s, dot + 4.0F * l.s, dot + 4.0F * l.s, (dot + 4.0F * l.s) / 2.0F, new Color(argb(t.rgb, 0.25F * a), true));
         RoundedUtil.drawRound(dx, dy, dot, dot, dot / 2.0F, new Color(argb(lighten(t.rgb), a), true));

         FontRenderer nf = l.nameFont;
         float capH = capBottom(nf) - capTop(nf);
         float textY = l.y + (l.h - capH) / 2.0F - capTop(nf);
         float baseline = textY + capBottom(nf);
         float tx = l.x + l.h;
         nf.drawString(t.name, tx, textY, argb(0xFFFFFF, (t.opened ? 0.6F : 0.95F) * a));
         tx += l.nameWidth + 5.0F * l.s;
         l.infoFont.drawString(l.info, tx, baseline - capBottom(l.infoFont), argb(t.opened ? 0xFFFFFF : lighten(t.rgb), (t.opened ? 0.45F : 0.8F) * a));
      }
   }

  /** 投影 + 排版；远的先画，近的压在上面。Shader2D 和 Render2D 各算一次，量很小。 */
   private List<Label> layout() {
      List<Label> out = new ArrayList<>();
      float range = this.labelRange.getValue();
      List<Target> sorted = new ArrayList<>(this.targets);
      sorted.sort((a, b) -> Double.compare(b.dist, a.dist));
      for (Target t : sorted) {
         if (t.dist > range) {
            continue;
         }

         float[] p = Projection.project2D(t.x, t.y + 0.28, t.z);
         if (p == null) {
            continue;
         }

         Label l = new Label();
         l.target = t;
         l.s = clamp(1.15F - (float) t.dist / 40.0F, 0.72F, 1.0F);
  // 靠近范围边缘淡出
         l.alpha = clamp((range - (float) t.dist) / 6.0F, 0.0F, 1.0F);
         if (l.alpha <= 0.02F) {
            continue;
         }

         l.nameFont = Fonts.interSemiBold.get(Math.max(6.0F, Math.round(11.0F * l.s)));
         l.infoFont = Fonts.interMedium.get(Math.max(6.0F, Math.round(9.0F * l.s)));
         l.info = t.opened ? "Opened" : Math.round(t.dist) + "m";
         l.nameWidth = l.nameFont.getStringWidth(t.name);
         l.h = 16.0F * l.s;
         l.w = l.h + l.nameWidth + 5.0F * l.s + l.infoFont.getStringWidth(l.info) + l.h * 0.55F;
         l.x = Math.round(p[0] - l.w / 2.0F);
         l.y = Math.round(p[1] - l.h);
         out.add(l);
      }

  // 防重叠：近的先占位，远的往上推；推了 3 层还挤的不画
      List<Label> placed = new ArrayList<>();
      for (int i = out.size() - 1; i >= 0; i--) {
         Label l = out.get(i);
         float gap = 2.0F * l.s;
         int pushes = 0;
         boolean moved = true;
         for (int guard = 0; moved && guard < 32; guard++) {
            moved = false;
            for (Label o : placed) {
               if (l.x < o.x + o.w && l.x + l.w > o.x && l.y < o.y + o.h + gap && l.y + l.h + gap > o.y) {
                  l.y = o.y - l.h - gap;
                  moved = true;
                  pushes++;
               }
            }
         }

         if (pushes > 3) {
            out.remove(i);
         } else {
            placed.add(l);
         }
      }

      return out;
   }

  // ------------------------------------------------------------------ helpers

   private static int argb(int rgb, float alpha) {
      int a = Math.max(4, Math.min(255, (int) (alpha * 255.0F)));
      return a << 24 | rgb & 0xFFFFFF;
   }

   private static int darken(int rgb) {
      return (rgb >> 16 & 255) * 55 / 100 << 16 | (rgb >> 8 & 255) * 55 / 100 << 8 | (rgb & 255) * 55 / 100;
   }

   private static int lighten(int rgb) {
      int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
      r += (255 - r) * 35 / 100;
      g += (255 - g) * 35 / 100;
      b += (255 - b) * 35 / 100;
      return r << 16 | g << 8 | b;
   }

   private static float clamp(float v, float min, float max) {
      return Math.max(min, Math.min(max, v));
   }

  // Inter 在本项目 FontRenderer 下的大写字母顶部 / 基线（同 ItemESP）

   private record Target(double x, double y, double z, String name, int rgb, boolean opened, double dist) {
   }

   private static final class Label {
  // out 列表远→近：画的时候近的压在上面，排版时倒序遍历让近的先占位
      Target target;
      float x, y, w, h, s, alpha, nameWidth;
      FontRenderer nameFont, infoFont;
      String info;
   }
}
