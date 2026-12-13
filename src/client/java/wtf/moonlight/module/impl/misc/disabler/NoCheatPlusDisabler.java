package wtf.moonlight.module.impl.misc.disabler;

import com.cubk.EventTarget;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Input;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.misc.Disabler;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.packet.PacketUtils;

/**
 * NoCheatPlus（3.16.x，1.8 系服务端）绕过。
 * <p>
 * 来源：照抄 OpenRise 的 NCP 系列实现，再按 EdMoonlight 26.2 的包映射改写：
 * <ul>
 *   <li><b>Sneak Bypass</b> — {@code com.alan.clients.module.impl.movement.sneak.NCPSneak}：
 *       1.8 版是 PRE 发 C0B STOP_SNEAKING、POST 发 C0B START_SNEAKING，让 NCP 的 MovingData 在检查位移那一包里
 *       认为玩家没在潜行（潜行减速 / 潜行移动的判定被跳过），而客户端自己一直是潜行状态。
 *       1.21.6+ 没有 C0B，潜行只随 {@link ServerboundPlayerInputPacket} 发，所以这里改成 PRE 发 shift=false 的
 *       PlayerInput、POST 再补一包 shift=true 的，经 ViaFabricPlus 往下翻译后语义与 1.8 那对 C0B 相同。</li>
 *   <li><b>Swing Order</b> — NCP 的 {@code blockinteract / fight.noswing} 要求放置和攻击之前已经有挥手动画；
 *       这里在放置/攻击包之前补一包 Arm Swing（Scaffold 的 No Swing 关掉挥手之后也能过）。</li>
 *   <li><b>Place Interval</b> — NCP 的 {@code blockplace.fastplace}：按最短间隔卡住自己的连续放置，
 *       超出间隔的 C08 先扣下来，到点再发（1 格/tick 的搭路在 NCP 上就是这么卡的）。</li>
 *   <li><b>Tower Air Click</b> — {@code com.alan.clients.module.impl.player.scaffold.tower.NCPTower}：
 *       1.8 的 {@code C08PacketPlayerBlockPlacement(null)}（对空右键），刷新服务端 blockplace 计时，
 *       塔跳时 NCP 不会因为连续放置把脚下方块取消掉。26.2 对应 {@code ServerboundUseItemPacket}。</li>
 *   <li><b>Tower Jump Boost</b> — 同 NCPTower：Y 坐标贴到整格再给 0.42 的起跳速度，
 *       塔跳第一格不会因为浮点余量被 NCP 的 survivalfly 当成异常上升。</li>
 * </ul>
 * 依赖的父模块勾选项名：{@code NCP}。
 */
public class NoCheatPlusDisabler extends Mode<Disabler> {
   private final BoolValue sneakBypass = this.bool("NCP Sneak", true);
   private final BoolValue swingOrder = this.bool("NCP Swing Order", true);
   /** 0 = 不卡放置间隔（原样放行），单位毫秒。NCP 默认一条 100ms 上下的间隔，按服务器 config 调。 */
   private final SliderValue placeInterval = this.number("NCP Place Interval", 0.0, 0.0, 500.0, 5.0);
   private final BoolValue towerClick = this.bool("NCP Tower Air Click", true);
   private final BoolValue towerBoost = this.bool("NCP Tower Jump Boost", false);

   private final Deque<Packet<?>> pendingPlaces = new ArrayDeque<>();
   private long lastPlace;
   private long lastSwing;
  /** PRE 把服务端潜行关掉之后置位，POST / 关闭模块时补回真正的潜行状态。 */
   private boolean sneakDesynced;

   public NoCheatPlusDisabler(String name, Disabler parent) {
      super(name, parent);
   }

   @Override
   public void onDisable() {
      if (this.sneakDesynced && mc.player != null && mc.getConnection() != null) {
         this.sneakDesynced = false;
         Input keys = mc.player.input.keyPresses;
         PacketUtils.sendPacketNoEvent(new ServerboundPlayerInputPacket(
            new Input(keys.forward(), keys.backward(), keys.left(), keys.right(), keys.jump(), keys.shift(), keys.sprint())
         ));
      }
      this.flushPlaces(true);
      this.pendingPlaces.clear();
      this.lastPlace = 0L;
      this.lastSwing = 0L;
   }

  // ---- NCP Sneak：PRE 关潜行、POST 开回来 ----
   @EventTarget
   public void onMotion(MotionEvent event) {
      if (mc.player == null || mc.getConnection() == null) return;
      if (!this.sneakBypass.get() || mc.player.isPassenger() || mc.player.getAbilities().flying) return;
      if (!mc.player.isShiftKeyDown()) return;
      if (event.isPre()) {
         this.sendSneakState(false);
      } else if (event.isPost()) {
         this.sendSneakState(true);
      }
   }

   private void sendSneakState(boolean sneaking) {
      if (sneaking) {
  // POST：只有 PRE 真的把服务端潜行关掉过才补回来
         if (!this.sneakDesynced) return;
         this.sneakDesynced = false;
      } else {
         if (!mc.player.isShiftKeyDown()) return;
         this.sneakDesynced = true;
      }
      Input keys = mc.player.input.keyPresses;
      PacketUtils.sendPacketNoEvent(new ServerboundPlayerInputPacket(
         new Input(keys.forward(), keys.backward(), keys.left(), keys.right(), keys.jump(), sneaking, keys.sprint())
      ));
   }

  // ---- Swing Order / Place Interval ----
   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getState() != PacketEvent.State.OUTGOING || mc.player == null) return;
      Packet<?> packet = event.getPacket();
      long now = System.currentTimeMillis();

      if (packet instanceof ServerboundSwingPacket) {
         this.lastSwing = now;
         return;
      }

      boolean place = packet instanceof ServerboundUseItemOnPacket;
      if (!place && !PacketUtils.isAttack(packet)) return;

      if (this.swingOrder.get() && now - this.lastSwing > 40L) {
         this.lastSwing = now;
         PacketUtils.sendPacketNoEvent(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
      }

      if (place && this.placeInterval.getValue() > 0.0F) {
         long interval = (long) this.placeInterval.getValue().floatValue();
         if (now - this.lastPlace < interval) {
            event.setCancelled(true);
            this.pendingPlaces.add(packet);
            return;
         }
         this.lastPlace = now;
      }
   }

   @EventTarget
   public void onTick(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE || mc.player == null) return;
      this.flushPlaces(false);
      if (!this.towerClick.get() && !this.towerBoost.get()) return;
      if (mc.player.isPassenger() || !mc.options.keyJump.isDown()) return;
      Scaffold scaffold = this.getModule(Scaffold.class);
      if (scaffold == null || !scaffold.isEnabled() || !mc.player.onGround()) return;
  // 只在手上是方块时补这一下对空右键：拿食物 / 药水时发 C08 会真的开始吃 / 喝
      if (!(mc.player.getMainHandItem().getItem() instanceof net.minecraft.world.item.BlockItem)) return;

      if (this.towerClick.get()) {
         PacketUtils.useItemNoEvent(InteractionHand.MAIN_HAND);
      }
      if (this.towerBoost.get()) {
         double y = mc.player.getY();
         if (y - Math.floor(y) <= 0.00153598) {
            mc.player.setPos(mc.player.getX(), Math.floor(y), mc.player.getZ());
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.42, mc.player.getDeltaMovement().z);
         }
      }
   }

   private void flushPlaces(boolean force) {
      if (this.pendingPlaces.isEmpty() || mc.getConnection() == null) return;
      if (force) {
         while (!this.pendingPlaces.isEmpty()) {
            PacketUtils.sendPacketNoEvent(this.pendingPlaces.poll());
         }
         return;
      }
      long interval = (long) this.placeInterval.getValue().floatValue();
      if (System.currentTimeMillis() - this.lastPlace >= interval) {
         PacketUtils.sendPacketNoEvent(this.pendingPlaces.poll());
         this.lastPlace = System.currentTimeMillis();
      }
   }
}
