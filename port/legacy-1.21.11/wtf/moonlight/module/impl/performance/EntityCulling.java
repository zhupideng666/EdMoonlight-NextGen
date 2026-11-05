// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.performance;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SkullBlockEntity;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
// EdMoonlight-PORT: 1.8 import net.minecraft.entity.EntityHanging
// EdMoonlight-PORT: 1.8 import net.minecraft.entity.EntityList
// EdMoonlight-PORT: 1.8 import net.minecraft.entity.IProjectile
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.module.values.impl.StringValue;

/**
 * 按类型和距离同步剔除实体 / 方块实体的渲染（只影响画不画，不影响逻辑、碰撞和其他模块读到的实体）。
 *
 * <p>视锥 + 包围盒剔除原版已经做了（Render.shouldRender）。这里在它之前多一道距离判断：
 * RenderManager.shouldRender 和 TileEntityRendererDispatcher.renderTileEntity 调 {@link #cull}。
 * 不做异步遮挡/光线追踪，不会出现「看得见却不画」的隐形问题；白名单里的类型永远不剔除。</p>
 */
@ModuleInfo(
   name = "EntityCulling",
   category = Categor.Performance
)
public class EntityCulling extends Module {
   /** 渲染循环里每个实体调一次，避免每次查 ModuleManager。 */
   private static EntityCulling instance;

   private final SliderValue items = new SliderValue("Items", 32.0F, 0.0F, 128.0F, 4.0F, this);
   private final SliderValue xpOrbs = new SliderValue("XP Orbs", 24.0F, 0.0F, 128.0F, 4.0F, this);
   private final SliderValue armorStands = new SliderValue("Armor Stands", 48.0F, 0.0F, 128.0F, 4.0F, this);
   private final SliderValue hanging = new SliderValue("Frames/Paintings", 32.0F, 0.0F, 128.0F, 4.0F, this);
   private final SliderValue projectiles = new SliderValue("Projectiles", 64.0F, 0.0F, 128.0F, 4.0F, this);
   private final SliderValue mobs = new SliderValue("Mobs", 64.0F, 0.0F, 128.0F, 4.0F, this);
   private final BoolValue cullPlayers = new BoolValue("Cull Players", false, this);
   private final SliderValue players = new SliderValue("Players", 96.0F, 16.0F, 256.0F, 4.0F, this, this.cullPlayers::get);
   private final SliderValue signs = new SliderValue("Signs", 24.0F, 0.0F, 64.0F, 4.0F, this);
   private final SliderValue chests = new SliderValue("Chests", 48.0F, 0.0F, 64.0F, 4.0F, this);
   private final SliderValue skulls = new SliderValue("Skulls/Banners", 32.0F, 0.0F, 64.0F, 4.0F, this);
   /** 逗号分隔：实体 ID（EntityList 名，如 ArmorStand、Item）或类名（简单名或全名），大小写不敏感。0 距离 = 不剔除。 */
   private final StringValue whitelist = new StringValue("Whitelist", "", this);

   private String parsedFrom;
   private Set<String> parsed = new HashSet<>();
   /** 类 → 是否在白名单（按类缓存，白名单文本变了就清空），渲染循环里不再逐帧拼字符串。 */
   private final Map<Class<?>, Boolean> classCache = new HashMap<>();

   public EntityCulling() {
      instance = this;
   }

   /** RenderManager.shouldRender 调用：true 表示这一帧不画该实体。 */
   public static boolean cull(Entity entity, double camX, double camY, double camZ) {
      EntityCulling m = instance;
      if (m == null || !m.isEnabled() || entity == mc.player || entity == mc.getCameraEntity() || entity.hasPassenger(mc.player)) {
         return false;
      }

      float max = m.distanceFor(entity);
      if (max <= 0.0F || m.whitelisted(entity.getClass(), net.minecraft.world.entity.EntityType.getKey(entity.getType()).getPath())) {
         return false;
      }

      double dx = entity.getX() - camX;
      double dy = entity.getY() - camY;
      double dz = entity.getZ() - camZ;
      return dx * dx + dy * dy + dz * dz > (double)max * max;
   }

   /** TileEntityRendererDispatcher.renderTileEntity 调用：distanceSq 为到观察者的距离平方。 */
   public static boolean cull(BlockEntity tile, double distanceSq) {
      EntityCulling m = instance;
      if (m == null || !m.isEnabled()) {
         return false;
      }

      float max = m.distanceFor(tile);
      if (max <= 0.0F || m.whitelisted(tile.getClass(), null)) {
         return false;
      }

      return distanceSq > (double)max * max;
   }

   private float distanceFor(Entity e) {
      if (e instanceof ItemEntity) {
         return this.items.getValue();
      } else if (e instanceof ExperienceOrb) {
         return this.xpOrbs.getValue();
      } else if (e instanceof ArmorStand) {
         return this.armorStands.getValue();
      } else if (e instanceof net.minecraft.world.entity.decoration.HangingEntity) {
         return this.hanging.getValue();
      } else if (e instanceof net.minecraft.world.entity.projectile.Projectile) {
         return this.projectiles.getValue();
      } else if (e instanceof Player) {
         return this.cullPlayers.get() ? this.players.getValue() : 0.0F;
      } else {
         return e instanceof Mob ? this.mobs.getValue() : 0.0F;
      }
   }

   private float distanceFor(BlockEntity t) {
      if (t instanceof SignBlockEntity) {
         return this.signs.getValue();
      } else if (t instanceof ChestBlockEntity || t instanceof EnderChestBlockEntity) {
         return this.chests.getValue();
      } else {
         return !(t instanceof SkullBlockEntity) && !(t instanceof BannerBlockEntity) ? 0.0F : this.skulls.getValue();
      }
   }

   private boolean whitelisted(Class<?> type, String entityId) {
      String raw = this.whitelist.getText();
      if (raw == null || raw.trim().isEmpty()) {
         return false;
      }

      if (!raw.equals(this.parsedFrom)) {
         Set<String> set = new HashSet<>();
         for (String s : raw.split(",")) {
            String t = s.trim().toLowerCase(Locale.ROOT);
            if (!t.isEmpty()) {
               set.add(t);
            }
         }

         this.parsed = set;
         this.parsedFrom = raw;
         this.classCache.clear();
      }

      Boolean cached = this.classCache.get(type);
      if (cached == null) {
         cached = this.matches(type, entityId);
         this.classCache.put(type, cached);
      }

      return cached;
   }

   private boolean matches(Class<?> type, String entityId) {
      Set<String> set = this.parsed;
      if (entityId != null && set.contains(entityId.toLowerCase(Locale.ROOT))) {
         return true;
      }

      // 父类也算：写 Mob 就放过所有生物（含模组实体）
      for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
         if (set.contains(c.getSimpleName().toLowerCase(Locale.ROOT)) || set.contains(c.getName().toLowerCase(Locale.ROOT))) {
            return true;
         }
      }

      return false;
   }
}
