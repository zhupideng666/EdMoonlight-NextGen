package wtf.moonlight.module.impl.misc.hackerdetector;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HayBlock;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SlimeBlock;
import net.minecraft.world.level.block.SoulSandBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import wtf.moonlight.util.ProtocolUtil;

public final class PlayerUtil {
   private static final Minecraft mc = Minecraft.getInstance();

   private PlayerUtil() {
   }

   public static ProtocolUtil.Version version() {
      try {
         return ProtocolUtil.targetVersion();
      } catch (Throwable t) {
         return ProtocolUtil.Version.v1_8;
      }
   }

   /** 服务端 >= 1.9：有副手/盾/鞘翅/横扫/攻击冷却。 */
   public static boolean modern() {
      return version().newerThanOrEqualTo(ProtocolUtil.Version.v1_9);
   }

   /** 服务端 >= 1.14：Swift Sneak/潜行冲刺 bug（MC-152728）/爬行。 */
   public static boolean v114() {
      return version().newerThanOrEqualTo(ProtocolUtil.Version.v1_14);
   }

   public static int ping(Player player) {
      if (mc.getConnection() == null) {
         return 150;
      }

      PlayerInfo info = mc.getConnection().getPlayerInfo(player.getUUID());
      if (info == null || info.getLatency() <= 0) {
         return 150;
      }

      return Math.min(info.getLatency(), 600);
   }

   public static boolean hasTabEntry(Player player) {
      return mc.getConnection() != null && mc.getConnection().getPlayerInfo(player.getUUID()) != null;
   }

   /** 创造/旁观：飞行、无摔伤、5 格距离都合法。 */
   public static boolean exemptGameMode(Player player) {
      if (player == mc.player) {
         return mc.player.getAbilities().flying || mc.player.isCreative();
      }

      if (mc.getConnection() == null) {
         return false;
      }

      PlayerInfo info = mc.getConnection().getPlayerInfo(player.getUUID());
      if (info == null || info.getGameMode() == null) {
         return false;
      }

      GameType type = info.getGameMode();
      return type == GameType.CREATIVE || type == GameType.SPECTATOR;
   }

   /** 近战武器或空手（排除钓竿/雪球/弓等会挥手的远程物品）。 */
   public static boolean meleeItem(Player player) {
      ItemStack stack = player.getMainHandItem();
      return stack.isEmpty()
         || stack.is(ItemTags.SWORDS)
         || stack.is(ItemTags.AXES)
         || stack.is(ItemTags.PICKAXES)
         || stack.is(ItemTags.SHOVELS)
         || stack.is(ItemTags.HOES);
   }

   public static float wrap(float angle) {
      return Mth.wrapDegrees(angle);
   }

   public static float angleDiff(float a, float b) {
      return Math.abs(wrap(a - b));
   }

   /** 从 (x,z) 看向 (tx,tz) 需要的 yaw。 */
   public static float yawTo(double x, double z, double tx, double tz) {
      return (float)(Math.toDegrees(Math.atan2(tz - z, tx - x)) - 90.0);
   }

   /** 点到 AABB 的最近距离。 */
   public static double distToBox(double x, double y, double z, AABB bb) {
      double dx = Math.max(Math.max(bb.minX - x, 0.0), x - bb.maxX);
      double dy = Math.max(Math.max(bb.minY - y, 0.0), y - bb.maxY);
      double dz = Math.max(Math.max(bb.minZ - z, 0.0), z - bb.maxZ);
      return Math.sqrt(dx * dx + dy * dy + dz * dz);
   }

   /** 扫描玩家周围方块，填充 sample 的环境标记。 */
   public static void scanEnvironment(Level world, PlayerData.Sample s) {
      AABB body = s.box(0.6, 1.8);
      int minX = Mth.floor(body.minX - 0.3);
      int maxX = Mth.floor(body.maxX + 0.3);
      int minZ = Mth.floor(body.minZ - 0.3);
      int maxZ = Mth.floor(body.maxZ + 0.3);
      int minY = Mth.floor(body.minY - 1.0);
      int maxY = Mth.floor(body.maxY + 0.6);

      for (int x = minX; x <= maxX; x++) {
         for (int z = minZ; z <= maxZ; z++) {
            for (int y = minY; y <= maxY; y++) {
               BlockPos pos = new BlockPos(x, y, z);
               if (!world.isLoaded(pos)) {
                  // 区块没加载：当成复杂环境，所有检测跳过
                  s.liquid = true;
                  s.climb = true;
                  continue;
               }

               BlockState state = world.getBlockState(pos);
               Block block = state.getBlock();
               if (state.isAir()) {
                  continue;
               }

               boolean feetLevel = y >= Mth.floor(body.minY) && y <= Mth.floor(body.maxY);
               boolean below = y < Mth.floor(body.minY + 0.01) && y >= minY;
               if (!state.getFluidState().isEmpty()) {
                  s.liquid = true;
               }

               if (block instanceof LadderBlock || block instanceof VineBlock) {
                  s.climb = true;
               }

               if (block instanceof WebBlock) {
                  s.web = true;
               }

               if (below || feetLevel) {
                  if (block instanceof IceBlock || block == Blocks.PACKED_ICE) {
                     s.ice = true;
                  }

                  if (block instanceof SlimeBlock || block instanceof HayBlock || block instanceof BedBlock) {
                     s.soft = true;
                  }

                  if (block instanceof SoulSandBlock) {
                     s.soulSand = true;
                  }
               }

               // 高版本方块经 Via 映射后可能落在未知/非完整方块上（脚手架、蜂蜜、细雪、气泡柱…），统一当成攀爬/复杂地形
               if (feetLevel && !state.isCollisionShapeFullBlock(world, pos) && state.getFluidState().isEmpty() && state.blocksMotion()) {
                  s.climb |= !(block instanceof SlabBlock) && !(block instanceof StairBlock);
               }

               if (y > Mth.floor(body.maxY) && state.blocksMotion()) {
                  s.ceiling = true;
               }
            }
         }
      }
   }

   /** 脚下 depth 范围内是否有碰撞箱（含方块和船等实体）。 */
   public static boolean hasSupport(Level world, Player player, PlayerData.Sample s, double depth, double expand) {
      AABB feet = new AABB(s.x - 0.3 - expand, s.y - depth, s.z - 0.3 - expand, s.x + 0.3 + expand, s.y + 0.01, s.z + 0.3 + expand);
      int minX = Mth.floor(feet.minX);
      int maxX = Mth.floor(feet.maxX);
      int minZ = Mth.floor(feet.minZ);
      int maxZ = Mth.floor(feet.maxZ);
      int y = Mth.floor(feet.minY);
      for (int x = minX; x <= maxX; x++) {
         for (int z = minZ; z <= maxZ; z++) {
            if (!world.isLoaded(new BlockPos(x, y, z))) {
               return true;
            }
         }
      }

      return world.getCollisions(player, feet).iterator().hasNext();
   }
}
