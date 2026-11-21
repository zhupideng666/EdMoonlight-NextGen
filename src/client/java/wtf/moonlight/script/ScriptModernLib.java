package wtf.moonlight.script;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.mozilla.javascript.Scriptable;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.packet.PacketUtils;

/**
 * entity.* 和 packets.*：1.9+ / 26.2 才有的东西 —— 副手、物品冷却、攻击冷却、盾牌、鞘翅、姿势、属性、骑乘，
 * 以及按 26.2 协议构造的常用包（发出去由 ViaFabricPlus 翻译给老服务器）。
 */
final class ScriptModernLib {
   private static final Minecraft mc = Minecraft.getInstance();

   private ScriptModernLib() {
   }

   private static Entity ent(Args a, int i) {
      if (a.nil(i)) {
         if (mc.player == null) {
            throw Js.error("not in game");
         }

         return mc.player;
      }

      return a.java(i, Entity.class, "entity");
   }

   private static LivingEntity living(Args a, int i) {
      Entity e = ent(a, i);
      if (!(e instanceof LivingEntity le)) {
         throw Js.error("living entity expected, got " + e.getClass().getSimpleName());
      }

      return le;
   }

   private static LocalPlayer self() {
      if (mc.player == null) {
         throw Js.error("not in game");
      }

      return mc.player;
   }

   static String typeId(Entity e) {
      Identifier id = EntityType.getKey(e.getType());
      return id == null ? "unknown" : id.getPath();
   }

   private static Scriptable effects(LivingEntity e) {
      List<Object> out = new ArrayList<>();
      for (MobEffectInstance x : e.getActiveEffects()) {
         Scriptable t = Js.obj();
         Identifier id = BuiltInRegistries.MOB_EFFECT.getKey(x.getEffect().value());
         Js.set(t, "id", id == null ? "" : id.getPath());
         Js.set(t, "legacyId", Legacy18.potionId(x.getEffect()));
         Js.set(t, "name", x.getEffect().value().getDisplayName().getString());
         Js.set(t, "level", x.getAmplifier() + 1);
         Js.set(t, "duration", x.getDuration());
         Js.set(t, "ambient", x.isAmbient());
         Js.set(t, "good", x.getEffect().value().isBeneficial());
         out.add(t);
      }

      return Js.arr(out);
   }

   private static EquipmentSlot slot(String name) {
      return switch (name.toLowerCase()) {
         case "head", "helmet" -> EquipmentSlot.HEAD;
         case "chest", "chestplate" -> EquipmentSlot.CHEST;
         case "legs", "leggings" -> EquipmentSlot.LEGS;
         case "feet", "boots" -> EquipmentSlot.FEET;
         case "offhand", "off" -> EquipmentSlot.OFFHAND;
         case "body" -> EquipmentSlot.BODY;
         default -> EquipmentSlot.MAINHAND;
      };
   }

   private static Object stack(ItemStack s) {
      return s == null || s.isEmpty() ? null : ScriptInventoryLib.stack(s);
   }

   /** entity.info(e)：常用状态一次拿全（自己时可省略参数）。 */
   static Scriptable info(Entity e) {
      Scriptable t = Js.obj();
      Js.set(t, "id", e.getId());
      Js.set(t, "uuid", e.getStringUUID());
      Js.set(t, "type", typeId(e));
      Js.set(t, "name", e.getName().getString());
      Js.set(t, "display", Legacy18.formatted(e.getDisplayName()));
      Js.set(t, "x", e.getX());
      Js.set(t, "y", e.getY());
      Js.set(t, "z", e.getZ());
      Js.set(t, "yaw", (double)e.getYRot());
      Js.set(t, "pitch", (double)e.getXRot());
      Js.set(t, "onGround", e.onGround());
      Js.set(t, "pose", e.getPose().name().toLowerCase());
      Js.set(t, "sneaking", e.isShiftKeyDown());
      Js.set(t, "crouching", e.isCrouching());
      Js.set(t, "sprinting", e.isSprinting());
      Js.set(t, "swimming", e.isSwimming());
      Js.set(t, "invisible", e.isInvisible());
      Js.set(t, "glowing", e.isCurrentlyGlowing());
      Js.set(t, "onFire", e.isOnFire());
      Js.set(t, "inWater", e.isInWater());
      Js.set(t, "inLava", e.isInLava());
      Js.set(t, "riding", e.isPassenger());
      Js.set(t, "team", e.getTeam() == null ? null : e.getTeam().getName());
      Js.set(t, "raw", e);
      if (e instanceof LivingEntity le) {
         Js.set(t, "health", (double)le.getHealth());
         Js.set(t, "maxHealth", (double)le.getMaxHealth());
         Js.set(t, "absorption", (double)le.getAbsorptionAmount());
         Js.set(t, "armor", le.getArmorValue());
         Js.set(t, "hurtTime", le.hurtTime);
         Js.set(t, "using", le.isUsingItem());
         Js.set(t, "useHand", le.isUsingItem() ? le.getUsedItemHand() == InteractionHand.OFF_HAND ? "off" : "main" : null);
         Js.set(t, "useTicks", le.getTicksUsingItem());
         Js.set(t, "blocking", le.isBlocking());
         Js.set(t, "gliding", le.isFallFlying());
         Js.set(t, "riptide", le.isAutoSpinAttack());
         Js.set(t, "sleeping", le.isSleeping());
         Js.set(t, "mainHand", stack(le.getMainHandItem()));
         Js.set(t, "offHand", stack(le.getOffhandItem()));
      }

      if (e instanceof Player p) {
         Js.set(t, "creative", p.isCreative());
         Js.set(t, "spectator", p.isSpectator());
         Js.set(t, "flying", p.getAbilities().flying);
         Js.set(t, "level", p.experienceLevel);
         Js.set(t, "food", p.getFoodData().getFoodLevel());
      }

      return t;
   }

   static Scriptable entityLib() {
      Scriptable t = Js.obj();
      Js.def(t, "info", a -> info(ent(a, 1)));
      Js.def(t, "type", a -> typeId(ent(a, 1)));
      Js.def(t, "is", a -> typeId(ent(a, 1)).equalsIgnoreCase(a.str(2).replace("minecraft:", "")));
      Js.def(t, "offHand", a -> stack(living(a, 1).getOffhandItem()));
      Js.def(t, "mainHand", a -> stack(living(a, 1).getMainHandItem()));
      // equipment(e, "head"|"chest"|"legs"|"feet"|"mainhand"|"offhand")
      Js.def(t, "equipment", a -> stack(living(a, 1).getItemBySlot(slot(a.s(2, "mainhand")))));
      Js.def(t, "effects", a -> effects(living(a, 1)));
      Js.def(t, "blocking", a -> living(a, 1).isBlocking());
      Js.def(t, "gliding", a -> living(a, 1).isFallFlying());
      Js.def(t, "using", a -> living(a, 1).isUsingItem());
      Js.def(t, "useTicks", a -> living(a, 1).getTicksUsingItem());
      Js.def(t, "pose", a -> ent(a, 1).getPose().name().toLowerCase());
      Js.def(t, "vehicle", a -> ent(a, 1).getVehicle());
      Js.def(t, "passengers", a -> Js.arr(new ArrayList<>(ent(a, 1).getPassengers())));
      Js.def(t, "team", a -> {
         var team = ent(a, 1).getTeam();
         return team == null ? null : team.getName();
      });
      // attribute(e, "attack_speed" | "minecraft:movement_speed" ...) -> 当前值（带装备 / 药水加成）；没有这个属性时 null
      Js.def(t, "attribute", a -> {
         LivingEntity le = living(a, 1);
         String name = a.str(2);
         Identifier id = Identifier.parse(name.contains(":") ? name : "minecraft:" + name);
         var holder = BuiltInRegistries.ATTRIBUTE.get(id);
         if (holder.isEmpty() || le.getAttribute(holder.get()) == null) {
            return null;
         }

         return le.getAttributeValue(holder.get());
      });
      // attackStrength([partialTicks=0.5]) / attackDelay()：自己的攻击冷却（1.9+）
      Js.def(t, "attackStrength", a -> (double)self().getAttackStrengthScale(a.f(1, 0.5F)));
      Js.def(t, "attackDelay", a -> (double)self().getCurrentItemAttackStrengthDelay());
      // itemCooldown([stack = 手上的]) -> 0..1（珍珠、紫颂果、盾牌被斧头打掉后 ...）
      Js.def(t, "itemCooldown", a -> {
         ItemStack s = a.nil(1) ? self().getMainHandItem() : a.java(1, ItemStack.class, "item stack");
         return (double)self().getCooldowns().getCooldownPercent(s, 0.0F);
      });
      Js.def(t, "onCooldown", a -> {
         ItemStack s = a.nil(1) ? self().getMainHandItem() : a.java(1, ItemStack.class, "item stack");
         return self().getCooldowns().isOnCooldown(s);
      });
      return t;
   }

   // ---------------------------------------------------------------- packets

   private static InteractionHand hand(Args a, int i) {
      return a.s(i, "main").toLowerCase().startsWith("off") ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
   }

   private static ServerboundPlayerActionPacket.Action action(String name) {
      for (ServerboundPlayerActionPacket.Action x : ServerboundPlayerActionPacket.Action.values()) {
         if (x.name().equalsIgnoreCase(name) || x.name().replace("_", "").equalsIgnoreCase(name)) {
            return x;
         }
      }

      throw Js.error("unknown player action '" + name + "' (start_destroy_block, abort_destroy_block, stop_destroy_block, drop_all_items, drop_item, release_use_item, swap_item_with_offhand)");
   }

   private static ServerboundPlayerCommandPacket.Action command(String name) {
      for (ServerboundPlayerCommandPacket.Action x : ServerboundPlayerCommandPacket.Action.values()) {
         if (x.name().equalsIgnoreCase(name) || x.name().replace("_", "").equalsIgnoreCase(name)) {
            return x;
         }
      }

      throw Js.error("unknown player command '" + name + "'");
   }

   static Scriptable packetsLib() {
      Scriptable t = Js.obj();
      // 构造（不发送）：返回原版包对象，传给 client.sendPacket / sendPacketNoEvent
      Js.def(t, "swing", a -> new ServerboundSwingPacket(hand(a, 1)));
      Js.def(t, "useItem", a -> PacketUtils.useItemPacket(hand(a, 1)));
      // useItemOn(x, y, z, face 0..5, [hitX, hitY, hitZ])
      Js.def(t, "useItemOn", a -> PacketUtils.useItemOnPacket(new BlockPos(a.i(1, 0), a.i(2, 0), a.i(3, 0)), a.i(4, 1),
         a.f(5, 0.5F), a.f(6, 0.5F), a.f(7, 0.5F)));
      Js.def(t, "slot", a -> new ServerboundSetCarriedItemPacket(a.i(1, 0)));
      Js.def(t, "attack", a -> new ServerboundAttackPacket(a.java(1, Entity.class, "entity").getId()));
      // action(name, [x, y, z], [face=down])：挖方块 / 丢物品 / 松开使用 / 交换副手
      Js.def(t, "action", a -> new ServerboundPlayerActionPacket(action(a.str(1)),
         a.isNum(2) ? new BlockPos(a.i(2, 0), a.i(3, 0), a.i(4, 0)) : BlockPos.ZERO, Direction.from3DDataValue(a.i(5, 0))));
      Js.def(t, "command", a -> new ServerboundPlayerCommandPacket(self(), command(a.str(1))));
      Js.def(t, "closeContainer", a -> new ServerboundContainerClosePacket(a.isNum(1) ? a.i(1, 0) : self().containerMenu.containerId));
      // 位置 / 朝向：pos(x, y, z, onGround) / rot(yaw, pitch, onGround) / posRot(x, y, z, yaw, pitch, onGround) / ground(onGround)
      Js.def(t, "pos", a -> new ServerboundMovePlayerPacket.Pos(a.d(1, 0), a.d(2, 0), a.d(3, 0), a.b(4, true), self().horizontalCollision));
      Js.def(t, "rot", a -> new ServerboundMovePlayerPacket.Rot(a.f(1, 0), a.f(2, 0), a.b(3, true), self().horizontalCollision));
      Js.def(t, "posRot", a -> new ServerboundMovePlayerPacket.PosRot(a.d(1, 0), a.d(2, 0), a.d(3, 0), a.f(4, 0), a.f(5, 0), a.b(6, true),
         self().horizontalCollision));
      Js.def(t, "ground", a -> new ServerboundMovePlayerPacket.StatusOnly(a.b(1, true), self().horizontalCollision));
      // 直接发送：send(packet) / sendNoEvent(packet)
      Js.defProc(t, "send", a -> PacketUtils.sendPacket(a.java(1, Packet.class, "packet")));
      Js.defProc(t, "sendNoEvent", a -> PacketUtils.sendPacketNoEvent(a.java(1, Packet.class, "packet")));
      // 包名：name(p) -> "ServerboundSwingPacket"；serverbound(p)
      Js.def(t, "name", a -> a.java(1, Packet.class, "packet").getClass().getSimpleName());
      Js.def(t, "serverbound", a -> PacketUtils.isClientPacket(a.java(1, Packet.class, "packet")));
      // 服务器版本（ViaFabricPlus 目标协议）：version() -> "1.8.x" 等；atLeast("1.9")
      Js.def(t, "version", a -> ProtocolUtil.targetVersion().getName());
      Js.def(t, "legacy", a -> ProtocolUtil.isOlderThanOrEqual1_8());
      return t;
   }

   static Class<?> attributeClass() {
      return Attribute.class;
   }
}
