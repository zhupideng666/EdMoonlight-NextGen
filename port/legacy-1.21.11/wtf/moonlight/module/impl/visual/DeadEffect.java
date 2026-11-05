package wtf.moonlight.module.impl.visual;
import wtf.moonlight.util.render.engine.Draw3D;

import net.minecraft.client.model.Model;
import net.minecraft.client.model.player.PlayerModel;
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
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.visual.xylitol.XylitolKillEffect;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;

@ModuleInfo(
   name = "DeadEffect",
   category = Categor.Visual
)
public class DeadEffect extends Module {
   // Default = 原有死亡残影；其余移植自 Xylitol KillEffect
   public final ListValue mode = new ListValue("Mode", modes(), "Default", this);
   public final ColorValue color = new ColorValue("Color", new Color(0, 128, 255), this, () -> this.mode.is("Default"));
   public final SliderValue speed = new SliderValue("Speed", 20.0F, 20.0F, 100.0F, this, () -> this.mode.is("Default"));
   public final SliderValue maxOffset = new SliderValue("Max Offset", 1.0F, 0.1F, 100.0F, 0.1F, this, () -> this.mode.is("Default"));
   // Xylitol KillEffect 设置
   private final ListValue killSound = new ListValue("Kill Sound", new String[]{"Squid", "Off"}, "Squid", this, this::isXylitol);
   private final BoolValue tipsKills = new BoolValue("Tips Kills", false, this, this::isXylitol);
   private final XylitolKillEffect xylitol = new XylitolKillEffect();
   private final ArrayDeque<DeadEffect.Person> popList = new ArrayDeque<>();
   private final LongArrayFIFOQueue frames = new LongArrayFIFOQueue();
   private int fps;
   private static final long ONE_SECOND = 1000000000L;

   private static String[] modes() {
      String[] out = new String[XylitolKillEffect.MODES.length + 1];
      out[0] = "Default";
      System.arraycopy(XylitolKillEffect.MODES, 0, out, 1, XylitolKillEffect.MODES.length);
      return out;
   }

   private boolean isXylitol() {
      return XylitolKillEffect.is(this.mode.getValue());
   }

   @Override
   public void onEnable() {
      this.xylitol.reset(this.tipsKills.get());
   }

   @Override
   public void onDisable() {
      this.xylitol.reset(this.tipsKills.get());
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.xylitol.reset(this.tipsKills.get());
      this.xylitol.onWorldChange();
   }

   @EventTarget
   public void onAttack(AttackEvent event) {
      if (this.isXylitol() && event.getTargetEntity() != null) {
         this.xylitol.onAttack(event.getTargetEntity());
      }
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
   public void onUpdate(UpdateEvent event) {
      if (this.isXylitol()) {
         this.xylitol.onUpdate(this.mode.getValue(), this.killSound.is("Squid"), this.tipsKills.get());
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
      model.renderToBuffer(pose, WIREFRAME.set(argb, 1.0F), net.minecraft.client.renderer.LightTexture.FULL_BRIGHT, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY);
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
