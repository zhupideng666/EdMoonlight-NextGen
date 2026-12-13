package wtf.moonlight.module.impl.visual.classic;

import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.squid.Squid;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import java.util.ArrayList;
import java.util.List;

import wtf.moonlight.module.values.ModeNames;
import wtf.moonlight.Client;
import wtf.moonlight.gui.notification.NotificationManager;
import wtf.moonlight.gui.notification.NotificationType;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.ClientVisualEntities;
import wtf.moonlight.util.render.SoundUtil;
import wtf.moonlight.util.render.animations.advanced.ContinualAnimation;

/**
 * Classic的击杀特效。
 * EventAttack → AttackEvent，EventUpdate → UpdateEvent，EventWorldLoad → WorldEvent。
 * 注意：Flame/Smoke/Water/Love/Blood 原版就是"攻击时"发一次粒子后清掉目标（不是死亡时），保持原样。
 */
public final class ClassicKillEffect implements InstanceAccess {
   public static final String[] MODES = {
      "LightningBolt (Classic)",
      "Flame (Classic)",
      "Smoke (Classic)",
      "Water (Classic)",
      "Love (Classic)",
      "Blood (Classic)",
      "Squid (Classic)",
      "Off (Classic)"
   };
   private static final Identifier KILL_SOUND = wtf.moonlight.Client.id("sound/classic/kill.wav");
  // 原版 MASTER_GAIN 直接设 0.6 dB；SoundUtil 的 volume 是 0..1 映射到 [min,max]（约 -80..6.02 dB），0.6 dB ≈ 0.937
   private static final float KILL_VOLUME = 0.937F;
   private int kills = 0;
   private LivingEntity target;
   private Squid squid;
   private final List<LightningBolt> lightning = new ArrayList<>();
   private String activeEffect;
   private double percent = 0.0;
   private final ContinualAnimation anim = new ContinualAnimation();

   public static boolean is(String mode) {
      return ModeNames.hasTag(mode, ModeNames.TAG_CLASSIC);
   }

   public double easeInOutCirc(double x) {
      return x < 0.5 ? (1.0 - Math.sqrt(1.0 - Math.pow(2.0 * x, 2.0))) / 2.0 : (Math.sqrt(1.0 - Math.pow(-2.0 * x + 2.0, 2.0)) + 1.0) / 2.0;
   }

  // onEnable / onDisable / onWorld：开了 TipsKills 就清零击杀数
   public void reset(boolean tipsKills) {
      this.onWorldChange();
      if (tipsKills) {
         this.kills = 0;
      }
   }

   public void onAttack(Entity entity) {
      if (entity instanceof LivingEntity living && !ClientVisualEntities.isVisual(entity)) {
         this.target = living;
      }
   }

   public void onUpdate(String effect, boolean squidSound, boolean tipsKills) {
      if (this.activeEffect != null && !this.activeEffect.equals(effect)) {
         this.onWorldChange();
      }
      this.activeEffect = effect;
      this.lightning.removeIf(Entity::isRemoved);
      if (!is(effect)) {
         return;
      }
      if (mc.level == null || mc.player == null) {
         return;
      }

      if (effect.equals("Squid (Classic)") && this.squid != null) {
         if (isLoaded(this.squid)) {
            if (this.percent < 1.0) {
               this.percent = this.percent + Math.random() * 0.048;
            }

            if (this.percent >= 1.0) {
               this.percent = 0.0;

               for (int i = 0; i <= 8; i++) {
                  mc.particleEngine.createTrackingEmitter(this.squid, ParticleTypes.FLAME);
               }

               this.removeSquid();
               return;
            }
         } else {
            this.removeSquid();
         }

         if (this.squid != null) {
            double easeInOutCirc = this.easeInOutCirc(1.0 - this.percent);
            this.anim.animate((float)easeInOutCirc, 450);
            this.squid.setPos(this.squid.getX(), this.squid.getY() + this.anim.getOutput() * 0.9, this.squid.getZ());
         }
      }

      if (this.squid != null && effect.equals("Squid (Classic)")) {
  // 1.8 squidPitch / prevSquidPitch / squidYaw / squidRotation
         this.squid.xBodyRot = 0.0F;
         this.squid.xBodyRotO = 0.0F;
         this.squid.zBodyRot = 0.0F;
         this.squid.tentacleMovement = 90.0F;
      }

      if (this.target != null && !isLoaded(this.target)) {
         LivingEntity killed = this.target;
         this.target = null;
         if (!isKill(killed)) {
            return;
         }

         if (tipsKills) {
            this.kills++;
            NotificationManager.post(NotificationType.OKAY, "Kills +1", "Killed " + this.kills + " Players.  ");
         }

         if (squidSound) {
            SoundUtil.playSound(KILL_SOUND, KILL_VOLUME);
         }

         if (effect.equals("LightningBolt (Classic)")) {
            LightningBolt entityLightningBolt = new LightningBolt(net.minecraft.world.entity.EntityTypes.LIGHTNING_BOLT, mc.level);
            entityLightningBolt.setPos(killed.getX(), killed.getY(), killed.getZ());
            this.lightning.add(ClientVisualEntities.add(mc.level, entityLightningBolt));
            mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 1.0F, 1.0F, false);
            mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 1.0F, 1.0F, false);

            for (int i = 0; i <= 8; i++) {
               mc.particleEngine.createTrackingEmitter(killed, ParticleTypes.FLAME);
            }

            mc.level.playLocalSound(mc.player.getX(), mc.player.getY(), mc.player.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 1.0F, 1.0F, false);
         }

         if (effect.equals("Squid (Classic)")) {
            this.removeSquid();
            this.squid = new Squid(net.minecraft.world.entity.EntityTypes.SQUID, mc.level);
            this.squid.setPos(killed.getX(), killed.getY(), killed.getZ());
            ClientVisualEntities.add(mc.level, this.squid);
         }
      }

      if (this.target != null && !this.target.isRemoved()) {
         switch (effect) {
            case "Flame (Classic)":
               mc.particleEngine.createTrackingEmitter(this.target, ParticleTypes.FLAME);
               this.target = null;
               break;
            case "Smoke (Classic)":
               mc.particleEngine.createTrackingEmitter(this.target, ParticleTypes.LARGE_SMOKE);
               this.target = null;
               break;
            case "Water (Classic)":
  // 1.8 EnumParticleTypes.WATER_DROP（"droplet"，雨滴溅射）= 1.21 RAIN
               mc.particleEngine.createTrackingEmitter(this.target, ParticleTypes.RAIN);
               this.target = null;
               break;
            case "Love (Classic)":
               mc.particleEngine.createTrackingEmitter(this.target, ParticleTypes.HEART);
               mc.particleEngine.createTrackingEmitter(this.target, ParticleTypes.RAIN);
               this.target = null;
               break;
            case "Blood (Classic)":
               for (int i = 0; i < 10; i++) {
  // 1.8 spawnEffectParticle(BLOCK_CRACK, ..., stateId(redstone_block))
                  mc.level
                     .addParticle(
                        new BlockParticleOption(ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState()),
                        this.target.getX(),
                        this.target.getY() + this.target.getBbHeight() / 2.0F,
                        this.target.getZ(),
                        this.target.getDeltaMovement().x + nextFloat(-0.5F, 0.5F),
                        this.target.getDeltaMovement().y + nextFloat(-0.5F, 0.5F),
                        this.target.getDeltaMovement().z + nextFloat(-0.5F, 0.5F)
                     );
               }

               this.target = null;
         }
      }
   }

   private static boolean isKill(LivingEntity entity) {
      if (entity.getHealth() <= 0.0F) {
         return true;
      }

  // Some servers remove killed players without syncing zero health. Match KillSay's fallback.
      return entity instanceof Player && entity.isRemoved()
         && !mc.player.isRemoved() && !mc.player.isSpectator()
         && Math.hypot(entity.getX() - mc.player.getX(), entity.getZ() - mc.player.getZ()) < 32.0;
   }

   private void removeSquid() {
      ClientVisualEntities.remove(this.squid);
      this.squid = null;
      this.percent = 0.0;
   }

  // Remove from the entity's own world when disabling, changing modes or leaving a world.
   public void onWorldChange() {
      this.target = null;
      this.removeSquid();
      for (LightningBolt bolt : this.lightning) {
         ClientVisualEntities.remove(bolt);
      }
      this.lightning.clear();
      this.activeEffect = null;
   }

  /** 1.8 theWorld.loadedEntityList.contains(entity) */
   private static boolean isLoaded(Entity entity) {
      return mc.level.getEntity(entity.getId()) == entity;
   }

   public static float nextFloat(float startInclusive, float endInclusive) {
      if (startInclusive == endInclusive || endInclusive - startInclusive <= 0.0F) {
         return startInclusive;
      }

      return (float)(startInclusive + (endInclusive - startInclusive) * Math.random());
   }
}
