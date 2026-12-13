package wtf.moonlight.module.impl.visual;
import wtf.moonlight.util.render.engine.Draw3D;

import net.minecraft.client.model.Model;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import com.cubk.EventTarget;
import com.mojang.authlib.GameProfile;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import java.awt.Color;
import java.util.ArrayDeque;
import java.util.Iterator;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.visual.classic.ClassicKillEffect;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;

@ModuleInfo(
   name = "DeadEffect",
   category = Categor.Visual
)
public class DeadEffect extends Module {
  // Default = 原有死亡残影；其余Classic KillEffect
   public final ListValue mode = new ListValue("Mode", modes(), "Default", this);
   public final ColorValue color = new ColorValue("Color", new Color(0, 128, 255), this, () -> this.mode.is("Default"));
   public final SliderValue speed = new SliderValue("Speed", 20.0F, 20.0F, 100.0F, this, () -> this.mode.is("Default"));
   public final SliderValue maxOffset = new SliderValue("Max Offset", 1.0F, 0.1F, 100.0F, 0.1F, this, () -> this.mode.is("Default"));
  // Classic KillEffect 设置
   private final ListValue killSound = new ListValue("Kill Sound", new String[]{"Squid", "Off"}, "Squid", this, this::isClassic);
   private final BoolValue tipsKills = new BoolValue("Tips Kills", false, this, this::isClassic);
  // 连杀播报（FPS 击杀提示风格），与 DeadEffect 模式无关，跟着模块整体开关
   private final BoolValue killStreak = new BoolValue("Kill Streak", true, this);
   private final SliderValue streakScale = new SliderValue("Streak Scale", 3.0F, 1.0F, 6.0F, 0.5F, this, () -> this.killStreak.get());
   private final KillStreak streak = new KillStreak();
   private Player streakTarget;
   private final ClassicKillEffect classic = new ClassicKillEffect();
   private final ArrayDeque<DeadEffect.Person> popList = new ArrayDeque<>();
   private final LongArrayFIFOQueue frames = new LongArrayFIFOQueue();
   private int fps;
   private static final long ONE_SECOND = 1000000000L;

   private static String[] modes() {
      String[] out = new String[ClassicKillEffect.MODES.length + 1];
      out[0] = "Default";
      System.arraycopy(ClassicKillEffect.MODES, 0, out, 1, ClassicKillEffect.MODES.length);
      return out;
   }

   private boolean isClassic() {
      return ClassicKillEffect.is(this.mode.getValue());
   }

   @Override
   public void onEnable() {
      this.classic.reset(this.tipsKills.get());
      this.resetStreak();
   }

   @Override
   public void onDisable() {
      this.classic.reset(this.tipsKills.get());
      this.resetStreak();
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.classic.reset(this.tipsKills.get());
      this.resetStreak();
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (event.getState() == PacketEvent.State.INCOMING && event.getPacket() instanceof ClientboundRespawnPacket) {
         mc.execute(() -> {
            this.classic.reset(this.tipsKills.get());
            this.resetStreak();
         });
      }
   }

   @EventTarget
   public void onAttack(AttackEvent event) {
      if (this.isClassic() && event.getTargetEntity() != null) {
         this.classic.onAttack(event.getTargetEntity());
      }

      if (event.getTargetEntity() instanceof Player player) {
         this.streakTarget = player;
      }
   }

  /** KillSay 同一套判定：打过的玩家从世界里消失且离得够近，才算一次击杀。 */
   private void updateStreakTarget() {
      if (this.streakTarget == null) {
         return;
      }

      if (mc.level == null || mc.player == null) {
         this.streakTarget = null;
         return;
      }

      if (this.streakTarget.isRemoved()) {
         if (!mc.player.isRemoved() && !mc.player.isSpectator()
            && Math.hypot(this.streakTarget.getX() - mc.player.getX(), this.streakTarget.getZ() - mc.player.getZ()) < 32.0) {
            this.streak.onKill();
         }

         this.streakTarget = null;
      } else if (mc.level.getEntity(this.streakTarget.getId()) != this.streakTarget) {
         this.streakTarget = null;
      }
   }

   private void resetStreak() {
      this.streakTarget = null;
      this.streak.reset();
   }

  /** 供 -Pgametest=killeffect 直接摆出某连杀的横幅。 */
   public KillStreak streakForTest() {
      return this.streak;
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
  // 没有死亡残影要画时什么都不做
      if (this.popList.isEmpty()) {
         return;
      }

  // 1.8: depth off, texture off, GL_LINE polygon mode → the ghost is a wireframe drawn through walls
      Draw3D.depthTest(false);
      Iterator<DeadEffect.Person> iterator = this.popList.iterator();

      while (iterator.hasNext()) {
         DeadEffect.Person person = iterator.next();
         if (person.alpha <= 0.0) {
            iterator.remove();
         } else {
            person.alpha = person.alpha - 180.0F / this.speed.getValue() * this.getFrametime();
            person.y = person.y + this.maxOffset.getValue() / this.speed.getValue() * this.getFrametime();
            int argb = new Color(
               this.color.getValue().getRed(), this.color.getValue().getGreen(), this.color.getValue().getBlue(), (int)Math.max(0.0, Math.min(255.0, person.alpha))
            ).getRGB();
            renderEntity(person, argb);
         }
      }
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      if (this.killStreak.get() && mc.player != null && !mc.player.isSpectator()) {
         this.streak.render(event, this.streakScale.getValue());
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      this.classic.onUpdate(this.mode.getValue(), this.killSound.is("Squid"), this.tipsKills.get());
      this.updateStreakTarget();
      if (this.isClassic()) {
         return;
      }

      long time = System.nanoTime();
      this.frames.enqueue(time);

      while (!this.frames.isEmpty()) {
         long f = this.frames.firstLong();
         if (time - f <= 1000000000L) {
            break;
         }

         this.frames.dequeueLong();
      }

      this.fps = this.frames.size();

      for (Player playerEntity : mc.level.players()) {
         if (playerEntity.deathTime == 1) {
            this.popList.add(new DeadEffect.Person(playerEntity));
         }
      }
   }

  /** 1.8 renderEntity: the ghost model at the snapshot position, head-yaw rotated, stretched like 1.8 prepareScale. */
   private static void renderEntity(DeadEffect.Person person, int argb) {
      PlayerModel model = person.model;
  // 1.8 showModel：外层只留帽子（renderEntity 里 bipedHeadwear = true、bipedHead = false）
      model.jacket.visible = false;
      model.leftPants.visible = false;
      model.rightPants.visible = false;
      model.leftSleeve.visible = false;
      model.rightSleeve.visible = false;
      model.hat.visible = true;
      model.head.visible = false;
      net.minecraft.client.renderer.entity.state.AvatarRenderState state = new net.minecraft.client.renderer.entity.state.AvatarRenderState();
      state.walkAnimationPos = person.limbSwing;
      state.walkAnimationSpeed = person.limbSwingAmount;
      state.ageInTicks = 0.0F;
      state.yRot = person.yawHead;
      state.xRot = person.pitch;
      state.isCrouching = person.sneaking;
      model.setupAnim(state);
      com.mojang.blaze3d.vertex.PoseStack pose = new com.mojang.blaze3d.vertex.PoseStack();
      pose.translate(person.x, person.y, person.z);
      pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180.0F - person.yawHead));
      pose.scale(-1.0F, -1.0F, 1.0F);
      pose.scale(1.0F + person.width, person.height, 1.0F + person.width);
      pose.translate(0.0F, -1.501F, 0.0F);
      model.renderToBuffer(pose, WIREFRAME.set(argb, 1.0F), net.minecraft.util.LightCoordsUtil.FULL_BRIGHT, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, -1);
   }

   private static final wtf.moonlight.util.render.entity.WireframeConsumer WIREFRAME = new wtf.moonlight.util.render.entity.WireframeConsumer();

   public float getFrametime() {
      return 1.0F / this.fps;
   }

  /** Snapshot of the dying player (1.8 copied it into a fake EntityPlayer). */
   private static final class Person {
      private final PlayerModel model;
      private final double x;
      private double y;
      private final double z;
      private final float yawHead;
      private final float pitch;
      private final float limbSwing;
      private final float limbSwingAmount;
      private final boolean sneaking;
      private final float width;
      private final float height;
      private double alpha;

      Person(Player player) {
         this.model = new PlayerModel(mc.getEntityModels().bakeLayer(net.minecraft.client.model.geom.ModelLayers.PLAYER), false);
         this.x = player.getX();
         this.y = player.getY();
         this.z = player.getZ();
         this.yawHead = player.getYHeadRot();
         this.pitch = player.getXRot();
         this.limbSwing = player.walkAnimation.position();
         this.limbSwingAmount = player.walkAnimation.speed();
         this.sneaking = player.isShiftKeyDown();
         this.width = (float)player.getBoundingBox().getXsize();
         this.height = player.getBbHeight();
         this.alpha = 180.0;
      }
   }
}
