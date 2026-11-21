package wtf.moonlight.module.impl.movement.fly;

import com.cubk.EventTarget;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.impl.movement.Fly;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.misc.GameTimer;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.CryptixMove;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.RotationUtil;

/**
 * Cryptix 2.7 Fly：
 * <ul>
 *   <li>BlocksMC：地上 0.424 起跳 + 0.485 速度，空中每 tick 往脚下发 C08(DOWN)，第 7 tick 再加速一次，下落时减缓重力，落地关闭。</li>
 *   <li>Experimental：拿弓朝正上方拉 6 tick 射自己，挨箭（掉血）后 1.5 冲刺，然后 38 tick 保持 1 的水平速度。</li>
 *   <li>Verus：每 20 tick（按跳跃 10 tick）跳一次，其余时间 Y 速度不低于 -0.0784，水平 0.4。</li>
 * </ul>
 */
public class CryptixFlight extends Mode<Fly> {
   private final ListValue type = this.list("Cryptix Mode", new String[]{"BlocksMC", "Experimental", "Verus"}, "BlocksMC");
   private final BoolValue jumpOnEdge = this.bool("Jump on Edge", false, () -> !this.type.is("BlocksMC"));
   private int i;
   private boolean hasBow;
   private boolean hasShot;
   private int chargeTicks;
   private int lastSlot;
   private boolean waitingForHit;
   private float lastHealth;

   public CryptixFlight(String name, Fly parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      if (mc.player == null) {
         return;
      }

      this.i = 0;
      this.hasBow = false;
      this.hasShot = false;
      this.chargeTicks = 0;
      this.waitingForHit = false;
      this.lastHealth = mc.player.getHealth();
      if (this.type.is("Experimental")) {
         CryptixMove.multiplyXZ(0.0);
      }

      if (!mc.player.onGround() && this.type.is("BlocksMC")) {
         DebugUtil.sendMessage("Start on ground");
      }
   }

   @Override
   public void onDisable() {
      GameTimer.setSpeed(1.0F);
      if (this.hasBow && !this.hasShot) {
         mc.options.keyUse.setDown(false);
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getState() == PacketEvent.State.INCOMING
         && event.getPacket() instanceof ClientboundSetEntityMotionPacket s12
         && mc.player != null
         && s12.id() == mc.player.getId()
         && !this.waitingForHit) {
         this.waitingForHit = true;
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!event.isPre() || mc.player == null) {
         return;
      }

      CryptixMove.update();
      if (this.type.is("Experimental") && !this.hasShot) {
         // 朝正上方（rotationPitchHead = 指向 posY + 1000）
         RotationUtil.setRotation(new float[]{mc.player.getYRot(), -90.0F}, MovementCorrection.OFF, 1, false);
      }

      switch (this.type.getValue()) {
         case "BlocksMC":
            this.blocksMC();
            break;
         case "Experimental":
            this.experimental();
            break;
         case "Verus":
            if (CryptixMove.offGroundTicks % (mc.options.keyJump.isDown() ? 10 : 20) == 0) {
               mc.player.jumpFromGround();
            } else if (CryptixMove.motionY() < -0.0784000015258789) {
               CryptixMove.setMotionY(-0.0784000015258789);
            }

            CryptixMove.strafeAlways(0.4);
      }
   }

   private void blocksMC() {
      if (this.i == 1 && mc.player.onGround()) {
         CryptixMove.strafe(0.0);
         this.toggle();
         return;
      }

      if (!mc.player.onGround() || !CryptixMove.airAt(-1.0) && this.jumpOnEdge.get()) {
         if (CryptixMove.blockSlot() != -1) {
            if (this.hasShot) {
               PacketUtils.sendPacket(PacketUtils.useItemOnPacket(CryptixMove.feet(), 0, 0.5F, 1.0F, 0.5F));
            }
         } else {
            this.toggle();
            DebugUtil.sendMessage("you need blocks in your hotbar or longjump will fail");
            return;
         }

         if (CryptixMove.offGroundTicks == 7 && this.i == 0) {
            CryptixMove.strafe(CryptixMove.speedPotion() ? 0.62 : 0.46);
            this.i = 1;
         }

         if (CryptixMove.offGroundTicks > 8 && this.i == 1) {
            CryptixMove.multiplyXZ(0.99);
         }

         if ((CryptixMove.offGroundTicks == 11 || CryptixMove.offGroundTicks == 12) && !CryptixMove.airAt(-0.5)) {
            CryptixMove.addMotionY(0.075);
         } else if (CryptixMove.motionY() < 0.0) {
            CryptixMove.addMotionY(0.028);
         }
      } else {
         CryptixMove.setMotionY(0.424F);
         CryptixMove.strafe(CryptixMove.speedPotion() ? 0.68 : 0.485);
         this.hasShot = true;
      }
   }

   private void experimental() {
      if (!this.hasBow) {
         int bowSlot = -1;
         for (int s = 0; s < 9; s++) {
            ItemStack stack = mc.player.getInventory().getItem(s);
            if (stack.getItem() instanceof BowItem) {
               bowSlot = s;
               break;
            }
         }

         if (bowSlot == -1) {
            DebugUtil.sendMessage("No bow found in hotbar!");
            this.toggle();
            return;
         }

         this.lastSlot = mc.player.getInventory().getSelectedSlot();
         mc.player.getInventory().setSelectedSlot(bowSlot);
         this.hasBow = true;
      } else if (!this.hasShot) {
         mc.player.setPos(mc.player.xo, mc.player.getY(), mc.player.zo);
         mc.options.keyUse.setDown(true);
         if (this.chargeTicks++ >= 6) {
            mc.options.keyUse.setDown(false);
            this.hasShot = true;
            this.waitingForHit = true;
         }
      } else if (this.waitingForHit) {
         mc.player.getInventory().setSelectedSlot(this.lastSlot);
         mc.player.setPos(mc.player.xo, mc.player.getY(), mc.player.zo);
         if (mc.player.getHealth() < this.lastHealth) {
            this.waitingForHit = false;
            CryptixMove.strafe(1.5);
         }

         this.lastHealth = mc.player.getHealth();
      } else {
         this.i++;
         CryptixMove.strafeAlways(MovementUtil.isMoving() ? 1.0 : 0.0);
         if (this.i == 38) {
            this.toggle();
         }
      }
   }
}
