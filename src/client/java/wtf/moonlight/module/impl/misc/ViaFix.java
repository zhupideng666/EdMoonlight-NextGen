package wtf.moonlight.module.impl.misc;

import com.cubk.EventTarget;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.apache.logging.log4j.LogManager;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.ProtocolUtil;

/**
 * Via 物理修复，常开（关不掉）。Debug 打开后，被拉回（S08，同 FlagCheck）时在聊天栏输出脚下方块（完整 / 不完整 + 高度）
 * 和当时的移动状态，聊天会进 latest.log，可以直接对着修。
 *
 * <p>26.2：客户端本身就是现代版本，1.8 用 ViaMCP fixes 补的现代物理 / 物品 / 盾牌在这里是原版自带的；连旧服时的协议和物理
 * 由 ViaFabricPlus 处理。这个模块保留 Debug 诊断和 Attack Indicator 开关（CombatFix.indicator）。</p>
 */
@ModuleInfo(
   name = "ViaFix",
   category = Categor.Misc
)
public class ViaFix extends Module {
   private final BoolValue debug = new BoolValue("Debug", false, this);
   // 1.9+ attack cooldown indicator under the crosshair
   private final BoolValue attackIndicator = new BoolValue("Attack Indicator", true, this);
   private int worldTick;
   private String lastHeld;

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
      if (this.debug.get() && mc.player != null) {
         this.dumpHeld(mc.player.getMainHandItem());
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
      LocalPlayer p = mc.player;
      if (this.debug.get() && this.worldTick <= 0 && p != null && event.getPacket() instanceof ClientboundPlayerPositionPacket s08) {
         DebugUtil.sendMessage("拉回 " + describe(p, s08));
         DebugUtil.sendMessage("属性 " + speed(p));
      }

      // Every attribute the server sends for us (after Via), to compare with what it simulates
      if (this.debug.get() && p != null && event.getPacket() instanceof ClientboundUpdateAttributesPacket s20 && s20.getEntityId() == p.getId()) {
         for (ClientboundUpdateAttributesPacket.AttributeSnapshot snap : s20.getValues()) {
            StringBuilder sb = new StringBuilder("服务端属性 ").append(snap.attribute().getRegisteredName()).append(String.format(" 基础 %.5f", snap.base()));
            for (AttributeModifier m : snap.modifiers()) {
               sb.append(String.format(" [%s op%s %.5f]", m.id(), m.operation().name(), m.amount()));
            }

            DebugUtil.sendMessage(sb.toString());
         }
      }
   }

   private static String describe(LocalPlayer p, ClientboundPlayerPositionPacket s08) {
      Ground ground = ground(p);
      String under = ground == null ? "脚下: 空" : ground.full ? "脚下: 完整方块 " + ground.name : String.format("脚下: 不完整 %s 高度 %.4f", ground.name, ground.height);
      String keys = (mc.options.keyUp.isDown() ? "W" : "") + (mc.options.keyLeft.isDown() ? "A" : "")
         + (mc.options.keyDown.isDown() ? "S" : "") + (mc.options.keyRight.isDown() ? "D" : "")
         + (mc.options.keyJump.isDown() ? "+跳" : "");
      var to = s08.change().position();
      var v = p.getDeltaMovement();
      return String.format(
         "%s | %s | 落地 %s 潜行 %s 疾跑 %s 按键 %s | 位置 %.3f %.3f %.3f -> %.3f %.3f %.3f | 速度 %.4f %.4f %.4f",
         ProtocolUtil.targetVersion().getName(), under, yes(p.onGround()), yes(p.isShiftKeyDown()), yes(p.isSprinting()),
         keys.isEmpty() ? "无" : keys, p.getX(), p.getY(), p.getZ(), to.x, to.y, to.z, v.x, v.y, v.z
      );
   }

   // Movement speed the client moves with: attribute value, base, modifiers, boots
   private static String speed(LocalPlayer p) {
      AttributeInstance a = p.getAttribute(Attributes.MOVEMENT_SPEED);
      StringBuilder sb = new StringBuilder(String.format("移速 %.5f 基础 %.5f 实际 %.5f", a.getValue(), a.getBaseValue(), p.getSpeed()));
      for (AttributeModifier m : a.getModifiers()) {
         sb.append(String.format(" [%s op%s %.5f]", m.id(), m.operation().name(), m.amount()));
      }

      ItemStack boots = p.getItemBySlot(EquipmentSlot.FEET);
      sb.append(" | 靴子 ").append(boots.isEmpty() ? "无" : boots.getHoverName().getString() + (boots.isEnchanted() ? " 附魔 " + boots.getEnchantments() : ""));
      for (MobEffectInstance e : p.getActiveEffects()) {
         sb.append(" | 效果 ").append(e.getEffect().getRegisteredName()).append(' ').append(e.getAmplifier());
      }

      return sb.toString();
   }

   // Held item as the server (through Via) left it: item, components; logged on change
   private void dumpHeld(ItemStack stack) {
      String components = stack.isEmpty() ? "空" : String.valueOf(stack.getComponentsPatch());
      String key = stack.isEmpty() ? "空" : BuiltInRegistries.ITEM.getKey(stack.getItem()) + components;
      if (key.equals(this.lastHeld)) {
         return;
      }

      this.lastHeld = key;
      if (stack.isEmpty()) {
         return;
      }

      String line = "手持 " + stack.getHoverName().getString() + " (" + BuiltInRegistries.ITEM.getKey(stack.getItem()) + ") 附魔 " + stack.getEnchantments();
      DebugUtil.sendMessage(line);
      LogManager.getLogger("ViaFix").info("[ViaFix] " + line + " 组件 " + components);
   }

   private static String yes(boolean b) {
      return b ? "是" : "否";
   }

   /** Highest collision box under the feet (0.2 below to the feet), null when nothing is there */
   private static Ground ground(LocalPlayer p) {
      AABB bb = p.getBoundingBox();
      AABB probe = new AABB(bb.minX, bb.minY - 0.2, bb.minZ, bb.maxX, bb.minY + 0.001, bb.maxZ);
      Ground best = null;
      for (int x = Mth.floor(probe.minX); x <= Mth.floor(probe.maxX); x++) {
         for (int z = Mth.floor(probe.minZ); z <= Mth.floor(probe.maxZ); z++) {
            for (int y = Mth.floor(probe.minY) - 1; y <= Mth.floor(probe.maxY); y++) {
               BlockPos pos = new BlockPos(x, y, z);
               BlockState state = mc.level.getBlockState(pos);
               VoxelShape shape = state.getCollisionShape(mc.level, pos, CollisionContext.of(p));
               var boxes = shape.toAabbs();
               for (AABB local : boxes) {
                  AABB box = local.move(pos);
                  if (!box.intersects(probe)) {
                     continue;
                  }
                  if (best == null || box.maxY > best.top) {
                     boolean full = boxes.size() == 1 && box.minX == x && box.minZ == z && box.maxX == x + 1 && box.maxZ == z + 1 && box.minY == y && box.maxY == y + 1;
                     best = new Ground(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath(), box.maxY - y, box.maxY, full);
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
