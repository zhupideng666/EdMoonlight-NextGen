package wtf.moonlight.module.impl.combat;
import wtf.moonlight.util.render.engine.Draw3D;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.cubk.EventTarget;
import java.awt.Color;
import java.text.DecimalFormat;
import wtf.moonlight.component.PingSpoofComponent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.render.ProgressBarRenderer;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.animations.advanced.ContinualAnimation;

@ModuleInfo(
   name = "BackTrack",
   category = Categor.Combat
)
public class BackTrack extends Module {
   public SliderValue minDist = new SliderValue("Min Distance", 2.5F, 0.0F, 3.0F, 0.1F, this);
   public SliderValue maxDist = new SliderValue("Max Distance", 5.0F, 0.0F, 8.0F, 0.1F, this);
   public SliderValue minMS = new SliderValue("Min MS", 50.0F, 0.0F, 5000.0F, 5.0F, this);
   public SliderValue maxMS = new SliderValue("Max MS", 200.0F, 0.0F, 5000.0F, 5.0F, this);
   public final BoolValue cancelClientP = new BoolValue("Cancel Client Packet", false, this);
   public final BoolValue swingCheck = new BoolValue("Swing Check", false, this);
   public final BoolValue distPulse = new BoolValue("Distance To Pulse", false, this);
   public final SliderValue pulseDist = new SliderValue("Pulse Distance", 1.0F, 0.0F, 3.0F, 0.1F, this, this.distPulse::get);
   private final ListValue activeMode = new ListValue("Active Mode", new String[]{"Hit", "Not Hit", "Always"}, "Always", this);
   private final BoolValue onlyKillaura = new BoolValue("Only Killaura", false, this);
   public final BoolValue releaseOnVelocity = new BoolValue("Release On Velocity", false, this);
   public SliderValue releaseTick = new SliderValue("Release Tick", 2.0F, 1.0F, 9.0F, 1.0F, this, this.releaseOnVelocity::get);
   public final BoolValue noGapple = new BoolValue("No Gapple", false, this);
   public final BoolValue detectingS08Pause = new BoolValue("Detecting S08 Pause", false, this);
   public final SliderValue pauseMS = new SliderValue("Pause MS", 500.0F, 100.0F, 5000.0F, 10.0F, this, this.detectingS08Pause::get);
   private final BoolValue renderBox = new BoolValue("Render Box", true, this);
   private final BoolValue onlyActive = new BoolValue("Render Only Active", false, this, this.renderBox::get);
   private final ColorValue boxColor = new ColorValue("Box Color", new Color(255, 255, 255, 100), this, this.renderBox::get);
   public Player target;
   public Vec3 realPosition = new Vec3(0.0, 0.0, 0.0);
   private final ContinualAnimation animatedX = new ContinualAnimation();
   private final ContinualAnimation animatedY = new ContinualAnimation();
   private final ContinualAnimation animatedZ = new ContinualAnimation();
   private int ping;
   private boolean on;

   /** 本 tick 是否在扣包（ArmorBreakerTrace 记录用）。 */
   public boolean isOn() {
      return this.on;
   }
   private boolean s08Pause;
   private final TimerUtil timer = new TimerUtil();
   private static final DecimalFormat DIST_FORMAT = new DecimalFormat("0.0");
   private final ProgressBarRenderer progressBar = new ProgressBarRenderer(0);
   /** 进度条用的真实位置平滑速度（1/s），约 90ms 追上 90% */
   private static final float BAR_SMOOTH = 25.0F;
   private double barX;
   private double barY;
   private double barZ;
   private boolean barValid;
   private Player barTarget;
   private float barDist;
   private long lastBarFrame;

   @EventTarget
   @Override
   public void onEnable() {
      this.s08Pause = false;
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.setTag(this.ping + " ms");
      if (this.noGapple.get() && this.isEnabled(AutoGapple.class)) {
         this.on = false;
      } else {
         if (this.s08Pause) {
            if (!this.timer.hasTimeElapsed((double)this.pauseMS.getValue().floatValue())) {
               this.on = false;
               return;
            }

            this.s08Pause = false;
         }

         this.target = PlayerUtil.getTarget(9.0);
         if (this.onlyKillaura.get()) {
            if (this.getModule(KillAura.class).target instanceof Player entityPlayer) {
               this.target = entityPlayer;
            } else {
               this.target = null;
            }
         }

         // 没目标时直接停用（原先这里每 tick 抛 NPE，被事件总线反射包装后吞掉，一秒 20 次异常）
         if (this.target == null) {
            this.on = false;
            return;
         }

         double realDistance = this.realPosition.distanceTo(mc.player.position());
         double clientDistance = this.target.distanceTo(mc.player);
         this.on = realDistance >= clientDistance - 0.01F
            && realDistance > this.minDist.getValue().floatValue()
            && realDistance < this.maxDist.getValue().floatValue()
            && this.shouldActive(this.target)
            && (!this.releaseOnVelocity.get() || mc.player.hurtTime < 10.0F - this.releaseTick.getValue());
      }
   }

   @EventTarget
   public void onMotion(MotionEvent event) {
      if (event.isPost()) {
         if (mc.player.isRemoved()) {
            return;
         }

         if (this.target == null) {
            return;
         }

         if (this.swingCheck.get() && !mc.player.swinging) {
            return;
         }

         if (this.on) {
            if (this.shouldActive(this.target)) {
               this.ping = MathUtil.randomizeInt(this.minMS.getValue(), this.maxMS.getValue());
               if (this.distPulse.get()) {
                  PingSpoofComponent.distanceToTargetBlink(this.pulseDist.getValue().floatValue(), this.target);
               }

               PingSpoofComponent.spoof(this.ping, this.cancelClientP.get(), true, true, true, true, false, true, true);
            } else {
               PingSpoofComponent.disable();
               PingSpoofComponent.dispatch();
            }
         } else {
            PingSpoofComponent.disable();
            PingSpoofComponent.dispatch();
         }
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (this.detectingS08Pause.get() && event.getPacket() instanceof ClientboundPlayerPositionPacket) {
         this.s08Pause = true;
         this.timer.reset();
      }

      if (event.getState() == PacketEvent.State.INCOMING) {
         Packet<?> packet = event.getPacket();
         if (this.target == null) {
            return;
         }

         if (this.on) {
            if (packet instanceof ClientboundMoveEntityPacket s14PacketEntity) {
               if (s14PacketEntity.getEntity(mc.level) == this.target) {
                  this.realPosition = this.realPosition.add(s14PacketEntity.getXa() / 4096.0, s14PacketEntity.getYa() / 4096.0, s14PacketEntity.getZa() / 4096.0);
               }
            } else if (packet instanceof ClientboundTeleportEntityPacket s18PacketEntityTeleport && s18PacketEntityTeleport.id() == this.target.getId()) {
               this.realPosition = net.minecraft.world.entity.PositionMoveRotation.calculateAbsolute(
                  net.minecraft.world.entity.PositionMoveRotation.of(this.target), s18PacketEntityTeleport.change(), s18PacketEntityTeleport.relatives()
               ).position();
            }
         } else {
            this.realPosition = this.target.position();
         }
      }
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (this.target != null && this.shouldActive(this.target) && this.renderBox.get()) {
         if (this.onlyActive.get() && !this.on) {
            return;
         }

         Vec3 camera = Draw3D.cameraPos();
         double x = this.realPosition.x - camera.x;
         double y = this.realPosition.y - camera.y;
         double z = this.realPosition.z - camera.z;
         this.animatedX.animate((float)x, 20);
         this.animatedY.animate((float)y, 20);
         this.animatedZ.animate((float)z, 20);
         AABB box = mc.player.getBoundingBox().inflate(0.1, 0.1, 0.1);
         AABB axis = new AABB(
            camera.x + box.minX - mc.player.getX() + this.animatedX.getOutput(),
            camera.y + box.minY - mc.player.getY() + this.animatedY.getOutput(),
            camera.z + box.minZ - mc.player.getZ() + this.animatedZ.getOutput(),
            camera.x + box.maxX - mc.player.getX() + this.animatedX.getOutput(),
            camera.y + box.maxY - mc.player.getY() + this.animatedY.getOutput(),
            camera.z + box.maxZ - mc.player.getZ() + this.animatedZ.getOutput()
         );
         RenderUtil.drawAxisAlignedBB(axis, true, this.boxColor.get().getRGB());
      }
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      Player target = this.target;
      boolean show = mc.player != null && target != null && this.getModule(KillAura.class).target != null;
      long nanos = System.nanoTime();
      float dt = this.lastBarFrame == 0L ? 0.0F : Math.min(0.1F, (nanos - this.lastBarFrame) / 1.0E9F);
      this.lastBarFrame = nanos;
      if (show) {
         // 原先用 thePlayer.getX()（每 tick 才变）和 realPosition（来包才变）直接算距离，进度条每 50ms 跳一级再被控件缓动追上，
         // 看起来一顿一顿的。这里两端都换成逐帧连续的位置：自己按 partialTicks 插值；
         // 没在 backtrack 时真实位置就是目标的渲染位置，backtrack 中 realPosition 只随包更新，做一次指数平滑。
         float pt = event.partialTicks();
         double goalX;
         double goalY;
         double goalZ;
         if (this.on) {
            goalX = this.realPosition.x;
            goalY = this.realPosition.y;
            goalZ = this.realPosition.z;
         } else {
            goalX = target.xOld + (target.getX() - target.xOld) * pt;
            goalY = target.yOld + (target.getY() - target.yOld) * pt;
            goalZ = target.zOld + (target.getZ() - target.zOld) * pt;
         }

         double dx = goalX - this.barX;
         double dy = goalY - this.barY;
         double dz = goalZ - this.barZ;
         // 刚出现、换目标或传送时直接对齐，不从旧位置滑过去
         if (!this.barValid || target != this.barTarget || dx * dx + dy * dy + dz * dz > 16.0) {
            this.barX = goalX;
            this.barY = goalY;
            this.barZ = goalZ;
         } else {
            double k = 1.0 - Math.exp(-BAR_SMOOTH * dt);
            this.barX += dx * k;
            this.barY += dy * k;
            this.barZ += dz * k;
         }

         this.barValid = true;
         this.barTarget = target;
         double px = mc.player.xOld + (mc.player.getX() - mc.player.xOld) * pt;
         double py = mc.player.yOld + (mc.player.getY() - mc.player.yOld) * pt;
         double pz = mc.player.zOld + (mc.player.getZ() - mc.player.zOld) * pt;
         double ex = this.barX - px;
         double ey = this.barY - py;
         double ez = this.barZ - pz;
         this.barDist = (float)Math.sqrt(ex * ex + ey * ey + ez * ez);
      } else {
         this.barValid = false;
         this.barTarget = null;
      }

      float max = this.maxDist.getValue();
      // 收起动画期间沿用最后的距离，数值不会先跳成 0.0m 再消失
      this.progressBar.submit("BackTrack", max <= 0.0F ? 0.0F : this.barDist / max, DIST_FORMAT.format(this.barDist) + "m", show);
   }

   public boolean shouldActive(Player target) {
      return this.activeMode.is("Always") || this.activeMode.is("Hit") && target.hurtTime != 0 || this.activeMode.is("Not Hit") && target.hurtTime == 0;
   }
}
