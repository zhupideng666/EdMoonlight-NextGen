package wtf.moonlight.module.impl.movement.speed;

import com.cubk.EventTarget;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.movement.Speed;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.misc.GameTimer;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.CryptixMove;
import wtf.moonlight.util.player.MovementUtil;

/**
 * Cryptix 2.7 Speed（低跳 Mode + Strafe/Speed/Offset/Damage Boost/Timer）与 GroundSpeed（"Ground ..." 子模式）。
 * 原逻辑都在 onPreMotion（= MotionEvent PRE，本 tick 移动之后、发包之前），tick 计数用 {@link CryptixMove}。
 */
public class CryptixSpeed extends Mode<Speed> {
   private final ListValue type = this.list(
      "Cryptix Mode",
      new String[]{"Normal", "BlocksMC", "BlocksMC2", "Vulcan", "Vulcan New", "Hypixel", "Ground Hypixel", "Ground BlocksMC", "Ground Strafe", "Ground Vulcan"},
      "BlocksMC"
   );
   private final ListValue strafeMode = this.list("Cryptix Strafe", new String[]{"Ground", "Full", "Directional"}, "Ground");
   private final SliderValue speed = this.number("Cryptix Speed", 1.0, 0.0, 4.0, 0.05, () -> this.ground());
   private final SliderValue offset = this.number("Cryptix Offset", 0.0, -0.5, 0.5, 0.01, () -> this.ground());
   private final BoolValue dmgBoost = this.bool("Cryptix Damage Boost", false, () -> this.ground());
   private final BoolValue timer = this.bool("Cryptix Timer", false, () -> !this.type.is("BlocksMC"));
   private int loaded;
   private boolean stopLowhop;
   private int offStairTick;

   public CryptixSpeed(String name, Speed parent) {
      super(name, parent);
      this.strafeMode.visible = () -> this.isSelected() && !this.ground();
   }

   private boolean ground() {
      return this.type.getValue().startsWith("Ground");
   }

   @Override
   public void onEnable() {
      this.loaded = 0;
      this.stopLowhop = false;
      this.offStairTick = 0;
   }

   @Override
   public void onDisable() {
      GameTimer.setSpeed(1.0F);
      this.loaded = 0;
      if (mc.player == null) {
         return;
      }

      if (this.stopLowhop) {
         CryptixMove.addMotionY(-0.1309F);
      }

      if (this.type.is("BlocksMC")) {
         CryptixMove.multiplyXZ(0.95);
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!event.isPre() || mc.player == null) {
         return;
      }

      CryptixMove.update();
      if (this.ground()) {
         this.groundSpeed();
         return;
      }

      if (this.getModule(Scaffold.class).isEnabled()) {
         GameTimer.setSpeed(1.0F);
         return;
      }

      String mode = this.type.getValue();
      boolean liquid = mc.player.isInWater() || mc.player.isInLava();
      if (mc.player.onGround() && MovementUtil.isMoving() && !mode.equals("Hypixel")) {
         CryptixMove.setMotionY(0.424F);
         if (!mode.equals("Vulcan New") && !mc.player.isUsingItem() && !liquid) {
            CryptixMove.strafe(CryptixMove.speedPotion() ? 0.56 : 0.4 * this.speed.getValue() + this.offset.getValue());
         }
      }

      if (liquid) {
         return;
      }

      if (mode.equals("BlocksMC") && this.timer.get()) {
         if (this.loaded < 30) {
            this.loaded++;
            GameTimer.setSpeed(this.loaded < 10 ? 0.5F : 2.0F);
         }

         if (this.loaded == 30) {
            this.loaded = 0;
         }
      }

      boolean blocksmc = mode.equals("BlocksMC") || mode.equals("BlocksMC2");
      boolean hypixel = mode.equals("Hypixel");
      switch (CryptixMove.offGroundTicks) {
         case 0:
            if (hypixel || blocksmc) {
               mc.player.jumpFromGround();
               CryptixMove.strafe(CryptixMove.speedPotion() ? 0.6 : 0.48);
            }
            break;
         case 1:
            if (hypixel) {
               CryptixMove.setMotionY(0.39F);
               CryptixMove.strafe();
            }
            break;
         case 2:
            if (hypixel) {
               this.stopLowhop = true;
            }
            break;
         case 3:
            if (hypixel) {
               CryptixMove.addMotionY(-0.1309F);
               this.stopLowhop = false;
            }
            break;
         case 4:
            if (hypixel) {
               CryptixMove.addMotionY(-0.2F);
            }
            break;
         case 5:
            if (mode.equals("Vulcan")) {
               CryptixMove.addMotionY(-0.24);
            }
            break;
         case 6:
            if (mode.equals("Vulcan")) {
               CryptixMove.addMotionY(-0.02);
            }

            if (hypixel) {
               CryptixMove.strafe();
            }
            break;
         case 7:
            if (hypixel) {
               CryptixMove.addMotionY(0.075);
               CryptixMove.strafe();
            }
            break;
         case 8:
            if (hypixel) {
               CryptixMove.strafe();
            }
      }

      if (this.strafeMode.is("Full") && !mode.equals("BlocksMC")) {
         CryptixMove.strafe();
      }

      if (blocksmc) {
         CryptixMove.applyFriction();
         if (CryptixMove.motionY() > 0.0 && CryptixMove.offGroundTicks == 4) {
            CryptixMove.setMotionY(-0.09800000190734863);
         }

         KillAura aura = this.getModule(KillAura.class);
         int blockSlot = CryptixMove.blockSlot();
         if (mode.equals("BlocksMC2")
            && CryptixMove.offGroundTicks > 4
            && blockSlot != -1
            && (!aura.isEnabled() || aura.target == null || aura.cryptixAsw == 2 || aura.cryptixAsw == 3)) {
            CryptixMove.addMotionY(0.026);
            // C08(脚下方块, UP, 0.5/1/0.5)：Cryptix 在空中每 tick 往自己脚下发一个放置包（不切槽，服务端按手持物品处理）
            PacketUtils.sendPacket(PacketUtils.useItemOnPacket(CryptixMove.feet(), 1, 0.5F, 1.0F, 0.5F));
         }

         if (CryptixMove.offGroundTicks == 2) {
            CryptixMove.strafe(CryptixMove.speedPotion() ? 0.4 : MovementUtil.getSpeed());
         }

         CryptixMove.strafe();
      }

      if ((mode.equals("Vulcan") || mode.equals("Vulcan New")) && MovementUtil.getSpeed() < 0.2) {
         CryptixMove.strafe(0.2 + Math.random() * 0.002);
      }

      KillAura aura = this.getModule(KillAura.class);
      if (this.dmgBoost.get() && mc.player.hurtTime > 0 && aura.isEnabled() && aura.target != null) {
         CryptixMove.strafe(0.5);
      }

      if (this.strafeMode.is("Directional")
         && CryptixMove.offGroundTicks > 0
         && (CryptixMove.offGroundTicks == 1 || !CryptixMove.airAt(-0.3))) {
         CryptixMove.strafe();
      }
   }

   /** Cryptix GroundSpeed。 */
   private void groundSpeed() {
      String mode = this.type.getValue();
      if (mode.equals("Ground Strafe")
         && MovementUtil.getSpeed() < 0.15315988037089012
         && mc.player.onGround()
         && !mc.player.isUsingItem()
         && !mc.player.isShiftKeyDown()) {
         CryptixMove.strafe(0.15315988037089012);
      }

      if (mode.equals("Ground BlocksMC")) {
         if (CryptixMove.onGroundTicks > 0) {
            CryptixMove.setMotionY(0.0522);
            CryptixMove.strafe(0.28);
         } else {
            CryptixMove.strafe(0.45);
         }
      }

      if (!mc.player.onGround()) {
         return;
      }

      if (mode.equals("Ground Hypixel")) {
         CryptixMove.strafe(0.2);
         CryptixMove.setMotionY(0.27);
      }

      if (mode.equals("Ground Vulcan")) {
         net.minecraft.core.BlockPos p = CryptixMove.feet();
         int[][] offsets = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {1, 0, 1}, {1, 0, -1}, {-1, 0, 1}, {-1, 0, -1},
            {1, 1, 0}, {-1, 1, 0}, {0, 1, 1}, {0, 1, -1}};
         boolean collided = false;
         for (int[] o : offsets) {
            if (!mc.level.getBlockState(p.offset(o[0], o[1], o[2])).isAir()) {
               collided = true;
               break;
            }
         }

         long yMod = CryptixMove.yMod100();
         if (this.offStairTick > 3 && !collided) {
            if (CryptixMove.onGroundTicks > 0 && yMod == 0L) {
               mc.player.setPos(mc.player.getX(), mc.player.getY() + 0.42F, mc.player.getZ());
            }

            if (yMod != 0L && yMod != 42L) {
               this.offStairTick = 0;
            } else {
               CryptixMove.strafe(0.42);
            }
         } else {
            CryptixMove.strafe(0.1);
         }

         if (yMod == 50L || collided) {
            this.offStairTick = 0;
         }

         this.offStairTick++;
      }
   }
}
