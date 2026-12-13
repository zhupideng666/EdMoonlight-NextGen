package wtf.moonlight.module.impl.display;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import wtf.moonlight.Client;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.jello.JelloDraw;
import wtf.moonlight.gui.jello.JelloTheme;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.misc.InstanceAccess;

/**
 * Sigma 5 Jello 的 ActiveMods（Sigma-CN module/impl/gui/jello/ActiveMods）：
 * 右上角纯文字、无底板，Helvetica Neue Light 20 / 18 / 14，白色 95%；每行文字背后一团淡白柔光
 * （透明度 0.36 × √min(1.2, 字宽 / 63)）；按字宽从长到短；开关时 150ms 缩放 0.86→1 + 淡入，行高按 easeInOutQuad 收放。
 */
final class ArrayListJello implements InstanceAccess {
   private static final Map<Module, JelloDraw.Anim> ANIM = new IdentityHashMap<>();

   private ArrayListJello() {
   }

   static void render(ArrayListMod mod, wtf.moonlight.util.render.ScaledResolution sr) {
      float size = mod.jelloSize.is("Small") ? 18.0F : mod.jelloSize.is("Tiny") ? 14.0F : 20.0F;
      FontRenderer font = JelloTheme.light(size);
      boolean animated = mod.jelloAnimations.get();
      List<Module> modules = new ArrayList<>();
      Map<Module, Float> widths = new IdentityHashMap<>();
      for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
         JelloDraw.Anim anim = ANIM.computeIfAbsent(m, k -> {
            JelloDraw.Anim a = new JelloDraw.Anim(150L);
            a.set(k.isEnabled() ? 1.0F : 0.0F);
            return a;
         });
         anim.forward(m.isEnabled());
         if (m.isHidden() || m.getCategory() == Categor.Display) {
            continue;
         }

         if (mod.importantModules.get() && m.getCategory() == Categor.Visual) {
            continue;
         }

         if (animated ? anim.get() <= 0.0F : !m.isEnabled()) {
            continue;
         }

         modules.add(m);
         widths.put(m, (float)font.getStringWidth(m.getName()));
      }

      modules.sort((a, b) -> {
         int c = Float.compare(widths.get(b), widths.get(a));
         return c != 0 ? c : a.getName().compareTo(b.getName());
      });
  // Sigma：margin 10px（Tiny 7px），起始 y = margin - 4；每行 font 高 + 1px
      float margin = size == 14.0F ? 3.5F : 5.0F;
      float right = sr.getScaledWidth() - margin;
      float y = 3.0F;
      float lineHeight = font.getHeight() + 0.5F;
      float maxWidth = 0.0F;
      for (Module m : modules) {
         float t = animated ? ANIM.get(m).get() : 1.0F;
         String name = m.getName();
         float w = widths.get(m);
         maxWidth = Math.max(maxWidth, w);
         float scale = 0.86F + 0.14F * t;
         float x = right - w;
         float cy = y + font.getHeight() / 2.0F;
         float glow = 0.36F * t * (float)Math.sqrt(Math.min(1.2F, w * 2.0F / 63.0F));
         float rowY = y;
         JelloDraw.scale(right - w / 2.0F, cy, scale, () -> {
            JelloDraw.textGlow(x - 4.0F, rowY - 2.0F, w + 8.0F, font.getHeight() + 4.0F, JelloTheme.alpha(JelloTheme.HUD_WHITE, glow));
            JelloDraw.text(font, name, x, rowY, JelloTheme.alpha(0xFFFFFFFF, 0.95F * t));
         });
         y += lineHeight * JelloDraw.easeInOutQuad(t);
      }

      mod.lastListTop = 0.0F;
      mod.lastListHeight = Math.max(font.getHeight(), y);
      mod.lastListWidth = maxWidth + margin;
   }
}
