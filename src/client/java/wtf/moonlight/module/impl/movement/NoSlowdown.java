package wtf.moonlight.module.impl.movement;
import wtf.moonlight.util.player.InventoryUtil;
import net.minecraft.world.InteractionHand;
import wtf.moonlight.util.packet.PacketUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.SnowballItem;

import com.cubk.EventTarget;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.SlowDownEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.movement.noslow.Grim19NoSlow;
import wtf.moonlight.module.impl.movement.noslow.Grim30NoSlow;
import wtf.moonlight.module.impl.movement.noslow.GrimNoSlow;
import wtf.moonlight.module.submode.ModeHost;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.util.player.MovementUtil;

@ModuleInfo(
   name = "NoSlowdown",
   category = Categor.Movement
)
public class NoSlowdown extends Module {
   public final ListValue mode = new ListValue("Mode", new String[]{"Vanilla", "HYT", "Grim 2.3.65", "NCP Updated", "Blink", "Grim", "Grim 1.9+", "Grim 3.0", "Alt", "NCP (Legacy)", "NCP New (Legacy)", "Edge", "Lemon (Modern)", "LiquidBounce"}, "Vanilla", this);
   public final BoolValue sprint = new BoolValue("Sprint", false, this);
   public final BoolValue swordValue = new BoolValue("Sword", false, this);
   public final BoolValue foodValue = new BoolValue("Food", false, this);
   public final BoolValue potionValue = new BoolValue("Potion", false, this);
   public final BoolValue bowValue = new BoolValue("Bow", false, this);
  // PrimeGrim 子模式（须声明在所有自有设置之后）
   private final ModeHost riseModes = ModeHost.of(this, this.mode);
   {
      this.riseModes.add(new GrimNoSlow("Grim", this));
      this.riseModes.add(new Grim19NoSlow("Grim 1.9+", this));
      this.riseModes.add(new Grim30NoSlow("Grim 3.0", this));
      this.riseModes.add(new wtf.moonlight.module.impl.movement.noslow.AltNoSlow("Alt", this));
  // Edge 3.0.0 ShiftRecode: offhand swap + incoming hold (transactions included) while using
      this.riseModes.add(new wtf.moonlight.module.impl.movement.noslow.EdgeNoSlow("Edge", this));
      this.riseModes.add(new wtf.moonlight.module.impl.movement.noslow.ModernLemonNoSlow("Lemon (Modern)", this));
      this.riseModes.add(new wtf.moonlight.module.impl.movement.noslow.LiquidBounceNoSlow("LiquidBounce", this));
   }
   boolean usingItem;
   boolean shouldSwap = false;
   int usingItemTick = 0;

   @EventTarget
   public void onMotion(MotionEvent event) {
      this.setTag(this.mode.getValue());
      String var2 = this.mode.getValue();
      switch (var2) {
         case "Blink":
            if (event.isPre()) {
               if (mc.player.getUseItem() == null) {
                  return;
               }

               ItemStack held = mc.player.getUseItem();
               if (mc.player.isUsingItem()) {
                  if (InventoryUtil.isFood(held) && this.foodValue.get()
                     || InventoryUtil.isPotion(held) && this.potionValue.get()
                     || held.getItem() instanceof BowItem && this.bowValue.get()) {
                     BlinkComponent.blinking = true;
                  }

                  this.usingItem = true;
               } else if (this.usingItem) {
                  this.usingItem = false;
                  BlinkComponent.blinking = false;
               }
               break;
            }
         case "HYT":
            if (event.isPre()) {
               if (mc.player.isUsingItem()) {
                  this.usingItemTick++;
               } else {
                  this.usingItemTick = 0;
               }

               if (this.mode.is("HYT")) {
                  if (mc.player.isUsingItem() && !isEating() && mc.player.getUseItemRemainingTicks() < 25) {
                     mc.player.stopUsingItem();
                  }

                  if (mc.player.getUseItem() != null
                     && isSwordOrShield(mc.player.getUseItem())
                     && mc.player.isUsingItem()
                     && !this.getModule(KillAura.class).isBlocking) {
                     mc.getConnection()
                        .send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM, BlockPos.ZERO, Direction.DOWN));
                  }

                  if (mc.player.getUseItem() != null
                     && mc.player.getUseItem().getItem() instanceof BowItem
                     && mc.player.isUsingItem()
                     && MovementUtil.isMoving()) {
                     mc.getConnection().send(new ServerboundSetCarriedItemPacket(mc.player.getInventory().getSelectedSlot() % 8 + 1));
                     mc.getConnection().send(new ServerboundCustomPayloadPacket(new net.minecraft.network.protocol.common.custom.DiscardedPayload(net.minecraft.resources.Identifier.withDefaultNamespace("test"))));
                     mc.getConnection().send(new ServerboundSetCarriedItemPacket(mc.player.getInventory().getSelectedSlot()));
                  }
               }
            } else if (mc.player.getUseItem() != null
               && isSwordOrShield(mc.player.getUseItem())
               && mc.player.isUsingItem()
               && !this.getModule(KillAura.class).isBlocking) {
               mc.getConnection()
                  .send(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
               if (!mc.hasSingleplayerServer()) {
  // EdMoonlight: 1.8 客户端经 ViaRewind 补发 1.9 副手 USE_ITEM；1.21 客户端直接发原生包
                  PacketUtils.sendPacketNoEvent(PacketUtils.useItemPacket(InteractionHand.OFF_HAND));
               }
            }
            break;
         case "NCP (Legacy)":
         case "NCP New (Legacy)":
            this.nightXBlock(event);
            break;
         case "NCP Updated":
            if (this.swordValue.get()
               && (mc.player.isUsingItem() && isSwordOrShield(mc.player.getUseItem())
                  || this.getModule(KillAura.class).isBlocking && isSwordOrShield(mc.player.getMainHandItem()))
               && event.isPost()) {
               this.sendPacketNoEvent(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
            }

            if ((
                  this.bowValue.get() && mc.player.getUseItem().getItem() instanceof BowItem
                     || this.foodValue.get() && InventoryUtil.isFood(mc.player.getUseItem())
                     || this.potionValue.get() && InventoryUtil.isPotion(mc.player.getUseItem())
               )
               && mc.player.isUsingItem()
               && event.isPre()
               && this.shouldSwap) {
               this.updateSlot();
               this.sendPacketNoEvent(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
               this.shouldSwap = false;
            }
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      Packet<?> packet = event.getPacket();
      if (mc.player != null) {
         if (this.mode.is("HYT")) {
            ItemStack heldItem = packet instanceof net.minecraft.network.protocol.game.ServerboundUseItemPacket use
               ? mc.player.getItemInHand(use.getHand())
               : mc.player.getUseItem();
            if (InventoryUtil.isFood(heldItem) && this.foodValue.get()) {
  // 1.8 的"使用物品" C08（坐标 -1、朝向 255）在 1.21 是 ServerboundUseItemPacket
               if (packet instanceof net.minecraft.network.protocol.game.ServerboundUseItemPacket
                  && heldItem.getCount() >= 2
                  && heldItem.getDamageValue() == 0) {
                  mc.getConnection()
                     .getConnection()
                     .send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.DROP_ITEM, BlockPos.ZERO, Direction.DOWN));
               }

               if (packet instanceof ServerboundPlayerActionPacket currentPacket
                  && heldItem.getDamageValue() == 0
                  && currentPacket.getAction() == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM) {
                  event.setCancelled(true);
               }

  // 只拦截玩家背包(windowId=0)的同步包；
  // 箱子界面的 S30/S2F 若被吞掉，ChestStealer 永远拿不到箱内物品，
  // 会在 1500ms 空箱超时后直接关箱，造成整箱漏拿。
               if (packet instanceof ClientboundContainerSetContentPacket s30 && s30.containerId() == 0 && mc.player.isUsingItem()) {
                  event.setCancelled(true);
               }

               if (packet instanceof ClientboundContainerSetSlotPacket s2f && s2f.getContainerId() == 0 && mc.player.isUsingItem()) {
                  event.setCancelled(true);
               }
            }
         }

         if (this.mode.is("NCP Updated") && packet instanceof net.minecraft.network.protocol.game.ServerboundUseItemPacket) {
            this.shouldSwap = true;
         }
      }
   }

   @EventTarget
   public void onSlowDown(SlowDownEvent event) {
  // Prime 子模式自己决定哪些 tick 取消减速（如 Grim 3.0 只在特定 on/offGround tick 取消），
  // 父模块的通用逻辑会每 tick 无条件去减速并强制关疾跑，破坏原逻辑，必须跳过
      if (this.riseModes.isAnySelected()) {
         return;
      }

      if (this.mode.is("Grim 2.3.65")) {
  // Grim2365 targets legacy servers, including when connected through Via with a modern client protocol.
  // Send the reset before acceleration and retain slowdown if no suitable reset slot exists.
         if (this.isEnabledUseItem() && this.prepareGrim2365()) {
            event.setForward(1.0F);
            event.setStrafe(1.0F);
            event.setSprinting(this.sprint.get()
               && (mc.player.getFoodData().getFoodLevel() > 6 || mc.player.getAbilities().mayfly));
         }
         return;
      }

      event.setSprinting(this.sprint.get());
      if (this.mode.is("HYT")) {
         if (mc.player.getUseItem() != null && mc.player.getUseItem().getItem() instanceof BowItem && this.usingItemTick > 1 && this.bowValue.get()) {
            event.setForward(1.0F);
            event.setStrafe(1.0F);
         }

         if (mc.player.getUseItem() != null
            && InventoryUtil.isFood(mc.player.getUseItem())
            && mc.player.getUseItem().getDamageValue() == 0
            && this.foodValue.get()
            && mc.player.getUseItem().getCount() >= 2
            && isEating()
            && this.usingItemTick > 1) {
            event.setForward(1.0F);
            event.setStrafe(1.0F);
         }

         if (mc.player.isUsingItem() && isSwordOrShield(mc.player.getUseItem()) && this.swordValue.get()) {
            event.setForward(1.0F);
            event.setStrafe(1.0F);
         }
      } else {
         if (this.foodValue.get() && mc.player.isUsingItem() && InventoryUtil.isFood(mc.player.getUseItem())) {
            event.setForward(1.0F);
            event.setStrafe(1.0F);
         }

         if (this.potionValue.get() && mc.player.isUsingItem() && InventoryUtil.isPotion(mc.player.getUseItem())) {
            event.setForward(1.0F);
            event.setStrafe(1.0F);
         }

         if (this.swordValue.get() && mc.player.isUsingItem() && isSwordOrShield(mc.player.getUseItem())) {
            event.setForward(1.0F);
            event.setStrafe(1.0F);
         }

         if (this.bowValue.get() && mc.player.isUsingItem() && mc.player.getUseItem().getItem() instanceof BowItem) {
            event.setForward(1.0F);
            event.setStrafe(1.0F);
         }
      }
   }

  /**
  * Legacy Client NoSlow 的 NCP / NewNCP：只在格挡时生效。
  * NCP：每 tick PRE 发 C07 松开、POST 发 C08 重新格挡；
  * NewNCP：偶数 tick PRE 发 C07、奇数 tick POST 发 C08，两者都只在地面发。
  */
   private void nightXBlock(MotionEvent event) {
      boolean blocking = mc.player.isUsingItem() && isSwordOrShield(mc.player.getUseItem())
         || this.getModule(KillAura.class).isBlocking && isSwordOrShield(mc.player.getMainHandItem());
      if (!blocking) {
         return;
      }

      boolean release;
      boolean place;
      if (this.mode.is("NCP (Legacy)")) {
         release = true;
         place = true;
      } else {
         if (!mc.player.onGround()) {
            return;
         }

         release = mc.player.tickCount % 2 == 0;
         place = !release;
      }

      if (release && event.isPre()) {
         PacketUtils.sendPacket(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM, BlockPos.ZERO, Direction.DOWN));
      }

      if (place && event.isPost()) {
         PacketUtils.sendPacket(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
      }
   }

   public static boolean isSwordOrShield(ItemStack stack) {
      return InventoryUtil.isSword(stack) || stack != null && stack.is(net.minecraft.world.item.Items.SHIELD);
   }

   private boolean isEnabledUseItem() {
      if (mc.player == null || !mc.player.isUsingItem()) {
         return false;
      }
      ItemStack stack = mc.player.getUseItem();
      return this.foodValue.get() && InventoryUtil.isFood(stack)
         || this.potionValue.get() && InventoryUtil.isPotion(stack)
         || this.swordValue.get() && isSwordOrShield(stack)
         || this.bowValue.get() && stack.getItem() instanceof BowItem;
   }

   private boolean prepareGrim2365() {
      if (mc.level == null || mc.getConnection() == null) {
         return false;
      }
      if (mc.hasSingleplayerServer()) {
         return true;
      }
  // VFP's target is the protocol sent to the entry server, not the backend's native version.
  // A 1.17 offhand USE_ITEM is discarded by server-side Via on a 1.8 backend. Use the main-hand reset
  // for this mode regardless of entry protocol; Grim 1.9+ remains the mode for native modern servers.
      if (mc.player.getUsedItemHand() != InteractionHand.MAIN_HAND) {
  // Via's virtual shield represents the main-hand sword on a 1.8 backend. Grim does not slow
  // modern sword users there; changing slots would remove the virtual shield and interrupt blocking.
         return mc.player.getUseItem().is(net.minecraft.world.item.Items.SHIELD)
            && InventoryUtil.isSword(mc.player.getMainHandItem());
      }
      int selected = mc.player.getInventory().getSelectedSlot();
      for (int slot = 0; slot < 9; slot++) {
         ItemStack stack = mc.player.getInventory().getItem(slot);
         Item item = stack.getItem();
         if (slot != selected && stack.getUseAnimation() == ItemUseAnimation.NONE
            && !InventoryUtil.isFood(stack) && !InventoryUtil.isPotion(stack) && !isSwordOrShield(stack)
            && !(item instanceof EggItem) && !(item instanceof SnowballItem) && !(item instanceof EnderpearlItem)) {
            this.sendPacketNoEvent(new ServerboundSetCarriedItemPacket(slot));
            this.sendPacketNoEvent(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
            this.sendPacketNoEvent(new ServerboundSetCarriedItemPacket(selected));
            return true;
         }
      }
      return false;
   }

  /** 1.8 EntityPlayer.isEating(): using a food item right now. */
   private static boolean isEating() {
      return mc.player.isUsingItem() && InventoryUtil.isFood(mc.player.getUseItem());
   }

   private void updateSlot() {
      SpoofSlotComponent.startSpoofing(this, (mc.player.getInventory().getSelectedSlot() + 1) % 9);
      SpoofSlotComponent.stopSpoofing(this);
   }
}
