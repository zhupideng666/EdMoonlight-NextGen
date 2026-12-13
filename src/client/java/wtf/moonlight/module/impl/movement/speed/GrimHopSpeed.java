package wtf.moonlight.module.impl.movement.speed;

import com.cubk.EventTarget;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.VelocityEvent;
import wtf.moonlight.module.impl.movement.Speed;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.module.impl.misc.Debug;

/**
 * Moonlight 1.8.9 Speed 的 {@code GrimHop} 原样移植（Moonlight-Recovered 的 Speed.java）。
 *
 * <p>和现有的 "Grim Hop"（{@link OldGrimSpeed}，针对 Grim 2.3.65 重写过、不发额外包）不同，这一版完全按 1.8 原版行为：
 * <ul>
 *  <li>{@code onMotion} POST：速度 ≥ 0.1 且（预测下一 tick 仍不会落地，或已在地面超过 1 tick）时，
 *      多发一个空的 {@code C03PacketPlayer}（1.8 的无参构造 = 只带 onGround=false）；</li>
 *  <li>{@code onVelocity}：在地面超过 1 tick 时击退水平加成 0.085；否则加成 0.03 并叠 {@code MotionY Addition}。</li>
 * </ul>
 *
 * <p>注意：多发空飞行包会被 Grim 2.3.65 的 Timer/BadPackets 判异常（见 {@link OldGrimSpeed} 的说明）。
 * 这个模式是给旧 Grim / 其他按 1.8 规则校验的服务器用的。
 */
public class GrimHopSpeed extends Mode<Speed> {
  /** 空中击退时叠加到 motionY 的增量（原版 1.8 默认 0.03）。 */
   private final SliderValue yAddition = this.number("MotionY Addition", 0.03, -0.05, 0.03, 0.01);

   private long lastLog;
   private int sent;
   private int boosted;

   public GrimHopSpeed(String name, Speed parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      this.lastLog = System.currentTimeMillis();
      this.sent = 0;
      this.boosted = 0;
      DebugUtil.sendMessage("[Grim Hop (Legacy)] active, target " + wtf.moonlight.util.ProtocolUtil.targetVersion());
   }

  /** 每秒一次：发了多少个额外 C03、收到几次击退加成、当前速度和 onGroundTicks。 */
   private void debugTick() {
      long now = System.currentTimeMillis();
      if (now - this.lastLog < 1000L) {
         return;
      }

      this.lastLog = now;
      if (Debug.on(Debug.Channel.SPEED)) {
         DebugUtil.sendMessage("[Grim Hop (Legacy)] extra C03/s=" + this.sent + " boost/s=" + this.boosted
            + " speed=" + String.format(java.util.Locale.ROOT, "%.3f", MovementUtil.getSpeed())
            + " onGroundTicks=" + mc.player.ed().onGroundTicks + " onGround=" + mc.player.onGround());
      }

      this.sent = 0;
      this.boosted = 0;
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (this.getParent().blockedByChecks()) {
         return;
      }

      if (MovementUtil.getSpeed() < 0.1) {
         return;
      }

      if (!event.isPost()) {
         return;
      }

      if (PlayerUtil.getPredictFallTick(1) == -1 && !mc.player.onGround() || mc.player.ed().onGroundTicks > 1) {
  // 1.8 new C03PacketPlayer()：只带 onGround=false
         this.getParent().sendPacket(new ServerboundMovePlayerPacket.StatusOnly(false, false));
         this.sent++;
         this.debugTick();
      }
   }

   @EventTarget
   public void onVelocity(VelocityEvent event) {
      if (this.getParent().blockedByChecks()) {
         return;
      }

      this.boosted++;
      this.debugTick();
      if (mc.player.ed().onGroundTicks > 1) {
         event.setBoostAmount(0.085);
      } else {
         event.setBoostAmount(0.03);
         event.setYAddition(this.yAddition.getValue().floatValue());
      }
   }
}
