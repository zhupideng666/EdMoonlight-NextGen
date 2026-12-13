// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc;

import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.network.PacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.item.ItemStack;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.gui.notification.NotificationManager;
import wtf.moonlight.gui.notification.NotificationType;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.misc.disabler.GrimInventoryMoveDisabler;
import wtf.moonlight.module.impl.misc.disabler.GrimSpectateDisabler;
import wtf.moonlight.module.submode.ModeHost;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.ServerUtil;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.RotationUtil;

@ModuleInfo(
   name = "Disabler",
   category = Categor.Misc
)
public class Disabler extends Module {
   public final MultiBoolValue options = new MultiBoolValue(
      "Disablers",
      Arrays.asList(
         new BoolValue("Watchdog Motion", false),
         new BoolValue("Watchdog Inventory", false),
         new BoolValue("Matrix Semi", false),
         new BoolValue("Grim", false),
         new BoolValue("Grim Checks (Alt)", false),
         new BoolValue("Verus", false),
         new BoolValue("Miniblox", false),
         new BoolValue("Grim Inventory Move", false),
         new BoolValue("Grim Spectate", false),
         new BoolValue("Sentinel", false),
         new BoolValue("Vulcan Scaffold", false),
         new BoolValue("Vulcan Checks", false),
         new BoolValue("Vulcan Riptide", false),
         new BoolValue("Cancel C0B (Retro)", false),
         new BoolValue("BlocksD (Retro)", false),
         new BoolValue("ACA (Quiet)", false),
         new BoolValue("Grim/ACA (Edge)", false),
         new BoolValue("NCP", false)
      ),
      this
   );
   public final SliderValue tick = new SliderValue("Tick", 3.0F, 1.0F, 10.0F, this, () -> this.options.isEnabled("Watchdog Motion"));
   public final MultiBoolValue grim = new MultiBoolValue(
      "Grim Addons",
      Arrays.asList(
         new BoolValue("Post", false), new BoolValue("Speed Mine", false), new BoolValue("BadPackets F", false), new BoolValue("BadPackets G", false)
      ),
      this,
      () -> this.options.isEnabled("Grim")
   );
   public final MultiBoolValue verus = new MultiBoolValue("Verus Addons", List.of(new BoolValue("Combat", false)), this, () -> this.options.isEnabled("Verus"));
   public final BoolValue singlePlayerCheck = new BoolValue("Singleplayer Check", true, this, () -> this.options.isEnabled("Watchdog Motion"));
  // PrimeGrim 子模式：与 Prime Disabler 一样按勾选项独立启用（可同时启用多个）
   private final ModeHost riseModes = ModeHost.of(this, this.options);
   {
      this.riseModes.add(new GrimInventoryMoveDisabler("Grim Inventory Move", this));
      this.riseModes.add(new GrimSpectateDisabler("Grim Spectate", this));
      this.riseModes.add(new wtf.moonlight.module.impl.misc.disabler.AltGrimDisabler("Grim Checks (Alt)", this));
      this.riseModes.add(new wtf.moonlight.module.impl.misc.disabler.SentinelDisabler("Sentinel", this));
      this.riseModes.add(new wtf.moonlight.module.impl.misc.disabler.VulcanScaffoldDisabler("Vulcan Scaffold", this));
      this.riseModes.add(new wtf.moonlight.module.impl.misc.disabler.PrimeVulcanDisabler("Vulcan Checks", this));
  //  (CCBlueX) DisablerVulcanRiptide
      this.riseModes.add(new wtf.moonlight.module.impl.misc.disabler.VulcanRiptideDisabler("Vulcan Riptide", this));
  // Retro 2.7 Disabler
      this.riseModes.add(new wtf.moonlight.module.impl.misc.disabler.RetroCancelSprintDisabler("Cancel C0B (Retro)", this));
      this.riseModes.add(new wtf.moonlight.module.impl.misc.disabler.RetroBlocksDDisabler("BlocksD (Retro)", this));
      this.riseModes.add(new wtf.moonlight.module.impl.misc.disabler.AcaDisabler("ACA (Quiet)", this));
  // Edge 3.0.0 ShiftRecode Disabler (ACA rotation nudges + Grim BadPackets B/W/P/Y)
      this.riseModes.add(new wtf.moonlight.module.impl.misc.disabler.EdgeDisabler("Grim/ACA (Edge)", this));
  // NoCheatPlus 3.16：OpenRise NCPSneak + NCPTower 的移植（潜行 desync / 挥手顺序 / 放置间隔 / 塔跳）
      this.riseModes.add(new wtf.moonlight.module.impl.misc.disabler.NoCheatPlusDisabler("NCP", this));
   }
   public int testTicks;
   private boolean jump = false;
   private boolean lastResult = false;
   public boolean disabled = false;
   private final CopyOnWriteArrayList<Packet<PacketListener>> storedPackets = new CopyOnWriteArrayList<>();
   private final ConcurrentLinkedDeque<Integer> pingPackets = new ConcurrentLinkedDeque<>();
   private final ArrayList<Packet<?>> packetsQueue = new ArrayList<>();
   private boolean sprinting;
   private boolean sneaking;
   private double lastMotionX = 0.0;
   private double lastMotionY = 0.0;
   private double lastMotionZ = 0.0;
   private boolean pendingFlagApplyPacket = false;
   public boolean transaction;

   @Override
   public void onEnable() {
      this.testTicks = 0;
      this.jump = false;
      this.sprinting = false;
      this.sneaking = false;
   }

   @Override
   public void onDisable() {
      wtf.moonlight.component.GrimPostComponent.setActive(false);
      if (!this.packetsQueue.isEmpty()) {
         for (Packet<?> packet : this.packetsQueue) {
            PacketUtils.sendPacketNoEvent(packet);
         }

         this.packetsQueue.clear();
      }
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.disabled = false;
      this.jump = true;
      this.testTicks = 0;
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      List<BoolValue> enabledBooleanSettings = this.options.getValues().stream().filter(BoolValue::get).toList();
      if (enabledBooleanSettings.size() == 1) {
         this.setTag(enabledBooleanSettings.get(0).getName());
      } else if (enabledBooleanSettings.size() > 1) {
         this.setTag(enabledBooleanSettings.size() + " Enabled");
      } else {
         this.setTag("None");
      }

      if (this.options.isEnabled("Watchdog Motion")) {
         if (mc.hasSingleplayerServer() && this.singlePlayerCheck.get()) {
            return;
         }

         if (!this.checkCompass()) {
            if (mc.player.onGround() && this.jump) {
               this.jump = false;
               this.disabled = true;
               mc.player.jumpFromGround();
            } else if (this.testTicks != -1 && this.disabled && mc.player.ed().offGroundTicks >= this.tick.getValue()) {
               if (mc.player.ed().offGroundTicks % 2 == 0) {
                  RotationUtil.setRotation(new float[]{(float)(mc.player.yRot - 10.0F + (Math.random() - 0.5) * 3.0), mc.player.xRot});
                  event.setX(event.getX() + 0.095 + Math.random() / 100.0);
               }

               MovementUtil.stop();
            }
         }
      }

      if (this.options.isEnabled("Grim") && this.grim.isEnabled("Post") && event.isPre() && !this.getPost()) {
         this.processPackets();
      }
   }

   @EventTarget
   public void onTick(wtf.moonlight.events.misc.TickEvent event) {
  // Edge Grim Post: on while in a world, alive, not riding (no movement packet) and not on a loading/death screen
      boolean post = this.options.isEnabled("Grim") && this.grim.isEnabled("Post")
         && mc.player != null && mc.player.isAlive() && !mc.player.isPassenger()
         && !wtf.moonlight.module.impl.player.nofall.GrimResyncNoFall.isBusy()
         && !(mc.gui.screen() instanceof LevelLoadingScreen) && !(mc.gui.screen() instanceof net.minecraft.client.gui.screens.DeathScreen);
      wtf.moonlight.component.GrimPostComponent.setActive(post);
      wtf.moonlight.component.GrimPostComponent.onTick();
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (mc.player != null) {
         Packet<?> packet = event.getPacket();
         if (this.options.isEnabled("Watchdog Motion")) {
            if (mc.hasSingleplayerServer() && this.singlePlayerCheck.get()) {
               return;
            }

            if (packet instanceof ClientboundPlayerPositionPacket) {
               if (this.testTicks != -1) {
                  this.testTicks++;
               }

               if (this.testTicks >= 20) {
                  this.disabled = false;
                  this.testTicks = -1;
                  NotificationManager.post(NotificationType.OKAY, "Successfully Disabled Watchdog.", "Enjoy lowhopping yay", 3.0F);
               } else {
                  mc.player.setDeltaMovement(0.0, 0.0, 0.0);
               }

               if (this.disabled) {
                  NotificationManager.post(NotificationType.WARNING, "Don't Move! ", "Disabling Motion Checks", 3.0F);
               }
            }
         }

         if (this.options.isEnabled("Watchdog Inventory")) {
            if (!ServerUtil.isHypixelLobby()) {
               return;
            }

            if (packet instanceof ServerboundClientCommandPacket || packet instanceof ServerboundContainerClickPacket) {
               event.setCancelled(true);
               this.packetsQueue.add(packet);
            } else if (packet instanceof ServerboundContainerClosePacket && !this.packetsQueue.isEmpty()) {
               for (Packet<?> i : this.packetsQueue) {
                  PacketUtils.sendPacketNoEvent(i);
               }

               this.packetsQueue.clear();
            }
         }

         if (this.options.isEnabled("Grim")) {
            if (packet instanceof ServerboundPlayerCommandPacket wrapped) {
               if (this.grim.isEnabled("BadPackets F")) {
                  if (wrapped.getAction() == ServerboundPlayerCommandPacket.Action.START_SPRINTING) {
                     if (this.sprinting) {
                        event.setCancelled(true);
                     }

                     this.sprinting = true;
                  }

                  if (wrapped.getAction() == ServerboundPlayerCommandPacket.Action.STOP_SPRINTING) {
                     if (!this.sprinting) {
                        event.setCancelled(true);
                     }

                     this.sprinting = false;
                  }
               }

               if (this.grim.isEnabled("BadPackets G")) {
  // EdMoonlight: 1.21.6+ 没有 START/STOP_SNEAKING，潜行随 ServerboundPlayerInputPacket 只在变化时发送，
  // 不会出现 1.8 那种重复的潜行包，这里只跟踪状态（输入包里还有移动键，不能取消）
               }
            }

            if (this.grim.isEnabled("Speed Mine")
               && packet instanceof ServerboundPlayerActionPacket wrapped
               && wrapped.getAction() == ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK) {
               this.sendPacketNoEvent(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK, wrapped.getPos(), wrapped.getDirection()));
            }
         }

         if (this.options.isEnabled("Matrix Semi")) {
            if (packet instanceof ServerboundMovePlayerPacket.PosRot && this.pendingFlagApplyPacket) {
               this.pendingFlagApplyPacket = false;
               mc.player.setDeltaMovement(this.lastMotionX, mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z);
               mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, this.lastMotionY, mc.player.getDeltaMovement().z);
               mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, mc.player.getDeltaMovement().y, this.lastMotionZ);
            } else if (packet instanceof ClientboundPlayerPositionPacket) {
               this.pendingFlagApplyPacket = true;
               this.lastMotionX = mc.player.getDeltaMovement().x;
               this.lastMotionY = mc.player.getDeltaMovement().y;
               this.lastMotionZ = mc.player.getDeltaMovement().z;
            }
         }

         if (this.options.isEnabled("Miniblox") && packet instanceof ClientboundPlayerPositionPacket s08 && mc.player.tickCount >= 100) {
            event.setCancelled(true);
            PacketUtils.sendPacketNoEvent(
               new ServerboundMovePlayerPacket.PosRot(s08.change().position().x, s08.change().position().y, s08.change().position().z, s08.change().yRot(), s08.change().xRot(), mc.player.onGround(), mc.player.horizontalCollision)
            );
            PacketUtils.sendPacketNoEvent(
               new ServerboundMovePlayerPacket.PosRot(mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.yRot, mc.player.xRot, mc.player.onGround(), mc.player.horizontalCollision)
            );
         }

         if (this.options.isEnabled("Verus") && this.verus.isEnabled("Combat") && packet instanceof ClientboundPingPacket) {
            event.setCancelled(true);
            this.sendPacketNoEvent(new ServerboundPongPacket(this.transaction ? 1 : -1));
            this.transaction = !this.transaction;
         }
      }
   }

   public boolean postDelay(Packet<?> packet) {
      if (mc.player == null && !this.isEnabled(this.getClass())) {
         return false;
      } else {
         return packet instanceof ClientboundSetEntityMotionPacket velocityPacket
            ? velocityPacket.id() == mc.player.getId()
            : packet instanceof ClientboundPingPacket
               || packet instanceof ClientboundSectionBlocksUpdatePacket
               || packet instanceof ClientboundSetEquipmentPacket
               || packet instanceof ClientboundPlayerPositionPacket
               || packet instanceof ClientboundSetHealthPacket
               || packet instanceof ClientboundBlockUpdatePacket
               || packet instanceof ClientboundExplodePacket
               || packet instanceof ClientboundKeepAlivePacket
               || packet instanceof ClientboundAddEntityPacket
               || packet instanceof ClientboundMoveEntityPacket;
      }
   }

   public void processPackets() {
      if (this.options.isEnabled("Grim") && !this.storedPackets.isEmpty()) {
         for (Packet<PacketListener> packet : this.storedPackets) {
            PacketEvent event = new PacketEvent(packet, PacketEvent.State.INCOMING);
            INSTANCE.getEventManager().call(event);
            if (!event.isCancelled()) {
               ((Packet) packet).handle(mc.getConnection());
            }
         }

         this.storedPackets.clear();
      }
   }

   public boolean getPost() {
      boolean result = mc.player != null
         && mc.player.isAlive()
         && mc.player.tickCount >= 10
         && !(mc.gui.screen() instanceof LevelLoadingScreen);
      if (this.lastResult && !result) {
         this.lastResult = false;
         mc.execute(this::processPackets);
      }

      return this.lastResult = result;
   }

   public boolean checkCompass() {
      boolean compass = false;

      for (int i = 0; i < 9; i++) {
         ItemStack stackInSlot = mc.player.getInventory().getItem(i);
         if (stackInSlot != null && stackInSlot.getItem().getDescriptionId().toLowerCase().contains("compass")) {
            compass = true;
         }
      }

      return compass;
   }

   public CopyOnWriteArrayList<Packet<PacketListener>> getStoredPackets() {
      return this.storedPackets;
   }

   public ConcurrentLinkedDeque<Integer> getPingPackets() {
      return this.pingPackets;
   }
}
