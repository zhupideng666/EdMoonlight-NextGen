// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

import java.awt.Color;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.module.impl.visual.ESP2D;
import wtf.moonlight.util.render.ColorUtil;

/** ESP2D：方框 / 血条（含吸收）/ 护甲条 / 骨骼 / 名字，按当前视角投影到玩家身上；血量护甲取真实数值。 */
final class Esp2DPreview extends PlayerPreview {
   private final ESP2D esp;

   Esp2DPreview(ESP2D esp) {
      super(esp, 0.0F);
      this.esp = esp;
   }

   @Override
   protected void overlay(Stage s) {
      LocalPlayer p = Minecraft.getInstance().player;
      ESP2D e = this.esp;
      // 与游戏内相同：碰撞箱外扩 0.1 的 8 个角投影后取包围框
      float[] b = this.scene.projectBox(0.0F, 0.0F, p.getBbWidth() / 2.0F + 0.1F, -0.1F, p.getBbHeight() + 0.2F);
      float x = b[0];
      float y = b[1];
      float x2 = b[2];
      float y2 = b[3];
      int shade = DropdownStyle.black(150).getRGB();
      boolean on = e.esp2d.get();
      if (on && e.skeletons.get()) {
         this.scene.overlay(s, () -> Skeleton.draw(e.skeletonWidth.getValue(), e.skeletonsColor.getValue().getRGB()));
      }

      if (on && e.box.get()) {
         int c = e.boxSyncColor.get() ? PreviewUtil.theme(0) : e.boxColor.getValue().getRGB();
         outline(x, y, x2, y2, 1.5F, shade);
         outline(x + 0.5F, y + 0.5F, x2 - 0.5F, y2 - 0.5F, 0.5F, c);
      }

      float health = Math.max(0.0F, Math.min(1.0F, p.getHealth() / Math.max(1.0F, p.getMaxHealth())));
      if (on && e.healthBar.get()) {
         float left = x - 2.5F;
         DropdownStyle.rect(left, y, 2.0F, y2 - y, shade);
         float fill = (y2 - y - 1.0F) * health;
         int c = e.healthBarSyncColor.get() ? PreviewUtil.theme(0) : ColorUtil.getColorFromPercentage(health);
         DropdownStyle.rect(left + 0.5F, y2 - 0.5F - fill, 1.0F, fill, c);
         float absorb = Math.min(1.0F, p.getAbsorptionAmount() / 20.0F);
         if (absorb > 0.0F) {
            float af = (y2 - y - 1.0F) * absorb;
            DropdownStyle.rect(left + 0.5F, y2 - 0.5F - af, 1.0F, af, e.healthBarSyncColor.get() ? PreviewUtil.theme(0) : e.absorptionColor.getValue().getRGB());
         }
      }

      if (on && e.armorBar.get()) {
         DropdownStyle.rect(x, y2 + 0.5F, x2 - x, 2.0F, shade);
         float armor = p.getArmorValue() / 20.0F;
         if (armor > 0.0F) {
            DropdownStyle.rect(x + 0.5F, y2 + 1.0F, (x2 - x - 1.0F) * armor, 1.0F, e.armorBarColor.getValue().getRGB());
         }
      }

      if (e.fontTags.get() || e.tags.get()) {
         DropdownFont font = DropdownStyle.small();
         float cx = (x + x2) / 2.0F;
         String name = p.getName().getString();
         String hp = e.fontTags.get() && e.fonttagsHealth.get() ? " " + Math.round(p.getHealth() * 2.0F) / 2.0F : "";
         float nw = font.getStringWidth(name + hp);
         float ny = y - 7.0F;
         if (e.fontTags.get() ? e.fonttagsBackground.get() : e.tagsBackground.get()) {
            DropdownStyle.rect(cx - nw / 2.0F - 1.5F, ny - 5.0F, nw + 3.0F, 10.0F, new Color(0, 0, 0, 50).getRGB());
         }

         font.drawString(name, cx - nw / 2.0F, DropdownStyle.textY(font, ny), DropdownStyle.TEXT.getRGB());
         if (!hp.isEmpty()) {
            font.drawString(hp, cx - nw / 2.0F + font.getStringWidth(name), DropdownStyle.textY(font, ny), Color.WHITE.getRGB());
         }
      }
   }

   static void outline(float x, float y, float x2, float y2, float t, int color) {
      DropdownStyle.rect(x, y, x2 - x, t, color);
      DropdownStyle.rect(x, y2 - t, x2 - x, t, color);
      DropdownStyle.rect(x, y + t, t, y2 - y - t * 2.0F, color);
      DropdownStyle.rect(x2 - t, y + t, t, y2 - y - t * 2.0F, color);
   }
}
