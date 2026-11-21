package wtf.moonlight.module.impl.movement.scaffold.cryptix;

import com.cubk.EventTarget;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BrewingStandBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.EnchantingTableBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.events.player.JumpEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.movement.Speed;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.input.Keys;
import wtf.moonlight.util.misc.GameTimer;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.CryptixMove;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.RotationUtil;

/**
 * Cryptix 2.7 Scaffold 整套移植（Engine = Cryptix）：Rotations（Simple/Strict/Side A/Side B/Hypixel）、
 * Sprint（Vanilla/Keepy A/Keepy B/BlocksMC/Hypixel/BlocksD）、Tower（2/3/4 tick、Hypixel）、Multi Place、Raycast。
 *
 * <p>事件对应：onPreUpdate → {@link PlayerTickEvent} PRE；onPreMotion / onPostMotion → {@link MotionEvent} PRE / POST；
 * EntityLivingBase.jump 里的 {@code scaffold.jump = true} 与 {@code tower27}（为 true 时原版跳跃不生效）→ {@link JumpEvent}。
 * 原版是在发 C03 之前放方块（放置包带的是上一 tick 的服务端角度），这里保持一样。</p>
 */
public class CryptixScaffold extends Mode<Scaffold> {
   private final ListValue rotations = this.list("Cryptix Rotations", new String[]{"None", "Simple", "Strict", "Side A", "Side B", "Hypixel"}, "Simple");
   private final ListValue sprint = this.list(
      "Cryptix Sprint", new String[]{"None", "Vanilla", "Keepy A", "Keepy B", "BlocksMC", "Hypixel", "BlocksD"}, "None"
   );
   private final ListValue tower = this.list("Cryptix Tower", new String[]{"None", "2 tick", "3 tick", "4 tick", "Hypixel"}, "None");
   private final SliderValue towerSpeed = this.number("Tower Speed", 1.0, 0.0, 10.0, 1.0, () -> this.tower.is("None"));
   private final BoolValue multiPlace = this.bool("Multi Place", true);
   private final BoolValue silentSwing = this.bool("Silent Swing", false);
   private final BoolValue raycast = this.bool("Raycast", false);

   private static final BlockPos[] OFFSETS = {
      new BlockPos(-1, 0, 0), new BlockPos(1, 0, 0), new BlockPos(0, 0, 1), new BlockPos(0, 0, -1), new BlockPos(0, -1, 0)
   };
   private static final Direction[] FACINGS = {Direction.EAST, Direction.WEST, Direction.NORTH, Direction.SOUTH, Direction.UP};
   private static final float[][] ANGLE_RANGES = {
      {0.0F, 10.0F, 55.0F, 45.0F}, {270.0F, 280.0F, 55.0F, 45.0F}, {180.0F, 190.0F, 55.0F, 45.0F}, {90.0F, 100.0F, 55.0F, 45.0F},
      {350.0F, 360.0F, -55.0F, -45.0F}, {260.0F, 270.0F, -55.0F, -45.0F}, {170.0F, 180.0F, -55.0F, -45.0F}, {80.0F, 90.0F, -55.0F, -45.0F},
      {10.0F, 20.0F, 53.0F, 45.0F}, {280.0F, 290.0F, 53.0F, 45.0F}, {190.0F, 200.0F, 53.0F, 45.0F}, {100.0F, 110.0F, 53.0F, 45.0F},
      {340.0F, 350.0F, -53.0F, -45.0F}, {250.0F, 260.0F, -53.0F, -45.0F}, {160.0F, 170.0F, -53.0F, -45.0F}, {70.0F, 80.0F, -53.0F, -45.0F},
      {20.0F, 30.0F, 49.0F, 45.0F}, {290.0F, 300.0F, 49.0F, 45.0F}, {200.0F, 210.0F, 49.0F, 45.0F}, {110.0F, 120.0F, 49.0F, 45.0F},
      {330.0F, 340.0F, -49.0F, -45.0F}, {240.0F, 250.0F, -49.0F, -45.0F}, {150.0F, 160.0F, -49.0F, -45.0F}, {60.0F, 70.0F, -46.0F, -45.0F},
      {30.0F, 42.0F, 45.0F, 45.0F}, {300.0F, 312.0F, 45.0F, 45.0F}, {212.0F, 220.0F, 45.0F, 45.0F}, {120.0F, 130.0F, 45.0F, 45.0F},
      {315.0F, 330.0F, -45.0F, -45.0F}, {225.0F, 240.0F, -45.0F, -45.0F}, {135.0F, 150.0F, -45.0F, -45.0F}, {45.0F, 60.0F, -45.0F, -45.0F}
   };

   private BlockPos placePos;
   private float strictYaw;
   private float strictPitch;
   private float preYaw;
   private int keepyY;
   private int towerTick;
   private int placed;
   private int rotationTick;
   private int is;
   private boolean sprinting;
   private boolean tower25;
   private boolean ground;
   private boolean tower26;
   private boolean tower28;
   private boolean jump;
   private boolean tower27;
   private BlockPos previousBlock;
   private float[] previousRotation;
   private int floatTick;
   private int setback;
   private int lastSlot;
   private boolean keysTouched;

   public CryptixScaffold(String name, Scaffold parent) {
      super(name, parent);
   }

   @Override
   public void onEnable() {
      if (mc.player == null) {
         return;
      }

      this.preYaw = mc.player.getYRot() % 360.0F;
      this.keepyY = (int)mc.player.getY();
      this.lastSlot = mc.player.getInventory().getSelectedSlot();
      this.rotationTick = 0;
      this.ground = true;
      this.strictPitch = 83.0F;
      this.strictYaw = (mc.player.getYRot() - 180.0F) % 360.0F;
      this.floatTick = 0;
      this.setback = 0;
      this.placed = 0;
      this.previousBlock = null;
      this.previousRotation = null;
   }

   @Override
   public void onDisable() {
      this.tower26 = false;
      this.tower27 = false;
      this.tower28 = false;
      this.placePos = null;
      GameTimer.setSpeed(1.0F);
      if (this.keysTouched) {
         Keys.setState(Keys.code(mc.options.keySprint), Keys.isPhysicallyDown(mc.options.keySprint));
         Keys.setState(Keys.code(mc.options.keyShift), Keys.isPhysicallyDown(mc.options.keyShift));
         this.keysTouched = false;
      }

      if (mc.player != null) {
         mc.player.getInventory().setSelectedSlot(this.lastSlot);
      }
   }

   private void setKey(KeyMapping key, boolean down) {
      Keys.setState(Keys.code(key), down);
      this.keysTouched = true;
   }

   @EventTarget
   public void onPacket(wtf.moonlight.events.packet.PacketEvent event) {
      if (event.getState() == wtf.moonlight.events.packet.PacketEvent.State.INCOMING
         && event.getPacket() instanceof net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket) {
         this.setback = 40;
      }
   }

   /** EntityLivingBase.jump：记一次跳跃（下一次 Raycast 放置跳过）；tower27 为 true 时原版跳跃不生效。 */
   @EventTarget
   public void onJump(JumpEvent event) {
      this.jump = true;
      if (this.tower27) {
         event.setCancelled(true);
      }
   }

   /** onPreUpdate。 */
   @EventTarget
   public void onTick(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE || mc.player == null) {
         return;
      }

      this.selectBlocks();
      if (mc.player.getMainHandItem().getItem() instanceof BlockItem) {
         this.floatTick--;
         this.setback--;
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (mc.player == null || mc.level == null) {
         return;
      }

      if (event.isPost()) {
         this.postMotion();
         return;
      }

      CryptixMove.update();
      if (mc.options.keyJump.isDown()) {
         this.rotationTick = 0;
      }

      this.sprint(event);
      if (this.getHotbarBlockCount() == 0) {
         return;
      }

      if (this.getRotations()[0] != 0.0F && this.getRotations()[1] != 0.0F && !this.lateRotation()) {
         this.applyRotation(1);
      }

      if (this.shouldPlaceBlock()) {
         if (this.raycast.get()) {
            this.placeBlock();
            if (this.multiPlace.get() && this.shouldPlaceBlock()) {
               this.placeBlock();
               this.placeBlock();
               this.placeBlock();
            }
         } else {
            this.place();
         }
      }

      if (mc.player.getY() % 1.0 > 0.42 && mc.player.onGround()) {
         CryptixMove.setMotionY(0.0);
         mc.player.setPos(mc.player.getX(), mc.player.getY() - 0.0522, mc.player.getZ());
         return;
      }

      if (mc.options.keyJump.isDown()) {
         if (this.tower27 && mc.player.onGround() && mc.player.getY() % 1.0 > 0.42F) {
            return;
         }

         this.tower();
         this.tower27 = false;
         this.tower28 = true;
      } else {
         this.tower25 = true;
         this.towerTick = 1;
      }
   }

   /** Keepy B / BlocksMC 冲刺时转头放在发包之后（下一 tick 的 C03 才带上）。 */
   private boolean lateRotation() {
      return this.sprint.is("Keepy B") || this.sprint.is("BlocksMC");
   }

   private void postMotion() {
      if (this.getHotbarBlockCount() != 0 && this.getRotations()[0] != 0.0F && this.getRotations()[1] != 0.0F && this.lateRotation()) {
         this.applyRotation(2);
      }
   }

   /**
    * rotationYawHead / renderYawOffset / rotationPitchHead 三次赋值：原版每次都重新调 getRotations()（Side A 每调一次插值一次），
    * 这里按同样的次数调用，身体朝向只是外观，结果丢弃。
    */
   private void applyRotation(int keep) {
      float yaw = this.getRotations()[0];
      if (this.getRotations()[2] != 45.0F) {
         this.getRotations();
      }

      float pitch = this.getRotations()[1];
      RotationUtil.setRotation(new float[]{yaw, pitch}, MovementCorrection.OFF, keep, false);
   }

   private void tower() {
      if (this.tower.is("4 tick")) {
         if (mc.player.onGround()) {
            CryptixMove.strafe(this.towerSpeed.getValue() / 10.0);
            CryptixMove.setMotionY(0.42);
         } else if (CryptixMove.offGroundTicks == 3) {
            if (!this.shouldPlaceBlock()) {
               CryptixMove.setMotionY(mc.player.getY() % 1.0);
               this.towerTick = 0;
            } else {
               this.towerTick = 1;
            }
         } else if (CryptixMove.offGroundTicks == 4 && this.towerTick == 1) {
            CryptixMove.addMotionY(-0.07);
         }
      }

      if (this.tower.is("3 tick")) {
         double speed = this.towerSpeed.getValue() / 10.0 * (CryptixMove.speedPotion() ? 1.25 : 1.0);
         if (CryptixMove.yMod100() != 0L) {
            if (mc.player.getY() % 1.0 < 0.1 && !mc.player.onGround()) {
               mc.player.setPos(mc.player.getX(), Math.floor(mc.player.getY()), mc.player.getZ());
            }
         } else if (this.tower25 ? this.towerTick >= 3 : this.towerTick > 3) {
            mc.player.setPos(mc.player.getX(), Math.floor(mc.player.getY()), mc.player.getZ());
            CryptixMove.setMotionY(0.42F);
            CryptixMove.strafe(speed);
            this.towerTick = 0;
            this.tower25 = !this.tower25;
         } else {
            CryptixMove.setMotionY(0.05);
            CryptixMove.strafe(speed);
         }

         if (mc.player.onGround()) {
            CryptixMove.strafe(speed);
         }

         CryptixMove.strafe();
         this.towerTick++;
      }

      if (this.tower.is("2 tick")) {
         double speed = this.towerSpeed.getValue() / 10.0 * (CryptixMove.speedPotion() ? 1.332 : 1.0);
         if (this.towerTick > 5 && CryptixMove.motionY() > 0.0 && this.setback < 0) {
            speed *= 1.081;
         }

         if (this.setback >= 0) {
            speed *= 0.9;
         }

         double yMod = mc.player.getY() % 1.0;
         boolean snapY = Math.round(yMod * 100.0) == 0L || yMod < 0.1 && !mc.player.onGround();
         if (snapY) {
            mc.player.setPos(mc.player.getX(), Math.floor(mc.player.getY()), mc.player.getZ());
            CryptixMove.setMotionY(0.42F);
         }

         if (MovementUtil.isMoving()) {
            this.towerTick++;
            CryptixMove.strafe(speed);
         } else {
            this.towerTick = 0;
            CryptixMove.strafeAlways(0.0);
         }
      }

      if (this.tower.is("Hypixel")) {
         if (MovementUtil.isMoving() && MovementUtil.getSpeed() > 0.1 && !mc.player.onGround()) {
            if (this.towerTick == 1) {
               CryptixMove.setMotionY(0.33F);
            }

            if (this.towerTick == 2) {
               CryptixMove.setMotionY(1.0 - mc.player.getY() % 1.0);
            }

            if (this.towerTick == 3) {
               CryptixMove.setMotionY(0.41965);
               CryptixMove.strafe(0.195 + Math.random() * 5.0E-5);
               this.towerTick = 0;
            }

            this.towerTick++;
         } else {
            this.towerTick = 1;
         }
      }

      if (this.sprinting) {
         CryptixMove.multiplyXZ(0.8);
         this.sprinting = false;
      }
   }

   private void sprintKeys(boolean down) {
      mc.player.setSprinting(down);
      this.setKey(mc.options.keySprint, down);
   }

   private void sprint(MotionEvent event) {
      GameTimer.setSpeed(1.0F);
      boolean moving = MovementUtil.isMoving();
      boolean jumpKey = mc.options.keyJump.isDown();
      switch (this.sprint.getValue()) {
         case "Keepy A":
            if (moving && !jumpKey) {
               this.sprinting = true;
               if (mc.player.onGround()) {
                  mc.player.jumpFromGround();
               }

               this.sprintKeys(true);
            } else {
               this.keepyY = (int)mc.player.getY();
               this.sprintKeys(false);
            }
            break;
         case "Keepy B":
            this.keepyB();
            break;
         case "BlocksMC":
            this.blocksMCSprint(event, moving, jumpKey);
            break;
         case "BlocksD":
            if (moving) {
               this.sprinting = true;
               this.sprintKeys(true);
               GameTimer.setSpeed(1.5F);
            } else {
               this.sprintKeys(false);
            }

            this.tower27 = false;
            break;
         case "None":
            this.sprintKeys(false);
            break;
         case "Vanilla":
            if (moving && !jumpKey) {
               this.sprinting = true;
               this.sprintKeys(true);
            } else {
               this.sprintKeys(false);
            }
            break;
         case "Hypixel":
            this.sprintKeys(false);
            if (moving && !jumpKey) {
               this.sprinting = true;
               if (mc.player.onGround() && this.shouldPlaceBlock()) {
                  this.is++;
                  if (this.is >= 5) {
                     this.setKey(mc.options.keyShift, true);
                     CryptixMove.strafe(0.25);
                     this.is = 0;
                  } else {
                     CryptixMove.strafe();
                     this.sprintKeys(true);
                  }
               } else {
                  this.setKey(mc.options.keyShift, false);
               }
            } else {
               this.keepyY = (int)mc.player.getY();
            }
      }

      if (mc.player.getY() > this.keepyY && mc.player.onGround() || mc.player.getY() < this.keepyY) {
         this.keepyY = (int)mc.player.getY();
      }
   }

   private void blocksMCSprint(MotionEvent event, boolean moving, boolean jumpKey) {
      if (this.tower28 && !jumpKey) {
         CryptixMove.multiplyXZ(0.8);
         this.tower28 = false;
      }

      if (!this.getModule(Speed.class).isEnabled()) {
         if (jumpKey) {
            this.keepyY = (int)mc.player.getY();
         }

         if (!moving) {
            this.ground = true;
            this.is = 0;
            this.floatTick = 0;
            return;
         }

         this.is++;
         if (this.ground && mc.player.onGround()) {
            CryptixMove.setMotionY(0.42F);
            CryptixMove.strafe(0.47);
            this.ground = false;
            return;
         }

         this.sprintKeys(true);
         if (mc.player.onGround() && !jumpKey && !this.ground) {
            if (this.floatTick <= 0) {
               this.ground = true;
               this.is = 0;
               return;
            }

            if ((int)mc.player.getY() != this.keepyY) {
               return;
            }

            this.sprinting = true;
            this.tower27 = true;
            if (CryptixMove.onGroundTicks % 2 == 0) {
               mc.player.setPos(mc.player.getX(), mc.player.getY() + 0.0522, mc.player.getZ());
               // Client.instance.moduleManager.noFall.spoof = false：本 tick 的 C03 报告不在地面
               event.setOnGround(false);
            }

            if (this.setback < 0) {
               CryptixMove.strafe(CryptixMove.speedPotion() ? 0.281 : 0.2);
            }
         }

         if (this.tower26) {
            this.tower26 = false;
         }
      } else {
         if (mc.player.getY() % 1.0 == 0.0 && this.tower27) {
            this.tower27 = false;
            return;
         }

         this.keepyB();
         if (!this.tower26) {
            this.keepyY = (int)mc.player.getY();
         }

         this.tower26 = true;
      }
   }

   private void keepyB() {
      if (MovementUtil.isMoving() && !mc.options.keyJump.isDown()) {
         this.sprinting = true;
         if (mc.player.onGround()) {
            this.is++;
            mc.player.jumpFromGround();
            CryptixMove.strafe(CryptixMove.speedPotion() ? 0.6 : 0.48);
            this.ground = false;
         } else if (CryptixMove.offGroundTicks == 4) {
            CryptixMove.setMotionY(-0.09800000190734863);
         } else if (CryptixMove.offGroundTicks == 2) {
            CryptixMove.strafe(CryptixMove.speedPotion() ? 0.4 : MovementUtil.getSpeed());
         } else {
            CryptixMove.strafe();
         }

         this.sprintKeys(true);
         CryptixMove.applyFriction();
      } else {
         this.is = 0;
         this.ground = true;
         this.keepyY = (int)mc.player.getY();
         this.sprintKeys(false);
      }
   }

   /** RotationUtils.getMovementYaw：按键方向对应的"背对行进方向"角度，0..360。 */
   private static float movementYaw() {
      float yaw = 0.0F;
      double forward = mc.player.zza;
      double strafe = mc.player.xxa;
      if (forward == 0.0) {
         if (strafe == 0.0) {
            yaw = 180.0F;
         } else if (strafe > 0.0) {
            yaw = 90.0F;
         } else {
            yaw = -90.0F;
         }
      } else if (forward > 0.0) {
         if (strafe == 0.0) {
            yaw = 180.0F;
         } else if (strafe > 0.0) {
            yaw = 135.0F;
         } else {
            yaw = -135.0F;
         }
      } else if (strafe == 0.0) {
         yaw = 0.0F;
      } else if (strafe > 0.0) {
         yaw = 45.0F;
      } else {
         yaw = -45.0F;
      }

      return (net.minecraft.util.Mth.wrapDegrees(mc.player.getYRot()) + yaw % 360.0F + 360.0F) % 360.0F;
   }

   /** {yaw, pitch, bodyYaw}；有副作用（rotationTick++、Side A 插值），调用次数与原版一致。 */
   private float[] getRotations() {
      float movementYaw = movementYaw();
      float yaw = movementYaw + 45.0F;
      float pitch = 0.0F;
      float bodyYaw = 45.0F;
      float finishedYaw = yaw;
      switch (this.rotations.getValue()) {
         case "Side A":
            this.rotationTick++;
            for (float[] range : ANGLE_RANGES) {
               if (movementYaw > range[0] && movementYaw < range[1]) {
                  finishedYaw = movementYaw + range[2];
                  bodyYaw = (int)range[3];
                  break;
               }
            }

            this.preYaw = this.preYaw + 0.1F * (finishedYaw - this.preYaw);
            yaw = this.preYaw;
            bodyYaw += yaw;
            pitch = this.strictPitch;
            break;
         case "Side B":
            this.rotationTick++;
            yaw = movementYaw() + 80.0F;
            if (this.isDiagonal()) {
               yaw = movementYaw() + 35.0F;
            }

            if (mc.options.keyRight.isDown() && mc.options.keyUp.isDown()) {
               yaw = movementYaw() + 35.0F;
            }

            if (this.getModule(Speed.class).isEnabled() && this.isDiagonal() && !mc.options.keyJump.isDown()) {
               int ticks = !mc.player.onGround() ? CryptixMove.offGroundTicks : CryptixMove.onGroundTicks;
               yaw = movementYaw() + (ticks % 2 == 1 ? 35 : 80);
            }

            if (CryptixMove.onGroundTicks > 0 && CryptixMove.onGroundTicks < 10 && !mc.options.keyJump.isDown()) {
               yaw = movementYaw() + 80.0F;
            }

            pitch = 85.0F;
            bodyYaw = yaw + 45.0F;
            break;
         case "Simple":
            yaw = movementYaw();
            pitch = this.strictPitch;
            break;
         case "Strict":
            yaw = this.strictYaw;
            pitch = this.strictPitch;
            break;
         case "Hypixel":
            this.rotationTick++;
            for (float[] range : ANGLE_RANGES) {
               if (movementYaw > range[0] && movementYaw < range[1]) {
                  finishedYaw = movementYaw + range[2];
                  bodyYaw = (int)range[3];
                  break;
               }
            }

            yaw = finishedYaw;
            bodyYaw += finishedYaw;
            pitch = this.strictPitch;
            break;
         default:
            // None：yaw = 行进方向 + 45、pitch = 0，原版因 pitch == 0 不转头
      }

      return new float[]{yaw, pitch, bodyYaw};
   }

   private boolean isDiagonal() {
      float wrapped = (mc.player.getYRot() % 360.0F + 360.0F) % 360.0F;
      float yaw = wrapped > 180.0F ? wrapped - 360.0F : wrapped;
      return yaw >= -170.0F
         && yaw <= 170.0F
         && (!(yaw >= -10.0F) || !(yaw <= 10.0F))
         && (!(yaw >= 80.0F) || !(yaw <= 100.0F))
         && (!(yaw >= -100.0F) || !(yaw <= -80.0F));
   }

   private boolean keepY() {
      String s = this.sprint.getValue();
      return s.equals("Keepy A") || s.equals("Keepy B") || s.equals("BlocksMC") || s.equals("Hypixel");
   }

   private BlockPos getTargetBlockPos() {
      BlockPos bp = BlockPos.containing(mc.player.getX(), mc.player.getY() - 1.0, mc.player.getZ());
      if (this.keepY()) {
         bp = BlockPos.containing(mc.player.getX(), this.keepyY - 1.0, mc.player.getZ());
      }

      if (this.tower28 && CryptixMove.motionY() < 0.0) {
         bp = BlockPos.containing(mc.player.getX(), mc.player.getY() - 1.0, mc.player.getZ());
      }

      return bp;
   }

   private boolean shouldPlaceBlock() {
      BlockState state = mc.level.getBlockState(this.getTargetBlockPos());
      return state.isAir() || state.liquid();
   }

   private static boolean isFullBlock(ItemStack stack) {
      return !stack.isEmpty()
         && stack.getItem() instanceof BlockItem item
         && item.getBlock().defaultBlockState().isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
   }

   private boolean holdingBlock() {
      return isFullBlock(mc.player.getMainHandItem());
   }

   private static boolean isInteractable(Block block) {
      return block instanceof AbstractFurnaceBlock
         || block instanceof FenceGateBlock
         || block instanceof ChestBlock
         || block instanceof EnderChestBlock
         || block instanceof EnchantingTableBlock
         || block instanceof BrewingStandBlock
         || block instanceof BedBlock
         || block instanceof DispenserBlock
         || block instanceof HopperBlock
         || block instanceof AnvilBlock
         || block instanceof CraftingTableBlock;
   }

   /** RotationUtils.rayCast：从眼睛按 yaw/pitch 打一条方块射线。 */
   private static BlockHitResult rayCast(double distance, float yaw, float pitch) {
      Vec3 eyes = mc.player.getEyePosition(1.0F);
      Vec3 look = Vec3.directionFromRotation(pitch, yaw);
      return mc.level.clip(new ClipContext(eyes, eyes.add(look.scale(distance)), ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, mc.player));
   }

   private static float[] rotationsToBlock(BlockPos pos) {
      double x = pos.getX() + 0.5;
      double z = pos.getZ() + 0.5;
      double y = pos.getY() - 0.25;
      double dx = x - mc.player.getX();
      double dz = z - mc.player.getZ();
      return new float[]{
         (float)(Math.atan2(dz, dx) * 180.0 / Math.PI - 90.0),
         (float)(-(Math.atan2(y - mc.player.getY() - 1.2, Math.sqrt(dx * dx + dz * dz)) * 180.0 / Math.PI))
      };
   }

   private static float[] rotateToVec3(Vec3 target) {
      double dx = target.x - mc.player.getX();
      double dy = target.y - mc.player.getY();
      double dz = target.z - mc.player.getZ();
      double yaw = Math.atan2(dz, dx) * (180.0 / Math.PI) - 90.0;
      double horizontal = Math.sqrt(dx * dx + dz * dz);
      double pitch = -Math.atan2(dy, horizontal / 2.0) * (180.0 / Math.PI);
      return new float[]{(float)yaw, (float)pitch};
   }

   private record PlaceData(Direction facing, BlockPos pos) {
   }

   private static boolean solid(BlockState state) {
      return !state.canBeReplaced() && !isInteractable(state.getBlock());
   }

   private PlaceData getBlockData(BlockPos pos) {
      if (this.previousBlock != null && this.previousBlock.getY() > mc.player.getY()) {
         this.previousBlock = null;
      }

      for (int lastCheck = 0; lastCheck < 2; lastCheck++) {
         for (int i = 0; i < OFFSETS.length; i++) {
            BlockPos newPos = pos.offset(OFFSETS[i]);
            if (newPos.equals(this.previousBlock)) {
               return new PlaceData(FACINGS[i], newPos);
            }

            if (lastCheck != 0 && solid(mc.level.getBlockState(newPos))) {
               return new PlaceData(FACINGS[i], newPos);
            }
         }
      }

      BlockPos[] additional = {pos.offset(-1, 0, 0), pos.offset(1, 0, 0), pos.offset(0, 0, 1), pos.offset(0, 0, -1), pos.offset(0, -1, 0)};
      for (int lastCheck = 0; lastCheck < 2; lastCheck++) {
         for (BlockPos add : additional) {
            for (int i = 0; i < OFFSETS.length; i++) {
               BlockPos newPos = add.offset(OFFSETS[i]);
               if (newPos.equals(this.previousBlock)) {
                  return new PlaceData(FACINGS[i], newPos);
               }

               if (lastCheck != 0 && solid(mc.level.getBlockState(newPos))) {
                  return new PlaceData(FACINGS[i], newPos);
               }
            }
         }
      }

      for (int lastCheck = 0; lastCheck < 2; lastCheck++) {
         for (BlockPos add2 : OFFSETS) {
            for (BlockPos add : additional) {
               for (int i = 0; i < OFFSETS.length; i++) {
                  BlockPos newPos = add2.offset(add.offset(OFFSETS[i]));
                  if (newPos.equals(this.previousBlock)) {
                     return new PlaceData(FACINGS[i], newPos);
                  }

                  if (lastCheck != 0 && solid(mc.level.getBlockState(newPos))) {
                     return new PlaceData(FACINGS[i], newPos);
                  }
               }
            }
         }
      }

      return null;
   }

   private static float[] searchSequence(float value) {
      int length = (int)value * 2;
      float[] sequence = new float[length + 1];
      int index = 0;
      sequence[index++] = 0.0F;
      for (int i = 1; i <= value; i++) {
         sequence[index++] = i;
         sequence[index++] = -i;
      }

      return sequence;
   }

   /** Raycast 放置：在行进方向 ±90° yaw、目标俯仰 ±12° 里找第一条正好打到要贴的面的射线（原版搜完全部但只用第一条）。 */
   private void placeBlock() {
      ItemStack held = mc.player.getMainHandItem();
      PlaceData data = this.getBlockData(this.getTargetBlockPos());
      if (data == null || !(held.getItem() instanceof BlockItem)) {
         return;
      }

      if (this.jump) {
         this.jump = false;
         return;
      }

      float[] target = rotationsToBlock(data.pos());
      float[] yawList = searchSequence(90.0F);
      float[] pitchList = searchSequence(12.0F);
      float playerYaw = movementYaw();
      double reach = mc.player.blockInteractionRange();
      BlockHitResult found = null;
      for (int pass = 0; pass < 2 && found == null; pass++) {
         for (float checkYaw : yawList) {
            if (found != null || !this.shouldPlaceBlock()) {
               break;
            }

            float fixedYaw = playerYaw + checkYaw;
            for (float checkPitch : pitchList) {
               float fixedPitch = net.minecraft.util.Mth.clamp(target[1] + checkPitch, -90.0F, 90.0F);
               BlockHitResult hit = rayCast(reach, fixedYaw, fixedPitch);
               if (hit.getType() == HitResult.Type.BLOCK
                  && hit.getBlockPos().equals(data.pos())
                  && hit.getDirection() == data.facing()
                  && mc.level.getBlockState(hit.getBlockPos().relative(hit.getDirection())).canBeReplaced()) {
                  found = hit;
                  this.strictYaw = fixedYaw;
                  this.strictPitch = fixedPitch;
                  break;
               }
            }
         }
      }

      if (found != null) {
         this.placeAt(found.getBlockPos(), found.getDirection(), found.getLocation(), 10);
         this.previousBlock = data.pos().relative(data.facing());
      }
   }

   private boolean placeAt(BlockPos pos, Direction face, Vec3 hitVec, int floatTicks) {
      if (!(mc.player.getMainHandItem().getItem() instanceof BlockItem)) {
         return false;
      }

      if (!mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(hitVec, face, pos, false)).consumesAction()) {
         return false;
      }

      if (this.silentSwing.get()) {
         PacketUtils.sendPacket(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
      } else {
         mc.player.swing(InteractionHand.MAIN_HAND);
      }

      this.placePos = pos.relative(face);
      this.previousRotation = new float[]{this.strictYaw, this.strictPitch};
      this.floatTick = floatTicks;
      return true;
   }

   /** 非 Raycast 放置：直接点目标格周围的实心面，Multi Place 开着时一 tick 最多连放 10 次。 */
   private void place() {
      BlockPos targetPos = this.getTargetBlockPos();
      if (!this.shouldPlaceBlock() || this.getHotbarBlockCount() == 0 || !this.holdingBlock()) {
         return;
      }

      if (this.attemptPlaceAt(targetPos)) {
         this.handleMultiPlace();
         return;
      }

      for (Direction facing : Direction.values()) {
         BlockPos offsetPos = targetPos.relative(facing.getOpposite());
         if (this.attemptPlaceAt(offsetPos) && !mc.level.getBlockState(offsetPos).canBeReplaced()) {
            this.handleMultiPlace();
            return;
         }

         BlockPos below = offsetPos.below();
         if (this.attemptPlaceAt(below) && !mc.level.getBlockState(offsetPos).canBeReplaced()) {
            this.handleMultiPlace();
            return;
         }
      }
   }

   private void handleMultiPlace() {
      if (this.multiPlace.get()) {
         if (this.placed < 10) {
            this.placed++;
            this.place();
         } else {
            this.placed = 0;
         }
      } else {
         this.placed = 0;
      }
   }

   private boolean attemptPlaceAt(BlockPos pos) {
      for (Direction facing : Direction.values()) {
         BlockPos offsetPos = pos.relative(facing.getOpposite());
         BlockState state = mc.level.getBlockState(offsetPos);
         if (!state.isAir() && state.getFluidState().isEmpty() && this.shouldPlaceBlock()) {
            if (facing == Direction.DOWN) {
               return false;
            }

            Vec3 hitVec = new Vec3(
               offsetPos.getX() + 0.5 + facing.getStepX() * 0.25,
               offsetPos.getY() + 0.25 + facing.getStepY() * 0.25,
               offsetPos.getZ() + 0.5 + facing.getStepZ() * 0.25
            );
            float[] rot = rotateToVec3(hitVec);
            this.strictYaw = rot[0];
            this.strictPitch = rot[1];
            if (mc.player.distanceToSqr(hitVec) <= 36.0) {
               this.placeAt(offsetPos, facing, hitVec, 5);
               this.placePos = pos;
               return true;
            }
         }
      }

      return false;
   }

   private int getHotbarBlockCount() {
      int count = 0;
      for (int i = 0; i < 9; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (isFullBlock(stack)) {
            count += stack.getCount();
         }
      }

      return count;
   }

   /** 每 tick 切到数量最多的整格方块（不要沙子 / 沙砾）。 */
   private void selectBlocks() {
      int best = -1;
      int maxCount = 0;
      for (int slot = 0; slot < 9; slot++) {
         ItemStack stack = mc.player.getInventory().getItem(slot);
         if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem item)) {
            continue;
         }

         Block block = item.getBlock();
         if (block == Blocks.SAND || block == Blocks.RED_SAND || block == Blocks.GRAVEL) {
            continue;
         }

         if (isFullBlock(stack) && stack.getCount() > maxCount) {
            maxCount = stack.getCount();
            best = slot;
         }
      }

      if (best != -1) {
         mc.player.getInventory().setSelectedSlot(best);
      }
   }

   public BlockPos getPlacePos() {
      return this.placePos;
   }
}
