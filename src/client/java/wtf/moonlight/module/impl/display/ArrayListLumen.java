package wtf.moonlight.module.impl.display;

import java.awt.Color;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.Client;
import wtf.moonlight.gui.font.LumenFont;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;

/**
 * Lumen（moe.ichinomiya.lumen.ui.arraylist.LumenArrayList）的 ArrayList，按同样的绘制顺序实现绘制。
 * 字体 regular16 = Lumen 的 regular.ttf 16，用 LumenFont（GlyphPageFontRenderer 对齐）画，文字位置照搬 (0, height + 1)；动画为每个模块一个 SmoothAnimationTimer(100)。
 * Hide Render Modules 对应 Important（跳过 Visual / Display）；Mode Right 固定（左右由 HUD 编辑器的位置决定）。
 * shader=true 对应 Lumen 的 EventShader：只画背景剪影。
 */
final class ArrayListLumen implements InstanceAccess {
   private static final Map<Module, float[]> ANIM = new IdentityHashMap<>();
   private static long last;

   private ArrayListLumen() {
   }

   private static LumenFont regular16() {
      return LumenFont.ttf("regular", 16);
   }

   private static String displayName(Module module) {
      String tag = module.getTag();
      if (tag == null || tag.isEmpty()) {
         return module.getName();
      }

      tag = tag.replace("§7", "").trim();
      return tag.isEmpty() ? module.getName() : module.getName() + " §7" + tag;
   }

  /** SmoothAnimationTimer.update：每秒走 max(10, |差| * 40) * 0.4。 */
   private static float step(float value, float target, float dt) {
      float add = Math.max(10.0F, Math.abs(value - target) * 40.0F) * 0.4F * dt / 1000.0F;
      return value < target ? Math.min(target, value + add) : Math.max(target, value - add);
   }

  /** RenderUtils.getRainbowOpaque。 */
   private static int rainbow(int index, float speed) {
      float hue = (System.currentTimeMillis() + index) % (int)speed / speed;
      return Color.HSBtoRGB(hue, 1.0F, 1.0F);
   }

   static void render(ArrayListMod mod, boolean shader, ScaledResolution sr) {
      LumenFont font = regular16();
      List<Module> modules = new ArrayList<>();
      for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
         if (module.isHidden()) {
            continue;
         }

         if (mod.importantModules.get() && (module.getCategory() == Categor.Visual || module.getCategory() == Categor.Display)) {
            continue;
         }

         modules.add(module);
      }

      modules.sort((a, b) -> Integer.compare(font.getStringWidth(displayName(b)), font.getStringWidth(displayName(a))));
      float dt = 0.0F;
      if (!shader) {
         long now = System.currentTimeMillis();
         dt = last == 0L ? 16.0F : Math.min(now - last, 100L);
         last = now;
      }

      int maxWidth = modules.isEmpty() ? 0 : font.getStringWidth(displayName(modules.get(0)));
      GlStateManager.pushMatrix();
      GlStateManager.translate(sr.getScaledWidth() - maxWidth - 6, 1.0F, 0.0F);
      float height = 0.0F;
      float widest = 0.0F;
      for (Module module : modules) {
         float[] animation = ANIM.computeIfAbsent(module, k -> new float[]{module.isEnabled() ? 100.0F : 0.0F});
         if (!shader) {
            animation[0] = step(animation[0], module.isEnabled() ? 100.0F : 0.0F, dt);
         }

         float value = animation[0];
         if (value <= 0.0F) {
            continue;
         }

         String text = displayName(module);
         int stringWidth = font.getStringWidth(text);
         float right = maxWidth - stringWidth * (value / 100.0F);
         float rowHeight = value / 10.0F;
         GlStateManager.pushMatrix();
         GlStateManager.translate(right, 0.0F, 0.0F);
         RenderUtil.drawRect(0.0F, height + 2.0F, stringWidth + 3, rowHeight, shader ? Color.BLACK.getRGB() : new Color(0, 0, 0, 100).getRGB());
         if (!shader) {
            int color = 0xFFFFFFFF;
            if (mod.lumenRainbow.get()) {
               color = rainbow((int)(-height * mod.lumenRainbowOffset.getValue()), (21.0F - mod.lumenRainbowSpeed.getValue()) * 1000.0F);
            }

            float alpha = value / 100.0F;
  // 字体渲染器把 alpha=0 当作不透明，透明度很低时跳过文字
            if (alpha >= 0.05F) {
               color = ColorUtil.swapAlpha(color, Math.min(255.0F, (alpha + 0.03F) * 255.0F));
               font.drawStringWithShadow(text, 0.0F, height + 1.0F, color);
            }
         }

         GlStateManager.popMatrix();
         widest = Math.max(widest, stringWidth + 3);
         height += rowHeight;
      }

      GlStateManager.popMatrix();
      GlStateManager.resetColor();
      GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      mod.lastListTop = 3.0F;
      mod.lastListHeight = height;
      mod.lastListWidth = widest + 3.0F;
   }
}
