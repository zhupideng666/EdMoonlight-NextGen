package wtf.moonlight.util.player;

import com.google.common.base.Predicate;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.golem.AbstractGolem;
import net.minecraft.world.entity.animal.squid.Squid;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.cubemob.MagmaCube;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import wtf.moonlight.Client;
import wtf.moonlight.module.impl.combat.AntiBot;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.SimulatedPlayer;
import wtf.moonlight.util.StringUtil;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.packet.PacketUtils;

public class PlayerUtil implements InstanceAccess {
   private static final Int2IntMap GOOD_POTIONS = new Int2IntOpenHashMap() {
      {
         this.put(6, 1);
         this.put(10, 2);
         this.put(11, 3);
         this.put(21, 4);
         this.put(22, 5);
         this.put(23, 6);
         this.put(5, 7);
         this.put(1, 8);
         this.put(12, 9);
         this.put(14, 10);
         this.put(3, 11);
         this.put(13, 12);
      }
   };

   public static int potionRanking(int id) {
      return GOOD_POTIONS.getOrDefault(id, -1);
   }

   public static boolean nullCheck() {
      return mc.player != null && mc.level != null;
   }

  /**
  * 脚下到世界底部之间有没有方块。
  * 原来的循环上界是 {@code (int) player.getY() + 2}，y 小于 -2 时一次都不循环，1.18 之后的地下直接误判成"脚下是虚空"。
  */
   public static boolean isBlockUnder() {
      if (mc.player.getY() < mc.level.getMinY()) return false;
      BlockPos feet = mc.player.blockPosition();
      for (int y = feet.getY(); y >= mc.level.getMinY(); y--) {
         if (!mc.level.getBlockState(new BlockPos(feet.getX(), y, feet.getZ())).isAir()) return true;
      }
      return false;
   }

   public static boolean isBlockUnder1(int he) {
      if (mc.player.getY() < mc.level.getMinY()) return false;
      for (int offset = 0; offset < (int)mc.player.getY() + he; offset += 2) {
         if (!mc.level.noCollision(mc.player, mc.player.getBoundingBox().move(0.0, -offset, 0.0))) return true;
      }
      return false;
   }

   public static Block block(double x, double y, double z) {
      return mc.level.getBlockState(BlockPos.containing(x, y, z)).getBlock();
   }

   public static boolean isBlockUnder(int distance) {
      for (int y = (int)mc.player.getY(); y >= (int)mc.player.getY() - distance; y--) {
         if (!mc.level.getBlockState(BlockPos.containing(mc.player.getX(), y, mc.player.getZ())).isAir()) return true;
      }
      return false;
   }

   public static boolean isOverVoid(double x, double y, double z) {
      double d = y;
      while (d > mc.level.getMinY()) {
         double posY = d;
         for (double i = -0.29; i < 0.2; i += 0.29) {
            for (double j = -0.29; j < 0.2; j += 0.29) {
               if (!mc.level.getBlockState(BlockPos.containing(Math.floor(x + i), posY, Math.floor(z + j))).isAir()) return false;
               d = posY - 1.0;
            }
         }
      }
      return true;
   }

   public static boolean isOverVoid() {
      return isOverVoid(mc.player.getX(), mc.player.getY(), mc.player.getZ());
   }

   public static boolean predictOverVoid(int tick) {
      SimulatedPlayer simulatedPlayer = SimulatedPlayer.fromClientPlayer(mc.player.input);
      simulatedPlayer.rotationYaw = RotationUtil.currentRotation != null ? RotationUtil.currentRotation[0] : mc.player.getYRot();
      for (int i = 0; i < tick; i++) {
         simulatedPlayer.tick();
         if (simulatedPlayer.onGround) return false;
      }
      return true;
   }

   public static int getPredictFallTick(int tryTick) {
      SimulatedPlayer simulatedPlayer = SimulatedPlayer.fromClientPlayer(mc.player.input);
      simulatedPlayer.rotationYaw = RotationUtil.currentRotation != null ? RotationUtil.currentRotation[0] : mc.player.getYRot();
      for (int i = 0; i < tryTick; i++) {
         simulatedPlayer.tick();
         if (simulatedPlayer.onGround) return i;
      }
      return -1;
   }

   public static Vec3 getPredictFallVec3(int tryTick) {
      SimulatedPlayer simulatedPlayer = SimulatedPlayer.fromClientPlayer(mc.player.input);
      simulatedPlayer.rotationYaw = RotationUtil.currentRotation != null ? RotationUtil.currentRotation[0] : mc.player.getYRot();
      for (int i = 0; i < tryTick; i++) {
         simulatedPlayer.tick();
         if (simulatedPlayer.onGround) return simulatedPlayer.getPos();
      }
      return null;
   }

   public static boolean insideBlock() {
      if (mc.player.tickCount < 5) return false;
      AABB bb = mc.player.getBoundingBox();
      for (int x = Mth.floor(bb.minX); x < Mth.floor(bb.maxX) + 1; x++) {
         for (int y = Mth.floor(bb.minY); y < Mth.floor(bb.maxY) + 1; y++) {
            for (int z = Mth.floor(bb.minZ); z < Mth.floor(bb.maxZ) + 1; z++) {
               BlockPos pos = new BlockPos(x, y, z);
               BlockState state = mc.level.getBlockState(pos);
               if (!state.isAir() && !state.getCollisionShape(mc.level, pos).isEmpty()
                  && state.getCollisionShape(mc.level, pos).bounds().intersects(bb)) return true;
            }
         }
      }
      return false;
   }

   public static boolean isBlockUnder(double height, boolean boundingBox) {
      if (boundingBox) {
         return !mc.level.noCollision(mc.player, mc.player.getBoundingBox().move(0.0, -height, 0.0));
      }
      for (int offset = 0; offset < height; offset++) {
         if (mc.level.getBlockState(mc.player.blockPosition().below(offset)).isSolidRender()) return true;
      }
      return false;
   }

   public static int findTool(BlockPos blockPos) {
      float bestSpeed = 1.0F;
      int bestSlot = -1;
      BlockState blockState = mc.level.getBlockState(blockPos);
      for (int i = 0; i < 9; i++) {
         ItemStack itemStack = mc.player.getInventory().getItem(i);
         if (!itemStack.isEmpty()) {
            float speed = itemStack.getDestroySpeed(blockState);
            if (speed > bestSpeed) {
               bestSpeed = speed;
               bestSlot = i;
            }
         }
      }
      return bestSlot;
   }

   public static boolean overVoid(double posX, double posY, double posZ) {
      for (int i = (int)posY; i >= mc.level.getMinY(); i--) {
         if (!mc.level.getBlockState(BlockPos.containing(posX, i, posZ)).isAir()) return false;
      }
      return true;
   }

   public static boolean isInTeam(Entity entity) {
      if (mc.player.getDisplayName() != null && entity.getDisplayName() != null) {
         String targetName = StringUtil.legacy(entity.getDisplayName()).replace("§r", "");
         String clientName = StringUtil.legacy(mc.player.getDisplayName()).replace("§r", "");
         return clientName.length() > 1 && targetName.startsWith("§" + clientName.charAt(1));
      }
      return false;
   }

   public static double getDistanceToEntityBox(Entity entity) {
      if (entity == null || mc.player == null) {
         return Double.POSITIVE_INFINITY;
      }

      Vec3 eyes = mc.player.getEyePosition(1.0F);
      Vec3 pos = RotationUtil.getBestHitVec(entity);
      return eyes.distanceTo(pos);
   }

   public static boolean goodPotion(int id) {
      return GOOD_POTIONS.containsKey(id);
   }

   public static boolean inLiquid() {
      return mc.player.isInWater() || mc.player.isInLava();
   }

   public static Block getBlock(double x, double y, double z) {
      return mc.level.getBlockState(BlockPos.containing(x, y, z)).getBlock();
   }

   public static Block blockRelativeToPlayer(double offsetX, double offsetY, double offsetZ) {
      return getBlock(mc.player.getX() + offsetX, mc.player.getY() + offsetY, mc.player.getZ() + offsetZ);
   }

  /** PlayerUtil.distanceToBlockUnder：脚下第一个完整方块的距离，没有则为 0。 */
   public static double distanceToBlockUnder() {
      double distance = 0.0;
      for (int i = 0; i < mc.level.getMaxY() - mc.level.getMinY(); i++) {
         if (mc.level.getBlockState(mc.player.blockPosition().below(i)).isSolidRender()) {
            distance = i;
            break;
         }
      }
      return distance;
   }

   public static boolean isBlockOver(double height) {
      AABB bb = mc.player.getBoundingBox().move(0.0, height / 2.0, 0.0).inflate(0.0, height - mc.player.getBbHeight(), 0.0);
      return !mc.level.noCollision(mc.player, bb);
   }

   public static Player getTarget(double distance) {
      Player target = null;
      if (mc.level == null) return null;
      KillAura aura = INSTANCE.getModuleManager().getModule(KillAura.class);
      if (aura.isEnabled() && aura.target instanceof Player player && !wtf.moonlight.util.ClientVisualEntities.isVisual(player)
         && !wtf.moonlight.module.impl.misc.IRC.isIrcFriend(player)) return player;
      for (Player entity : mc.level.players()) {
         if (!wtf.moonlight.util.ClientVisualEntities.isVisual(entity)
            && !isInTeam(entity) && !wtf.moonlight.module.impl.misc.IRC.isIrcFriend(entity) && (!Client.INSTANCE.getModuleManager().getModule(AntiBot.class).isEnabled()
            || !Client.INSTANCE.getModuleManager().getModule(AntiBot.class).bots.contains(entity))) {
            float tempDistance = mc.player.distanceTo(entity);
            if (entity != mc.player && tempDistance <= distance) {
               target = entity;
               distance = tempDistance;
            }
         }
      }
      return target;
   }

   public static Block getBlock(BlockPos blockPos) {
      return mc.level.getBlockState(blockPos).getBlock();
   }

   public static boolean isReplaceable(BlockPos blockPos) {
      return mc.level.getBlockState(blockPos).canBeReplaced();
   }

   public static String getName(PlayerInfo networkPlayerInfoIn) {
      return networkPlayerInfoIn.getTabListDisplayName() != null
         ? StringUtil.legacy(networkPlayerInfoIn.getTabListDisplayName())
         : StringUtil.legacy(PlayerTeam.formatNameForTeam(networkPlayerInfoIn.getTeam(), net.minecraft.network.chat.Component.literal(networkPlayerInfoIn.getProfile().name())));
   }

   public static Vec3 getPredictedPos(float forward, float strafe) {
      strafe *= 0.98F;
      forward *= 0.98F;
      float f4 = 0.91F;
      Vec3 delta = mc.player.getDeltaMovement();
      double motionX = delta.x;
      double motionZ = delta.z;
      double motionY = delta.y;
      boolean isSprinting = mc.player.isSprinting();
      if (mc.player.input.keyPresses.jump() && mc.player.onGround()) {
         motionY = getJumpHeight();
         if (isSprinting) {
            float f = mc.player.getYRot() * (float)(Math.PI / 180.0);
            motionX -= Mth.sin(f) * 0.2F;
            motionZ += Mth.cos(f) * 0.2F;
         }
      }
      BlockPos below = BlockPos.containing(mc.player.getX(), mc.player.getBoundingBox().minY - 1, mc.player.getZ());
      if (mc.player.onGround()) f4 = mc.level.getBlockState(below).getBlock().getFriction() * 0.91F;
      float f3 = 0.16277136F / (f4 * f4 * f4);
      float friction;
      if (mc.player.onGround()) {
         friction = (float)mc.player.getAttributeValue(Attributes.MOVEMENT_SPEED) * f3;
         if (mc.player.isSprinting()) friction = 0.12999998F;
      } else {
         friction = mc.player.isSprinting() ? 0.026F : 0.02F;
      }
      float f = strafe * strafe + forward * forward;
      if (f >= 1.0E-4F) {
         f = Mth.sqrt(f);
         if (f < 1.0F) f = 1.0F;
         f = friction / f;
         strafe *= f;
         forward *= f;
         float f1 = Mth.sin(mc.player.getYRot() * (float)Math.PI / 180.0F);
         float f2 = Mth.cos(mc.player.getYRot() * (float)Math.PI / 180.0F);
         motionX += strafe * f2 - forward * f1;
         motionZ += forward * f2 + strafe * f1;
      }
      if (mc.player.onGround()) f4 = mc.level.getBlockState(below).getBlock().getFriction() * 0.91F;
      else f4 = 0.91F;
      return new Vec3(motionX * f4, motionY * 0.98F, motionZ * f4);
   }

   private static double getJumpHeight() {
      double jumpY = 0.41999998688698;
      if (mc.player.hasEffect(MobEffects.JUMP_BOOST)) jumpY += (mc.player.getEffect(MobEffects.JUMP_BOOST).getAmplifier() + 1) * 0.1F;
      return jumpY;
   }

   public static boolean isFullBlock(BlockPos blockPos) {
      return mc.level.getBlockState(blockPos).isCollisionShapeFullBlock(mc.level, blockPos);
   }

  /** 1.8: only on 1.9+ servers, C08(stack) (= use main hand) followed by a raw 1.9 USE_ITEM(off hand). */
   public static void sendViaC08(ItemStack itemStack) {
      if (wtf.moonlight.util.ProtocolUtil.isNewerThanOrEqual1_9()) {
         PacketUtils.sendPacket(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
         PacketUtils.sendPacket(PacketUtils.useItemPacket(InteractionHand.OFF_HAND));
      }
   }

   public static boolean isOverAir(double x, double y, double z) {
      return isAir(BlockPos.containing(x, y - 1.0, z));
   }

   public static boolean isOverAir() {
      return isOverAir(mc.player.getX(), mc.player.getY(), mc.player.getZ());
   }

   public static boolean isAir(BlockPos blockPos) {
      return mc.level.getBlockState(blockPos).isAir();
   }

   public static boolean isMob(Entity entity) {
      return entity instanceof Monster || entity instanceof Villager || entity instanceof Slime || entity instanceof MagmaCube || entity instanceof Ghast || entity instanceof EnderDragon;
   }

   public static boolean isAnimal(Entity entity) {
      return entity instanceof Animal || entity instanceof Squid || entity instanceof AbstractGolem || entity instanceof Bat;
   }

   public static List<Player> getLivingPlayers(Predicate<Player> validator) {
      List<Player> entities = new ArrayList<>();
      if (mc.level == null) return entities;
      for (Player player : mc.level.players()) {
         if (validator.apply(player)) entities.add(player);
      }
      return entities;
   }

   public static double calculatePerfectRangeToEntity(Entity entity) {
      double range = 1000.0;
      Vec3 eyes = mc.player.getEyePosition(1.0F);
      float[] rotations = RotationUtil.getRotations(entity.position());
      Vec3 rotationVector = mc.player.calculateViewVector(rotations[1], rotations[0]);
      var hit = entity.getBoundingBox().inflate(0.1).clip(eyes, eyes.add(rotationVector.scale(range)));
      return hit.isPresent() ? hit.get().distanceTo(eyes) : range;
   }

   public static Map<BlockPos, Block> searchBlocks(int radius) {
      Map<BlockPos, Block> blocks = new HashMap<>();
      for (int x = radius; x > -radius; x--) {
         for (int y = radius; y > -radius; y--) {
            for (int z = radius; z > -radius; z--) {
               BlockPos blockPos = BlockPos.containing(mc.player.xOld + x, mc.player.yOld + y, mc.player.zOld + z);
               blocks.put(blockPos, getBlock(blockPos));
            }
         }
      }
      return blocks;
   }

   public static boolean isAirOrLiquid(BlockPos pos) {
      BlockState state = mc.level.getBlockState(pos);
      return state.isAir() || !state.getFluidState().isEmpty();
   }

   public static void fakeDamage() {
      mc.player.hurtTime = 10;
      mc.player.hurtDuration = 10;
   }

  /** PlayerUtil#getPlacePossibility：在玩家周围搜索与实体方块相邻的可替换（空气）格。 */
   public static Vec3 getPlacePossibility(double offsetX, double offsetY, double offsetZ) {
      List<Vec3> possibilities = new ArrayList<>();
      int range = (int)(5 + (Math.abs(offsetX) + Math.abs(offsetZ)));
      for (int x = -range; x <= range; ++x) {
         for (int y = -range; y <= range; ++y) {
            for (int z = -range; z <= range; ++z) {
               BlockPos pos = BlockPos.containing(mc.player.getX() + x, mc.player.getY() + y, mc.player.getZ() + z);
               if (!mc.level.getBlockState(pos).canBeReplaced()) {
                  for (int x2 = -1; x2 <= 1; x2 += 2) possibilities.add(new Vec3(pos.getX() + x2, pos.getY(), pos.getZ()));
                  for (int y2 = -1; y2 <= 1; y2 += 2) possibilities.add(new Vec3(pos.getX(), pos.getY() + y2, pos.getZ()));
                  for (int z2 = -1; z2 <= 1; z2 += 2) possibilities.add(new Vec3(pos.getX(), pos.getY(), pos.getZ() + z2));
               }
            }
         }
      }
      possibilities.removeIf(vec3 -> mc.player.distanceToSqr(vec3) > 25.0 || !mc.level.getBlockState(BlockPos.containing(vec3)).canBeReplaced());
      if (possibilities.isEmpty()) return null;
      possibilities.sort(Comparator.comparingDouble(vec3 -> {
         double d0 = mc.player.getX() + offsetX - vec3.x;
         double d1 = mc.player.getY() - 1 + offsetY - vec3.y;
         double d2 = mc.player.getZ() + offsetZ - vec3.z;
         return Math.sqrt(d0 * d0 + d1 * d1 + d2 * d2);
      }));
      return possibilities.get(0);
   }

  /** PlayerUtil#getEnumFacing（downwards = false 版本）。 */
   public static EnumFacingOffset getEnumFacing(Vec3 position) {
      List<EnumFacingOffset> possibleFacings = new ArrayList<>();
      for (int z2 = -1; z2 <= 1; z2 += 2) {
         if (!block(position.x, position.y, position.z + z2).defaultBlockState().canBeReplaced()) {
            possibleFacings.add(new EnumFacingOffset(z2 < 0 ? Direction.SOUTH : Direction.NORTH, new Vec3(0.0, 0.0, z2)));
         }
      }
      for (int x2 = -1; x2 <= 1; x2 += 2) {
         if (!block(position.x + x2, position.y, position.z).defaultBlockState().canBeReplaced()) {
            possibleFacings.add(new EnumFacingOffset(x2 > 0 ? Direction.WEST : Direction.EAST, new Vec3(x2, 0.0, 0.0)));
         }
      }
      float yaw = RotationUtil.currentRotation != null ? RotationUtil.currentRotation[0] : mc.player.getYRot();
      possibleFacings.sort(Comparator.comparingDouble(facing -> {
         double facingRotation = Math.toDegrees(Math.atan2(facing.getOffset().z, facing.getOffset().x)) % 360.0;
         double rotation = yaw % 360.0F + 90.0;
         return Math.abs(MathUtil.wrappedDifference(facingRotation, rotation));
      }));
      if (!possibleFacings.isEmpty()) return possibleFacings.get(0);
      for (int y2 = -1; y2 <= 1; y2 += 2) {
         if (y2 < 0 && !block(position.x, position.y + y2, position.z).defaultBlockState().canBeReplaced()) {
            return new EnumFacingOffset(Direction.UP, new Vec3(0.0, y2, 0.0));
         }
      }
      return null;
   }

   public static void attack(Entity target, boolean swing) {
      if (mc.player == null || mc.gameMode == null || target == null || wtf.moonlight.util.ClientVisualEntities.isVisual(target)) return;
      if (wtf.moonlight.util.ProtocolUtil.isOlderThanOrEqual1_8() && swing) mc.player.swing(InteractionHand.MAIN_HAND);
      mc.gameMode.attack(mc.player, target);
      if (!wtf.moonlight.util.ProtocolUtil.isOlderThanOrEqual1_8() && swing) mc.player.swing(InteractionHand.MAIN_HAND);
      mc.player.resetAttackStrengthTicker();
   }

   public static boolean hasCooldown() {
      return !wtf.moonlight.util.ProtocolUtil.isOlderThanOrEqual1_8()
         && mc.player.getAttributeValue(Attributes.ATTACK_SPEED) < 20.0;
   }

   public static float attackCooldownProgress() {
      return mc.player.getAttackStrengthScale(0.5F);
   }

   public static class PredictProcess {
      private final Vec3 position;
      private final boolean isCollidedHorizontally;

      public PredictProcess(Vec3 position, boolean onGround, boolean isCollidedHorizontally) {
         this.position = position;
         this.isCollidedHorizontally = isCollidedHorizontally;
      }
   }
}
