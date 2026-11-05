package wtf.moonlight.module.impl.misc.hackerdetector;

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import de.florianmichael.vialoadingbase.ViaLoadingBase;
import net.minecraft.block.Block;
import net.minecraft.block.BlockBed;
import net.minecraft.block.BlockHay;
import net.minecraft.block.BlockIce;
import net.minecraft.block.BlockLadder;
import net.minecraft.block.BlockPackedIce;
import net.minecraft.block.BlockSlime;
import net.minecraft.block.BlockSoulSand;
import net.minecraft.block.BlockVine;
import net.minecraft.block.BlockWeb;
import net.minecraft.block.material.Material;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemAxe;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.item.ItemTool;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings;

public final class PlayerUtil {
   private static final Minecraft mc = Minecraft.getMinecraft();

   private PlayerUtil() {
   }

   public static ProtocolVersion version() {
      try {
         return ViaLoadingBase.getInstance().getTargetVersion();
      } catch (Throwable t) {
         return ProtocolVersion.v1_8;
      }
   }

   /** 服务端 >= 1.9：有副手/盾/鞘翅/横扫/攻击冷却。 */
   public static boolean modern() {
      return version().newerThanOrEqualTo(ProtocolVersion.v1_9);
   }

   /** 服务端 >= 1.14：Swift Sneak/潜行冲刺 bug（MC-152728）/爬行。 */
   public static boolean v114() {
      return version().newerThanOrEqualTo(ProtocolVersion.v1_14);
   }

   public static int ping(EntityPlayer player) {
      if (mc.getNetHandler() == null) {
         return 150;
      }

      NetworkPlayerInfo info = mc.getNetHandler().getPlayerInfo(player.getUniqueID());
      if (info == null || info.getResponseTime() <= 0) {
         return 150;
      }

      return Math.min(info.getResponseTime(), 600);
   }

   public static boolean hasTabEntry(EntityPlayer player) {
      return mc.getNetHandler() != null && mc.getNetHandler().getPlayerInfo(player.getUniqueID()) != null;
   }

   /** 创造/旁观：飞行、无摔伤、5 格距离都合法。 */
   public static boolean exemptGameMode(EntityPlayer player) {
      if (player == mc.thePlayer) {
         return mc.thePlayer.capabilities.isFlying || mc.thePlayer.capabilities.isCreativeMode;
      }

      if (mc.getNetHandler() == null) {
         return false;
      }

      NetworkPlayerInfo info = mc.getNetHandler().getPlayerInfo(player.getUniqueID());
      if (info == null || info.getGameType() == null) {
         return false;
      }

      WorldSettings.GameType type = info.getGameType();
      return type == WorldSettings.GameType.CREATIVE || type == WorldSettings.GameType.SPECTATOR;
   }

   /** 近战武器或空手（排除钓竿/雪球/弓等会挥手的远程物品）。 */
   public static boolean meleeItem(EntityPlayer player) {
      ItemStack stack = player.getHeldItem();
      return stack == null || stack.getItem() instanceof ItemSword || stack.getItem() instanceof ItemAxe || stack.getItem() instanceof ItemTool;
   }

   public static float wrap(float angle) {
      return MathHelper.wrapAngleTo180_float(angle);
   }

   public static float angleDiff(float a, float b) {
      return Math.abs(wrap(a - b));
   }

   /** 从 (x,z) 看向 (tx,tz) 需要的 yaw。 */
   public static float yawTo(double x, double z, double tx, double tz) {
      return (float)(Math.toDegrees(Math.atan2(tz - z, tx - x)) - 90.0);
   }

   /** 点到 AABB 的最近距离。 */
   public static double distToBox(double x, double y, double z, AxisAlignedBB bb) {
      double dx = Math.max(Math.max(bb.minX - x, 0.0), x - bb.maxX);
      double dy = Math.max(Math.max(bb.minY - y, 0.0), y - bb.maxY);
      double dz = Math.max(Math.max(bb.minZ - z, 0.0), z - bb.maxZ);
      return Math.sqrt(dx * dx + dy * dy + dz * dz);
   }

   /** 扫描玩家周围方块，填充 sample 的环境标记。 */
   public static void scanEnvironment(World world, PlayerData.Sample s) {
      AxisAlignedBB body = s.box(0.6, 1.8);
      int minX = MathHelper.floor_double(body.minX - 0.3);
      int maxX = MathHelper.floor_double(body.maxX + 0.3);
      int minZ = MathHelper.floor_double(body.minZ - 0.3);
      int maxZ = MathHelper.floor_double(body.maxZ + 0.3);
      int minY = MathHelper.floor_double(body.minY - 1.0);
      int maxY = MathHelper.floor_double(body.maxY + 0.6);

      for (int x = minX; x <= maxX; x++) {
         for (int z = minZ; z <= maxZ; z++) {
            for (int y = minY; y <= maxY; y++) {
               BlockPos pos = new BlockPos(x, y, z);
               if (!world.isBlockLoaded(pos)) {
                  // 区块没加载：当成复杂环境，所有检测跳过
                  s.liquid = true;
                  s.climb = true;
                  continue;
               }

               Block block = world.getBlockState(pos).getBlock();
               if (block.getMaterial() == Material.air) {
                  continue;
               }

               boolean feetLevel = y >= MathHelper.floor_double(body.minY) && y <= MathHelper.floor_double(body.maxY);
               boolean below = y < MathHelper.floor_double(body.minY + 0.01) && y >= minY;
               if (block.getMaterial().isLiquid()) {
                  s.liquid = true;
               }

               if (block instanceof BlockLadder || block instanceof BlockVine) {
                  s.climb = true;
               }

               if (block instanceof BlockWeb) {
                  s.web = true;
               }

               if (below || feetLevel) {
                  if (block instanceof BlockIce || block instanceof BlockPackedIce) {
                     s.ice = true;
                  }

                  if (block instanceof BlockSlime || block instanceof BlockHay || block instanceof BlockBed) {
                     s.soft = true;
                  }

                  if (block instanceof BlockSoulSand) {
                     s.soulSand = true;
                  }
               }

               // 高版本方块经 Via 映射后可能落在未知/非完整方块上（脚手架、蜂蜜、细雪、气泡柱…），统一当成攀爬/复杂地形
               if (feetLevel && !block.isFullCube() && !block.getMaterial().isLiquid() && block.getMaterial().blocksMovement()) {
                  s.climb |= !(block instanceof net.minecraft.block.BlockSlab) && !(block instanceof net.minecraft.block.BlockStairs);
               }

               if (y > MathHelper.floor_double(body.maxY) && block.getMaterial().blocksMovement()) {
                  s.ceiling = true;
               }
            }
         }
      }
   }

   /** 脚下 depth 范围内是否有碰撞箱（含方块和船等实体）。 */
   public static boolean hasSupport(World world, EntityPlayer player, PlayerData.Sample s, double depth, double expand) {
      AxisAlignedBB feet = new AxisAlignedBB(s.x - 0.3 - expand, s.y - depth, s.z - 0.3 - expand, s.x + 0.3 + expand, s.y + 0.01, s.z + 0.3 + expand);
      int minX = MathHelper.floor_double(feet.minX);
      int maxX = MathHelper.floor_double(feet.maxX);
      int minZ = MathHelper.floor_double(feet.minZ);
      int maxZ = MathHelper.floor_double(feet.maxZ);
      int y = MathHelper.floor_double(feet.minY);
      for (int x = minX; x <= maxX; x++) {
         for (int z = minZ; z <= maxZ; z++) {
            if (!world.isBlockLoaded(new BlockPos(x, y, z))) {
               return true;
            }
         }
      }

      return !world.getCollidingBoundingBoxes(player, feet).isEmpty();
   }
}
