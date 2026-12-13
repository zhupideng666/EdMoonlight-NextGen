package wtf.moonlight.gui.click.dropdown.modules.preview;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.OpenGlHelper;
import wtf.moonlight.util.render.legacy.Framebuffer;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.util.render.RenderUtil;

/**
 * 3D 小舞台：一个可拖动转视角的“模型空间”（原点 = 玩家脚底，单位 = 格；x 右、y 上、z 朝镜头），
 * 里面可以画玩家自己（{@link ScenePose}）和任意 3D 效果。内容先画进离屏帧缓冲（带深度：效果会被身体正确遮挡），
 * 再按物理像素贴回舞台，所以能随卡片淡入淡出、被设置栏裁剪。帧缓冲所有预览共用（同一时刻只显示一张预览卡）。
 */
public final class Scene {
   private static Framebuffer fbo;
  /** 是否画玩家 / 脚下的柔和投影。 */
   public boolean player = true;
   public boolean floor = true;
  /** 复位时回到的俯仰（看地上的圈、帽子等效果时略微俯视）。 */
   public float defaultPitch;
   public float viewYaw;
   public float viewPitch;
   private float targetYaw;
   private float targetPitch;
   private boolean dragging;
   private long lastNanos;
   private float motion = -1.0F;
   private float age;
   private float walk;
   private float seconds;
  // 本帧布局
   public float cx;
   public float feet;
   public float scale;

   public Scene(float defaultPitch) {
      this.defaultPitch = defaultPitch;
      this.viewPitch = this.targetPitch = defaultPitch;
   }

   static Framebuffer fbo() {
      fbo = Framebuffer.ensure(fbo);
      fbo.setFramebufferColor(0.0F, 0.0F, 0.0F, 0.0F);
      return fbo;
   }

  /** GameTest: the shared scene target (null before the first preview). */
   public static com.mojang.blaze3d.pipeline.RenderTarget debugTarget() {
      return fbo == null ? null : fbo.target().renderTarget();
   }

   public void drag(float dx, float dy) {
      this.dragging = true;
      this.targetYaw += dx * 1.1F;
      this.targetPitch = Math.max(-60.0F, Math.min(60.0F, this.targetPitch + dy * 0.8F));
   }

   public void reset() {
      this.targetYaw = 0.0F;
      this.targetPitch = this.defaultPitch;
   }

  /** 0..1：Still↔Live 过渡中的动作幅度。 */
   public float motion() {
      return Math.max(0.0F, this.motion);
   }

  /** 走路相位（limbSwing），随动作幅度流逝。 */
   public float walkPhase() {
      return this.walk;
   }

  /** 预览自己的“tick 时间”（Still 时停）。 */
   public float age() {
      return this.age;
   }

  /** 场景时钟（秒，始终流逝，做循环效果用）。 */
   public float seconds() {
      return this.seconds;
   }

  /** 每帧调用一次：视角平滑跟随、动作幅度渐变、时钟推进；并按舞台算布局。blockSize = 1 格多少虚拟单位。 */
   public void update(Preview.Stage s, boolean live, float blockSize, float feetMargin) {
      long now = System.nanoTime();
      float dt = this.lastNanos == 0L ? 0.0F : Math.min(0.1F, (now - this.lastNanos) / 1.0E9F);
      this.lastNanos = now;
      boolean animate = DropdownStyle.setting().dropdownAnimations.get();
      float k = animate ? 1.0F - (float)Math.exp(-dt * (this.dragging ? 26.0F : 11.0F)) : 1.0F;
      this.dragging = false;
      this.viewYaw += (this.targetYaw - this.viewYaw) * k;
      this.viewPitch += (this.targetPitch - this.viewPitch) * k;
      if (Math.abs(this.targetYaw - this.viewYaw) < 0.01F) {
         float wrapped = ((this.targetYaw % 360.0F) + 540.0F) % 360.0F - 180.0F;
         this.viewYaw += wrapped - this.targetYaw;
         this.targetYaw = wrapped;
      }

      float target = live ? 1.0F : 0.0F;
      this.motion = this.motion < 0.0F || !animate ? target : this.motion + (target - this.motion) * (1.0F - (float)Math.exp(-dt * 9.0F));
      if (Math.abs(this.motion - target) < 0.002F) {
         this.motion = target;
      }

      this.age += dt * 20.0F * this.motion;
      this.walk += dt * 11.0F * this.motion;
      this.seconds += dt;
      this.cx = s.cx();
      this.feet = s.y + s.h - feetMargin;
      this.scale = blockSize;
   }

  /** 把当前矩阵变成模型空间（相对 GUI 坐标）。在离屏渲染里和直接画到屏幕上都用它。 */
   public void applyModelMatrix() {
      Fx3D.viewYaw = this.viewYaw;
      Fx3D.viewPitch = this.viewPitch;
      GlStateManager.translate(this.cx, this.feet, 50.0F);
      GlStateManager.scale(-this.scale, this.scale, this.scale);
      GlStateManager.rotate(180.0F, 0.0F, 0.0F, 1.0F);
      GlStateManager.translate(0.0F, 0.9F, 0.0F);
      GlStateManager.rotate(this.viewPitch, 1.0F, 0.0F, 0.0F);
      GlStateManager.rotate(this.viewYaw, 0.0F, 1.0F, 0.0F);
      GlStateManager.translate(0.0F, -0.9F, 0.0F);
   }

  /** 模型空间点投到舞台上的 {x, y}（与 applyModelMatrix 一致）。 */
   public float[] project(float px, float py, float pz) {
      double yaw = Math.toRadians(this.viewYaw);
      double pitch = Math.toRadians(this.viewPitch);
      float qy = py - 0.9F;
      float x1 = (float)(px * Math.cos(yaw) + pz * Math.sin(yaw));
      float z1 = (float)(-px * Math.sin(yaw) + pz * Math.cos(yaw));
      float y2 = (float)(qy * Math.cos(pitch) - z1 * Math.sin(pitch));
      return new float[]{this.cx + x1 * this.scale, this.feet - (y2 + 0.9F) * this.scale};
   }

  /** 以 (ox, oy, oz) 为中心、半宽 hw、高度 [y0, y1] 的盒子 8 个角投影后的包围框 {左, 上, 右, 下}。 */
   public float[] projectBox(float ox, float oz, float hw, float y0, float y1) {
      float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
      for (int i = 0; i < 8; i++) {
         float[] p = this.project(ox + ((i & 1) == 0 ? -hw : hw), (i & 2) == 0 ? y0 : y1, oz + ((i & 4) == 0 ? -hw : hw));
         box[0] = Math.min(box[0], p[0]);
         box[1] = Math.min(box[1], p[1]);
         box[2] = Math.max(box[2], p[0]);
         box[3] = Math.max(box[3], p[1]);
      }

      return box;
   }

  /**
  * 渲染到共用帧缓冲：投影 → 玩家 → fx（模型空间、深度测试开、光照关，被身体遮挡）。返回帧缓冲，调用方用 {@link SceneComposite} 贴回。
  * fx 可为 null。fx 里用 {@link Fx3D} 的图元（已设好预乘混合）。
  */
   public Framebuffer render(Runnable fx) {
      return this.render(fx, null);
   }

  /** {@code remap} replaces the player's render types (Chams preview: lit flat colour). */
   public Framebuffer render(Runnable fx, java.util.function.UnaryOperator<net.minecraft.client.renderer.rendertype.RenderType> remap) {
      Minecraft mc = Minecraft.getInstance();
      LocalPlayer p = mc.player;
      Framebuffer fb = fbo();
      boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
      GL11.glDisable(GL11.GL_SCISSOR_TEST);
      try {
         fb.framebufferClear();
         fb.bindFramebuffer(true);
         GlStateManager.enableDepth();
         GlStateManager.depthMask(true);
         Fx3D.alpha = 1.0F;
         if (this.floor) {
  // 脚下柔和的投影：不写深度，不会挡住之后画的脚和地面效果
            GlStateManager.pushMatrix();
            this.applyModelMatrix();
            Fx3D.begin(true);
            Fx3D.disc(0.0F, 0.002F, 0.0F, 0.62F, 0x70000000, 0x00000000);
            Fx3D.end();
            GlStateManager.popMatrix();
         }

         if (this.player && p != null) {
  // 作废颜色缓存再设白色，保证皮肤不被之前画的界面 / 效果颜色染色
            GlStateManager.resetColor();
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            ScenePose.draw(this, p, remap);
         }

         if (fx != null) {
            GlStateManager.pushMatrix();
            this.applyModelMatrix();
            Fx3D.begin(true);
            try {
               fx.run();
            } finally {
               Fx3D.end();
               GlStateManager.popMatrix();
            }
         }
      } finally {
         GlStateManager.disableDepth();
         GlStateManager.enableTexture2D();
         GlStateManager.enableBlend();
         GlStateManager.blendFunc(770, 771);
         Framebuffer.bindMain();
         if (scissor) {
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
         }
      }

      return fb;
   }

  /**
  * 画在身体之上的 3D 叠加（不被遮挡，例如透视 ESP 线），乘卡片透明度。
  * 26.2：GUI 的 2D 位姿只有平移 / 缩放 / 绕 z 旋转，视角的俯仰 / 偏航和线宽在那里都不对，
  * 所以叠加也画进离屏目标（与场景同一套 3D 矩阵），再贴回舞台。
  */
   public void overlay(Preview.Stage s, Runnable fx) {
      overlayFbo = Framebuffer.ensure(overlayFbo);
      overlayFbo.setFramebufferColor(0.0F, 0.0F, 0.0F, 0.0F);
      boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
      GL11.glDisable(GL11.GL_SCISSOR_TEST);
      try {
         overlayFbo.framebufferClear();
         overlayFbo.bindFramebuffer(true);
         GlStateManager.pushMatrix();
         this.applyModelMatrix();
         Fx3D.alpha = 1.0F;
         Fx3D.begin(true);
         try {
            fx.run();
         } finally {
            Fx3D.end();
            GlStateManager.popMatrix();
         }
      } finally {
         GlStateManager.disableDepth();
         GlStateManager.enableTexture2D();
         GlStateManager.enableBlend();
         GlStateManager.blendFunc(770, 771);
         Framebuffer.bindMain();
         if (scissor) {
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
         }
      }

      SceneComposite.draw(s, overlayFbo);
   }

   private static Framebuffer overlayFbo;

   static boolean available() {
      Minecraft mc = Minecraft.getInstance();
      return mc.player != null && mc.level != null && OpenGlHelper.isFramebufferEnabled();
   }
}
