package wtf.moonlight.module.impl.combat.crystal;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * While the crosshair is on a kept (already broken) crystal, vanilla clicks act on what is behind it: a left click on a
 * crystal behind it, a right click with a crystal on the obsidian / bedrock under it. The crosshair is swapped only for
 * the duration of {@code startAttack} / {@code startUseItem}. 等价实现
 */
public final class PastKeptCrystal {
   private final KeptCrystals keptCrystals;
   private HitResult crosshair;
   private EntityHitResult nextCrystal;
   private BlockHitResult crystalBase;

   public PastKeptCrystal(KeptCrystals keptCrystals) {
      this.keptCrystals = keptCrystals;
   }

   public static boolean isCrystal(ItemStack stack) {
      return stack.is(Items.END_CRYSTAL);
   }

   public static boolean isBase(ClientLevel level, BlockPos pos) {
      return isCrystalBlock(level, pos) && level.isEmptyBlock(pos.above());
   }

   public static boolean isCrystalBlock(ClientLevel level, BlockPos pos) {
      BlockState state = level.getBlockState(pos);
      return state.is(Blocks.OBSIDIAN) || state.is(Blocks.BEDROCK);
   }

   public void attackStarted(Minecraft client) {
      this.crosshair = null;
      this.nextCrystal = null;
      if (this.behindKeptCrystal(client) instanceof EntityHitResult target && target.getEntity() instanceof EndCrystal) {
         this.crosshair = client.hitResult;
         this.nextCrystal = target;
         client.hitResult = target;
      }
   }

   public void attackEnded(Minecraft client) {
      if (this.nextCrystal != null) {
         client.hitResult = this.crosshair;
      }
      this.crosshair = null;
      this.nextCrystal = null;
   }

   public void useStarted(Minecraft client) {
      this.crosshair = null;
      this.crystalBase = null;
      LocalPlayer player = client.player;
      if (player != null && (isCrystal(player.getMainHandItem()) || isCrystal(player.getOffhandItem()))
         && this.behindKeptCrystal(client) instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK
         && isBase(client.level, block.getBlockPos())) {
         this.crosshair = client.hitResult;
         this.crystalBase = block;
      }
   }

   public void handTried(Minecraft client, ItemStack stack) {
      if (this.crystalBase != null) {
         client.hitResult = isCrystal(stack) ? this.crystalBase : this.crosshair;
      }
   }

   public void useEnded(Minecraft client) {
      if (this.crystalBase != null) {
         client.hitResult = this.crosshair;
      }
      this.crosshair = null;
      this.crystalBase = null;
   }

   private HitResult behindKeptCrystal(Minecraft client) {
      LocalPlayer player = client.player;
      ClientLevel level = client.level;
      if (player == null || level == null || player.isSpectator()) {
         return null;
      }
  // the crosshair can only be hiding a kept crystal when one is kept: a second full raycast every click is a cost
  // paid for nothing in the common case
      return client.hitResult instanceof EntityHitResult target && this.keptCrystals.isHidden(target.getEntity())
         ? this.pickPast(client)
         : null;
   }

  /** The crosshair raycast with kept crystals ignored. With nothing kept it is the plain crosshair: no raycast. */
   public HitResult pickPast(Minecraft client) {
      if (this.keptCrystals.nothingHidden()) {
         return client.hitResult;
      }
      Entity camera = client.getCameraEntity();
      LocalPlayer player = client.player;
      if (camera == null || player == null) {
         return null;
      }
      return this.keptCrystals.seePast(() -> player.raycastHitResult(1.0F, camera));
   }
}
