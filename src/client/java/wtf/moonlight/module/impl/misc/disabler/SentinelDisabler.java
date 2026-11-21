package wtf.moonlight.module.impl.misc.disabler;

import com.cubk.EventTarget;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.impl.misc.Disabler;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.packet.PacketUtils;

/**
 * Remix (1.21.11) Disabler —— Cubecraft Sentinel：
 * KeepAlive / Pong 每个延迟 2 秒再发，拦掉 START_SPRINTING；
 * 收到拉回（S08）后立刻放出全部延迟包，之后 5 秒内暂停（{@link #isWaiting()}，Fly Sentinel 也会停）。
 */
public class SentinelDisabler extends Mode<Disabler> {
   private static SentinelDisabler active;
   private final ConcurrentLinkedQueue<Held> queue = new ConcurrentLinkedQueue<>();
   private final TimerUtil waitTimer = new TimerUtil();
   private boolean lag;

   public SentinelDisabler(String name, Disabler parent) {
      super(name, parent);
   }

   /** Sentinel 被拉回后的 5 秒冷却期内为 true。 */
   public static boolean isWaiting() {
      SentinelDisabler d = active;
      return d != null && d.lag && !d.waitTimer.hasTimeElapsed(5000L);
   }

   public static boolean isRunning() {
      return active != null;
   }

   @Override
   public void onEnable() {
      this.queue.clear();
      this.lag = false;
      active = this;
   }

   @Override
   public void onDisable() {
      if (active == this) {
         active = null;
      }

      this.flush();
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      // 换服/换世界（CubeCraft 大厅↔游戏走同一条代理连接）时把扣着的 KeepAlive/Pong 放出去：
      // Remix 原版直接 clear，丢掉的回应服务端永远收不到，会一直当作没跟上同步
      this.flush();
      this.lag = false;
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (mc.player == null) {
         return;
      }

      Packet<?> packet = event.getPacket();
      if (event.getState() == PacketEvent.State.INCOMING) {
         if (packet instanceof ClientboundPlayerPositionPacket) {
            this.waitTimer.reset();
            this.lag = true;
            this.flush();
            DebugUtil.sendMessage("Sentinel: lag detected, pausing 5s");
         }

         return;
      }

      if (isWaiting() || event.isCancelled()) {
         return;
      }

      if (packet instanceof ServerboundPlayerCommandPacket command && command.getAction() == ServerboundPlayerCommandPacket.Action.START_SPRINTING) {
         event.setCancelled(true);
      }

      if (packet instanceof ServerboundKeepAlivePacket || packet instanceof ServerboundPongPacket) {
         this.queue.add(new Held(packet));
         event.setCancelled(true);
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (mc.player == null || !event.isPre()) {
         return;
      }

      while (!this.queue.isEmpty()) {
         Held held = this.queue.peek();
         if (!held.timer.hasTimeElapsed(2000L)) {
            break;
         }

         this.queue.poll();
         PacketUtils.sendPacketNoEvent(held.packet);
      }
   }

   private void flush() {
      Held held;
      while ((held = this.queue.poll()) != null) {
         PacketUtils.sendPacketNoEvent(held.packet);
      }
   }

   private static final class Held {
      final Packet<?> packet;
      final TimerUtil timer = new TimerUtil();

      Held(Packet<?> packet) {
         this.packet = packet;
      }
   }
}
