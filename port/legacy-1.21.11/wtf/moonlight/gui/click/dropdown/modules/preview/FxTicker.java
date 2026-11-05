// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;



import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;

/**
 * 粒子类预览共用的“游戏刻”时钟：模块的模拟都写在 UpdateEvent（每秒 20 次）里，预览按真实时间（scene.seconds()）
 * 折算成同样的 20 tps 去推进，渲染时用 {@link #partial()} 在上一刻 / 这一刻之间插值，与游戏内观感一致、与帧率无关。
 * 一帧最多补 10 刻：卡片被收起再展开时不会一次性快进一大段。
 */
final class FxTicker {
   private static final float TICK = 0.05F;
   private static final int MAX_CATCH_UP = 10;
   private float last = -1.0F;
   private float acc;
   private long ticks;

   /** 本帧应推进的刻数（调用后 {@link #partial()} 生效）。 */
   int advance(float seconds) {
      if (this.last < 0.0F) {
         this.last = seconds;
         return 1;
      }

      this.acc += Math.max(0.0F, seconds - this.last);
      this.last = seconds;
      int n = (int)(this.acc / TICK);
      this.acc -= n * TICK;
      if (n > MAX_CATCH_UP) {
         n = MAX_CATCH_UP;
         this.acc = 0.0F;
      }

      this.ticks += n;
      return n;
   }

   /** 自开始以来的总刻数（做 ticksExisted % n 这类判断）。 */
   long ticks() {
      return this.ticks;
   }

   /** 0..1：距下一刻的进度（renderPartialTicks）。 */
   float partial() {
      return Math.min(1.0F, this.acc / TICK);
   }

   /** 模块 SmoothStepAnimation(400ms) 的输出：t = 已过时间 / 400ms，平滑插值 3t²−2t³。 */
   static float smoothStep(float t) {
      t = Math.max(0.0F, Math.min(1.0F, t));
      return t * t * (3.0F - 2.0F * t);
   }

   static int argb(int rgb, float alpha) {
      return Math.max(0, Math.min(255, Math.round(alpha * 255.0F))) << 24 | rgb & 0xFFFFFF;
   }

   static float lerp(float a, float b, float t) {
      return a + (b - a) * t;
   }

   /** 按名字取模块的设置（这些模块的设置字段是 private 的，用 Module.getValue 读，不改模块）。 */
   @SuppressWarnings("unchecked")
   static <V extends Value> V setting(Module m, String name) {
      Value v = m.getValue(name);
      if (v == null) {
         throw new IllegalStateException(m.getName() + " has no setting \"" + name + "\"");
      }

      return (V)v;
   }
}
