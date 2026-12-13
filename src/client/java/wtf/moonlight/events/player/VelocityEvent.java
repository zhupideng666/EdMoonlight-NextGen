package wtf.moonlight.events.player;

import com.cubk.impl.Event;

/**
 * 本地玩家收到 S12（Set Entity Motion）时、在击退真正应用前发出。
 * <ul>
 *  <li>{@link #getReduceAmount()}：水平击退乘数（Velocity 系列的 Cancel / Reduce）；</li>
 *  <li>{@link #getBoostAmount()}：沿击退方向额外增加的水平速率（Moonlight 1.8 Speed GrimHop 的击退加成）；</li>
 *  <li>{@link #getYAddition()}：叠加到 motionY 上的竖直增量（同上，默认 0）。</li>
 * </ul>
 * boost / yAddition 默认 0，不改变任何现有监听者的行为。
 */
public class VelocityEvent implements Event {
   private double reduceAmount;
   private double boostAmount;
   private double yAddition;

   public VelocityEvent(double reduceAmount) {
      this(reduceAmount, 0.0, 0.0);
   }

   public VelocityEvent(double reduceAmount, double boostAmount, double yAddition) {
      this.reduceAmount = reduceAmount;
      this.boostAmount = boostAmount;
      this.yAddition = yAddition;
   }

   public void setReduceAmount(double reduceAmount) {
      this.reduceAmount = reduceAmount;
   }

   public void setBoostAmount(double boostAmount) {
      this.boostAmount = boostAmount;
   }

   public void setYAddition(double yAddition) {
      this.yAddition = yAddition;
   }

   public double getReduceAmount() {
      return this.reduceAmount;
   }

   public double getBoostAmount() {
      return this.boostAmount;
   }

   public double getYAddition() {
      return this.yAddition;
   }
}
