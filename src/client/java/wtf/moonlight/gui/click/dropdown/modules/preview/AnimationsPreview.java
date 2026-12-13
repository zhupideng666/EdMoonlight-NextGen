package wtf.moonlight.gui.click.dropdown.modules.preview;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix4f;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.module.impl.visual.Animations;
import wtf.moonlight.util.render.engine.Offscreen;
import wtf.moonlight.util.render.legacy.Framebuffer;
import wtf.moonlight.util.render.legacy.OpenGlHelper;

/**
 * Animations：真·第一人称。用游戏自己的 ItemRenderer.renderItemInFirstPerson 画一把钻石剑（透视 70°，视口 = 舞台），
 * 所以 Block Anim / Swing Anim / Scale / Item-XYZ / Block-XYZ / Swing Slowdown / Cancel Equip 全部是游戏内同一份代码在算。
 * 动作循环：Auto = 先挥剑 1.6 秒（Swing Anim），再按住防砍边防边挥 2.4 秒（Block Anim）；也可以用胶囊锁定只看挥剑 / 只看防砍。
 * 渲染期间临时改的字段（手持物、切换进度、挥手进度、使用中计数、视角 / 手臂朝向）全部在 finally 里还原。
 */
final class AnimationsPreview extends Preview {
   private static final String[] PHASES = {"Swing", "Block", "Auto"};
   private static final float AUTO_SWING = 1.6F;
   private static final float AUTO_CYCLE = 4.0F;
   private static final int[] DEBUG_ONCE = {0};
   private final Animations anim;
   private final ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
   private final long start = System.currentTimeMillis();
  /** 0 = Swing、1 = Block、2 = Auto（与胶囊序号一致）。 */
   private int phase = 2;
   private boolean blockingNow;

   AnimationsPreview(Animations anim) {
      super(anim);
      this.anim = anim;
   }

   @Override
   public float height() {
      return 150.0F;
   }

   @Override
   public String subtitle() {
      return this.anim.type.getValue() + "  ·  " + this.anim.swingAnim.getValue();
   }

   @Override
   public String[] chips() {
      return PHASES;
   }

   @Override
   public boolean chipActive(int i) {
      return this.phase == i;
   }

   @Override
   public void chipClicked(int i) {
      this.phase = i;
   }

   @Override
   public void draw(Stage s) {
      Minecraft mc = Minecraft.getInstance();
      LocalPlayer p = mc.player;
      if (p == null || mc.level == null || !OpenGlHelper.isFramebufferEnabled()) {
         DropdownFont label = DropdownStyle.label();
         String t = "Join a world to preview";
         label.drawString(t, s.cx() - label.getStringWidth(t) / 2.0F, DropdownStyle.textY(label, s.cy()), DropdownStyle.TEXT_FAINT.getRGB());
         return;
      }

      float t = (System.currentTimeMillis() - this.start) / 1000.0F;
      boolean blocking;
      if (this.phase == 0) {
         blocking = false;
      } else if (this.phase == 1) {
         blocking = true;
      } else {
         blocking = t % AUTO_CYCLE >= AUTO_SWING;
      }

      this.blockingNow = blocking;
  // 连点：每次挥手持续 swingEnd tick（同 LivingEntity.getArmSwingAnimationEnd 的 Swing Slowdown 换算），中间空 1 tick 再挥
      float swingEnd = Math.max(1.0F, 6.0F * (-this.anim.swingSpeed.getValue() / 100.0F + 1.0F));
      float period = (swingEnd + 1.0F) / 20.0F;
      float phaseT = t % period / (swingEnd / 20.0F);
      float swing = phaseT < 1.0F ? phaseT : 0.0F;
      this.renderHand(s, mc, p, blocking, swing);
      DropdownFont small = DropdownStyle.small();
      small.drawString(blocking ? "Blocking" : "Swinging", s.x + 8.0F, DropdownStyle.textY(small, s.y + s.h - 8.0F), DropdownStyle.TEXT_FAINT.getRGB());
   }

   @Override
   public String hint() {
      return null;
   }

  /**
  * EdMoonlight 26.2：1.8 临时改写 ItemRenderer / 玩家字段后调 renderItemInFirstPerson；
  * 26.2 直接用 Animations 的第一人称渲染（同游戏里的那条路径），透视投影只覆盖舞台这一块。
  */
   private void renderHand(Stage s, Minecraft mc, LocalPlayer p, boolean blocking, float swing) {
      Framebuffer fb = Scene.fbo();
      float ps = s.gui.getPixelScale();
      int fw = fb.framebufferWidth;
      int fh = fb.framebufferHeight;
      int vx = Math.round(s.x * ps);
      int vw = Math.max(1, Math.round(s.w * ps));
      int vh = Math.max(1, Math.round(s.h * ps));
      int vy = mc.getWindow().getHeight() - Math.round((s.y + s.gui.getDrawOffsetY()) * ps) - vh;
  // gluPerspective(70, vw / vh, 0.05, 100) into the viewport (vx, vy, vw, vh) of the window-sized target
  // (26.2 depth is reversed: near / far swapped like Projection.getMatrix)
      Matrix4f projection = new Matrix4f()
         .translate((2.0F * vx + vw) / fw - 1.0F, (2.0F * vy + vh) / fh - 1.0F, 0.0F)
         .scale((float)vw / fw, (float)vh / fh, 1.0F)
         .mul(new Matrix4f().setPerspective((float)Math.toRadians(70.0), (float)vw / vh, 100.0F, 0.05F,
            RenderSystem.getDevice().getDeviceInfo().isZZeroToOne()));
      fb.framebufferClear();
      if (Boolean.getBoolean("edmoonlight.gametest.debug") && DEBUG_ONCE[0]++ < 3) {
         wtf.moonlight.Client.LOGGER.info("[AnimPreview] stage={},{} {}x{} ps={} off={} vp={},{} {}x{} fb={}x{} win={}x{}", s.x, s.y, s.w, s.h, ps,
            s.gui.getDrawOffsetY(), vx, vy, vw, vh, fw, fh, mc.getWindow().getWidth(), mc.getWindow().getHeight());
      }
      Offscreen.beginPerspective(fb.target(), projection);
      try {
         PoseStack pose = new PoseStack();
  // Item-XYZ / Block-XYZ 在游戏里只在“真的手持物品 / 手持剑防砍”时平移；预览里没拿剑时手动补上（前面的旋转都是单位阵，平移可交换）
         if (p.getMainHandItem().isEmpty()) {
            pose.translate(this.anim.itemXValue.getValue(), this.anim.itemYValue.getValue(), this.anim.itemZValue.getValue());
            if (blocking) {
               pose.translate(this.anim.blockXValue.getValue(), this.anim.blockYValue.getValue(), this.anim.blockZValue.getValue());
            }
         }

  // 切换动画走完（equipProgress = 0）、正视前方、不开光照图（剑按满亮度画）：都由 renderPreview 的参数给定，不改玩家字段
         this.anim.renderPreview(p, this.sword, swing, blocking, pose);
      } finally {
         Framebuffer.bindMain();
      }

      SceneComposite.draw(s, fb);
   }
}
