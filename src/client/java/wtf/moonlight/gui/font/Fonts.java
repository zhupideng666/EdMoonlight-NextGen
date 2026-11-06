package wtf.moonlight.gui.font;

import com.google.common.base.Preconditions;
import it.unimi.dsi.fastutil.floats.Float2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.floats.Float2ObjectMap;
import java.awt.Font;
import java.io.InputStream;
import wtf.moonlight.Client;

public enum Fonts {
   interBold("inter/Inter_Bold"),
   interMedium("inter/Inter_Medium"),
   interRegular("inter/Inter_Regular"),
   interSemiBold("inter/Inter_SemiBold"),
   MuseBold("museo-sans/Museo Sans Cyrl 900"),
   MuseMedium("museo-sans/Museo Sans Cyrl 500"),
   MuseSemiBold("museo-sans/Museo Sans Cyrl 300"),
   psRegular("product-sans/Regular"),
   psBold("product-sans/Bold"),
   nursultan("others/Nursultan"),
   Tahoma("others/Exhi"),
   skeet("others/skeet"),
   noti("others/noti"),
   noti2("others/noti2"),
   session("others/session"),
   session2("others/session2"),
   neverlose("others/nlicon"),
   sfui("others/sfui"),
   Bold("bold"),
   Medium("medium"),
   Regular("regular"),
   Icon("icon"),
   esp("esp"),
   Semibold("semibold"),
   xylitol("xylitol/font"),
   // Xylitol 的 icont.ttf（FontManager.icontestFont*，通知图标 A/B/C/D）
   xylitolIcon("xylitol/icont"),
   // Xylitol 的 bold.ttf（FontManager.bold22 实际是 bold.ttf 18 号）
   xylitolBold("xylitol/bold"),
   // Southside：OneConfig 的 Fonts.BOLD（assets/oneconfig/font/Bold.ttf，实际是 HarmonyOS Sans SC Black）与 FontManager.font（harmony.ttf）
   harmonyBlack("southside/harmony_black"),
   harmony("southside/harmony"),
   // Naven：FontManager.regular* / opensans*（siyuan 思源黑体没有随源码提供，用 harmony 代替）
   navenRegular("naven/regular"),
   navenOpenSans("naven/opensans"),
   // Southside：OneConfig Fonts.WQY（assets/minecraft/southside/fonts/wqy_microhei.ttf），ArrayList / TargetHUD 用
   wqy("southside/wqy_microhei");

   private final String file;
   private final Float2ObjectMap<FontRenderer> fontMap = new Float2ObjectOpenHashMap<>();
   /** 解析好的 TTF（字号 1）。Font.createFont 每次都要读整个 TTF 并写一份临时文件，每个字号都解析一次很浪费。 */
   private Font baseFont;

   private Fonts(String file) {
      this.file = file;
   }

   public FontRenderer get(float size) {
      return this.fontMap.computeIfAbsent(size, font -> {
         try {
            return this.create(this.file, size, true);
         } catch (Exception var4) {
            throw new RuntimeException("Unable to load font: " + this, var4);
         }
      });
   }

   public FontRenderer get(float size, boolean antiAlias) {
      return this.fontMap.computeIfAbsent(size, font -> {
         try {
            return this.create(this.file, size, antiAlias);
         } catch (Exception var5) {
            throw new RuntimeException("Unable to load font: " + this, var5);
         }
      });
   }

   public FontRenderer create(String file, float size, boolean antiAlias) {
      try {
         Font base = file.equals(this.file) ? this.baseFont : null;
         if (base == null) {
            try (InputStream in = Preconditions.checkNotNull(
                  Client.class.getResourceAsStream("/assets/" + Client.RESOURCE_ID + "/font/" + file + ".ttf"),
                  "Font resource is null"
               )) {
               base = Font.createFont(0, in);
            }

            if (file.equals(this.file)) {
               this.baseFont = base;
            }
         }

         Font font = base.deriveFont(0, size);
         if (font == null) {
            throw new RuntimeException("Failed to create font");
         }

         return new FontRenderer(font, antiAlias);
      } catch (Exception var9) {
         throw new RuntimeException("Failed to create font", var9);
      }
   }
}
