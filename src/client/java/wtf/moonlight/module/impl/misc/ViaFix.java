package wtf.moonlight.module.impl.misc;

import com.cubk.EventTarget;
import de.florianmichael.vialoadingbase.ViaLoadingBase;
import de.florianmichael.viamcp.fixes.MovementFix;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.network.play.server.S20PacketEntityProperties;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.DebugUtil;

/**
 * Via 物理修复，常开（关不掉）。Debug 打开后，被拉回（S08，同 FlagCheck）时在聊天栏输出脚下方块（完整 / 不完整 + 高度）
 * 和当时的移动状态，聊天会进 latest.log，可以直接对着修。
 */
@ModuleInfo(
   name = "ViaFix",
   category = Categor.Misc
)
public class ViaFix extends Module {
   private final BoolValue debug = new BoolValue("Debug", false, this);
   // 1.9+ attack cooldown indicator under the crosshair
   private final BoolValue attackIndicator = new BoolValue("Attack Indicator", true, this);
   // 1.9+ swords do not block; on: keep the 1.8 sword block (use + slowdown) anyway
   private final BoolValue legacySwordBlock = new BoolValue("1.8 Sword Block", false, this);
   private int worldTick;

   public ViaFix() {
      this.setEnabled(true);
   }

   @Override
   public void setEnabled(boolean enabled) {
      super.setEnabled(true);
   }

   @EventTarget
   public void onTick(TickEvent event) {
      de.florianmichael.viamcp.fixes.CombatFix.indicator = this.attackIndicator.get();
      de.florianmichael.viamcp.fixes.Offhand.legacySwordBlock = this.legacySwordBlock.get();
      de.florianmichael.viamcp.fixes.ModernItems.debug = this.debug.get();
      if (this.debug.get() && mc.thePlayer != null) {
         this.dumpHeld(mc.thePlayer.getHeldItem());
      }

      if (this.worldTick > 0) {
         this.worldTick--;
      }
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.worldTick = 10;
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      EntityPlayerSP p = mc.thePlayer;
      if (this.debug.get() && this.worldTick <= 0 && p != null && event.getPacket() instanceof S08PacketPlayerPosLook s08) {
         DebugUtil.sendMessage("拉回 " + describe(p, s08));
         DebugUtil.sendMessage("属性 " + speed(p));
      }

      // Every speed attribute the server sends for us (after Via), to compare with what it simulates
      if (this.debug.get() && p != null && event.getPacket() instanceof S20PacketEntityProperties s20 && s20.getEntityId() == p.getEntityId()) {
         for (S20PacketEntityProperties.Snapshot snap : s20.func_149441_d()) {
            StringBuilder sb = new StringBuilder("服务端属性 ").append(snap.func_151409_a()).append(String.format(" 基础 %.5f", snap.func_151410_b()));
            for (AttributeModifier m : snap.func_151408_c()) {
               sb.append(String.format(" [%s %s op%d %.5f]", m.getName(), m.getID(), m.getOperation(), m.getAmount()));
            }

            DebugUtil.sendMessage(sb.toString());
         }
      }
   }

   private static String describe(EntityPlayerSP p, S08PacketPlayerPosLook s08) {
      Ground ground = ground(p);
      String under = ground == null ? "脚下: 空" : ground.full ? "脚下: 完整方块 " + ground.name : String.format("脚下: 不完整 %s 高度 %.4f", ground.name, ground.height);
      String keys = (mc.gameSettings.keyBindForward.isKeyDown() ? "W" : "") + (mc.gameSettings.keyBindLeft.isKeyDown() ? "A" : "")
         + (mc.gameSettings.keyBindBack.isKeyDown() ? "S" : "") + (mc.gameSettings.keyBindRight.isKeyDown() ? "D" : "")
         + (mc.gameSettings.keyBindJump.isKeyDown() ? "+跳" : "");
      String edge = p.ticksExisted == MovementFix.edgeTick ? " 边缘停步" : "";
      return String.format(
         "%s | %s | 落地 %s 潜行 %s 疾跑 %s 按键 %s%s | 位置 %.3f %.3f %.3f -> %.3f %.3f %.3f | 速度 %.4f %.4f %.4f",
         ViaLoadingBase.getInstance().getTargetVersion().getName(), under, yes(p.onGround), yes(p.isSneaking()), yes(p.isSprinting()),
         keys.isEmpty() ? "无" : keys, edge, p.posX, p.posY, p.posZ, s08.getX(), s08.getY(), s08.getZ(), p.motionX, p.motionY, p.motionZ
      );
   }

   // Movement speed the client moves with: attribute value, base, modifiers, boots
   private static String speed(EntityPlayerSP p) {
      IAttributeInstance a = p.getEntityAttribute(SharedMonsterAttributes.movementSpeed);
      StringBuilder sb = new StringBuilder(String.format("移速 %.5f 基础 %.5f 实际 %.5f", a.getAttributeValue(), a.getBaseValue(), p.getAIMoveSpeed()));
      for (AttributeModifier m : a.func_111122_c()) {
         sb.append(String.format(" [%s op%d %.5f]", m.getName(), m.getOperation(), m.getAmount()));
      }

      ItemStack boots = p.getCurrentArmor(0);
      sb.append(" | 靴子 ").append(boots == null ? "无" : boots.getDisplayName() + (boots.isItemEnchanted() ? " 附魔 " + boots.getEnchantmentTagList() : ""));
      for (PotionEffect e : p.getActivePotionEffects()) {
         sb.append(" | 效果 ").append(e.getEffectName()).append(' ').append(e.getAmplifier());
      }

      return sb.toString();
   }

   private String lastHeld;

   // Held item as Via left it: look-alike, real item kind, enchantments Via kept (NBT backup), raw NBT; logged on change
   private void dumpHeld(ItemStack stack) {
      String nbt = stack == null ? "空" : String.valueOf(stack.getTagCompound());
      String key = stack == null ? "空" : stack.getItem() + ":" + stack.getMetadata() + nbt;
      if (key.equals(this.lastHeld)) {
         return;
      }

      this.lastHeld = key;
      if (stack == null) {
         return;
      }

      String line = "手持 " + stack.getDisplayName() + " (1.8 " + net.minecraft.item.Item.itemRegistry.getNameForObject(stack.getItem()) + ") 实际 "
         + de.florianmichael.viamcp.fixes.ModernItems.kind(stack) + " 附魔 " + de.florianmichael.viamcp.fixes.ModernEnchants.all(stack);
      DebugUtil.sendMessage(line);
      ViaLoadingBase.LOGGER.info("[ViaFix] " + line + " NBT " + nbt);
   }

   private static String yes(boolean b) {
      return b ? "是" : "否";
   }

   /** Highest collision box under the feet (0.2 below to the feet), null when nothing is there */
   private static Ground ground(EntityPlayerSP p) {
      AxisAlignedBB bb = p.getEntityBoundingBox();
      AxisAlignedBB probe = new AxisAlignedBB(bb.minX, bb.minY - 0.2, bb.minZ, bb.maxX, bb.minY + 0.001, bb.maxZ);
      Ground best = null;
      for (int x = MathHelper.floor_double(probe.minX); x <= MathHelper.floor_double(probe.maxX); x++) {
         for (int z = MathHelper.floor_double(probe.minZ); z <= MathHelper.floor_double(probe.maxZ); z++) {
            for (int y = MathHelper.floor_double(probe.minY) - 1; y <= MathHelper.floor_double(probe.maxY); y++) {
               BlockPos pos = new BlockPos(x, y, z);
               IBlockState state = mc.theWorld.getBlockState(pos);
               Block block = state.getBlock();
               List<AxisAlignedBB> boxes = new ArrayList<>();
               block.addCollisionBoxesToList(mc.theWorld, pos, state, probe, boxes, p);
               for (AxisAlignedBB box : boxes) {
                  if (best == null || box.maxY > best.top) {
                     boolean full = boxes.size() == 1 && box.minX == x && box.minZ == z && box.maxX == x + 1 && box.maxZ == z + 1 && box.minY == y && box.maxY == y + 1;
                     best = new Ground(Block.blockRegistry.getNameForObject(block).getResourcePath(), box.maxY - y, box.maxY, full);
                  }
               }
            }
         }
      }

      return best;
   }

   private record Ground(String name, double height, double top, boolean full) {
   }
}
