package wtf.moonlight.module.impl.player;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.misc.GameTimer;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.util.render.ScaledResolution;

import com.cubk.EventTarget;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.player.nofall.GrimServer19NoFall;
import wtf.moonlight.module.rise.ModeHost;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RotationUtil;

@ModuleInfo(
   name = "NoFall",
   category = Categor.Player
)
public class NoFall extends Module {
   public final ListValue mode = new ListValue("Mode", new String[]{"NoGround", "Blink", "Extra", "Water", "Grim 1.9", "Vulcan 2.7.7", "Vulcan TP 2.8.8", "Clip (Cryptix)"}, "Water", this);
   public final SliderValue minDistance = new SliderValue("Min Distance", 3.0F, 0.0F, 8.0F, 1.0F, this, () -> !this.mode.is("NoGround") && !this.mode.is("Grim 1.9") && !this.mode.getValue().startsWith("Vulcan"));
   // RiseGrim 子模式（须声明在所有自有设置之后）
   private final ModeHost riseModes = ModeHost.of(this, this.mode);
   {
      this.riseModes.add(new GrimServer19NoFall("Grim 1.9", this));
      // LiquidBounce (CCBlueX) Vulcan 模式
      this.riseModes.add(new wtf.moonlight.module.impl.player.nofall.VulcanNoFall("Vulcan 2.7.7", this));
      this.riseModes.add(new wtf.moonlight.module.impl.player.nofall.VulcanTPNoFall("Vulcan TP 2.8.8", this));
   }
   private boolean blinked = false;
   private boolean prevOnGround = false;
   private int slot;
   private int lastslot;
   private double fallDistance = 0.0;
   private boolean timed = false;

   @Override
   public void onEnable() {
      if (PlayerUtil.nullCheck()) {
         this.fallDistance = mc.player.fallDistance;
      }
   }

   private boolean cryptixClip;

   @Override
   public void onDisable() {
      this.cryptixClip = false;
      if (this.blinked) {
         BlinkComponent.dispatch();
         BlinkComponent.blinking = false;
         this.blinked = false;
      }

      GameTimer.setSpeed(1.0F);
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      this.setTag(this.mode.getValue());
      if (PlayerUtil.nullCheck()) {
         if (!event.isPost()) {
            if (mc.player.onGround()) {
               this.fallDistance = 0.0;
            } else {
               this.fallDistance = this.fallDistance + (float)Math.max(mc.player.yOld - event.getY(), 0.0);
               this.fallDistance = this.fallDistance - MovementUtil.predictedMotionY(mc.player.getDeltaMovement().y, 1);
            }

            if (this.isVoid()) {
               if (this.blinked) {
                  BlinkComponent.dispatch();
                  BlinkComponent.blinking = false;
                  this.blinked = false;
               }
            } else {
               // If Blink mode was switched away while a blink was active, resume packet
               // sending immediately; otherwise blinking stays true and all packets keep
               // being cached (endless fake movement / blink symptoms).
               if (this.blinked && !this.mode.is("Blink")) {
                  BlinkComponent.dispatch();
                  BlinkComponent.blinking = false;
                  this.blinked = false;
               }

               String var2 = this.mode.getValue();
               switch (var2) {
                  case "NoGround":
                     event.setOnGround(false);
                     break;
                  case "Clip (Cryptix)":
                     // Cryptix 2.7 NoFall Clip：摔落超过 3.5 格（脚下不是虚空）后，落地那一 tick 往下挪 0.1
                     if (mc.player.fallDistance > 3.5 && !wtf.moonlight.util.player.CryptixMove.overVoid()) {
                        this.cryptixClip = true;
                     } else if (this.cryptixClip && mc.player.onGround()) {
                        mc.player.setPos(mc.player.getX(), mc.player.getY() - 0.1, mc.player.getZ());
                        GameTimer.setSpeed(1.0F);
                        this.cryptixClip = false;
                     }
                     break;
                  case "Extra":
                     if (this.fallDistance >= this.minDistance.getValue().floatValue() && !this.isEnabled(Scaffold.class)) {
                        GameTimer.setSpeed(0.5F);
                        this.timed = true;
                        mc.getConnection().send(new ServerboundMovePlayerPacket.StatusOnly(true, mc.player.horizontalCollision));
                        this.fallDistance = 0.0;
                     } else if (this.timed) {
                        GameTimer.setSpeed(1.0F);
                        this.timed = false;
                     }
                     break;
                  case "Water":
                     if (PlayerUtil.getPredictFallTick(10) != -1 && mc.player.fallDistance >= this.minDistance.getValue()) {
                        this.slot = this.getWaterBucket();
                        if (this.slot != -1) {
                           mc.player.getInventory().setSelectedSlot(this.slot);
                           Vec3 vec3 = PlayerUtil.getPredictFallVec3(10);
                           if (vec3 != null) {
                              BlockPos blockPos = BlockPos.containing(vec3.x, vec3.y - 1.0, vec3.z);
                              RotationUtil.setRotation(new float[]{mc.player.getYRot(), 90.0F}, MovementCorrection.SILENT, 5);
                              if (blockPos.above().getBlock() != Blocks.WATER // 1.8 id 9 (still water) and 8 (flowing water) are both Blocks.WATER
                                 && blockPos.above().getBlock() != Blocks.WATER
                                 && PlayerUtil.getPredictFallTick(1) != -1) {
                                 mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                              }
                           }
                        }
                     }
                     break;
                  case "Blink":
                     if (mc.player.onGround()) {
                        if (this.blinked) {
                           BlinkComponent.dispatch();
                           BlinkComponent.blinking = false;
                           this.blinked = false;
                        }

                        this.prevOnGround = true;
                     } else if (this.prevOnGround) {
                        if (this.shouldBlink()) {
                           if (!BlinkComponent.blinking) {
                              BlinkComponent.blinking = true;
                           }

                           this.blinked = true;
                        }

                        this.prevOnGround = false;
                     } else if (PlayerUtil.isBlockUnder()
                        && BlinkComponent.blinking
                        && this.fallDistance - mc.player.getDeltaMovement().y >= this.minDistance.getValue().floatValue()) {
                        mc.player.connection.send(new ServerboundMovePlayerPacket.StatusOnly(true, mc.player.horizontalCollision));
                        this.fallDistance = 0.0;
                     }
               }
            }
         }
      }
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      ScaledResolution sr = new ScaledResolution(mc);
      if (this.mode.is("Blink") && this.blinked) {
         RenderUtil.drawVanillaShadow(mc.font, 
               "Blinking: " + BlinkComponent.packets.size(),
               sr.getScaledWidth() / 2.0F - mc.font.width("Blinking: " + BlinkComponent.packets.size()) / 2.0F,
               sr.getScaledHeight() / 2.0F + 13.0F,
               -1
            );
      }
   }

   private boolean isVoid() {
      return PlayerUtil.overVoid(mc.player.getX(), mc.player.getY(), mc.player.getZ());
   }

   private boolean shouldBlink() {
      return !mc.player.onGround()
         && !PlayerUtil.isBlockUnder((int)Math.floor(this.minDistance.getValue().floatValue()))
         && PlayerUtil.isBlockUnder()
         && !this.getModule(Scaffold.class).isEnabled();
   }

   private int getWaterBucket() {
      for (int i = 0; i < 9; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (stack != null && stack.getItem() == Items.WATER_BUCKET) {
            return i;
         }
      }

      return -1;
   }

   private int getBucket() {
      for (int i = 0; i < 9; i++) {
         ItemStack stack = mc.player.getInventory().getItem(i);
         if (stack != null && stack.getItem() == Items.BUCKET) {
            return i;
         }
      }

      return -1;
   }
}
