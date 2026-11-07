package wtf.moonlight.accessory.pet;

import java.util.Arrays;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * 一只宠物的运行时：Molang 变量、各控制器的当前状态与过渡、本帧姿态与骨骼矩阵。
 * 每帧 {@link #update} 一次（同一帧重复调用只算一次），{@link #draw} 在 G 系（像素）里画。
 */
public final class PetInstance {
   private static final int CH = 9;
   public final PetDefinition def;
   final Molang.Env env;
   private final int bones;
   /** 本帧最终姿态：每骨骼 rot xyz、pos xyz、scale xyz。 */
   private final float[] pose;
   private final boolean[] poseSet;
   private final float[] world;
   private final float[] local = new float[12];
   private final Controller[] controllers;
   private long lastNanos;
   private double life;
   private long lastTick = Long.MIN_VALUE;
   // 每 tick 的运动量（世界速度，格/秒）与平滑值
   private double velX, velY, velZ;
   private double smX, smY, smZ, smYWorld, smGround, smMoving;
   private double afk;
   private float lastYaw = Float.NaN, lastPitch;
   public boolean hidePlatform;

   private final class Controller {
      final PetDefinition.State[] states;
      int current = -1;
      double elapsed;
      final float[] out;
      final boolean[] set;
      final float[] from;
      final boolean[] fromSet;
      double blend = 1.0;
      double blendTime;
      int blendEasing;

      Controller(PetDefinition.State[] states) {
         this.states = states;
         this.out = new float[PetInstance.this.bones * CH];
         this.set = new boolean[PetInstance.this.bones * 3];
         this.from = new float[PetInstance.this.bones * CH];
         this.fromSet = new boolean[PetInstance.this.bones * 3];
      }
   }

   public PetInstance(PetDefinition def) {
      this.def = def;
      this.env = new Molang.Env(def.scope);
      this.bones = def.geometry.bones.size();
      this.pose = new float[this.bones * CH];
      this.poseSet = new boolean[this.bones * 3];
      this.world = new float[this.bones * 12];
      this.controllers = new Controller[def.controllers.size()];
      for (int i = 0; i < this.controllers.length; i++) {
         this.controllers[i] = new Controller(def.controllers.get(i));
      }
   }

   private void host(int i, double v) {
      this.env.set(this.def.host[i], v);
   }

   private static int h(String name) {
      for (int i = 0; i < PetDefinition.HOST.length; i++) {
         if (PetDefinition.HOST[i].equals(name)) {
            return i;
         }
      }

      throw new IllegalArgumentException(name);
   }

   private static final int LIFE = h("q.life_time"), ANIM = h("q.anim_time"), GUI = h("q.is_in_gui"), PREVIEW = h("q.is_in_preview_model");
   private static final int SWIM = h("q.is_swimming"), ELYTRA = h("q.is_elytra_flying"), WATER = h("q.is_in_water"), FLY = h("q.is_flying");
   private static final int CROUCH = h("q.is_crouching"), SNEAK = h("q.is_sneaking"), RUN = h("q.is_running"), SPRINT = h("q.is_sprinting");
   private static final int MOVING = h("q.is_moving"), RAIN = h("q.is_raining"), GROUND = h("q.is_on_ground"), SURFACE = h("q.distance_from_surface");
   private static final int SURFACE_BLOCKED = h("q.surface_blocked"), LX = h("q.local_x_velocity"), LY = h("q.local_y_velocity"), LZ = h("q.local_z_velocity");
   private static final int SPEED = h("q.ground_speed"), HEAD_X = h("q.head_x_rotation"), HEAD_Y = h("q.head_y_rotation"), BODY_X = h("q.body_x_rotation");
   private static final int BODY_Y = h("q.body_y_rotation"), HEALTH = h("q.health"), MAX_HEALTH = h("q.max_health");
   private static final int SLX = h("c.local_x_velocity_smoothed"), SLY = h("c.local_y_velocity_smoothed"), SLZ = h("c.local_z_velocity_smoothed");
   private static final int SY = h("c.y_velocity_smoothed"), LVS_X = h("c.lvs_x"), LVS_Y = h("c.lvs_y"), LVS_Z = h("c.lvs_z");
   private static final int SGROUND = h("c.ground_speed_smoothed"), SMOVING = h("c.is_moving_smoothed"), SSWIM = h("c.is_swimming_smoothed");
   private static final int BACKWARDS = h("c.is_moving_backwards"), DIST = h("c.distance_moved"), TICK_DELTA = h("c.tick_delta"), AFK = h("c.afk_timer");
   private static final int SPECIAL = h("c.in_special_env"), RANDOM_INT = h("c.tick_random_int"), NETHER = h("c.in_nether"), END = h("c.in_end");
   private static final int OCEAN = h("c.in_ocean"), DESERT = h("c.in_desert"), BIOME = h("c.biome_id"), LIGHT = h("c.light_level");
   private static final int TIMER1 = h("c.timer1"), TIMER2 = h("c.timer2"), TIMER3 = h("c.timer3"), HIDE_PLATFORM = h("option.hide_platform");

   /** 推进到当前时刻。partialTicks 用于插值位置；gui = 在 ClickGUI 预览里画。 */
   public void update(Player p, float partialTicks, boolean gui) {
      long now = System.nanoTime();
      double dt = this.lastNanos == 0L ? 0.0 : (now - this.lastNanos) / 1.0E9;
      if (this.lastNanos != 0L && dt < 0.002) {
         return;
      }

      this.lastNanos = now;
      dt = Math.min(dt, 0.25);
      this.life += dt;
      this.env.dt = dt;
      this.fillHost(p, partialTicks, gui, dt);
      for (Controller c : this.controllers) {
         this.advance(c, dt);
      }

      Arrays.fill(this.poseSet, false);
      for (int b = 0; b < this.bones; b++) {
         identity(this.pose, b);
      }

      for (Controller c : this.controllers) {
         for (int b = 0; b < this.bones; b++) {
            for (int k = 0; k < 3; k++) {
               if (c.set[b * 3 + k]) {
                  System.arraycopy(c.out, b * CH + k * 3, this.pose, b * CH + k * 3, 3);
                  this.poseSet[b * 3 + k] = true;
               }
            }
         }
      }

      this.computeWorld();
   }

   private static void identity(float[] pose, int b) {
      int o = b * CH;
      Arrays.fill(pose, o, o + 6, 0.0F);
      pose[o + 6] = pose[o + 7] = pose[o + 8] = 1.0F;
   }

   private void advance(Controller c, double dt) {
      int pick = -1;
      for (int i = 0; i < c.states.length; i++) {
         // 条件里的 q.anim_time 指当前状态的动画时间
         this.host(ANIM, c.current == i ? this.animTime(c) : 0.0);
         if (Molang.truthy(Molang.run(c.states[i].condition, this.env))) {
            pick = i;
            break;
         }
      }

      if (pick < 0) {
         pick = c.current < 0 ? 0 : c.current;
      }

      if (pick != c.current) {
         PetDefinition.State s = c.states[pick];
         if (c.current >= 0 && s.transitionTicks > 0.0F) {
            System.arraycopy(c.out, 0, c.from, 0, c.out.length);
            System.arraycopy(c.set, 0, c.fromSet, 0, c.set.length);
            c.blend = 0.0;
            c.blendTime = s.transitionTicks / 20.0;
            c.blendEasing = s.easing;
         } else {
            c.blend = 1.0;
         }

         c.current = pick;
         c.elapsed = 0.0;
      } else {
         c.elapsed += dt;
      }

      if (c.blend < 1.0) {
         c.blend = c.blendTime <= 0.0 ? 1.0 : Math.min(1.0, c.blend + dt / c.blendTime);
      }

      Arrays.fill(c.set, false);
      for (int b = 0; b < this.bones; b++) {
         identity(c.out, b);
      }

      PetDefinition.State s = c.states[c.current];
      if (s.anim >= 0 && s.anim < this.def.animations.size()) {
         PetAnimation a = this.def.animations.get(s.anim);
         double t = this.animTime(c);
         this.host(ANIM, t);
         for (int i = 0; i < a.boneIds.length; i++) {
            int b = a.boneIds[i];
            PetAnimation.Channel[] ch = a.channels[i];
            for (int k = 0; k < 3; k++) {
               if (ch[k] != null) {
                  ch[k].sample(this.env, t, c.out, b * CH + k * 3);
                  c.set[b * 3 + k] = true;
               }
            }
         }
      }

      if (c.blend < 1.0) {
         float w = (float)Easing.apply(c.blendEasing, c.blend, Double.NaN);
         for (int b = 0; b < this.bones; b++) {
            for (int k = 0; k < 3; k++) {
               int f = b * 3 + k;
               if (!c.set[f] && !c.fromSet[f]) {
                  continue;
               }

               float rest = k == 2 ? 1.0F : 0.0F;
               for (int i = 0; i < 3; i++) {
                  int o = b * CH + k * 3 + i;
                  float a = c.fromSet[f] ? c.from[o] : rest;
                  float d = c.set[f] ? c.out[o] : rest;
                  c.out[o] = a + (d - a) * w;
               }

               c.set[f] = true;
            }
         }
      }
   }

   private double animTime(Controller c) {
      PetDefinition.State s = c.current < 0 ? null : c.states[c.current];
      if (s == null || s.anim < 0 || s.anim >= this.def.animations.size()) {
         return c.elapsed;
      }

      PetAnimation a = this.def.animations.get(s.anim);
      if (a.length <= 0.0F) {
         return c.elapsed;
      }

      return a.loop ? c.elapsed % a.length : Math.min(c.elapsed, a.length);
   }

   private void computeWorld() {
      PetGeometry geo = this.def.geometry;
      for (int b = 0; b < this.bones; b++) {
         PetGeometry.Bone bone = geo.bones.get(b);
         int o = b * CH;
         Affine.local(this.local, bone.pivot,
            bone.rotation[0] + this.pose[o], bone.rotation[1] + this.pose[o + 1], bone.rotation[2] + this.pose[o + 2],
            this.pose[o + 3], this.pose[o + 4], this.pose[o + 5],
            this.pose[o + 6], this.pose[o + 7], this.pose[o + 8]);
         if (bone.parent >= 0) {
            float[] parent = Arrays.copyOfRange(this.world, bone.parent * 12, bone.parent * 12 + 12);
            Affine.mul(this.local, parent, this.local);
         }

         System.arraycopy(this.local, 0, this.world, b * 12, 12);
      }
   }

   private void fillHost(Player p, float pt, boolean gui, double dt) {
      this.host(LIFE, this.life);
      this.host(GUI, gui ? 1.0 : 0.0);
      this.host(PREVIEW, gui ? 1.0 : 0.0);
      this.host(HIDE_PLATFORM, this.hidePlatform ? 1.0 : 0.0);
      long tick = p.tickCount;
      this.env.tick = tick;
      if (tick != this.lastTick) {
         // 每 tick 取一次位移（格/秒），之后逐帧平滑
         this.velX = (p.getX() - p.xOld) * 20.0;
         this.velY = (p.getY() - p.yOld) * 20.0;
         this.velZ = (p.getZ() - p.zOld) * 20.0;
         this.host(RANDOM_INT, this.env.random.nextInt(Integer.MAX_VALUE));
         this.lastTick = tick;
      }

      if (gui) {
         // 预览里人是站定的（ScenePose 只摆动作不移动）
         this.velX = this.velY = this.velZ = 0.0;
      }

      float yaw = p.yBodyRotO + (p.yBodyRot - p.yBodyRotO) * pt;
      double rad = Math.toRadians(yaw);
      // 实体朝向：前 = (-sin, cos)，右 = (-cos, -sin)
      double fwd = -Math.sin(rad) * this.velX + Math.cos(rad) * this.velZ;
      double right = -Math.cos(rad) * this.velX - Math.sin(rad) * this.velZ;
      double ground = Math.sqrt(this.velX * this.velX + this.velZ * this.velZ);
      double k = 1.0 - Math.exp(-dt * 8.0);
      double k2 = 1.0 - Math.exp(-dt * 3.0);
      this.smX += (right - this.smX) * k;
      this.smY += (this.velY - this.smY) * k;
      this.smZ += (fwd - this.smZ) * k;
      this.smYWorld += (this.velY - this.smYWorld) * k;
      this.smGround += (ground - this.smGround) * k;
      boolean moving = ground > 0.5;
      this.smMoving += ((moving ? 1.0 : 0.0) - this.smMoving) * k2;
      this.host(LX, right);
      this.host(LY, this.velY);
      this.host(LZ, fwd);
      this.host(SPEED, ground);
      this.host(SLX, this.smX);
      this.host(SLY, this.smY);
      this.host(SLZ, this.smZ);
      this.host(SY, this.smYWorld);
      this.host(LVS_X, this.smX);
      this.host(LVS_Y, this.smY);
      this.host(LVS_Z, this.smZ);
      this.host(SGROUND, this.smGround);
      this.host(SMOVING, this.smMoving);
      this.host(SSWIM, 0.0);
      this.host(BACKWARDS, fwd < -0.5 ? 1.0 : 0.0);
      this.host(MOVING, moving ? 1.0 : 0.0);
      this.host(DIST, gui ? this.life * 2.0 : p instanceof AbstractClientPlayer client ? client.avatarState().getInterpolatedWalkDistance(pt) : 0.0);
      this.host(TICK_DELTA, pt);
      boolean sneaking = p.isShiftKeyDown();
      this.host(CROUCH, sneaking ? 1.0 : 0.0);
      this.host(SNEAK, sneaking ? 1.0 : 0.0);
      this.host(RUN, p.isSprinting() ? 1.0 : 0.0);
      this.host(SPRINT, p.isSprinting() ? 1.0 : 0.0);
      boolean flying = p.getAbilities().flying;
      this.host(FLY, flying ? 1.0 : 0.0);
      boolean water = !gui && p.isInWater();
      this.host(WATER, water ? 1.0 : 0.0);
      this.host(SWIM, 0.0);
      this.host(ELYTRA, 0.0);
      this.host(GROUND, p.onGround() ? 1.0 : 0.0);
      this.host(RAIN, !gui && p.level().isRainingAt(p.blockPosition().above()) ? 1.0 : 0.0);
      this.host(SURFACE, water ? this.surfaceDistance(p) : 0.0);
      this.host(SURFACE_BLOCKED, 0.0);
      float headYaw = p.yHeadRotO + (p.yHeadRot - p.yHeadRotO) * pt;
      this.host(HEAD_Y, gui ? 0.0 : Mth.wrapDegrees(headYaw - yaw));
      this.host(HEAD_X, gui ? 0.0 : p.xRotO + (p.getXRot() - p.xRotO) * pt);
      this.host(BODY_X, 0.0);
      this.host(BODY_Y, Mth.wrapDegrees(yaw));
      this.host(HEALTH, p.getHealth());
      this.host(MAX_HEALTH, p.getMaxHealth());
      // 挂机计时：移动或转头就清零
      boolean active = moving || Float.isNaN(this.lastYaw) || Math.abs(p.getYRot() - this.lastYaw) > 0.5F || Math.abs(p.getXRot() - this.lastPitch) > 0.5F;
      this.lastYaw = p.getYRot();
      this.lastPitch = p.getXRot();
      this.afk = gui ? 0.0 : active ? 0.0 : this.afk + dt;
      this.host(AFK, this.afk);
      this.host(SPECIAL, water || flying ? 1.0 : 0.0);
      this.host(NETHER, p.level().dimension() == Level.NETHER ? 1.0 : 0.0);
      this.host(END, p.level().dimension() == Level.END ? 1.0 : 0.0);
      String biome = "";
      int biomeId = 0;
      int light = 15;
      if (!gui) {
         BlockPos pos = p.blockPosition();
         var b = p.level().getBiome(pos);
         biome = b.unwrapKey().map(key -> key.identifier().toString()).orElse("").toLowerCase();
         biomeId = p.level().registryAccess().lookupOrThrow(Registries.BIOME).getId(b.value());
         light = p.level().getMaxLocalRawBrightness(pos);
      }

      this.host(OCEAN, biome.contains("ocean") ? 1.0 : 0.0);
      this.host(DESERT, biome.contains("desert") ? 1.0 : 0.0);
      this.host(BIOME, biomeId);
      this.host(LIGHT, light);
      // c.timerN：脚本赋值后按秒倒数到 0
      for (int t : new int[]{TIMER1, TIMER2, TIMER3}) {
         int slot = this.def.host[t];
         this.env.vars[slot] = Math.max(0.0, this.env.vars[slot] - dt);
      }
   }

   private double surfaceDistance(Player p) {
      BlockPos pos = BlockPos.containing(p.getX(), p.getY() + p.getEyeHeight(), p.getZ());
      for (int i = 0; i < 8; i++) {
         if (!p.level().getFluidState(pos.above(i)).is(FluidTags.WATER)) {
            return i;
         }
      }

      return 8.0;
   }

   /** 上一次 update 后所有可见顶点的最高 y（G 系像素）；没有顶点返回 NaN。 */
   public float topY() {
      float top = Float.NaN;
      PetGeometry geo = this.def.geometry;
      for (int b = 0; b < this.bones; b++) {
         PetGeometry.Bone bone = geo.bones.get(b);
         int m = b * 12;
         float[] w = this.world;
         if (bone.count == 0 || Math.abs(w[m]) + Math.abs(w[m + 1]) + Math.abs(w[m + 2]) < 1.0E-5F
            && Math.abs(w[m + 4]) + Math.abs(w[m + 5]) + Math.abs(w[m + 6]) < 1.0E-5F) {
            continue;
         }

         float[] v = bone.verts;
         for (int i = 0, n = bone.count * 8; i < n; i += 8) {
            float y = w[m + 4] * v[i] + w[m + 5] * v[i + 1] + w[m + 6] * v[i + 2] + w[m + 7];
            if (Float.isNaN(top) || y > top) {
               top = y;
            }
         }
      }

      return top;
   }

   /**
    * 在 G 系（像素）里画所有方块：顶点经骨骼矩阵变换。调用方负责把 G 系放到身体上；reverse 用于镜像侧的四边形反向。
    */
   public void draw(Identifier texture, PoseStack pose, SubmitNodeCollector collector, int light, boolean reverse) {
      collector.submitCustomGeometry(pose, RenderTypes.entityTranslucentCullItemTarget(texture), (p, buffer) -> {
         PetGeometry geo = this.def.geometry;
         for (int b = 0; b < this.bones; b++) {
            PetGeometry.Bone bone = geo.bones.get(b);
            if (bone.count == 0) {
               continue;
            }

            int m = b * 12;
            float[] w = this.world;
            // 缩放为 0 的骨骼（脚本用来隐藏部件）直接跳过
            if (Math.abs(w[m]) + Math.abs(w[m + 1]) + Math.abs(w[m + 2]) < 1.0E-5F
               && Math.abs(w[m + 4]) + Math.abs(w[m + 5]) + Math.abs(w[m + 6]) < 1.0E-5F) {
               continue;
            }

            float[] v = bone.verts;
            for (int quad = 0; quad < bone.count; quad += 4) {
               for (int corner = 0; corner < 4; corner++) {
                  int i = (quad + (reverse ? 3 - corner : corner)) * 8;
                  float x = v[i], y = v[i + 1], z = v[i + 2];
                  float px = w[m] * x + w[m + 1] * y + w[m + 2] * z + w[m + 3];
                  float py = w[m + 4] * x + w[m + 5] * y + w[m + 6] * z + w[m + 7];
                  float pz = w[m + 8] * x + w[m + 9] * y + w[m + 10] * z + w[m + 11];
                  float nx = v[i + 5], ny = v[i + 6], nz = v[i + 7];
                  float tx = w[m] * nx + w[m + 1] * ny + w[m + 2] * nz;
                  float ty = w[m + 4] * nx + w[m + 5] * ny + w[m + 6] * nz;
                  float tz = w[m + 8] * nx + w[m + 9] * ny + w[m + 10] * nz;
                  float len = (float)Math.sqrt(tx * tx + ty * ty + tz * tz);
                  if (len > 1.0E-6F) {
                     tx /= len;
                     ty /= len;
                     tz /= len;
                  }

                  buffer.addVertex(p, px, py, pz).setColor(-1).setUv(v[i + 3], v[i + 4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                     .setNormal(p, tx, ty, tz);
               }
            }
         }
      });
   }
}
