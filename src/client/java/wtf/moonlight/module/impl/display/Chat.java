// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.display;

import net.minecraft.client.GuiMessage;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.util.Mth;
import wtf.moonlight.util.render.ScaledResolution;

import java.util.List;
import wtf.moonlight.util.render.legacy.Gui;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.Client;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.RenderUtil;

/**
 * Display -> Chat，风格对齐 Minecraft-Smooth-Scrolling：
 *
 * <ul>
 *    <li>聊天内容不再逐条淡入淡出，而是放在一个高度可缓动的“遮罩”里：</li>
 *    <li>打开聊天栏时遮罩向上展开，历史消息像卷轴一样被平滑露出来；</li>
 *    <li>关闭时遮罩收缩，旧消息从顶部被平滑裁掉，而不是先淡字再淡框；</li>
 *    <li>新消息到时间消失时同样由遮罩裁掉，文字和背景永远同进同退；</li>
 *    <li>滚轮滚动使用浮点位置缓动，和遮罩共用同一套 scissor 裁剪；</li>
 *    <li>背景保持原版每行黑底，不再有渐变 / 闪光 / 滑入等额外装饰。</li>
 * </ul>
 *
 * 原版 1.8 的聊天栏底边是固定的，所以这里用“遮罩高度”模拟 Smooth-Scrolling 的
 * smoothMaskHeight + smoothChatBottom：底边不动，上边界缓动。
 */
@ModuleInfo(
   name = "Chat",
   category = Categor.Display
)
public class Chat extends Module {
   /** 与原版一致的聊天行高。 */
   private static final int LINE_HEIGHT = 9;
   /** 原版消息完全消失的 tick 数；遮罩按这个数量收缩。 */
   private static final int FADE_TICKS = 200;
   /** 聊天栏底边离屏幕底部的距离：1.21 ChatComponent 把最后一行放在 guiHeight - 40。 */
   private static final int CHAT_SCREEN_OFFSET = 40;

   /** 滚轮滚动的缓动强度，0 = 关闭平滑，100 = 几乎不跟随。 */
   public final SliderValue smoothness = new SliderValue("Smoothness", 50.0F, 0.0F, 100.0F, 1.0F, this);
   /** 打开 / 关闭 / 新消息时遮罩高度变化的缓动强度。 */
   public final SliderValue openingSmoothness = new SliderValue("Opening Smoothness", 50.0F, 0.0F, 100.0F, 1.0F, this);
   public final ListValue background = new ListValue("Background", new String[]{"Default", "None"}, "Default", this);
   public final BoolValue textShadow = new BoolValue("Text Shadow", true, this);

   /** 平滑后的滚动位置，单位是“行”；-1 表示还没初始化。 */
   private float visualScroll = -1.0F;
   /** 平滑后的遮罩高度，单位是“行”；-1 表示还没初始化。 */
   private float maskLines = -1.0F;
   private long lastFrameMs;

   public Chat() {
      // 默认开启；不需要时在 Display 分类里关掉即可完全恢复原版聊天栏。
      this.setEnabled(true);
   }

   @Override
   public void onEnable() {
      this.resetAnimation();
   }

   @Override
   public void onDisable() {
      this.resetAnimation();
   }

   private void resetAnimation() {
      this.visualScroll = -1.0F;
      this.maskLines = -1.0F;
      this.lastFrameMs = 0L;
   }

   /** 供 ChatComponent 的鼠标命中计算使用：读取当前视觉滚动位置，不会推进动画。 */
   public float getVisualScroll(int scrollPos) {
      return this.visualScroll >= 0.0F ? this.visualScroll : (float)scrollPos;
   }

   /**
    * 聊天栏的完整绘制。ChatComponent 已经在外面检查过聊天可见性。
    */
   public void drawChat(ChatComponent gui, int updateCounter, boolean open) {
      try {
         this.drawChatInternal(gui, updateCounter, open);
      } catch (Exception exception) {
         Client.LOGGER.error("Chat animation render failed, disabling Chat module.", exception);
         this.setEnabled(false);
      }
   }

   private void drawChatInternal(ChatComponent gui, int updateCounter, boolean open) {
      long now = System.currentTimeMillis();
      float deltaTicks = this.lastFrameMs == 0L
         ? 1.0F
         : Mth.clamp((float)(now - this.lastFrameMs) / 50.0F, 0.05F, 5.0F);
      this.lastFrameMs = now;

      List<GuiMessage.Line> lines = gui.edLines();
      if (this.background.getIndex() < 0) {
         // 旧配置里可能是 Gradient；新模式只有 Default / None，回退到原版黑底。
         this.background.setValue("Default");
      }

      if (lines.isEmpty()) {
         this.visualScroll = 0.0F;
         this.maskLines = 0.0F;
         return;
      }

      int lineCount = Math.max(1, gui.getLinesPerPage());
      float chatScale = Math.max(0.1F, (float)gui.edScale());
      int width = Mth.ceil((float)gui.edWidth() / chatScale);
      float opacity = this.mc.options.chatOpacity().get().floatValue() * 0.9F + 0.1F;
      float scrollSmoothness = this.smoothness.getValue() / 100.0F;
      float openingSmoothness = this.openingSmoothness.getValue() / 100.0F;

      // 滚动缓动：和 Smooth-Scrolling 一样用 pow(percent, deltaTicks)，按 tick 而不是帧计算。
      int maxScroll = Math.max(0, lines.size() - lineCount);
      int targetScroll = Mth.clamp(gui.edScrollPos(), 0, maxScroll);
      if (this.visualScroll < 0.0F || scrollSmoothness <= 0.001F) {
         this.visualScroll = (float)targetScroll;
      } else {
         this.visualScroll = (float)targetScroll
            + (this.visualScroll - (float)targetScroll) * (float)Math.pow(scrollSmoothness, (double)deltaTicks);
         if (Math.abs(this.visualScroll - (float)targetScroll) * (float)LINE_HEIGHT < 0.1F) {
            this.visualScroll = (float)targetScroll;
         }
      }

      this.visualScroll = Mth.clamp(this.visualScroll, 0.0F, (float)maxScroll);

      // 遮罩目标高度：
      // 打开时显示所有能放下的行；关闭时只保留仍在 200 tick 内的消息，旧消息从顶部裁掉。
      int targetMask;
      if (open) {
         targetMask = Math.min(lines.size(), lineCount);
      } else {
         int recent = 0;
         int limit = Math.min(lines.size(), lineCount);

         for (int index = 0; index < limit; index++) {
            if (updateCounter - lines.get(index).addedTime() < FADE_TICKS) {
               recent++;
            }
         }

         targetMask = recent;
      }

      if (this.maskLines < 0.0F || openingSmoothness <= 0.001F) {
         this.maskLines = (float)targetMask;
      } else {
         this.maskLines = (float)targetMask
            + (this.maskLines - (float)targetMask) * (float)Math.pow(openingSmoothness, (double)deltaTicks);
         if (Math.abs(this.maskLines - (float)targetMask) * (float)LINE_HEIGHT < 0.1F) {
            this.maskLines = (float)targetMask;
         }
      }

      this.maskLines = Mth.clamp(this.maskLines, 0.0F, (float)lines.size());
      if (this.maskLines <= 0.001F) {
         return;
      }

      int baseIndex = Mth.floor(this.visualScroll);
      float fraction = this.visualScroll - (float)baseIndex;
      // 关闭时 lineCount 会立刻缩回未聚焦高度，但遮罩还在从 20 行收缩到 5 行；
      // 必须按 maskLines 多画上面的行，否则关闭瞬间历史行会直接消失。
      int rows = Math.max(lineCount, Mth.ceil(this.maskLines));
      if (fraction > 0.002F) {
         rows++;
      }

      rows = Math.min(rows, lines.size() - baseIndex);
      int alpha = (int)(255.0F * opacity);
      int backgroundAlpha = (alpha / 2) << 24;
      int textColor = 16777215 | (alpha << 24);
      boolean scissored = false;
      GlStateManager.pushMatrix();

      try {
         // EdMoonlight: 1.8 在 GuiIngame 里已经平移到 (0, height - 48)；1.21 这里是屏幕坐标
         GlStateManager.translate(2.0F, (float)(new ScaledResolution(this.mc).getScaledHeight() - CHAT_SCREEN_OFFSET), 0.0F);
         GlStateManager.scale(chatScale, chatScale, 1.0F);

         // 遮罩高度是浮点：顶层不足一行的部分会被 scissor 平滑裁掉，文字和黑底一起裁。
         ScaledResolution resolution = new ScaledResolution(this.mc);
         int maskHeight = Math.max(1, Math.round(this.maskLines * (float)LINE_HEIGHT * chatScale));
         int chatBottom = resolution.getScaledHeight() - CHAT_SCREEN_OFFSET;
         RenderUtil.startGlScissor(0, chatBottom - maskHeight, resolution.getScaledWidth(), maskHeight);
         scissored = true;

         for (int row = 0; row < rows; row++) {
            int index = baseIndex + row;
            if (index < 0 || index >= lines.size()) {
               continue;
            }

            GuiMessage.Line line = lines.get(index);
            float y = (float)(-row * LINE_HEIGHT) + fraction * (float)LINE_HEIGHT;
            if (!this.background.is("None")) {
               Gui.drawRect(0.0F, y - (float)LINE_HEIGHT, (float)(width + 4), y, backgroundAlpha);
            }

            // EdMoonlight: 1.21 行内容是 FormattedCharSequence，直接交给原版字体保留颜色和样式
            net.minecraft.client.gui.GuiGraphicsExtractor g = wtf.moonlight.util.render.engine.RenderContext.graphics();
            g.pose().pushMatrix();
            g.pose().translate(0.0F, y - 8.0F);
            g.text(this.mc.font, line.content(), 0, 0, textColor, this.textShadow.get());
            g.pose().popMatrix();
         }

         RenderUtil.stopGlScissor();
         scissored = false;

         // 平滑滚动条，位置使用 visualScroll；颜色保持原版灰/深灰，不加主题色。
         // 只在遮罩完全展开后显示，避免聊天栏展开到一半时出现一根满高度的滚动条。
         if (open && lines.size() > lineCount && this.maskLines >= (float)lineCount - 0.05F) {
            float track = (float)lineCount * (float)LINE_HEIGHT;
            float thumb = Math.max(8.0F, track * (float)lineCount / (float)lines.size());
            float range = (float)Math.max(1, lines.size() - lineCount);
            float position = Mth.clamp(this.visualScroll / range, 0.0F, 1.0F);
            float top = -thumb - position * (track - thumb);
            int scrollAlpha = position > 0.0F ? 170 : 96;
            Gui.drawRect(-3.0F, top, -1.0F, top + thumb, (scrollAlpha << 24) | (position > 0.0F ? 13382451 : 3355562));
            Gui.drawRect(-1.0F, top, 0.0F, top + thumb, (scrollAlpha << 24) | 13421772);
         }
      } finally {
         if (scissored) {
            RenderUtil.stopGlScissor();
         }

         GlStateManager.popMatrix();
      }
   }
}
