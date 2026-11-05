// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement;
import wtf.moonlight.util.player.InventoryUtil;
import net.minecraft.world.InteractionHand;
import wtf.moonlight.util.input.Keys;

import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
// EdMoonlight-PORT: 1.8 import net.minecraft.util.Direction.Axis
// EdMoonlight-PORT: 1.8 import net.minecraft.util.HitResult.MovingObjectType
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.component.GrimPlaceComponent;
import wtf.moonlight.component.PingSpoofComponent;
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.AfterJumpEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.SafeWalkEvent;
import wtf.moonlight.events.player.StrafeEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.player.Clutch;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RotationUtil;
import wtf.moonlight.util.player.ScaffoldUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.southside.scaffold.FallingPlayer;

@ModuleInfo(
   name = "Scaffold",
   category = Categor.Movement
)
public class Scaffold extends Module {
   public static Scaffold INSTANCE;
   public static int playerStuckTicks = 0;
   public final BoolValue keepFov = new BoolValue("Keep fov", false, this);
   public final SliderValue fovValue = new SliderValue("Fov", 1.2F, 0.8F, 1.5F, 0.05F, this);

   public Scaffold() {
      INSTANCE = this;
   }

   public static void onSprintSet(boolean sprinting) {
   }

   private final ListValue switchBlock = new ListValue("Switch Block", new String[]{"Silent", "Switch", "Spoof"}, "Spoof", this);
   public final BoolValue biggestStack = new BoolValue("Biggest Stack", false, this);
   private final ListValue mode = new ListValue("Mode", new String[]{"Normal", "Telly", "Snap", "NCP"}, "Telly", this);
   private final ListValue placeMode = new ListValue("Place Block Mode", new String[]{"Simulate", "Packet"}, "Simulate", this);
   private final BoolValue extraSearch = new BoolValue("Extra Search", true, this);
   /** 以下两项是在 old.jar 原版之上加的，默认关 = 与 old.jar 完全一致，便于逐项实测哪一项会被检测。 */
   private final BoolValue fallFix = new BoolValue("Fall Fix", false, this);
   private final BoolValue stuckRescue = new BoolValue("Stuck Rescue", false, this);
   /** Flux：被打飞（水平击退 ≥1.5）后 60 tick 内，只要在下落就直接定身自救，不等"够不着"。 */
   private final BoolValue knockbackRescue = new BoolValue("Knockback Rescue", true, this, this.stuckRescue::get);
   // 一次定身最多放几块：每 tick 只发一个飞行包后不再触发 Timer，3 块常常差一两块够不到脚下，人解冻后继续掉
   private static final int STUCK_CHAIN_MAX = 8;
   /** 一次下落（落地前）最多靠定身放几块。 */
   private static final int STUCK_BUDGET = 16;
   private final BoolValue blink = new BoolValue("Blink", false, this);
   private final SliderValue limitTick = new SliderValue("Limit Tick", 20.0F, 1.0F, 200.0F, 1.0F, this, this.blink::get);
   private final SliderValue minTellyTicks = new SliderValue("Min Telly Ticks", 1.0F, 1.0F, 5.0F, this, () -> this.mode.is("Telly"));
   private final SliderValue maxTellyTicks = new SliderValue("Max Telly Ticks", 1.0F, 1.0F, 5.0F, this, () -> this.mode.is("Telly"));
   /** Fixed = 上面的 Telly Ticks；Flux = FluxRecode 的时机：斜向走早放、正向晚放，按跳跃键/低速再推迟。 */
   private final ListValue tellyTiming = new ListValue("Telly Timing", new String[]{"Fixed", "Flux"}, "Fixed", this, () -> this.mode.is("Telly"));
   private final BoolValue earlyRotation = new BoolValue("Early Rotation", false, this, () -> this.mode.is("Telly"));
   public final BoolValue smoothRotations = new BoolValue("Smooth Rotations", false, this, () -> this.mode.is("Telly"));
   private final ListValue rotations = new ListValue(
      "Rotations",
      new String[]{
         "Normal",
         "Normal 2",
         "Normal 3",
         "Smart Center",
         "Back",
         "Strict",
         "God Bridge",
         "Reverse",
         "Custom",
         "Unfair Pitch",
         "Hypixel",
         "Unfair Smart Center",
         "Derp",
         "Grim",
         "OnTick"
      },
      "Unfair Smart Center",
      this,
      () -> !this.mode.is("Telly") || !this.smoothRotations.get()
   );
   private final BoolValue applyGCD = new BoolValue("Rotation Apply GCD", false, this);
   private final SliderValue customYaw = new SliderValue("Custom Yaw", 180.0F, 0.0F, 180.0F, 1.0F, this, () -> this.rotations.is("Custom"));
   private final SliderValue minPitch = new SliderValue(
      "Min Pitch Range", 55.0F, 50.0F, 90.0F, 0.1F, this, () -> this.rotations.is("Custom") || this.rotations.is("God Bridge")
   );
   public final SliderValue maxPitch = new SliderValue(
      "Max Pitch Range", 75.0F, 50.0F, 90.0F, 0.1F, this, () -> this.rotations.is("Custom") || this.rotations.is("God Bridge")
   );
   private final BoolValue customRotationSetting = new BoolValue("Custom Rotation Setting", false, this);
   private final ListValue smoothMode = new ListValue(
      "Rotations Smooth", RotationUtil.smoothModes, RotationUtil.smoothModes[0], this, this.customRotationSetting::get
   );
   private final SliderValue minYawRotSpeed = new SliderValue("Min Yaw Rotation Speed", 45.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);
   private final SliderValue minPitchRotSpeed = new SliderValue("Min Pitch Rotation Speed", 45.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);
   private final SliderValue maxYawRotSpeed = new SliderValue("Max Yaw Rotation Speed", 90.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);
   private final SliderValue maxPitchRotSpeed = new SliderValue("Max Pitch Rotation Speed", 90.0F, 1.0F, 180.0F, 1.0F, this, this.customRotationSetting::get);
   private final SliderValue bezierP0 = new SliderValue(
      "Bezier P0",
      0.0F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue bezierP1 = new SliderValue(
      "Bezier P1",
      0.05F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue bezierP2 = new SliderValue(
      "Bezier P2",
      0.2F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue bezierP3 = new SliderValue(
      "Bezier P3",
      0.4F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue bezierP4 = new SliderValue(
      "Bezier P4",
      0.6F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue bezierP5 = new SliderValue(
      "Bezier P5",
      0.8F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue bezierP6 = new SliderValue(
      "Bezier P6",
      0.95F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue bezierP7 = new SliderValue(
      "Bezier P7",
      0.1F,
      0.0F,
      1.0F,
      1.0F,
      this,
      () -> this.customRotationSetting.canDisplay()
         && this.customRotationSetting.get()
         && (this.smoothMode.is(RotationUtil.smoothModes[1]) || this.smoothMode.is(RotationUtil.smoothModes[8]))
   );
   private final SliderValue elasticity = new SliderValue(
      "Elasticity",
      0.3F,
      0.1F,
      1.0F,
      0.01F,
      this,
      () -> this.customRotationSetting.canDisplay() && this.customRotationSetting.get() && this.smoothMode.is(RotationUtil.smoothModes[7])
   );
   private final SliderValue dampingFactor = new SliderValue(
      "Damping Factor",
      0.5F,
      0.1F,
      1.0F,
      0.01F,
      this,
      () -> this.customRotationSetting.canDisplay() && this.customRotationSetting.get() && this.smoothMode.is(RotationUtil.smoothModes[7])
   );
   public final BoolValue smoothlyResetRotation = new BoolValue("Smoothly Reset Rotation", true, this, this.customRotationSetting::get);
   private final MultiBoolValue addons = new MultiBoolValue(
      "Addons",
      Arrays.asList(
         new BoolValue("Sprint", true),
         new BoolValue("Swing", true),
         new BoolValue("Movement Fix", false),
         new BoolValue("Ray Trace", false),
         new BoolValue("Keep Y", true),
         new BoolValue("Speed Keep Y", false),
         new BoolValue("Safe Walk", false),
         new BoolValue("Safe Walk When No Data", false),
         new BoolValue("AD Strafe", false),
         new BoolValue("Hover", true),
         new BoolValue("Sneak", false),
         new BoolValue("Jump", false),
         new BoolValue("Target Block ESP", false)
      ),
      this
   );
   private final ListValue keepYList = new ListValue(
      "Keep Y Mode",
      new String[]{"Extra", "Vanilla"},
      "Extra",
      this,
      () -> (this.mode.is("Telly") || this.mode.is("NCP"))
         && this.addons.isEnabled("Sprint")
         && (this.addons.isEnabled("Keep Y") || this.addons.isEnabled("Speed Keep Y"))
   );
   private final SliderValue blocksToJump = new SliderValue("Blocks To Jump", 7.0F, 1.0F, 8.0F, this, () -> this.addons.isEnabled("Jump"));
   private final SliderValue blocksToSneak = new SliderValue("Blocks To Sneak", 7.0F, 1.0F, 8.0F, this, () -> this.addons.isEnabled("Sneak"));
   private final SliderValue sneakDistance = new SliderValue("Sneak Distance", 0.0F, 0.0F, 0.5F, 0.01F, this, () -> this.addons.isEnabled("Sneak"));
   private final ListValue tower = new ListValue("Tower", new String[]{"Jump", "Vanilla", "NCP"}, "Jump", this, () -> !this.mode.is("Telly"));
   private final BoolValue towerStop = new BoolValue("Tower Stop", true, this, () -> this.tower.is("NCP"));
   private final SliderValue towerStopTick = new SliderValue(
      "Tower Stop Tick", 7.0F, 4.0F, 20.0F, this, () -> this.towerStop.canDisplay() && this.towerStop.get()
   );
   private final ListValue towerMove = new ListValue("Tower Move", new String[]{"Jump", "Vanilla", "NCP", "Low"}, "Jump", this, () -> !this.mode.is("Telly"));
   private final BoolValue towerMoveStop = new BoolValue("Tower Move Stop", true, this, () -> this.tower.is("NCP"));
   private final SliderValue towerMoveStopTick = new SliderValue(
      "Tower Stop Tick", 7.0F, 4.0F, 20.0F, this, () -> this.towerMoveStop.canDisplay() && this.towerMoveStop.get()
   );
   public final BoolValue towerMoveNoSpeed = new BoolValue("Tower Move No Speed", false, this);
   private final ListValue wdSprint = new ListValue(
      "WD Sprint Mode",
      new String[]{"Offset"},
      "Bottom",
      this,
      () -> this.mode.is("NCP") && this.addons.isEnabled("Sprint") && !this.addons.isEnabled("Keep Y")
   );
   private final BoolValue sprintBoost = new BoolValue(
      "Sprint Boost Test", true, this, () -> this.mode.is("NCP") && this.addons.isEnabled("Sprint") && !this.addons.isEnabled("Keep Y")
   );
   private final ListValue wdLowhop = new ListValue(
      "WD Fast Fall Mode",
      new String[]{"8 Tick", "7 Tick", "Disabled"},
      "Disabled",
      this,
      () -> this.mode.is("NCP") && this.addons.isEnabled("Sprint") && this.addons.isEnabled("Keep Y")
   );
   private final BoolValue unFlagged = new BoolValue("Un Flagged Test", true, this, () -> this.mode.is("NCP") && this.addons.isEnabled("Sprint"));
   private final BoolValue unPatch = new BoolValue(
      "Un Patch Test",
      true,
      this,
      () -> this.mode.is("NCP") && this.addons.isEnabled("Sprint") && (this.addons.isEnabled("Keep Y") || this.addons.isEnabled("Speed Keep Y"))
   );
   private final SliderValue straightSpeed = new SliderValue(
      "Keep Y Straight Speed",
      1.0F,
      0.5F,
      1.0F,
      0.01F,
      this,
      () -> this.mode.is("NCP") && this.addons.isEnabled("Sprint") && (this.addons.isEnabled("Keep Y") || this.addons.isEnabled("Speed Keep Y"))
   );
   private final SliderValue diagonalSpeed = new SliderValue(
      "Keep Y Diagonal Speed",
      0.95F,
      0.5F,
      1.0F,
      0.01F,
      this,
      () -> this.mode.is("NCP") && this.addons.isEnabled("Sprint") && (this.addons.isEnabled("Keep Y") || this.addons.isEnabled("Speed Keep Y"))
   );
   public final ListValue counter = new ListValue(
      "Counter", new String[]{"None", "Basic", "Normal", "Simple", "Adjust", "Hanabi", "Counter", "Augustus"}, "Normal", this
   );
   public wtf.moonlight.module.impl.movement.Scaffold.PlaceData data;
   BlockPos targetBlock;
   BlockPos underPos = null;
   public BlockPos previousBlock;
   private double smoothY;
   private boolean placed;
   private boolean flagged;
   private boolean placing;
   private boolean isOnRightSide;
   private boolean canPlace = true;
   private boolean blinkStart = false;
   private double onGroundY;
   private int tellyTicks;
   private int oloSlot = -1;
   private int blocksPlaced;
   private int stopTick = 0;
   private long packetTime;
   private float derpYaw;
   private float[] rotation;
   private float[] previousRotation;
   private float[] smoothRotation = new float[]{0.0F, 85.0F};
   private final ArrayList<BlockPos> sortedSearchPos = new ArrayList<>();
   private wtf.moonlight.module.impl.movement.Scaffold.HoverState hoverState = wtf.moonlight.module.impl.movement.Scaffold.HoverState.DONE;

   @Override
   public void onEnable() {
      if (this.addons.isEnabled("Hover") && mc.player.onGround() && !this.isEnabled(Speed.class)) {
         this.hoverState = wtf.moonlight.module.impl.movement.Scaffold.HoverState.JUMP;
      } else {
         this.hoverState = wtf.moonlight.module.impl.movement.Scaffold.HoverState.DONE;
      }

      ArrayList<Double> distanceArr = new ArrayList<>();
      ArrayList<BlockPos> searchPos = new ArrayList<>();
      int circle_radius = 4;

      for (int x = -circle_radius; x <= circle_radius; x++) {
         for (int y = -circle_radius; y < -1; y++) {
            for (int z = -circle_radius; z <= circle_radius; z++) {
               double distance = Math.sqrt(x * x + y * y + z * z);
               if (distance <= circle_radius) {
                  distanceArr.add(distance);
                  searchPos.add(new BlockPos(x, y, z));
               }
            }
         }
      }

      Integer[] indices = new Integer[searchPos.size()];

      for (int i = 0; i < indices.length; i++) {
         indices[i] = i;
      }

      Arrays.sort(indices, Comparator.comparing(distanceArr::get));
      Integer[] var11 = indices;
      int var12 = indices.length;

      for (int var13 = 0; var13 < var12; var13++) {
         int index = var11[var13];
         this.sortedSearchPos.add(searchPos.get(index));
      }

      this.oloSlot = mc.player.getInventory().getSelectedSlot();
      this.onGroundY = mc.player.getBoundingBox().minY;
      this.previousRotation = new float[]{mc.player.yRot + 180.0F, 82.0F};
      // OpenRise onEnable：目标先朝身后、低头 90
      this.grimTarget = new float[]{mc.player.yRot - 180.0F, 90.0F};
      if (this.mode.is("Telly") && this.smoothRotations.get()) {
         this.underPos = null;
         this.smoothY = mc.player.getY();
         this.smoothRotation = new float[]{mc.player.yRot, 85.0F};
      }

      if (this.wdSprint.canDisplay()
         && this.wdSprint.is("Offset")
         && !(PlayerUtil.getBlock(mc.player.blockPosition()) instanceof LiquidBlock)
         && !this.addons.isEnabled("Hover")) {
         if (mc.player.onGround()) {
            this.hoverState = wtf.moonlight.module.impl.movement.Scaffold.HoverState.JUMP;
         } else {
            this.hoverState = wtf.moonlight.module.impl.movement.Scaffold.HoverState.DONE;
         }
      }

      this.flagged = false;
      this.canPlace = true;
   }

   @Override
   public void onDisable() {
      String var1 = this.switchBlock.getValue();
      switch (var1) {
         case "Silent":
            this.sendPacketNoEvent(new ServerboundSetCarriedItemPacket(mc.player.getInventory().getSelectedSlot()));
            break;
         case "Switch":
            mc.player.getInventory().setSelectedSlot(this.oloSlot);
            break;
         case "Spoof":
            mc.player.getInventory().setSelectedSlot(this.oloSlot);
            SpoofSlotComponent.stopSpoofing(this);
      }

      if (this.rescuing) {
         this.rescuing = false;
         playerStuckTicks = 0;
      }

      this.rescuePending = false;
      this.bigVelocityTicks = 0;

      this.previousRotation = this.rotation = null;
      this.blocksPlaced = 0;
      this.canPlace = false;
      this.placed = this.placing = false;
      this.tellyTicks = 0;
      this.data = null;
      this.targetBlock = null;
      this.blinkStart = false;
      this.packetTime = 0L;
      if (this.wdSprint.canDisplay() && this.sprintBoost.get()) {
         mc.player.setDeltaMovement(mc.player.getDeltaMovement().x * (0.8), mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z);
         mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z * (0.8));
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.setTag(this.mode.getValue());
      this.data = null;
      // 上一 tick 排的右键在这之前的 runTick 里已经处理（或被吞掉）了，剩下的不再算自己的
      this.ownClicks = 0;
      if (this.bigVelocityTicks > 0) {
         this.bigVelocityTicks--;
      }

      if (mc.player.onGround() && this.bigVelocityTicks <= 30) {
         this.bigVelocityTicks = 0;
      }

      if (ScaffoldUtil.getBlockSlot() != -1) {
         if (this.rotations.is("Derp")) {
            this.derpYaw += 30.0F;
         }

         String switchMode = this.switchBlock.getValue();
         switch (switchMode) {
            case "Silent":
               this.sendPacketNoEvent(new ServerboundSetCarriedItemPacket(ScaffoldUtil.getBlockSlot()));
               break;
            case "Switch":
               mc.player.getInventory().setSelectedSlot(ScaffoldUtil.getBlockSlot());
               break;
            case "Spoof":
               SpoofSlotComponent.startSpoofing(this, ScaffoldUtil.getBlockSlot());
         }

         if (mc.player.onGround()) {
            this.onGroundY = mc.player.getBoundingBox().minY;
            this.stuckBudget = STUCK_BUDGET;
         }

         double posY = mc.player.getBoundingBox().minY;
         if ((
               this.hoverState != wtf.moonlight.module.impl.movement.Scaffold.HoverState.DONE
                  || this.keepYActive()
            )
            && !mc.options.keyJump.isDown()) {
            posY = this.onGroundY;
         }

         if (this.keepYList.canDisplay()
            && this.keepYList.is("Extra")
            && !this.towering()
            && this.keepYActive()
            && !mc.options.keyJump.isDown()) {
            // Extra 原本配 NCP 低跳（跳不过 1 格）；Telly 满跳顶点约 +1.25，按当前高度会在搭的那层上面多放一块，落上去就升高了，Keep Y 等于没开
            double minY = mc.player.getBoundingBox().minY;
            posY = mc.player.tickCount % 6 != 0 || minY >= this.onGroundY + 1.0 ? this.onGroundY : minY;
         }

         if (this.towerMoving() || this.towering()) {
            this.onGroundY = posY = mc.player.getBoundingBox().minY;
         }

         if (this.mode.is("Telly") && mc.player.onGround()) {
            this.tellyTicks = MathUtil.randomizeInt(this.minTellyTicks.getValue().intValue(), this.maxTellyTicks.getValue().intValue());
         }

         // Fall Fix：Keep Y 下人已经掉到起跳那一层以下（走出边缘/被击退），还按原来的层找方块就够不着了，改成按当前脚下找
         if (this.fallFix.get() && !mc.player.onGround() && mc.player.getBoundingBox().minY < posY - 1.0E-4) {
            posY = mc.player.getBoundingBox().minY;
         }

         double posX = mc.player.getX();
         double posZ = mc.player.getZ();
         this.targetBlock = BlockPos.containing(posX, posY, posZ).offset(Direction.DOWN);
         this.underPos = BlockPos.containing(mc.player.getX(), this.smoothY, mc.player.getZ());
         if (mc.options.keyJump.isDown() || mc.player.onGround()) {
            this.smoothY = mc.player.getY();
         }

         wtf.moonlight.module.impl.movement.Scaffold.PlaceData bc = ScaffoldUtil.getPlaceData(this.targetBlock);
         if (bc != null && ScaffoldUtil.isContainer(bc.blockPos.getBlock())) {
            bc = null;
         }

         if (bc == null) {
            bc = ScaffoldUtil.grab(this.underPos);
            if (bc != null && ScaffoldUtil.isContainer(bc.blockPos.getBlock())) {
               bc = null;
            }
         }

         if (this.extraSearch.get() && bc == null) {
            for (BlockPos Pos : this.sortedSearchPos) {
               BlockPos blockPos = BlockPos.containing(
                  Math.floor(mc.player.getX() + Pos.getX()),
                  (double)((int)(mc.player.getY() + Pos.getY() + mc.player.getEyeHeight())),
                  Math.floor(mc.player.getZ() + Pos.getZ())
               );
               if (ScaffoldUtil.getPlaceData(blockPos) != null && !ScaffoldUtil.isContainer(blockPos.getBlock())) {
                  bc = ScaffoldUtil.getPlaceData(blockPos.offset(Direction.DOWN));
                  break;
               }
            }
         }

         if (this.fallFix.get() && bc == null && !mc.player.onGround()) {
            bc = this.fallSearch();
         }

         this.data = bc;
         this.placing = false;
         if (!this.isEnabled(KillAura.class)
            || this.getModule(KillAura.class).noScaffold.get()
            || this.getModule(KillAura.class).target == null
            || !this.getModule(KillAura.class).shouldAttack()
            || this.data != null) {
            if (this.mode.is("Telly") && mc.player.onGround()) {
               this.tellyTicks = MathUtil.randomizeInt(this.minTellyTicks.getValue().intValue(), this.maxTellyTicks.getValue().intValue());
            }

            if (this.addons.isEnabled("Sprint")) {
               Keys.setState(Keys.code(mc.options.keySprint), true);
            } else {
               Keys.setState(Keys.code(mc.options.keySprint), false);
               mc.player.setSprinting(false);
            }

            if (this.tower.canDisplay()
               && (!this.tower.is("Jump") && this.towering() && !this.isEnabled(Speed.class) || !this.towerMove.is("Jump") && this.towerMoving())) {
               this.hoverState = wtf.moonlight.module.impl.movement.Scaffold.HoverState.JUMP;
               this.blocksPlaced = 0;
            }

            switch (this.hoverState) {
               case JUMP:
                  if (mc.player.onGround() && !this.isEnabled(Speed.class) && !mc.options.keyJump.isDown()) {
                     mc.player.jumpFromGround();
                  }

                  this.hoverState = wtf.moonlight.module.impl.movement.Scaffold.HoverState.FALL;
                  break;
               case FALL:
                  if (mc.player.onGround()) {
                     this.hoverState = wtf.moonlight.module.impl.movement.Scaffold.HoverState.DONE;
                  }
            }

            if (!this.placed) {
               this.rotation = new float[]{mc.player.yRot, mc.player.xRot};
            }

            this.canPlace = this.mode.is("Telly") && this.tellyReady()
               || this.mode.is("Snap") && this.data != null && (mc.player.hasEffect(MobEffects.SPEED) || this.doesNotContainBlock(1))
               || !this.mode.is("Telly") && !this.mode.is("Snap");
            if (this.placeMode.is("Simulate")) {
               mc.player.setPos(mc.player.getX() + mc.player.getDeltaMovement().x, mc.player.getY(), mc.player.getZ());
               mc.player.setPos(mc.player.getX(), mc.player.getY() + mc.player.getDeltaMovement().y, mc.player.getZ());
               mc.player.setPos(mc.player.getX(), mc.player.getY(), mc.player.getZ() + mc.player.getDeltaMovement().z);
            }

            if (this.data == null) {
               this.placeNote = "no data";
            }

            if (this.fallFix.get() && this.data == null) {
               // old.jar 这里 data 为 null 时 place() 空指针，跳过下面的还原，Simulate 下客户端位置被平白推前一个 motion
               if (this.placeMode.is("Simulate")) {
                  mc.player.setPos(mc.player.getX() - mc.player.getDeltaMovement().x, mc.player.getY(), mc.player.getZ());
                  mc.player.setPos(mc.player.getX(), mc.player.getY() - mc.player.getDeltaMovement().y, mc.player.getZ());
                  mc.player.setPos(mc.player.getX(), mc.player.getY(), mc.player.getZ() - mc.player.getDeltaMovement().z);
               }

               return;
            }

            this.getRotations();
            if (this.stuckRescue.get() && this.canPlace && !this.rescuing && this.needsStuck() && this.startRescue()) {
               this.placeNote = "stuck rescue start";
            } else if (this.rotations.is("Grim")) {
               this.grimPlace(this.data.blockPos, this.data.facing);
            } else if (this.rotations.is("OnTick")) {
               this.onTickPlace(this.data.blockPos, this.data.facing);
            } else {
               this.place(this.data.blockPos, this.data.facing, this.getVec3(this.data));
            }

            if (this.placeMode.is("Simulate")) {
               mc.player.setPos(mc.player.getX() - mc.player.getDeltaMovement().x, mc.player.getY(), mc.player.getZ());
               mc.player.setPos(mc.player.getX(), mc.player.getY() - mc.player.getDeltaMovement().y, mc.player.getZ());
               mc.player.setPos(mc.player.getX(), mc.player.getY(), mc.player.getZ() - mc.player.getDeltaMovement().z);
            }
         }
      }
   }

   /**
    * 原版是 Keep Y 只在 Speed 关着时生效、Speed 开着要另开 Speed Keep Y。Speed 常驻开着（如 EntityCollide 只在贴人时加速）时
    * Keep Y 永远不生效、Speed Keep Y 又没有自动起跳，两个都等于没用，所以 Keep Y 不再看 Speed。
    */
   /**
    * Telly 什么时候开始放。Flux 模式照 FluxRecode Scaffold：不按跳跃时斜向（yaw 离正方向 &gt;10°）离地 3 tick、正向 4 tick（接近顶点）；
    * 按着跳跃时 1 / 2 tick；水平速度不大时，起跳头 1 tick（两轴都在动）/ 2 tick（贴着轴走或原地）不放。
    */
   private boolean tellyReady() {
      int off = mc.player.ed().offGroundTicks;
      if (!this.tellyTiming.is("Flux")) {
         return off >= this.tellyTicks;
      }

      if (mc.player.onGround()) {
         return false;
      }

      // 已经掉到起跳层下面了就别等，马上放
      if (mc.player.getBoundingBox().minY < this.onGroundY - 0.5) {
         return true;
      }

      float yaw = (mc.player.yRot % 360.0F + 360.0F) % 360.0F;
      float toAxis = yaw % 90.0F;
      boolean diagonal = toAxis > 10.0F && toAxis < 80.0F;
      boolean jump = mc.options.keyJump.isDown();
      int need = jump ? (diagonal ? 1 : 2) : (diagonal ? 3 : 4);
      double mx = Math.abs(mc.player.getDeltaMovement().x);
      double mz = Math.abs(mc.player.getDeltaMovement().z);
      if (Math.max(mx, mz) <= 0.4) {
         need = Math.max(need, mx >= 0.03 && mz >= 0.03 ? 2 : 3);
      }

      return off >= need;
   }

   private boolean keepYActive() {
      return this.addons.isEnabled("Keep Y") || this.addons.isEnabled("Speed Keep Y") && this.isEnabled(Speed.class);
   }

   public boolean doesNotContainBlock(int down) {
      return mc.level.getBlockState(wtf.moonlight.core.ext.BlockPosExt.of(mc.player).down(down)).canBeReplaced();
   }

   @EventTarget
   public void onRotationUpdate(UpdateEvent event) {
      boolean isTellyMode = this.mode.is("Telly") && this.smoothRotations.get();
      if (!isTellyMode && (this.rotations.is("Grim") || this.rotations.is("OnTick"))) {
         // Grim / OnTick：转头只在 grimPlace / onTickPlace 真放块时发，其余 tick 服务端转头 = 视角，这里不转
         return;
      }

      if (isTellyMode || this.canPlace || this.mode.is("Telly") && this.earlyRotation.get() && !mc.player.onGround()) {
         float[] targetRotation = isTellyMode ? this.smoothRotation : this.rotation;
         if (Clutch.isWorking()) {
            return;
         }

         if (this.customRotationSetting.get()) {
            RotationUtil.setRotation(
               targetRotation,
               this.smoothMode.getValue(),
               this.addons.isEnabled("Movement Fix") ? MovementCorrection.SILENT : MovementCorrection.OFF,
               this.minYawRotSpeed.getValue(),
               this.maxYawRotSpeed.getValue(),
               this.minPitchRotSpeed.getValue(),
               this.maxPitchRotSpeed.getValue(),
               this.bezierP0.getValue(),
               this.bezierP1.getValue(),
               this.bezierP2.getValue(),
               this.bezierP3.getValue(),
               this.bezierP4.getValue(),
               this.bezierP5.getValue(),
               this.bezierP6.getValue(),
               this.bezierP7.getValue(),
               this.elasticity.getValue(),
               this.dampingFactor.getValue(),
               this.smoothlyResetRotation.get()
            );
         } else {
            RotationUtil.setRotation(
               targetRotation, this.addons.isEnabled("Movement Fix") ? MovementCorrection.SILENT : MovementCorrection.OFF, this.applyGCD.get()
            );
         }
      }
   }

   @EventTarget
   public void onSafeWalk(SafeWalkEvent event) {
      if (this.addons.isEnabled("Safe Walk") && mc.player.onGround() || this.addons.isEnabled("Safe Walk When No Data") && this.data == null) {
         event.setCancelled(true);
      }
   }

   @EventTarget
   public void onMovementInput(MoveInputEvent event) {
      if (!this.isEnabled(KillAura.class)
         || this.getModule(KillAura.class).noScaffold.get()
         || this.getModule(KillAura.class).target == null
         || !this.getModule(KillAura.class).shouldAttack()
         || this.data != null) {
         if (this.mode.is("NCP") && this.towerMoving() && !this.isEnabled(Speed.class) && this.towerMove.is("Jump")) {
            event.setJumping(this.placing);
         }

         if (this.addons.isEnabled("AD Strafe")
            && MovementUtil.isMoving()
            && MovementUtil.isMovingStraight()
            && mc.gui.screen() == null
            && !Keyboard.isKeyDown(Keys.defaultCode(mc.options.keyJump))
            && mc.player.onGround()) {
            BlockPos b = BlockPos.containing(mc.player.getX(), mc.player.getY() - 0.5, mc.player.getZ());
            if (Direction.fromYRot(mc.player.yRot + 180.0F) == Direction.EAST) {
               if (b.getZ() + 0.5 > mc.player.getZ()) {
                  event.setStrafe(1.0F);
               } else {
                  event.setStrafe(-1.0F);
               }
            } else if (Direction.fromYRot(mc.player.yRot + 180.0F) == Direction.WEST) {
               if (b.getZ() + 0.5 < mc.player.getZ()) {
                  event.setStrafe(1.0F);
               } else {
                  event.setStrafe(-1.0F);
               }
            } else if (Direction.fromYRot(mc.player.yRot + 180.0F) == Direction.SOUTH) {
               if (b.getX() + 0.5 < mc.player.getX()) {
                  event.setStrafe(1.0F);
               } else {
                  event.setStrafe(-1.0F);
               }
            } else if (b.getX() + 0.5 > mc.player.getX()) {
               event.setStrafe(1.0F);
            } else {
               event.setStrafe(-1.0F);
            }
         }

         if (this.addons.isEnabled("Sneak")) {
            double dif = 0.5;
            BlockPos blockPos = wtf.moonlight.core.ext.BlockPosExt.of(mc.player).below();

            for (Direction side : Direction.values()) {
               if (side.getAxis() != Direction.Axis.Y) {
                  BlockPos neighbor = blockPos.offset(side);
                  if (PlayerUtil.isReplaceable(neighbor)) {
                     double calcDif = side.getAxis() == Direction.Axis.Z
                        ? Math.abs(neighbor.getZ() + 0.5 - mc.player.getZ())
                        : Math.abs(neighbor.getX() + 0.5 - mc.player.getX()) - 0.5;
                     if (calcDif < dif) {
                        dif = calcDif;
                     }
                  }
               }
            }

            if (mc.player.onGround()
               && (PlayerUtil.isReplaceable(blockPos) || dif < this.sneakDistance.getValue().floatValue())
               && this.blocksPlaced == this.blocksToSneak.getValue()) {
               event.setSneaking(true);
            }

            if (this.blocksPlaced > this.blocksToSneak.getValue()) {
               this.blocksPlaced = 0;
            }
         }

         if (!(PlayerUtil.getBlock(mc.player.blockPosition()) instanceof LiquidBlock)
            && !this.towering()
            && !this.isEnabled(Speed.class)
            && this.unFlagged.get()
            && this.flagged) {
            event.setSneaking(true);
            if (this.blocksPlaced > 1) {
               this.flagged = false;
            }
         }
      }
   }

   @EventTarget
   public void onStrafe(StrafeEvent event) {
      if (!this.isEnabled(KillAura.class)
         || this.getModule(KillAura.class).noScaffold.get()
         || this.getModule(KillAura.class).target == null
         || !this.getModule(KillAura.class).shouldAttack()
         || this.data != null) {
         if (this.wdLowhop.canDisplay() && this.wdLowhop.is("7 Tick") && this.placed && !this.towering() && !this.isEnabled(Speed.class) && !this.towerMoving()
            )
          {
            switch (mc.player.ed().offGroundTicks) {
               case 1:
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y + (0.057F), mc.player.getDeltaMovement().z);
               case 2:
               default:
                  break;
               case 3:
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y - (0.1309F), mc.player.getDeltaMovement().z);
                  break;
               case 4:
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y - (0.2), mc.player.getDeltaMovement().z);
            }
         }

         if (this.towerMove.is("Low") && this.towerMoving()) {
            if (mc.player.ed().offGroundTicks == 1) {
               mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y + (0.057F), mc.player.getDeltaMovement().z);
               MovementUtil.strafe(Math.max(MovementUtil.getSpeed(), 0.33F + MovementUtil.getSpeedEffect() * 0.075));
            }

            if (mc.player.ed().offGroundTicks == 3) {
               mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y - (0.1309F), mc.player.getDeltaMovement().z);
            }

            if (mc.player.ed().offGroundTicks == 4) {
               mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y - (0.2), mc.player.getDeltaMovement().z);
            }
         }

         if (mc.player.onGround()
            && (this.addons.isEnabled("Keep Y") || this.mode.is("Telly") || this.keepYList.canDisplay())
            && MovementUtil.isMoving()
            && !this.towering()
            && !this.towerMoving()
            && this.addons.isEnabled("Keep Y")
            && (!this.isEnabled(Speed.class) || !this.getModule(Speed.class).mode.is("NCP"))) {
            mc.player.jumpFromGround();
         }

         if (this.addons.isEnabled("Jump")) {
            if (mc.player.onGround()
               && !mc.options.keyJump.isDown()
               && MovementUtil.isMoving()
               && MovementUtil.isMovingStraight()
               && !mc.player.isShiftKeyDown()) {
               if (this.blocksPlaced >= this.blocksToJump.getValue()) {
                  mc.player.jumpFromGround();
                  this.blocksPlaced = 0;
               }
            } else {
               this.blocksPlaced = 0;
            }
         }
      }
   }

   @EventTarget
   public void onMove(MoveEvent event) {
      if (!this.isEnabled(KillAura.class)
         || this.getModule(KillAura.class).noScaffold.get()
         || this.getModule(KillAura.class).target == null
         || !this.getModule(KillAura.class).shouldAttack()
         || this.data != null) {
         if (this.tower.canDisplay() && this.tower.getValue().equals("Vanilla") && !mc.player.hasEffect(MobEffects.JUMP_BOOST) && this.towering()) {
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.42, mc.player.getDeltaMovement().z);
            event.setY(0.42);
         }

         if (this.towerMove.canDisplay()
            && this.towerMove.getValue().equals("Vanilla")
            && MovementUtil.isMoving()
            && MovementUtil.getSpeed() > 0.1
            && !mc.player.hasEffect(MobEffects.JUMP_BOOST)
            && this.towerMoving()) {
            mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.42F, mc.player.getDeltaMovement().z);
         }
      }
   }

   @EventTarget
   public void onAfterJump(AfterJumpEvent event) {
      if (!this.isEnabled(KillAura.class)
         || this.getModule(KillAura.class).noScaffold.get()
         || this.getModule(KillAura.class).target == null
         || !this.getModule(KillAura.class).shouldAttack()
         || this.data != null) {
         if (this.mode.is("NCP") && mc.options.keyJump.isDown() && this.towerMove.is("Jump") && this.placing) {
            MovementUtil.strafe(0.4);
         }
      }
   }

   /** 掉落诊断：每 tick 记一行，掉到起跳层 1 格以下时把最近 FALL_TRACE_SIZE tick 写进 latest.log（[ScaffoldFall]），每次下落只写一次。 */
   private static final int FALL_TRACE_SIZE = 40;
   private final java.util.ArrayDeque<String> fallTrace = new java.util.ArrayDeque<>();
   private String placeNote = "";
   /** 定身自救的记录单独存：冻结的 tick 没有 POST，place() 又会覆盖 placeNote，之前自救记录几乎全丢了。 */
   private String rescueNote = "";
   private boolean fallDumped;

   @EventTarget
   public void onFallTraceMotion(MotionEvent event) {
      if (!event.isPost() || mc.player == null) {
         return;
      }

      double minY = mc.player.getBoundingBox().minY;
      KillAura ka = this.getModule(KillAura.class);
      boolean kaSkip = this.isEnabled(KillAura.class) && !ka.noScaffold.get() && ka.target != null && ka.shouldAttack() && this.data == null;
      float[] server = RotationUtil.serverRotation;
      String line = String.format(
         "t=%d g=%s off=%d y=%.3f my=%.3f gY=%.3f tgt=%s data=%s can=%s rot=%s srv=%s place=[%s]%s%s%s%s%s held=%s",
         mc.player.tickCount,
         mc.player.onGround() ? "1" : "0",
         mc.player.ed().offGroundTicks,
         minY,
         mc.player.getDeltaMovement().y,
         this.onGroundY,
         this.targetBlock == null ? "-" : this.targetBlock.getX() + "," + this.targetBlock.getY() + "," + this.targetBlock.getZ(),
         this.data == null ? "-" : this.data.blockPos.getX() + "," + this.data.blockPos.getY() + "," + this.data.blockPos.getZ() + "/" + this.data.facing,
         this.canPlace ? "1" : "0",
         this.rotation == null ? "-" : String.format("%.1f/%.1f", this.rotation[0], this.rotation[1]),
         server == null || server.length < 2 ? "-" : String.format("%.1f/%.1f", server[0], server[1]),
         this.placeNote,
         this.rescueNote.isEmpty() ? "" : " rescue=[" + this.rescueNote.trim() + "]" + (this.bigVelocityTicks > 0 ? " KB" + this.bigVelocityTicks : ""),
         kaSkip ? " KA-SKIP" : "",
         Clutch.isWorking() ? " CLUTCH" : "",
         mc.player.isUsingItem() ? " USING" : "",
         this.isEnabled(Speed.class) ? " SPEED" : "",
         mc.player.getMainHandItem() == null ? "-" : mc.player.getMainHandItem().getItem().getDescriptionId() + "x" + mc.player.getMainHandItem().getCount()
      );
      this.placeNote = "";
      this.rescueNote = "";
      if (this.fallTrace.size() >= FALL_TRACE_SIZE) {
         this.fallTrace.pollFirst();
      }

      this.fallTrace.addLast(line);
      if (mc.player.onGround()) {
         this.fallDumped = false;
      } else if (!this.fallDumped && minY < this.onGroundY - 1.0) {
         this.fallDumped = true;
         StringBuilder sb = new StringBuilder();
         for (String s : this.fallTrace) {
            sb.append("\n  ").append(s);
         }

         wtf.moonlight.Client.LOGGER.info("[ScaffoldFall] fell below bridge layer (mode={} place={} rotations={} addons fallFix={} stuck={}), last {} ticks:{}",
            this.mode.getValue(), this.placeMode.getValue(), this.rotations.getValue(), this.fallFix.get(), this.stuckRescue.get(), this.fallTrace.size(), sb);
      }
   }

   /** Simulate 放置自己排进原版右键队列的次数；其余右键（玩家手点、按住连点）都不是 Scaffold 的。 */
   private int ownClicks;

   /**
    * 搭路时吞掉玩家自己的右键：手里是方块（Scaffold 换上的）时，手点/按住右键会按准星多放方块，
    * 放到身边/脚下错误的位置会挡住或打乱 Scaffold 的放置，导致掉下去。Simulate 自己排的右键照常放行。
    */
   @EventTarget
   public void onManualRightClick(wtf.moonlight.events.player.RightClickEvent event) {
      if (mc.player == null) {
         return;
      }

      if (this.ownClicks > 0) {
         this.ownClicks--;
         return;
      }

      ItemStack held = mc.player.getMainHandItem();
      if (held != null && InventoryUtil.isBlock(held)) {
         event.setCancelled(true);
         this.placeNote = this.placeNote + " manual-rclick-blocked";
      }
   }

   @EventTarget
   public void onFallTraceClick(wtf.moonlight.events.player.RightClickEvent event) {
      HitResult mop = mc.hitResult;
      this.placeNote = this.placeNote + " vclick="
         + (mop == null ? "null" : mop.getType() == HitResult.Type.BLOCK ? mop.getBlockPos().getX() + "," + mop.getBlockPos().getY() + "," + mop.getBlockPos().getZ() + "/" + mop.getDirection() : mop.getType().name())
         + (mc.gameMode.getIsHittingBlock() ? "(hitting)" : "");
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (!event.isPost()) {
         if (!this.isEnabled(KillAura.class)
            || this.getModule(KillAura.class).noScaffold.get()
            || this.getModule(KillAura.class).target == null
            || !this.getModule(KillAura.class).shouldAttack()
            || this.data != null) {
            if (this.blink.get()) {
               if (!this.blinkStart) {
                  if ((float)this.packetTime > 2000.0F + this.limitTick.getValue() * 50.0F) {
                     this.blinkStart = true;
                  }

                  PingSpoofComponent.spoof(Math.round(2000.0F + this.limitTick.getValue() * 50.0F), true, false, true, false, false, false, false, false);
                  if (PingSpoofComponent.packets.peek() != null) {
                     this.packetTime = System.currentTimeMillis() - PingSpoofComponent.packets.peek().getMillis();
                  }
               } else if (mc.player.xxa == 0.0F && mc.player.zza == 0.0F) {
                  PingSpoofComponent.spoof(99999999, true, false);
                  this.stopTick++;
               } else {
                  PingSpoofComponent.spoof(
                     Math.round(this.limitTick.getValue() * 50.0F + this.stopTick * 50), true, false, true, false, false, false, false, false
                  );
                  if (this.stopTick > 0) {
                     this.stopTick--;
                  }
               }
            }

            if (this.mode.is("Telly") && this.smoothRotations.get()) {
               float f = mc.player.yRot;
               float wrapAngleTo180_float2 = Mth.wrapDegrees(f);
               boolean z2 = Math.abs(wrapAngleTo180_float2 % 90.0F) <= 10.0F || Math.abs(wrapAngleTo180_float2 % 90.0F) >= 80.0F;
               if (!mc.player.onGround()) {
                  this.smoothRotation[0] = MovementUtil.getBindsDirection(mc.player.yRot) - 90.0F;
                  if (mc.player.ed().offGroundTicks > 0) {
                     this.canPlace = true;
                  }
               } else {
                  this.canPlace = false;
               }

               if (!mc.options.keyRight.isDown() || !mc.options.keyLeft.isDown()) {
                  if (this.canPlace) {
                     if (mc.options.keyJump.isDown()) {
                        this.smoothRotation[0] = MovementUtil.getBindsDirection(mc.player.yRot) - 115.0F;
                     } else {
                        this.smoothRotation[0] = MovementUtil.getBindsDirection(mc.player.yRot) - 125.0F;
                     }
                  } else if (mc.player.onGround()) {
                     this.smoothRotation[0] = MovementUtil.getBindsDirection(mc.player.yRot);
                  }
               }

               if (mc.options.keyLeft.isDown() && mc.options.keyUp.isDown() && !z2) {
                  if (this.canPlace) {
                     this.smoothRotation[0] = MovementUtil.getBindsDirection(mc.player.yRot) - 155.0F;
                  } else if (mc.player.onGround()) {
                     this.smoothRotation[0] = MovementUtil.getBindsDirection(mc.player.yRot) - 150.0F;
                  }
               } else if (mc.options.keyLeft.isDown() && mc.options.keyUp.isDown() && z2) {
                  if (this.canPlace) {
                     this.smoothRotation[0] = MovementUtil.getBindsDirection(mc.player.yRot) - 155.0F;
                  } else if (mc.player.onGround()) {
                     this.smoothRotation[0] = MovementUtil.getBindsDirection(mc.player.yRot) - 150.0F;
                  }
               }

               if (mc.options.keyRight.isDown() && mc.options.keyUp.isDown() && z2) {
                  if (this.canPlace) {
                     this.smoothRotation[0] = MovementUtil.getBindsDirection(mc.player.yRot) - 133.0F;
                  } else if (mc.player.onGround()) {
                     this.smoothRotation[0] = MovementUtil.getBindsDirection(mc.player.yRot) - 128.0F;
                  }
               } else if (mc.options.keyRight.isDown() && mc.options.keyUp.isDown()) {
                  if (this.canPlace) {
                     this.smoothRotation[0] = MovementUtil.getBindsDirection(mc.player.yRot) - 133.0F;
                  } else if (mc.player.onGround()) {
                     this.smoothRotation[0] = MovementUtil.getBindsDirection(mc.player.yRot) - 128.0F;
                  }
               }

               if (mc.options.keyLeft.isDown() && !mc.options.keyUp.isDown()) {
                  if (this.canPlace) {
                     this.smoothRotation[0] = MovementUtil.getBindsDirection(mc.player.yRot) - 127.0F;
                  } else if (mc.player.onGround()) {
                     this.smoothRotation[0] = MovementUtil.getBindsDirection(mc.player.yRot);
                  }
               }

               if (mc.options.keyRight.isDown() && !mc.options.keyUp.isDown()) {
                  if (this.canPlace) {
                     this.smoothRotation[0] = MovementUtil.getBindsDirection(mc.player.yRot) - 125.0F;
                  } else if (mc.player.onGround()) {
                     this.smoothRotation[0] = MovementUtil.getBindsDirection(mc.player.yRot);
                  }
               }

               for (int i = 85; i > 60.0F; i--) {
                  float[] tryRot = new float[]{this.smoothRotation[0], i};
                  HitResult mop = RotationUtil.rayTrace(tryRot, mc.player.blockInteractionRange(), 1.0F);
                  if (mop.getType() == HitResult.Type.BLOCK && mop.getDirection() != Direction.UP) {
                     this.smoothRotation[1] = i;
                  }
               }
            }

            if (!(PlayerUtil.getBlock(mc.player.blockPosition()) instanceof LiquidBlock)
               && !this.towering()
               && !this.isEnabled(Speed.class)
               && !this.towerMoving()
               && this.wdSprint.canDisplay()
               && !(this.addons.isEnabled("Speed Keep Y") & this.isEnabled(Speed.class))
               && !this.addons.isEnabled("Keep Y")) {
               if (this.wdSprint.is("Offset") && mc.player.onGround()) {
                  event.setY(event.getY() + 1.0E-13F);
               }

               if (!this.isEnabled(Speed.class)
                  && mc.player.onGround()
                  && this.sprintBoost.get()
                  && (this.unFlagged.get() && !this.flagged || !this.unFlagged.get())) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x * (1.14 - MovementUtil.getSpeedEffect() * 0.01), mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z);
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z * (1.14 - MovementUtil.getSpeedEffect() * 0.01));
               }
            }

            if (this.keepYList.canDisplay()
               && (this.addons.isEnabled("Speed Keep Y") && this.isEnabled(Speed.class) || !this.addons.isEnabled("Speed Keep Y"))
               && !this.towering()
               && !this.isEnabled(Speed.class)
               && !this.towerMoving()
               && !this.isEnabled(Speed.class)
               && this.addons.isEnabled("Sprint")
               && mc.player.onGround()
               && MovementUtil.isMoving()) {
               MovementUtil.strafe(
                  MovementUtil.getSpeed() * (MovementUtil.isMovingStraight() ? this.straightSpeed.getValue() : this.diagonalSpeed.getValue()).floatValue()
               );
            }

            if (this.wdLowhop.canDisplay()
               && this.wdLowhop.is("8 Tick")
               && this.placed
               && !this.towering()
               && !this.isEnabled(Speed.class)
               && !this.towerMoving()) {
               int simpleY = (int)Math.round(event.y % 1.0 * 10000.0);
               if (simpleY == 13) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y - (0.02483), mc.player.getDeltaMovement().z);
               }

               if (simpleY == 2000) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y - (0.1913), mc.player.getDeltaMovement().z);
               }
            }

            if (this.tower.canDisplay()
               && this.tower.getValue().equals("NCP")
               && !mc.player.hasEffect(MobEffects.JUMP_BOOST)
               && (!this.towerStop.get() || this.towerStop.get() && mc.player.ed().offGroundTicks < this.towerStopTick.getValue())
               && this.towering()) {
               MovementUtil.stopXZ();
               if (mc.player.getY() % 1.0 == 0.5) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.42F, mc.player.getDeltaMovement().z);
               }

               int valY = (int)Math.round(event.y % 1.0 * 10000.0);
               if (valY == 0) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.42F, mc.player.getDeltaMovement().z);
               } else if (valY > 4000 && valY < 4300) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.33, mc.player.getDeltaMovement().z);
               } else if (valY > 7000) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 1.0 - mc.player.getY() % 1.0, mc.player.getDeltaMovement().z);
               }
            }

            if (this.towerMove.canDisplay()
               && this.towerMove.is("NCP")
               && MovementUtil.isMoving()
               && MovementUtil.getSpeed() > 0.1
               && !mc.player.hasEffect(MobEffects.JUMP_BOOST)
               && (!this.towerMoveStop.get() || this.towerMoveStop.get() && mc.player.ed().offGroundTicks < this.towerMoveStopTick.getValue())
               && this.towerMoving()) {
               int valY = (int)Math.round(event.y % 1.0 * 10000.0);
               if (valY == 0) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.42F, mc.player.getDeltaMovement().z);
                  MovementUtil.strafe(0.24F + MovementUtil.getSpeedEffect() * 0.04);
               } else if (valY > 4000 && valY < 4300) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 0.33, mc.player.getDeltaMovement().z);
                  MovementUtil.strafe(0.2F + MovementUtil.getSpeedEffect() * 0.04);
               } else if (valY > 7000) {
                  mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, 1.0 - mc.player.getY() % 1.0, mc.player.getDeltaMovement().z);
               }
            }
         }
      }
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (!this.isEnabled(KillAura.class)
         || this.getModule(KillAura.class).noScaffold.get()
         || this.getModule(KillAura.class).target == null
         || !this.getModule(KillAura.class).shouldAttack()
         || this.data != null) {
         if (this.addons.isEnabled("Target Block ESP") && this.data != null) {
            RenderUtil.renderBlock(this.data.blockPos, this.getModule(Interface.class).color(0, 100.0F), false, true);
         }
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getPacket() instanceof ClientboundSetEntityMotionPacket velocity
         && mc.player != null
         && velocity.id() == mc.player.getId()
         && Math.hypot(velocity.movement().x, velocity.movement().z) >= 1.5) {
         this.bigVelocityTicks = 60;
      }

      if (event.getPacket() instanceof ClientboundPlayerPositionPacket
         && this.wdSprint.canDisplay()
         && !(PlayerUtil.getBlock(mc.player.blockPosition()) instanceof LiquidBlock)
         && this.wdSprint.is("Offset")) {
         this.blocksPlaced = 0;
         this.flagged = true;
      }
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.setEnabled(false);
   }

   /**
    * Fall Fix：原版搜索都没找到时，按当前脚下往下 3 层、水平 ±2 格找一个空格子（不与玩家碰撞箱重叠、够得着），
    * 离脚下最近的优先，返回贴着它旁边某个实心方块那一面的放置。
    * 位置一律按碰撞箱算：Simulate 下这时 posX/posY/posZ 已被推前一个 motion，碰撞箱还在真实位置（= 服务端最近收到的位置）。
    */
   private wtf.moonlight.module.impl.movement.Scaffold.PlaceData fallSearch() {
      AABB player = mc.player.getBoundingBox();
      double fx = (player.minX + player.maxX) / 2.0;
      double fz = (player.minZ + player.maxZ) / 2.0;
      Vec3 eye = new Vec3(fx, player.minY + mc.player.getEyeHeight(), fz);
      int footY = Mth.floor(player.minY);
      wtf.moonlight.module.impl.movement.Scaffold.PlaceData best = null;
      double bestDist = Double.MAX_VALUE;

      for (int dy = 1; dy <= 3; dy++) {
         for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
               BlockPos cell = new BlockPos(Mth.floor(fx) + dx, footY - dy, Mth.floor(fz) + dz);
               if (!(mc.level.getBlockState(cell).getBlock() instanceof AirBlock)) {
                  continue;
               }

               AABB cellBox = new AABB(cell);
               if (player.intersects(cellBox) || eye.distanceToSqr(new Vec3(cell.getX() + 0.5, cell.getY() + 0.5, cell.getZ() + 0.5)) > 4.5 * 4.5) {
                  continue;
               }

               double cx = cell.getX() + 0.5 - fx;
               double cy = cell.getY() + 0.5 - (footY - 0.5);
               double cz = cell.getZ() + 0.5 - fz;
               double dist = cx * cx + cy * cy + cz * cz;
               if (dist >= bestDist) {
                  continue;
               }

               for (Direction face : Direction.values()) {
                  BlockPos support = cell.offset(face);
                  if (!ScaffoldUtil.canBePlacedOn(support) || ScaffoldUtil.isContainer(support.getBlock())) {
                     continue;
                  }

                  // 被点的是 support 朝向 cell 的那一面：必须过 Grim FarPlace / PositionPlace（眼睛在这一面外侧）
                  // 和 RotationPlace（从服务端位置看过去射得中）。之前不检查，链里会点到看不见的侧面/底面，被取消成幽灵方块
                  Direction clicked = face.getOpposite();
                  AABB box = new AABB(support);
                  Vec3 aim = new Vec3(
                     support.getX() + 0.5 + clicked.getStepX() * 0.4,
                     support.getY() + 0.5 + clicked.getStepY() * 0.4,
                     support.getZ() + 0.5 + clicked.getStepZ() * 0.4
                  );
                  if (GrimPlaceComponent.legalPlace(support, clicked, box, aim)) {
                     best = new wtf.moonlight.module.impl.movement.Scaffold.PlaceData(support, clicked);
                     bestDist = dist;
                     this.fallAim = aim;
                     break;
                  }
               }
            }
         }
      }

      return best;
   }

   private int stuckBudget = STUCK_BUDGET;
   /** Flux bigVelocityTick：收到大击退后的剩余 tick 数（落地且 ≤30 时清零）。 */
   private int bigVelocityTicks;

   /**
    * 要不要定身自救。同 Southside/Flux：正在下落，按当前轨迹 2 tick 后脚已经低于要贴的方块，正常放来不及了；
    * Knockback Rescue 开着时被打飞后只要在下落就自救（Flux 被打飞时每 tick 都走 stuck）。
    * 之前不看碰撞：FallingPlayer 不算方块，落地那一 tick 也会判成"来不及"，白白冻结一下（日志里 g=1 的 stuck rescue start）。
    */
   private boolean needsStuck() {
      if (mc.player.onGround() || this.stuckBudget <= 0) {
         return false;
      }

      boolean knockback = this.knockbackRescue.get() && this.bigVelocityTicks > 0 && mc.player.getDeltaMovement().y < 0.0;
      if (!knockback && (this.data == null || mc.player.getDeltaMovement().y >= -0.1)) {
         return false;
      }

      if (this.landsWithin(2)) {
         return false;
      }

      if (knockback) {
         return true;
      }

      FallingPlayer falling = new FallingPlayer(mc.player);
      falling.calculate(2);
      // Simulate 下 posY 已被推前一个 motion，FallingPlayer 从那里开始算，比真实多算一 tick，与原版一致保留
      return this.data.blockPos.getY() > falling.getY();
   }

   /** 照原版重力/阻力推 ticks 个 tick，碰撞箱在路上会不会碰到方块（= 自己就会落地/被接住）。 */
   private boolean landsWithin(int ticks) {
      AABB bb = mc.player.getBoundingBox();
      double mx = mc.player.getDeltaMovement().x;
      double my = mc.player.getDeltaMovement().y;
      double mz = mc.player.getDeltaMovement().z;
      double dx = 0.0;
      double dy = 0.0;
      double dz = 0.0;

      for (int i = 0; i < ticks; i++) {
         dx += mx;
         dy += my;
         dz += mz;
         mx *= 0.91;
         mz *= 0.91;
         my = (my - 0.08) * 0.98F;
      }

      // 先水平平移到终点那一列，再沿竖直方向扫；只算脚底以下的方块，侧面撞到桥边/墙不算落地
      AABB sweep = bb.move(dx, 0.0, dz).expandTowards(0.0, dy, 0.0);
      for (AABB box : wtf.moonlight.util.player.WorldUtil.getCollidingBoundingBoxes(mc.level, mc.player, sweep)) {
         if (box.maxY <= bb.minY + 1.0E-3) {
            return true;
         }
      }

      return false;
   }

   /**
    * 落地预测（给 InvManager 用：只在地面上换方块，要提前知道哪一 tick 落地，好把点击额度留给那一 tick）。
    * 照原版重力/阻力逐 tick 推，碰撞箱扫到脚下的方块就算落地；Keep Y 搭路时脚下那一层是 Scaffold 自己马上要放的，
    * 世界里可能还没有，额外把起跳那一层（onGroundY）当成地面——前提是快捷栏还有方块可放。
    * @return 0 = 现在就在地面；n = 再过 n tick 落地；-1 = maxTicks 内不会落地（或 Scaffold 没开）
    */
   public int predictGroundTicks(int maxTicks) {
      if (!this.isEnabled() || mc.player == null || mc.level == null) {
         return -1;
      }

      if (mc.player.onGround()) {
         return 0;
      }

      AABB bb = mc.player.getBoundingBox();
      boolean keepYPlane = this.keepYActive()
         && !mc.options.keyJump.isDown()
         && !this.towering()
         && ScaffoldUtil.getBlockSlot() != -1
         && bb.minY > this.onGroundY + 1.0E-3;
      double mx = mc.player.getDeltaMovement().x;
      double my = mc.player.getDeltaMovement().y;
      double mz = mc.player.getDeltaMovement().z;
      double dx = 0.0;
      double dy = 0.0;
      double dz = 0.0;

      for (int i = 1; i <= maxTicks; i++) {
         dx += mx;
         dz += mz;
         if (my < 0.0) {
            double feet = bb.minY + dy;
            if (keepYPlane && feet + my <= this.onGroundY + 1.0E-3) {
               return i;
            }

            // 这一 tick 的竖直位移扫一遍；只认脚底以下的碰撞箱（侧面撞到桥边/墙不算落地）
            AABB sweep = bb.move(dx, dy, dz).expandTowards(0.0, my, 0.0);
            for (AABB box : wtf.moonlight.util.player.WorldUtil.getCollidingBoundingBoxes(mc.level, mc.player, sweep)) {
               if (box.maxY <= feet + 1.0E-3) {
                  return i;
               }
            }
         }

         dy += my;
         mx *= 0.91;
         mz *= 0.91;
         my = (my - 0.08) * 0.98F;
      }

      return -1;
   }

   /** fallSearch 选中的那一面的瞄准点（被点面中心往里 0.1）。 */
   private Vec3 fallAim;
   /** 定身自救进行中：之后每个 tick 在 TickEvent 里决定冻结/放下一块/结束。 */
   private boolean rescuing;
   /** 上一个飞行包只转头对准了 data、还没放（Grim pre-flying 要求时才这样）。 */
   private boolean rescuePending;
   private int rescueBlocks;

   /** 从 eye 看向 aim；Unfair 下与 getRotations 一样做背向翻转（射线等价）。 */
   private float[] aimFrom(Vec3 eye, Vec3 aim) {
      double dx = aim.x - eye.x;
      double dy = aim.y - eye.y;
      double dz = aim.z - eye.z;
      float yaw = (float)(Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
      float pitch = (float)(-Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
      if (this.rotations.is("Unfair Smart Center") && Math.abs(Mth.wrapDegrees(yaw - mc.player.yRot)) > 135.0F) {
         return new float[]{yaw + 180.0F, 180.0F - pitch};
      }

      return new float[]{yaw, pitch};
   }

   /** 服务端最近收到的位置上的眼睛：C08 到达时 Grim 用这个位置做 FarPlace/PositionPlace/RotationPlace。 */
   private Vec3 claimedEye() {
      Vec3 feet = GrimPlaceComponent.claimedFeet();
      return new Vec3(feet.x, feet.y + mc.player.getEyeHeight(), feet.z);
   }

   /**
    * Stuck Rescue（定身自救），每个 tick 恰好一个飞行包。
    * Grim RotationPlace（1.8 客户端）用 C08 <b>之后</b>那个飞行包的转头做射线（post-flying）；只有之前标记过（buffer&gt;0）
    * 才额外要求 C08 <b>之前</b>的转头也看着它（pre-flying）。所以默认"先放、再发对准它的飞行包"就够了，不用提前一 tick 转头：
    * <ul>
    * <li>触发 tick（正常 tick，UpdateEvent 里）：马上放第一块，本 tick 的 C06 对准它。方块此刻已在客户端世界里，
    *     本 tick 的移动就会被它接住。之前触发 tick 只转头、下一 tick 才放：中间人又掉了一 tick，
    *     选好的格子常常已经和碰撞箱重叠，放置失败，整条链一块都没放（日志里 stuck rescue start 之后几乎没有 rescue#）。</li>
    * <li>之后每个 tick（{@link #onRescueTick}，runTick 开头）：已经有方块接住就直接结束、不冻结；否则 C08 放下一块 →
    *     C05 对准它（顶替这一 tick 被跳过的 C03）→ 冻结这一 tick 的玩家更新。</li>
    * <li>buffer&gt;0 且上一个飞行包没对准时（preFlyingOk=false）退回旧做法：这一 tick 只转头，下一 tick 再放。</li>
    * </ul>
    * 一次最多 STUCK_CHAIN_MAX 块、一次下落最多 STUCK_BUDGET 块。
    */
   private boolean startRescue() {
      wtf.moonlight.module.impl.movement.Scaffold.PlaceData first = this.fallSearch();
      if (first == null) {
         return false;
      }

      this.data = first;
      this.rescuing = true;
      this.rescueBlocks = 0;
      this.rescuePending = false;
      if (GrimPlaceComponent.preFlyingOk(first.blockPos) && this.placeDirect()) {
         this.rescueBlocks = 1;
         this.stuckBudget--;
         this.rotation = this.aimFrom(this.claimedEye(), this.fallAim);
         this.rescueNote = this.rescueNote + " #1 now " + first.blockPos + "/" + first.facing;
      } else {
         // 下一 tick 才放：那时服务端位置 = 本 tick C06 的位置，从那里瞄
         boolean simulate = this.placeMode.is("Simulate");
         Vec3 eye = new Vec3(
            mc.player.getX() + (simulate ? 0.0 : mc.player.getDeltaMovement().x),
            mc.player.getY() + (simulate ? 0.0 : mc.player.getDeltaMovement().y) + mc.player.getEyeHeight(),
            mc.player.getZ() + (simulate ? 0.0 : mc.player.getDeltaMovement().z)
         );
         this.rotation = this.aimFrom(eye, this.fallAim);
         this.rescuePending = true;
         this.rescueNote = this.rescueNote + " #1 aim " + first.blockPos + "/" + first.facing;
      }

      return true;
   }

   @EventTarget
   public void onRescueTick(TickEvent event) {
      if (!this.rescuing) {
         return;
      }

      if (mc.player == null || mc.level == null || !this.isEnabled()) {
         this.finishRescue("abort");
         return;
      }

      // 丢掉排队的右键（Simulate 的 place 留下的），否则原版会在这一 tick 用旧准星多点一下
      while (mc.options.keyUse.consumeClick()) {
      }

      this.ownClicks = 0;
      if (mc.player.onGround() || this.landingSupported()) {
         this.finishRescue("landed");
         return;
      }

      if (this.rescueBlocks >= STUCK_CHAIN_MAX || this.stuckBudget <= 0) {
         this.finishRescue("cap");
         return;
      }

      this.canPlace = true;
      boolean placedOk = false;
      if (this.rescuePending && this.data != null) {
         this.rescuePending = false;
         placedOk = this.placeDirect();
         this.rescueNote = this.rescueNote + " #" + (this.rescueBlocks + 1) + (placedOk ? " ok" : " FAIL") + " " + this.data.blockPos + "/" + this.data.facing;
      }

      if (!placedOk) {
         this.rescuePending = false;
         wtf.moonlight.module.impl.movement.Scaffold.PlaceData next = this.fallSearch();
         if (next == null) {
            this.finishRescue("no target");
            return;
         }

         this.data = next;
         if (GrimPlaceComponent.preFlyingOk(next.blockPos)) {
            placedOk = this.placeDirect();
            this.rescueNote = this.rescueNote + " #" + (this.rescueBlocks + 1) + (placedOk ? " ok" : " FAIL") + " " + next.blockPos + "/" + next.facing;
            if (!placedOk) {
               this.finishRescue("place rejected");
               return;
            }
         } else {
            this.rescuePending = true;
            this.rescueNote = this.rescueNote + " #" + (this.rescueBlocks + 1) + " aim " + next.blockPos + "/" + next.facing;
         }
      }

      if (placedOk) {
         this.rescueBlocks++;
         this.stuckBudget--;
      }

      // 冻结中：客户端位置 = 服务端位置（最近一个 C06），从这里瞄就是 Grim 回放用的眼睛。
      // 刚放的 → post-flying 命中；只转头的 → 下一 tick 放时 pre-flying 命中
      this.rotation = this.aimFrom(this.claimedEye(), this.fallAim);
      float yaw = this.rotation[0];
      float pitch = this.rotation[1];
      float[] last = GrimPlaceComponent.lastSentRotation();
      if (last != null && last[0] == yaw && last[1] == pitch) {
         pitch += 0.0153F; // Grim AimDuplicateLook：连续两个飞行包转头完全相同会标记
      }

      this.sendPacketNoEvent(new ServerboundMovePlayerPacket.Rot(yaw, pitch, mc.player.onGround(), mc.player.horizontalCollision));
      RotationUtil.serverRotation = new float[]{yaw, pitch};
      // 只冻结这一 tick 的玩家更新；下一 tick 在这里重新决定
      playerStuckTicks = 1;
   }

   private void finishRescue(String reason) {
      // 不冻结：这一 tick 玩家正常更新，发它自己的 C06。上一块放置后面已经跟过对准它的飞行包了
      playerStuckTicks = 0;
      this.rescuing = false;
      this.rescuePending = false;
      this.rescueNote = this.rescueNote + " end(" + reason + ", " + this.rescueBlocks + ")";
   }

   /** 解冻后会不会落在方块上：碰撞箱底面往下一格（脚所在格的下一层）有任何碰撞箱。只看中心那一格会漏掉站在边角的情况。 */
   private boolean landingSupported() {
      AABB bb = mc.player.getBoundingBox();
      double below = Mth.floor(bb.minY) - 1.0;
      return !wtf.moonlight.util.player.WorldUtil.getCollidingBoundingBoxes(mc.level, mc.player, new AABB(bb.minX, below, bb.minZ, bb.maxX, bb.minY, bb.maxZ)).isEmpty();
   }

   /** 立即发 C08 放 data（与 old.jar Packet 放置相同：onPlayerRightClick + 挥手），成功返回 true。 */
   private boolean placeDirect() {
      if (!this.canPlace || this.data == null) {
         return false;
      }

      if (!mc.gameMode.onPlayerRightClick(mc.player, mc.level, mc.player.getMainHandItem(), this.data.blockPos, this.data.facing, this.getVec3(this.data))) {
         return false;
      }

      if (this.addons.isEnabled("Swing")) {
         mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
         mc.gameRenderer.itemInHandRenderer.itemUsed(InteractionHand.MAIN_HAND);
      } else {
         mc.getConnection().send(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
      }

      this.underPos = null;
      this.placing = true;
      this.blocksPlaced++;
      this.placed = true;
      return true;
   }

   public void getRotations() {
      String var1 = this.rotations.getValue();
      switch (var1) {
         case "Normal":
            if (this.data != null) {
               this.rotation = RotationUtil.getRotations(this.getVec3(this.data));
            }
            break;
         case "Normal 2":
            if (this.data != null) {
               this.rotation = RotationUtil.getRotations(this.data.blockPos);
            }
            break;
         case "Normal 3":
            if (this.data != null) {
               this.rotation = this.getBestRotation(this.data.blockPos, this.data.facing);
            }
            break;
         case "Smart Center":
            if (this.data != null) {
               this.rotation = RotationUtil.getRotations(this.getSmartCenterVec3(this.data));
            }
            break;
         case "Strict":
            if (this.data != null) {
               this.rotation = RotationUtil.getRotations(ScaffoldUtil.getHitVecOptimized(this.data.blockPos, this.data.facing));
            }
            break;
         case "Back":
            if (this.data != null) {
               this.rotation = new float[]{
                  RotationUtil.oppositeYaw(MovementUtil.getBindsDirection(mc.player.yRot)),
                  (float)(75.0 + Math.random() + mc.player.ed().offGroundTicks * 0.2)
               };
            }
            break;
         case "God Bridge":
            float movingYaw = MovementUtil.getRawDirection() + 180.0F;
            if (mc.player.onGround()) {
               this.isOnRightSide = Math.floor(mc.player.getX() + Math.cos(Math.toRadians(movingYaw)) * 0.5) != Math.floor(mc.player.getX())
                  || Math.floor(mc.player.getZ() + Math.sin(Math.toRadians(movingYaw)) * 0.5) != Math.floor(mc.player.getZ());
               BlockPos posInDirection = mc.player.blockPosition().offset(Direction.fromYRot(movingYaw), 1);
               boolean isLeaningOffBlock = mc.level.getBlockState(mc.player.blockPosition().below()).getBlock() instanceof AirBlock;
               boolean nextBlockIsAir = mc.level.getBlockState(posInDirection.below()).getBlock() instanceof AirBlock;
               if (isLeaningOffBlock && nextBlockIsAir) {
                  this.isOnRightSide = !this.isOnRightSide;
               }
            }

            float yawx = MovementUtil.isMovingStraight() ? movingYaw + (this.isOnRightSide ? 45 : -45) : movingYaw;
            float finalYaw = Math.round(yawx / 45.0F) * 45.0F;

            for (float ix = this.minPitch.getValue(); ix < this.maxPitch.getValue(); ix += 0.01F) {
               float[] rot = new float[]{finalYaw, ix};
               HitResult ray = RotationUtil.rayTrace(rot, mc.player.blockInteractionRange(), 1.0F);
               if (ray.getType() == HitResult.Type.BLOCK && ray.getBlockPos().equalsBlockPos(this.data.blockPos)) {
                  this.rotation = rot;
               }
            }
            break;
         case "Custom":
            float customYawVal = MovementUtil.getRawDirection() + this.customYaw.getValue();

            for (float i = this.minPitch.getValue(); i < this.maxPitch.getValue(); i += 0.01F) {
               float[] rot = new float[]{customYawVal, i};
               HitResult ray = RotationUtil.rayTrace(rot, mc.player.blockInteractionRange(), 1.0F);
               if (ray.getType() == HitResult.Type.BLOCK && ray.getBlockPos().equalsBlockPos(this.data.blockPos)) {
                  this.rotation = rot;
               }
            }
            break;
         case "Hypixel":
            float yaw = MovementUtil.getRawDirection();
            if (MovementUtil.isMovingStraight()) {
               if (Math.abs(Mth.wrapDegrees(RotationUtil.getRotations(this.targetBlock)[0] - MovementUtil.getRawDirection() - 118.0F))
                  < Math.abs(Mth.wrapDegrees(RotationUtil.getRotations(this.targetBlock)[0] - MovementUtil.getRawDirection() + 118.0F))) {
                  yaw += 118.0F;
               } else {
                  yaw -= 118.0F;
               }
            } else {
               yaw += 132.0F;
            }

            this.rotation[0] = yaw;
            if (this.data != null) {
               this.rotation[1] = this.getBestRotation(this.data.blockPos, this.data.facing)[1];
            } else {
               this.rotation = new float[]{yaw, this.previousRotation[1]};
            }
            break;
         case "Unfair Pitch": {
            float[] tempRotation = RotationUtil.getRotations(this.getSmartCenterVec3(this.data));
            this.rotation = new float[]{mc.player.yRot, 180.0F - tempRotation[1]};
            break;
         }
         case "Unfair Smart Center": {
            float[] tempRotation = RotationUtil.getRotations(this.getSmartCenterVec3(this.data));
            if (Math.abs(tempRotation[0] - mc.player.yRot) > 135.0F) {
               this.rotation = new float[]{tempRotation[0] + 180.0F, 180.0F - tempRotation[1]};
            } else {
               this.rotation = tempRotation;
            }
            break;
         }
         case "Derp":
            this.rotation = new float[]{this.derpYaw, 85.0F};
            break;
         case "Grim":
         case "OnTick":
            // OnTick：平时不转，转头只在 grimPlace 里放的那一 tick 发
            this.rotation = new float[]{mc.player.yRot, mc.player.xRot};
      }

      if (this.unPatch.canDisplay()
         && (this.addons.isEnabled("Speed Keep Y") && this.isEnabled(Speed.class) || !this.addons.isEnabled("Speed Keep Y"))
         && this.unPatch.get()
         && (mc.player.ed().offGroundTicks == 1 || mc.player.onGround())
         && !this.towering()
         && !this.towerMoving()) {
         this.rotation = new float[]{mc.player.yRot, this.previousRotation[1]};
         this.canPlace = false;
      }

      this.previousRotation = this.rotation;
   }

   /** OpenRise targetYaw/targetPitch：最近一次找到的对准方块的转头。 */
   private float[] grimTarget;

   /**
    * Grim（OnTick）转头：平时服务端转头 = 视角，疾跑方向和视角一致，不用 Movement Fix、不用跳就能全疾跑搭路。
    * 只有真正放下方块的这一 tick：
    * <ol>
    * <li>照 OpenRise 找一个能射到 support 那一面的转头（先套 GCD，再用套完的转头射线确认）；</li>
    * <li>马上发 C08（hitVec 用这条射线的命中点）；</li>
    * <li>把这个转头只交给本 tick 的 C03 —— Grim 1.8 的 RotationPlace 正是用 C08 之后那个飞行包的转头做射线。</li>
    * </ol>
    * 下一 tick 不再 setRotation，RotationUtil 立刻回到视角（不平滑）。
    * Simulate 下这时客户端位置已推到本 tick 移动之后 = 本 tick C03 的位置，射线和 Grim 回放用的眼睛一致。
    */
   private void grimPlace(BlockPos support, Direction facing) {
      if (!this.canPlace) {
         this.placeNote = "skip canPlace=false";
         return;
      }

      if (this.grimTarget == null) {
         this.grimTarget = new float[]{mc.player.yRot - 180.0F, 90.0F};
      }

      if (!this.hitsFace(this.grimTarget, support, facing)) {
         this.grimSearch(support, facing);
      }

      float[] last = RotationUtil.serverRotation != null && RotationUtil.serverRotation.length >= 2
         ? RotationUtil.serverRotation
         : new float[]{mc.player.yRot, mc.player.xRot};
      float[] rot = RotationUtil.applyGCDFix(last, this.grimTarget);
      rot[1] = Mth.clamp(rot[1], -90.0F, 90.0F);
      HitResult ray = mc.player.rayTraceCustom(mc.player.blockInteractionRange(), rot[0], rot[1]);
      if (ray == null || ray.getLocation() == null || ray.getType() != HitResult.Type.BLOCK || ray.getDirection() != facing || !support.equals(ray.getBlockPos())) {
         this.placeNote = "grim no ray " + (ray == null ? "null" : ray.getType() + " " + ray.getBlockPos() + "/" + ray.getDirection());
         return;
      }

      if (!mc.gameMode.onPlayerRightClick(mc.player, mc.level, mc.player.getMainHandItem(), support, facing, ray.getLocation())) {
         this.placeNote = "grim REJECTED";
         return;
      }

      if (this.addons.isEnabled("Swing")) {
         mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
         mc.gameRenderer.itemInHandRenderer.itemUsed(InteractionHand.MAIN_HAND);
      } else {
         mc.getConnection().send(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
      }

      // 只这一 tick：keepLength 默认 0，下一 tick 的 TickEvent 就把它关掉
      RotationUtil.setRotation(rot, this.addons.isEnabled("Movement Fix") ? MovementCorrection.SILENT : MovementCorrection.OFF, false);
      this.placeNote = "grim ok";
      this.underPos = null;
      this.placing = true;
      this.blocksPlaced++;
      this.placed = true;
   }

   /**
    * OnTick（LiquidBounce ModuleScaffold RotationTiming.ON_TICK）：平时服务端转头 = 视角，客户端不转、不改移动；
    * 只在放块的这一 tick 用 C06 转过去 → C08 → C06 转回视角（{@link #onTickDuplicatePlace}），所有目标版本都这样发。
    * 射线都从服务端位置的眼睛（最近一个 C03 的位置）发出。
    */
   private void onTickPlace(BlockPos support, Direction facing) {
      if (!this.canPlace) {
         this.placeNote = "skip canPlace=false";
         return;
      }

      Vec3 eye = this.claimedEye();
      Vec3 aimPoint = this.faceAimPoint(support, facing);
      if (!GrimPlaceComponent.legalPlace(support, facing, new AABB(support), aimPoint)) {
         this.placeNote = "ontick illegal";
         return;
      }

      float[] aim = this.onTickAim(eye, aimPoint);
      if (!GrimPlaceComponent.postFlyingHits(support, aim[0], aim[1])) {
         this.placeNote = "ontick aim miss";
         return;
      }

      this.onTickDuplicatePlace(support, facing, eye, aimPoint, aim);
   }

   /**
    * 真 OnTick（与 LiquidBounce 相同）：C06 转过去 → C08 → C06 转回视角，本 tick 自己的 C03 仍是视角，视角和移动全程不受影响。
    * <p>两个 C06 都带服务端已知的位置、上一个包的 onGround：1.17+ 目标版本下 Grim 认为这是 Mojang 的重复包（isMojangStupid），
    * 只更新转头，不算一 tick（不模拟移动，Timer / Post / AimDuplicateLook 都跳过）。
    * RotationPlace 1.9+ 多一个 (lastXRot, lastYRot) 方向 = 转过去的那个转头，post-flying 命中。
    */
   private void onTickDuplicatePlace(BlockPos support, Direction facing, Vec3 eye, Vec3 aimPoint, float[] aim) {
      Vec3 feet = GrimPlaceComponent.claimedFeet();
      boolean ground = GrimPlaceComponent.lastSentOnGround();
      float[] server = RotationUtil.serverRotation != null && RotationUtil.serverRotation.length >= 2
         ? RotationUtil.serverRotation
         : new float[]{mc.player.yRot, mc.player.xRot};
      if (aim[0] != server[0] || aim[1] != server[1]) {
         this.sendPacketNoEvent(new ServerboundMovePlayerPacket.PosRot(feet.x, feet.y, feet.z, aim[0], aim[1], ground, mc.player.horizontalCollision));
         RotationUtil.serverRotation = new float[]{aim[0], aim[1]};
      }

      Vec3 look = mc.player.getLookCustom(aim[0], aim[1]);
      double reach = mc.player.blockInteractionRange();
      HitResult ray = wtf.moonlight.util.player.WorldUtil.rayTraceBlocks(mc.level, eye, eye.add(look.x * reach, look.y * reach, look.z * reach), false, false, false);
      Vec3 hitVec = ray != null && ray.getLocation() != null && ray.getType() == HitResult.Type.BLOCK && ray.getDirection() == facing && support.equals(ray.getBlockPos())
         ? ray.getLocation()
         : aimPoint;
      boolean clicked = mc.gameMode.onPlayerRightClick(mc.player, mc.level, mc.player.getMainHandItem(), support, facing, hitVec);
      if (clicked) {
         if (this.addons.isEnabled("Swing")) {
            mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            mc.gameRenderer.itemInHandRenderer.itemUsed(InteractionHand.MAIN_HAND);
         } else {
            mc.getConnection().send(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
         }
      }

      // 转回视角（不管放没放成功，都不把服务端转头留在方块上）
      float[] view = new float[]{mc.player.yRot, mc.player.xRot};
      float[] now = RotationUtil.serverRotation;
      if (now == null || now.length < 2 || now[0] != view[0] || now[1] != view[1]) {
         this.sendPacketNoEvent(new ServerboundMovePlayerPacket.PosRot(feet.x, feet.y, feet.z, view[0], view[1], ground, mc.player.horizontalCollision));
         RotationUtil.serverRotation = view;
      }

      if (!clicked) {
         this.placeNote = "ontick REJECTED";
         return;
      }

      this.placeNote = "ontick ok (dup)";
      this.underPos = null;
      this.placing = true;
      this.blocksPlaced++;
      this.placed = true;
   }

   /** support 那一面的中心往方块里 0.1。 */
   private Vec3 faceAimPoint(BlockPos support, Direction facing) {
      return new Vec3(
         support.getX() + 0.5 + facing.getStepX() * 0.4,
         support.getY() + 0.5 + facing.getStepY() * 0.4,
         support.getZ() + 0.5 + facing.getStepZ() * 0.4
      );
   }

   /** 从 eye 看向 aimPoint，yaw 就近接在服务端转头后面（不绕整圈），再套 GCD。 */
   private float[] onTickAim(Vec3 eye, Vec3 aimPoint) {
      float[] server = RotationUtil.serverRotation != null && RotationUtil.serverRotation.length >= 2
         ? RotationUtil.serverRotation
         : new float[]{mc.player.yRot, mc.player.xRot};
      double dx = aimPoint.x - eye.x;
      double dy = aimPoint.y - eye.y;
      double dz = aimPoint.z - eye.z;
      float yaw = (float)(Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
      float pitch = (float)(-Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
      float[] aim = RotationUtil.applyGCDFix(server, new float[]{server[0] + Mth.wrapDegrees(yaw - server[0]), pitch});
      aim[1] = Mth.clamp(aim[1], -90.0F, 90.0F);
      return aim;
   }

   /** OpenRise Scaffold.getRotations：眼睛降到要放那格中心的高度，水平扫一圈，找第一条能对准 support 那一面的射线。 */
   private void grimSearch(BlockPos support, Direction facing) {
      BlockPos placePos = support.offset(facing);
      double difference = mc.player.getY() + mc.player.getEyeHeight() - placePos.getY() - 0.5 - (Math.random() - 0.5) * 0.1;
      // 不挪玩家（setPosition 会重建碰撞箱，Simulate 下会把人推前/压进地里），直接从降低后的眼睛发射线
      Vec3 eye = new Vec3(mc.player.getX(), mc.player.getY() + mc.player.getEyeHeight() - difference, mc.player.getZ());

      for (int offset = -180; offset <= 180; offset += 45) {
         Vec3 look = mc.player.getLookCustom(mc.player.yRot + offset * 3, 0.0F);
         HitResult ray = wtf.moonlight.util.player.WorldUtil.rayTraceBlocks(mc.level, eye, eye.add(look.x * 4.5, look.y * 4.5, look.z * 4.5), false, false, false);
         if (ray == null || ray.getLocation() == null) {
            return;
         }

         float[] rot = RotationUtil.getRotations(ray.getLocation());
         if (this.hitsFace(rot, support, facing)) {
            this.grimTarget = rot;
            return;
         }
      }

      // Backup：目标本来就对不上时，对准 support 那一面的中心
      if (!this.hitsFace(this.grimTarget, support, facing)) {
         this.grimTarget = RotationUtil.getRotations(
            support.getX() + 0.5 + facing.getUnitVec3i().getX() * 0.5,
            support.getY() + 0.5 + facing.getUnitVec3i().getY() * 0.5,
            support.getZ() + 0.5 + facing.getUnitVec3i().getZ() * 0.5
         );
      }
   }

   private boolean hitsFace(float[] rot, BlockPos support, Direction facing) {
      HitResult ray = mc.player.rayTraceCustom(4.5, rot[0], rot[1]);
      return ray != null && ray.getLocation() != null && ray.getType() == HitResult.Type.BLOCK && ray.getDirection() == facing && support.equals(ray.getBlockPos());
   }

   public boolean towering() {
      return Keyboard.isKeyDown(Keys.code(mc.options.keyJump)) && !MovementUtil.isMoving();
   }

   public boolean towerMoving() {
      return Keyboard.isKeyDown(Keys.code(mc.options.keyJump)) && MovementUtil.isMoving();
   }

   public boolean isSwingAddonEnabled() {
      return this.addons.isEnabled("Swing");
   }

   public boolean isPlacementPending() {
      return this.isEnabled() && mc.player != null && (this.placing || this.canPlace && this.data != null);
   }

   public boolean isBridging() {
      return this.isEnabled() && mc.player != null && (this.placed || this.data != null);
   }

   private void place(BlockPos pos, Direction facing, Vec3 hitVec) {
      if (!this.canPlace || this.data == null) {
         this.placeNote = "skip canPlace=" + this.canPlace;
      }

      if (this.canPlace && this.data != null) {
         if (!this.addons.isEnabled("Ray Trace")) {
            if (this.placeMode.is("Packet")) {
               boolean clicked = mc.gameMode.onPlayerRightClick(mc.player, mc.level, mc.player.getMainHandItem(), pos, facing, hitVec);
               this.placeNote = clicked ? "packet ok" : "packet REJECTED";
               if (clicked) {
                  if (this.addons.isEnabled("Swing")) {
                     mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                     mc.gameRenderer.itemInHandRenderer.itemUsed(InteractionHand.MAIN_HAND);
                  } else {
                     mc.getConnection().send(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
                  }

                  this.underPos = null;
                  this.placing = true;
                  this.blocksPlaced++;
                  this.placed = true;
               }
            } else {
               HitResult ray = mc.player.rayTraceCustom(mc.player.blockInteractionRange(), this.rotation[0], this.rotation[1]);
               this.placeNote = "sim ray=" + (ray == null ? "null" : ray.getType() + " " + ray.getBlockPos() + "/" + ray.getDirection());
               if (ray.getBlockPos().equalsBlockPos(pos) && (!ray.getDirection().equals(Direction.UP) || ray.getDirection() == facing)) {
                  this.placeNote = this.placeNote + " queued";
                  Keys.click(Keys.code(mc.options.keyUse));
                  this.ownClicks++;
                  this.underPos = null;
                  this.placing = true;
                  this.blocksPlaced++;
                  this.placed = true;
               }
            }
         } else {
            HitResult ray = mc.player.rayTraceCustom(mc.player.blockInteractionRange(), this.rotation[0], this.rotation[1]);
            this.placeNote = "raytrace ray=" + (ray == null ? "null" : ray.getType() + " " + ray.getBlockPos() + "/" + ray.getDirection());
            if (ray.getDirection() == facing
               && ray.getBlockPos().equalsBlockPos(pos)
               && mc.gameMode.onPlayerRightClick(mc.player, mc.level, mc.player.getMainHandItem(), ray.getBlockPos(), ray.getDirection(), ray.getLocation())) {
               if (this.addons.isEnabled("Swing")) {
                  mc.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                  mc.gameRenderer.itemInHandRenderer.itemUsed(InteractionHand.MAIN_HAND);
               } else {
                  mc.getConnection().send(new ServerboundSwingPacket(InteractionHand.MAIN_HAND));
               }

               this.placing = true;
               this.underPos = null;
               this.blocksPlaced++;
               this.placed = true;
            }
         }
      }
   }

   public float[] getBestRotation(BlockPos blockPos, Direction face) {
      Vec3i faceVec = face.getUnitVec3i();
      float minX;
      float maxX;
      if (faceVec.getX() == 0) {
         minX = 0.1F;
         maxX = 0.9F;
      } else if (faceVec.getX() == 1) {
         maxX = 1.0F;
         minX = 1.0F;
      } else if (faceVec.getX() == -1) {
         maxX = 0.0F;
         minX = 0.0F;
      } else {
         minX = 0.1F;
         maxX = 0.9F;
      }

      float minY;
      float maxY;
      if (faceVec.getY() == 0) {
         minY = 0.1F;
         maxY = 0.9F;
      } else if (faceVec.getY() == 1) {
         maxY = 1.0F;
         minY = 1.0F;
      } else if (faceVec.getY() == -1) {
         maxY = 0.0F;
         minY = 0.0F;
      } else {
         minY = 0.1F;
         maxY = 0.9F;
      }

      float minZ;
      float maxZ;
      if (faceVec.getZ() == 0) {
         minZ = 0.1F;
         maxZ = 0.9F;
      } else if (faceVec.getZ() == 1) {
         maxZ = 1.0F;
         minZ = 1.0F;
      } else if (faceVec.getZ() == -1) {
         maxZ = 0.0F;
         minZ = 0.0F;
      } else {
         minZ = 0.1F;
         maxZ = 0.9F;
      }

      float[] bestRot = RotationUtil.getRotations(blockPos);
      double bestDist = RotationUtil.getRotationDifference(bestRot);

      for (float x = minX; x <= maxX; x += 0.1F) {
         for (float y = minY; y <= maxY; y += 0.1F) {
            for (float z = minZ; z <= maxZ; z += 0.1F) {
               Vec3 candidateLocal = new Vec3(x, y, z);
               Vec3 candidateWorld = candidateLocal.add(new Vec3(blockPos.getX(), blockPos.getY(), blockPos.getZ()));
               double diff = RotationUtil.getRotationDifference(candidateWorld);
               if (diff < bestDist) {
                  bestDist = diff;
                  bestRot = RotationUtil.getRotations(candidateWorld);
               }
            }
         }
      }

      return bestRot;
   }

   private Vec3 getVec3(wtf.moonlight.module.impl.movement.Scaffold.PlaceData data) {
      BlockPos pos = data.blockPos;
      Direction face = data.facing;
      double x = pos.getX() + 0.5;
      double y = pos.getY() + 0.5;
      double z = pos.getZ() + 0.5;
      x += face.getStepX() / 2.0;
      z += face.getStepZ() / 2.0;
      y += face.getStepY() / 2.0;
      return new Vec3(x, y, z);
   }

   private Vec3 getSmartCenterVec3(wtf.moonlight.module.impl.movement.Scaffold.PlaceData data) {
      AABB box = mc.level.getBlockState(data.blockPos).getShape(mc.level, data.blockPos).bounds().move(data.blockPos);
      double centerX = (box.minX + box.maxX) / 2.0;
      double centerY = (box.minY + box.maxY) / 2.0;
      double centerZ = (box.minZ + box.maxZ) / 2.0;
      if (data.blockPos.getBlock() instanceof StairBlock) {
         centerY += 0.1;
      }
      return switch (data.facing) {
         case UP -> new Vec3(centerX, box.maxY, centerZ);
         case DOWN -> new Vec3(centerX, box.minY, centerZ);
         case NORTH -> new Vec3(centerX, centerY, box.minZ);
         case SOUTH -> new Vec3(centerX, centerY, box.maxZ);
         case WEST -> new Vec3(box.minX, centerY, centerZ);
         case EAST -> new Vec3(box.maxX, centerY, centerZ);
      };
   }

   static enum HoverState {
      JUMP,
      FALL,
      DONE;
   }

   public static class PlaceData {
      public BlockPos blockPos;
      public Direction facing;

      public PlaceData(BlockPos blockPos, Direction facing) {
         this.blockPos = blockPos;
         this.facing = facing;
      }
   }
}
