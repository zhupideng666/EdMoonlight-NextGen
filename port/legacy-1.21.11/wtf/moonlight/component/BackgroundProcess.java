package wtf.moonlight.component;

import com.cubk.EventTarget;
import java.awt.Color;
import net.minecraft.ChatFormatting;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.world.item.ItemStack;
import wtf.moonlight.Client;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Shader2DEvent;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.player.ScaffoldUtil;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.util.render.animations.advanced.Animation;
import wtf.moonlight.util.render.animations.advanced.ContinualAnimation;
import wtf.moonlight.util.render.animations.advanced.Direction;
import wtf.moonlight.util.render.animations.advanced.impl.DecelerateAnimation;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.engine.RenderContext;

public class BackgroundProcess implements InstanceAccess {
   private final Scaffold scaffold = Client.INSTANCE.getModuleManager().getModule(Scaffold.class);
   private final ContinualAnimation animation = new ContinualAnimation();
   private final Animation anim = new DecelerateAnimation(250, 1.0);
   public static int lost = 0;
   public static int killed = 0;
   public static int won = 0;
   public int blockCount = 0;
   public float alphaAnimation = 0.0F;
   public float yAxisAnimation = 0.0F;

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (mc.player == null) {
         return; // EdMoonlight: 1.21 packets arrive on the netty thread before the player exists (login / config)
      }

      Packet<?> packet = event.getPacket();
      if (packet instanceof ClientboundSystemChatPacket s02) {
         String xd = s02.content().getString();
         if (xd.contains("was killed by " + mc.player.getName().getString())) {
            killed++;
         }

         if (xd.contains("You Died! Want to play again?")) {
            lost++;
         }
      } else if (packet instanceof ClientboundPlayerChatPacket chat) {
         String xd = chat.unsignedContent() != null ? chat.unsignedContent().getString() : chat.body().content();
         if (xd.contains("was killed by " + mc.player.getName().getString())) {
            killed++;
         }

         if (xd.contains("You Died! Want to play again?")) {
            lost++;
         }
      }

      if (packet instanceof ClientboundSetTitleTextPacket title) {
         String unformattedText = title.text().getString();
         if (unformattedText.contains("VICTORY!")) {
            won++;
         }

         if (unformattedText.contains("GAME OVER!") || unformattedText.contains("DEFEAT!") || unformattedText.contains("YOU DIED!")) {
            lost++;
         }
      }
   }

   @EventTarget
   public void drawCounter(Render2DEvent event) {
      if (this.scaffold.counter.is("Normal") || this.scaffold.isEnabled()) {
         int slot = ScaffoldUtil.getBlockSlot();
         ScaledResolution sr = new ScaledResolution(mc);
         int count = slot == -1 ? 0 : ScaffoldUtil.getAllBlockCount();
         String countStr = String.valueOf(count);
         String str = countStr + " block" + (count != 1 ? "s" : "");
         FontRenderer fr = Fonts.interRegular.get(18);
         ItemStack heldItem = slot == -1 ? null : mc.player.getInventory().getItem(slot);
         float output = (float)this.anim.getOutput();
         String var10 = this.scaffold.counter.getValue();
         switch (var10) {
            case "None":
            default:
               break;
            case "Hanabi":
               this.hanabiBlockCount(sr.getScaledWidth(), sr.getScaledHeight() / 2.0F);
               break;
            case "Basic": {
               float x = sr.getScaledWidth() / 2.0F - fr.getStringWidth(str) / 2.0F + 1.0F;
               float y = sr.getScaledHeight() / 2.0F + 10.0F;
               fr.drawStringWithShadow(str, x, y, -1);
               break;
            }
            case "Adjust":
               Fonts.interRegular
                  .get(16.0F)
                  .drawCenteredStringWithShadow(
                     countStr + " " + ChatFormatting.GRAY + "blocks",
                     sr.getScaledWidth() / 2.0F,
                     sr.getScaledHeight() / 2.0F + 22.0F,
                     Client.INSTANCE.getModuleManager().getModule(Interface.class).color(0)
                  );
               break;
            case "Simple": {
               float percentage = Math.min(1.0F, ScaffoldUtil.getBlockCount() / 128.0F);
               int color = Color.HSBtoRGB(percentage / 3.0F, 1.0F, 1.0F);
               if (!mc.gui.getDebugOverlay().showDebugScreen()) {
                  fr.drawStringWithShadow(countStr, sr.getScaledWidth() / 2.0F - fr.getStringWidth(countStr) / 2.0F, sr.getScaledHeight() / 2.0F - 25.0F, color);
               }
               break;
            }
            case "Counter": {
               float x = sr.getScaledWidth() / 2.0F;
               float y = sr.getScaledHeight() / 2.0F + 12.0F;
               float thickness = 2.5F;
               float percentage = Math.min(1.0F, ScaffoldUtil.getBlockCount() / 128.0F);
               this.animation.animate(percentage, 18);
               float percentageWidth = this.animation.getOutput();
               float width = 80.0F;
               float half = width / 2.0F;
               Draw2D.rect(x - half - 0.5F, y - 0.6F, 81.0F, 3.8F, new Color(0, 0, 0, 120).getRGB());
               int color = Client.INSTANCE.getModuleManager().getModule(Interface.class).getMainColor().getRGB();
               Draw2D.gradientHorizontal(x - half, y, width * percentageWidth, thickness, color, ColorUtil.darker(color));
               break;
            }
            case "Augustus": {
               float blockWH = heldItem != null ? 15.0F : -2.0F;
               int spacing = 3;
               float textWidth = Fonts.interBold.get(18.0F).getStringWidth(countStr);
               float totalWidth = textWidth + blockWH + spacing + 6.0F;
               float x = sr.getScaledWidth() / 2.0F - totalWidth / 2.0F;
               float y = sr.getScaledHeight() - (sr.getScaledHeight() / 2.0F - 120.0F);
               float height = 20.0F;
               RoundedUtil.drawRound(x, y, totalWidth, height, 3.0F, new Color(INSTANCE.getModuleManager().getModule(Interface.class).bgColor(), true));
               fr.drawString(countStr, x + 2.0F + blockWH + spacing, y + 6.5F, -1);
               if (heldItem != null && RenderContext.graphics() != null) {
                  RenderContext.graphics().renderItem(heldItem, (int)x + 2, (int)(y + 10.0F - blockWH / 2.0F));
               }
               break;
            }
            case "Normal": {
               this.anim.setDirection(this.scaffold.isEnabled() ? Direction.FORWARDS : Direction.BACKWARDS);
               float blockWH = heldItem != null ? 15.0F : -2.0F;
               int spacing = 3;
               String text = "§l" + countStr + "§r block" + (count != 1 ? "s" : "");
               float textWidth = Fonts.interBold.get(18.0F).getStringWidth(text);
               float totalWidth = (textWidth + blockWH + spacing + 6.0F) * output;
               float x = sr.getScaledWidth() / 2.0F - totalWidth / 2.0F;
               float y = sr.getScaledHeight() - (sr.getScaledHeight() / 2.0F - 20.0F);
               float height = 20.0F;
               Draw2D.pushClip(x - 1.5F, y - 1.5F, totalWidth + 3.0F, height + 3.0F, 0.0F);
               RoundedUtil.drawRound(x, y, totalWidth, height, 5.0F, new Color(INSTANCE.getModuleManager().getModule(Interface.class).bgColor(), true));
               Fonts.interBold.get(18.0F).drawString(text, x + 3.0F + blockWH + spacing, y + Fonts.interBold.get(18.0F).getMiddleOfBox(height) + 2.5F, -1);
               if (heldItem != null && RenderContext.graphics() != null) {
                  RenderContext.graphics().renderItem(heldItem, (int)x + 3, (int)(y + 10.0F - blockWH / 2.0F));
               }

               Draw2D.popClip();
            }
         }
      }
   }

   @EventTarget
   public void drawShader2D(Shader2DEvent event) {
      ScaledResolution sr = new ScaledResolution(mc);
      if (this.scaffold.counter.is("Normal") || this.scaffold.isEnabled()) {
         if (this.scaffold.counter.is("Hanabi")) {
            this.hanabiBlockCount(sr.getScaledWidth(), sr.getScaledHeight() / 2.0F);
         }

         int slot = ScaffoldUtil.getBlockSlot();
         int count = slot == -1 ? 0 : ScaffoldUtil.getAllBlockCount();
         String countStr = String.valueOf(count);
         ItemStack heldItem = slot == -1 ? null : mc.player.getInventory().getItem(slot);
         float blockWH = heldItem != null ? 15.0F : -2.0F;
         if (this.scaffold.counter.is("Augustus")) {
            float textWidth = Fonts.interBold.get(18.0F).getStringWidth(countStr);
            int spacing = 3;
            float totalWidth = textWidth + blockWH + spacing + 6.0F;
            float x = sr.getScaledWidth() / 2.0F - totalWidth / 2.0F;
            float y = sr.getScaledHeight() - (sr.getScaledHeight() / 2.0F - 120.0F);
            float height = 20.0F;
            RoundedUtil.drawRound(x, y, totalWidth, height, 3.0F, Color.BLACK);
            if (heldItem != null && RenderContext.graphics() != null) {
               RenderContext.graphics().renderItem(heldItem, (int)x + 2, (int)(y + 10.0F - blockWH / 2.0F));
            }
         }

         if (this.scaffold.counter.is("Normal")) {
            this.anim.setDirection(this.scaffold.isEnabled() ? Direction.FORWARDS : Direction.BACKWARDS);
            int spacing = 3;
            String text = "§l" + countStr + "§r block" + (count != 1 ? "s" : "");
            float textWidth = Fonts.interBold.get(18.0F).getStringWidth(text);
            float totalWidth = (textWidth + blockWH + spacing + 6.0F) * (float)this.anim.getOutput();
            float height = 20.0F;
            float x = sr.getScaledWidth() / 2.0F - totalWidth / 2.0F;
            float y = sr.getScaledHeight() - (sr.getScaledHeight() / 2.0F - 20.0F);
            Draw2D.pushClip(x - 1.5F, y - 1.5F, totalWidth + 3.0F, height + 3.0F, 0.0F);
            RoundedUtil.drawRound(x, y, totalWidth, height, 5.0F, Color.BLACK);
            if (heldItem != null && RenderContext.graphics() != null) {
               RenderContext.graphics().renderItem(heldItem, (int)x + 3, (int)(y + 10.0F - blockWH / 2.0F));
            }

            Draw2D.popClip();
         }
      }
   }

   public void hanabiBlockCount(float width, float height) {
      boolean state = this.scaffold.isEnabled();
      this.alphaAnimation = RenderUtil.getAnimationState(this.alphaAnimation, state ? 0.7F : 0.0F, 10.0F);
      this.yAxisAnimation = RenderUtil.getAnimationState(
         this.yAxisAnimation, state ? 0.0F : 10.0F, (float)Math.max(10.0, Math.abs(this.yAxisAnimation - (state ? 0 : 10)) * 50.0F * 0.5)
      );
      float trueHeight = 18.0F;
      if (this.alphaAnimation > 0.2F) {
         try {
            this.blockCount = ScaffoldUtil.getBlockCount();
         } catch (Exception var9) {
            this.blockCount = 0;
         }

         String cunt = "block" + (this.blockCount > 1 ? "s" : "");
         FontRenderer font = Fonts.interBold.get(20.0F);
         FontRenderer font2 = Fonts.interBold.get(18.0F);
         float length = font.getStringWidth(this.blockCount + "  ") + font2.getStringWidth(cunt) + 1.0F;
         RoundedUtil.drawRoundOutline(
            width / 2.0F - length / 2.0F,
            height + trueHeight - this.yAxisAnimation,
            length,
            15.0F,
            2.0F,
            0.5F,
            new Color(ColorUtil.reAlpha(Color.BLACK.getRGB(), this.alphaAnimation), true),
            new Color(ColorUtil.reAlpha(Color.BLACK.getRGB(), this.alphaAnimation), true)
         );
         font.drawString(
            this.blockCount + "",
            width / 2.0F - (length / 2.0F - 2.0F),
            height + (trueHeight + 3.5F) - this.yAxisAnimation,
            ColorUtil.reAlpha(Color.WHITE.getRGB(), MathUtil.clampValue(this.alphaAnimation + 0.25F, 0.0F, 1.0F))
         );
         font2.drawString(
            cunt,
            width / 2.0F - (length / 2.0F - 1.0F) + font.getStringWidth(this.blockCount + " "),
            height + (trueHeight + 4.0F) - this.yAxisAnimation,
            ColorUtil.reAlpha(Color.WHITE.getRGB(), MathUtil.clampValue(this.alphaAnimation - 0.1F, 0.0F, 1.0F))
         );
      }
   }
}
