package wtf.moonlight.util;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.apache.commons.lang3.tuple.Pair;
import wtf.moonlight.util.misc.InstanceAccess;

public class SimulatedPlayer implements InstanceAccess {
   private final LocalPlayer player;
   private final ShadowPlayer shadow;
   public AABB box;
   public final ClientInput movementInput;
   private int jumpTicks;
   public double motionZ;
   public double motionY;
   public double motionX;
   private boolean inWater;
   public boolean onGround;
   private boolean isAirBorne;
   public float rotationYaw;
   private double posX;
   private double posY;
   private double posZ;
   private final Abilities capabilities;
   private final Entity ridingEntity;
   private float jumpMovementFactor;
   private final ClientLevel worldObj;
   public boolean isCollidedHorizontally;
   private boolean isCollidedVertically;
   private final WorldBorder worldBorder;
   private final ChunkSource chunkProvider;
   private boolean isOutsideBorder;
   private final Entity riddenByEntity;
   private AttributeMap attributeMap;
   private final boolean isSpectator;
   public float fallDistance;
   private final float stepHeight;
   private boolean isCollided;
   private int fire;
   private float distanceWalkedModified;
   private float distanceWalkedOnStepModified;
   private int nextStepDistance;
   public final float height;
   private final float width;
   private final int fireResistance;
   private boolean isInWeb;
   private boolean noClip;
   private boolean isSprinting;
   private final FoodData foodStats;
   private float moveForward = 0.0F;
   private float moveStrafing = 0.0F;
   private boolean isJumping = false;
   public boolean safeWalk = false;
   private static final float SPEED_IN_AIR = 0.02F;

   public SimulatedPlayer(
      LocalPlayer player,
      AABB box,
      ClientInput movementInput,
      int jumpTicks,
      double motionZ,
      double motionY,
      double motionX,
      boolean inWater,
      boolean onGround,
      boolean isAirBorne,
      float rotationYaw,
      double posX,
      double posY,
      double posZ,
      Abilities capabilities,
      Entity ridingEntity,
      float jumpMovementFactor,
      ClientLevel worldObj,
      boolean isCollidedHorizontally,
      boolean isCollidedVertically,
      WorldBorder worldBorder,
      ChunkSource chunkProvider,
      boolean isOutsideBorder,
      Entity riddenByEntity,
      AttributeMap attributeMap,
      boolean isSpectator,
      float fallDistance,
      float stepHeight,
      boolean isCollided,
      int fire,
      float distanceWalkedModified,
      float distanceWalkedOnStepModified,
      int nextStepDistance,
      float height,
      float width,
      int fireResistance,
      boolean isInWeb,
      boolean noClip,
      boolean isSprinting,
      FoodData foodStats
   ) {
      this.player = player;
      this.box = box;
      this.movementInput = movementInput;
      this.jumpTicks = jumpTicks;
      this.motionZ = motionZ;
      this.motionY = motionY;
      this.motionX = motionX;
      this.inWater = inWater;
      this.onGround = onGround;
      this.isAirBorne = isAirBorne;
      this.rotationYaw = rotationYaw;
      this.posX = posX;
      this.posY = posY;
      this.posZ = posZ;
      this.capabilities = capabilities;
      this.ridingEntity = ridingEntity;
      this.jumpMovementFactor = jumpMovementFactor;
      this.worldObj = worldObj;
      this.isCollidedHorizontally = isCollidedHorizontally;
      this.isCollidedVertically = isCollidedVertically;
      this.worldBorder = worldBorder;
      this.chunkProvider = chunkProvider;
      this.isOutsideBorder = isOutsideBorder;
      this.riddenByEntity = riddenByEntity;
      this.attributeMap = attributeMap;
      this.isSpectator = isSpectator;
      this.fallDistance = fallDistance;
      this.stepHeight = stepHeight;
      this.isCollided = isCollided;
      this.fire = fire;
      this.distanceWalkedModified = distanceWalkedModified;
      this.distanceWalkedOnStepModified = distanceWalkedOnStepModified;
      this.nextStepDistance = nextStepDistance;
      this.height = height;
      this.width = width;
      this.fireResistance = fireResistance;
      this.isInWeb = isInWeb;
      this.noClip = noClip;
      this.isSprinting = isSprinting;
      this.foodStats = foodStats;
      this.shadow = new ShadowPlayer(player);
      this.copySharedState();
      this.syncToShadow();
   }

   public Vec3 getPos() {
      return new Vec3(this.posX, this.posY, this.posZ);
   }

   public static SimulatedPlayer fromClientPlayer(ClientInput input) {
      LocalPlayer player = mc.player;
      Abilities capabilities = new Abilities();
      capabilities.apply(player.getAbilities().pack());
      ClientInput movementInput = new ClientInput();
      movementInput.moveVector = input.getMoveVector();
      movementInput.keyPresses = input.keyPresses;
      return new SimulatedPlayer(
         player,
         player.getBoundingBox(),
         movementInput,
         0,
         player.getDeltaMovement().z,
         player.getDeltaMovement().y,
         player.getDeltaMovement().x,
         player.isInWater(),
         player.onGround(),
         !player.onGround(),
         player.getYRot(),
         player.getX(),
         player.getY(),
         player.getZ(),
         capabilities,
         player.getVehicle(),
         player.isSprinting() ? 0.026F : SPEED_IN_AIR,
         (ClientLevel)player.level(),
         player.horizontalCollision,
         player.verticalCollision,
         player.level().getWorldBorder(),
         player.level().getChunkSource(),
         !player.level().getWorldBorder().isWithinBounds(player.blockPosition()),
         player.getPassengers().isEmpty() ? null : player.getPassengers().get(0),
         player.getAttributes(),
         player.isSpectator(),
         (float)player.fallDistance,
         (float)player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.STEP_HEIGHT),
         player.horizontalCollision || player.verticalCollision,
         player.getRemainingFireTicks(),
         0.0F,
         0.0F,
         0,
         player.getBbHeight(),
         player.getBbWidth(),
         0,
         player.getInBlockState().is(Blocks.COBWEB),
         player.noPhysics,
         player.isSprinting(),
         player.getFoodData()
      );
   }

   private void copySharedState() {
      this.shadow.setId(this.player.getId());
      this.shadow.getAttributes().apply(this.player.getAttributes().pack());
      for (MobEffectInstance effect : this.player.getActiveEffects()) {
         this.shadow.addEffect(new MobEffectInstance(effect));
      }
      this.shadow.getInventory().replaceWith(this.player.getInventory());
      this.shadow.getAbilities().apply(this.capabilities.pack());
      this.shadow.setSpeed((float)this.player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED));
   }

   private void syncToShadow() {
      this.shadow.setPosRaw(this.posX, this.posY, this.posZ);
      this.shadow.setBoundingBox(this.box);
      this.shadow.setDeltaMovement(this.motionX, this.motionY, this.motionZ);
      this.shadow.setYRot(this.rotationYaw);
      this.shadow.setXRot(this.player.getXRot());
      this.shadow.setOnGround(this.onGround);
      this.shadow.horizontalCollision = this.isCollidedHorizontally;
      this.shadow.verticalCollision = this.isCollidedVertically;
      this.shadow.verticalCollisionBelow = this.onGround;
      this.shadow.fallDistance = this.fallDistance;
      this.shadow.noPhysics = this.noClip;
      this.shadow.setSprinting(this.isSprinting);
      this.shadow.setWater(this.inWater);
      this.shadow.xxa = this.movementInput.getMoveVector().x;
      this.shadow.zza = this.movementInput.getMoveVector().y;
      this.shadow.setJumping(this.movementInput.keyPresses.jump());
   }

   private void syncFromShadow() {
      Vec3 pos = this.shadow.position();
      Vec3 motion = this.shadow.getDeltaMovement();
      this.posX = pos.x;
      this.posY = pos.y;
      this.posZ = pos.z;
      this.motionX = motion.x;
      this.motionY = motion.y;
      this.motionZ = motion.z;
      this.box = this.shadow.getBoundingBox();
      this.onGround = this.shadow.onGround();
      this.isCollidedHorizontally = this.shadow.horizontalCollision;
      this.isCollidedVertically = this.shadow.verticalCollision;
      this.isCollided = this.isCollidedHorizontally || this.isCollidedVertically;
      this.fallDistance = (float)this.shadow.fallDistance;
      this.inWater = this.shadow.isInWater();
      this.isSprinting = this.shadow.isSprinting();
   }

   public void tick() {
      if (!this.player.isPassenger()) {
         this.updateLivingEntityInput();
         this.syncToShadow();
         this.shadow.aiStep();
         this.syncFromShadow();
      }
   }

   private void setPosition(double x, double y, double z) {
      this.posX = x;
      this.posY = y;
      this.posZ = z;
      float f = this.width / 2.0F;
      this.setEntityBoundingBox(new AABB(x - f, y, z - f, x + f, y + this.height, z + f));
   }

   private void setSprinting(boolean state) {
      this.isSprinting = state;
   }

   public void moveEntity(double xMotion, double yMotion, double zMotion) {
      this.syncToShadow();
      double x = xMotion;
      double z = zMotion;
      if (this.onGround && (this.isSneaking() || this.safeWalk)) {
         Pair<Double, Double> checked = this.checkForCollision(this, x, z);
         x = checked.getLeft();
         z = checked.getRight();
      }
      this.shadow.move(MoverType.SELF, new Vec3(x, yMotion, z));
      this.syncFromShadow();
   }

   public AABB getEntityBoundingBox() {
      return this.box;
   }

   public void setEntityBoundingBox(AABB box) {
      this.box = box;
      this.resetPositionToBB();
   }

   public void setOnFireFromLava() {
      this.setFire(15);
   }

   public void setFire(int seconds) {
      int ticks = seconds * 20;
      if (this.fire < ticks) {
         this.fire = ticks;
      }
   }

   public boolean isWet() {
      return this.inWater || this.worldObj.isRainingAt(BlockPos.containing(this.posX, this.posY, this.posZ))
         || this.worldObj.isRainingAt(BlockPos.containing(this.posX, this.posY + this.height, this.posZ));
   }

   public void doBlockCollisions() {
      this.shadow.applyEffectsFromBlocks();
      this.isInWeb = this.shadow.getInBlockState().is(Blocks.COBWEB);
   }

   public void updateFallState(double motionY, boolean onGround) {
      if (onGround) {
         if (this.fallDistance > 0.0F) {
            this.fallDistance = 0.0F;
         }
      } else if (motionY < 0.0) {
         this.fallDistance = (float)(this.fallDistance - motionY);
      }
   }

   public boolean handleWaterMovement() {
      this.shadow.updateWaterState();
      this.inWater = this.shadow.isInWater();
      if (this.inWater) {
         this.fallDistance = 0.0F;
         this.fire = 0;
      }
      return this.inWater;
   }

   public boolean handleMaterialAcceleration(AABB boundingBox, TagKey<Fluid> fluid) {
      int minX = net.minecraft.util.Mth.floor(boundingBox.minX);
      int maxX = net.minecraft.util.Mth.floor(boundingBox.maxX + 1.0);
      int minY = net.minecraft.util.Mth.floor(boundingBox.minY);
      int maxY = net.minecraft.util.Mth.floor(boundingBox.maxY + 1.0);
      int minZ = net.minecraft.util.Mth.floor(boundingBox.minZ);
      int maxZ = net.minecraft.util.Mth.floor(boundingBox.maxZ + 1.0);
      boolean found = false;
      Vec3 flow = Vec3.ZERO;
      for (int x = minX; x < maxX; x++) {
         for (int y = minY; y < maxY; y++) {
            for (int z = minZ; z < maxZ; z++) {
               BlockPos pos = new BlockPos(x, y, z);
               if (this.worldObj.getFluidState(pos).is(fluid)) {
                  found = true;
                  flow = flow.add(this.worldObj.getFluidState(pos).getFlow(this.worldObj, pos));
               }
            }
         }
      }
      if (flow.length() > 0.0 && this.canTriggerWalking()) {
         Vec3 acceleration = flow.normalize().scale(0.014);
         this.motionX += acceleration.x;
         this.motionY += acceleration.y;
         this.motionZ += acceleration.z;
      }
      return found;
   }

   public boolean isAreaLoaded(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, boolean idfk) {
      for (int x = minX >> 4; x <= maxX >> 4; x++) {
         for (int z = minZ >> 4; z <= maxZ >> 4; z++) {
            if (!this.worldObj.hasChunk(x, z)) {
               return false;
            }
         }
      }
      return true;
   }

   public void onEntityCollidedWithBlock(Block block) {
      if (block == Blocks.SLIME_BLOCK && Math.abs(this.motionY) < 0.1 && !this.isSneaking()) {
         double motion = 0.4 + Math.abs(this.motionY) * 0.2;
         this.motionX *= motion;
         this.motionZ *= motion;
      }
   }

   public boolean canTriggerWalking() {
      return !this.capabilities.flying;
   }

   public boolean isOnLadder() {
      this.syncToShadow();
      return this.shadow.onClimbable();
   }

   public void moveFlying(float strafe, float forward, float friction) {
      Vec3 before = new Vec3(this.motionX, this.motionY, this.motionZ);
      Vec3 moved = this.shadow.inputVector(new Vec3(strafe, 0.0, forward), friction, this.rotationYaw);
      Vec3 result = before.add(moved);
      this.motionX = result.x;
      this.motionZ = result.z;
   }

   public void jump() {
      this.syncToShadow();
      this.shadow.jumpFromGround();
      this.syncFromShadow();
      this.isAirBorne = true;
   }

   public boolean isSprinting() {
      return this.isSprinting;
   }

   public boolean isPotionActive(Holder<MobEffect> potion) {
      return this.player.getEffect(potion) != null;
   }

   public MobEffectInstance getActivePotionEffect(Holder<MobEffect> potion) {
      return this.player.getEffect(potion);
   }

   public float getJumpUpwardsMotion() {
      this.syncToShadow();
      return this.shadow.getJumpPower();
   }

   public boolean isInWater() {
      return this.inWater;
   }

   public void updateLivingEntityInput() {
      this.moveForward = this.movementInput.getMoveVector().y;
      this.moveStrafing = this.movementInput.getMoveVector().x;
      this.isJumping = this.movementInput.keyPresses.jump();
   }

   public boolean isServerWorld() {
      return true;
   }

   public boolean isMovementBlocked() {
      return this.player.getHealth() <= 0.0F || this.player.isSleeping();
   }

   public boolean isInLava() {
      return this.shadow.isInLava();
   }

   public void updateAITick() {
      this.motionY += 0.04F;
   }

   public boolean isOffsetPositionInLiquid(double x, double y, double z) {
      return this.isLiquidPresentInAABB(this.getEntityBoundingBox().move(x, y, z));
   }

   public boolean isLiquidPresentInAABB(AABB box) {
      return this.worldObj.noCollision(this.player, box) && !this.worldObj.containsAnyLiquid(box);
   }

   public List<AABB> getCollidingBoundingBoxes(AABB box) {
      List<AABB> list = new ArrayList<>();
      for (VoxelShape shape : (Iterable<VoxelShape>)this.worldObj.getBlockCollisions(this.player, box)::iterator) {
         list.addAll(shape.toAabbs());
      }
      return list;
   }

   public BlockState getBlockState(BlockPos blockPos) {
      return this.worldObj.getBlockState(blockPos);
   }

   private void resetPositionToBB() {
      this.posX = (this.box.minX + this.box.maxX) / 2.0;
      this.posY = this.box.minY;
      this.posZ = (this.box.minZ + this.box.maxZ) / 2.0;
   }

   public boolean isSneaking() {
      return this.movementInput.keyPresses.shift() && !this.player.isSleeping();
   }

   public Pair<Double, Double> checkForCollision(SimulatedPlayer simPlayer, double velocityX, double velocityZ) {
      double d3 = velocityX;
      double d5 = velocityZ;
      double step = 0.05;
      for (; velocityX != 0.0 && this.worldObj.noCollision(this.player, simPlayer.box.move(velocityX, -1.0, 0.0)); d3 = velocityX) {
         if (velocityX < step && velocityX >= -step) velocityX = 0.0;
         else if (velocityX > 0.0) velocityX -= step;
         else velocityX += step;
      }
      for (; velocityZ != 0.0 && this.worldObj.noCollision(this.player, simPlayer.box.move(0.0, -1.0, velocityZ)); d5 = velocityZ) {
         if (velocityZ < step && velocityZ >= -step) velocityZ = 0.0;
         else if (velocityZ > 0.0) velocityZ -= step;
         else velocityZ += step;
      }
      for (; velocityX != 0.0 && velocityZ != 0.0 && this.worldObj.noCollision(this.player, simPlayer.box.move(velocityX, -1.0, velocityZ)); d5 = velocityZ) {
         if (velocityX < step && velocityX >= -step) velocityX = 0.0;
         else if (velocityX > 0.0) velocityX -= step;
         else velocityX += step;
         d3 = velocityX;
         if (velocityZ < step && velocityZ >= -step) velocityZ = 0.0;
         else if (velocityZ > 0.0) velocityZ -= step;
         else velocityZ += step;
      }
      return Pair.of(d3, d5);
   }

   public float getEyeHeight() {
      return this.shadow.getEyeHeight();
   }

   private static final class ShadowPlayer extends LocalPlayer {
      private ShadowPlayer(LocalPlayer parent) {
         super(mc, (ClientLevel)parent.level(), parent.connection, parent.getStats(), parent.getRecipeBook(), Input.EMPTY, false, mc.computeChatAbilities());
      }

      private void setWater(boolean value) {
         this.wasTouchingWater = value;
      }

      private void updateWaterState() {
         this.updateFluidInteraction();
      }

      private Vec3 inputVector(Vec3 input, float friction, float yaw) {
         return getInputVector(input, friction, yaw);
      }

      @Override
      public void applyEffectsFromBlocks() {
         super.applyEffectsFromBlocks();
      }

      @Override
      public float getJumpPower() {
         return super.getJumpPower();
      }
   }
}
