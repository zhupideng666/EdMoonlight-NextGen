package wtf.moonlight.ingameime;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2f;
import wtf.moonlight.util.render.engine.RenderContext;

/**
 * 客户端自绘输入框（ClickGUI 搜索栏、配置名、KillSay 编辑、字符串设置……）接入局内输入法。
 * 原版 IngameIME 只认 GuiTextField：靠 setFocused 发焦点事件、drawTextBox 报光标位置。
 * 自绘输入框没有这两个钩子，所以改成「谁在画光标谁就报一下」：输入框正在输入时每帧调用 {@link #report}，
 * 每帧结束时对比上一帧，变化就发同样的 onControlFocus 事件，光标位置交给 OverlayScreen。
 * 坐标按当前 2D pose 换算回 GUI 坐标（Dropdown 有自己的虚拟缩放）。
 */
public final class TextInputs {
   private static Object reported;
   private static Object current;
   private static int caretX;
   private static int caretY;

   private TextInputs() {
   }

   /** 输入框处于输入状态时，每帧在画光标的地方调用（不论光标这一帧是否闪烁可见） */
   public static void report(Object owner, float localX, float localTopY) {
      if (!ClientProxy.isEnabled()) {
         return;
      }

      GuiGraphicsExtractor graphics = RenderContext.graphics();
      Matrix3x2f pose = graphics != null ? new Matrix3x2f(graphics.pose()) : new Matrix3x2f();
      float gx = pose.m00 * localX + pose.m10 * localTopY + pose.m20;
      float gy = pose.m01 * localX + pose.m11 * localTopY + pose.m21;
      reported = owner;
      caretX = Math.round(gx);
      caretY = Math.round(gy);
   }

   /** 每帧 drawScreen 之后调用：焦点变化转成 IngameIME 的焦点事件 */
   static void endFrame() {
      Object now = reported;
      reported = null;
      if (now != current) {
         if (current != null) {
            ClientProxy.INSTANCE.onControlFocus(current, false);
         }

         current = now;
         if (now != null) {
            ClientProxy.INSTANCE.onControlFocus(now, true);
         }
      }

      if (now != null && IMStates.ActiveControl == now) {
         ClientProxy.Screen.setCaretPos(caretX, caretY);
      }
   }

   /** 界面切换时清掉（原版 onScreenClose 会把输入法关掉，这里只同步自己的状态） */
   static void reset() {
      reported = null;
      current = null;
   }
}
