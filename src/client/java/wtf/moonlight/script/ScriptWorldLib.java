package wtf.moonlight.script;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.mozilla.javascript.Scriptable;

/** world.*：实体、方块、射线、Tab 列表、记分板。不在游戏里时列表为空、查询返回 nil。 */
final class ScriptWorldLib {
   private static final Minecraft mc = Minecraft.getInstance();

   private ScriptWorldLib() {
   }

   private static BlockPos pos(Args a, int i) {
      return BlockPos.containing(a.d(i, 0), a.d(i + 1, 0), a.d(i + 2, 0));
   }

   static String blockName(Block b) {
      return Legacy18.blockName(b);
   }

   /** 射线结果 → 表：{type="block"|"entity"|"miss", x, y, z, side, entity, hitX, hitY, hitZ}。 */
   static Scriptable hit(HitResult m) {
      if (m == null) {
         return null;
      }

      Scriptable t = Js.obj();
      Js.set(t, "type", m.getType() == HitResult.Type.BLOCK ? "block" : m.getType() == HitResult.Type.ENTITY ? "entity" : "miss");
      // 1.8：方块命中和未命中（MISS 也带方块坐标和面）都有 x/y/z/side；实体命中没有
      if (m instanceof BlockHitResult bh) {
         Js.set(t, "x", bh.getBlockPos().getX());
         Js.set(t, "y", bh.getBlockPos().getY());
         Js.set(t, "z", bh.getBlockPos().getZ());
         if (mc.level != null) {
            Js.set(t, "block", blockName(mc.level.getBlockState(bh.getBlockPos()).getBlock()));
         }

         Js.set(t, "side", bh.getDirection().getName());
      }

      Vec3 hv = m.getLocation();
      if (hv != null) {
         Js.set(t, "hitX", hv.x);
         Js.set(t, "hitY", hv.y);
         Js.set(t, "hitZ", hv.z);
      }

      if (m instanceof EntityHitResult eh) {
         Js.set(t, "entity", eh.getEntity());
      }

      Js.set(t, "raw", m);
      return t;
   }

   static List<Entity> entities() {
      List<Entity> out = new ArrayList<>();
      if (mc.level != null) {
         for (Entity e : mc.level.entitiesForRendering()) {
            out.add(e);
         }
      }

      return out;
   }

   /** 1.8 World.rayTraceBlocks(from, to, stopOnLiquid)。 */
   static BlockHitResult raycast(Vec3 from, Vec3 to, boolean liquids) {
      return mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, liquids ? ClipContext.Fluid.ANY : ClipContext.Fluid.NONE, CollisionContext.empty()));
   }

   static Scriptable create() {
      Scriptable t = Js.obj();
      Js.def(t, "raw", a -> mc.level);
      Js.def(t, "players", a -> mc.level == null ? Js.arr(List.of()) : Js.arr(new ArrayList<>(mc.level.players())));
      Js.def(t, "entities", a -> mc.level == null ? Js.arr(List.of()) : Js.arr(entities()));
      Js.def(t, "living", a -> {
         List<Entity> out = new ArrayList<>();
         if (mc.level != null) {
            for (Entity e : entities()) {
               if (e instanceof LivingEntity && e != mc.player) {
                  out.add(e);
               }
            }
         }

         return Js.arr(out);
      });
      Js.def(t, "tileEntities", a -> mc.level == null ? Js.arr(List.of()) : Js.arr(wtf.moonlight.util.player.BlockUtil.blockEntities()));
      Js.def(t, "entity", a -> mc.level == null ? null : mc.level.getEntity(a.i(1, -1)));
      // nearest(range=6, filter="player"|"living"|fn) -> 离自己最近的实体（不含自己）
      Js.def(t, "nearest", a -> {
         if (mc.level == null || mc.player == null) {
            return null;
         }

         double range = a.d(1, 6.0);
         Object filter = a.arg(2);
         Entity best = null;
         double bestD = range;
         for (Entity e : entities()) {
            if (e == mc.player || !(e instanceof LivingEntity)) {
               continue;
            }

            if (Js.isStr(filter) && Js.str(filter).equals("player") && !(e instanceof Player)) {
               continue;
            }

            if (Js.isFn(filter) && !Js.truthy(Js.call(filter, Js.scope(), null, new Object[]{e}))) {
               continue;
            }

            double d = mc.player.distanceTo(e);
            if (d <= bestD) {
               bestD = d;
               best = e;
            }
         }

         return best;
      });
      // block(x, y, z) -> {name, block}
      Js.def(t, "block", a -> {
         if (mc.level == null) {
            return null;
         }

         Block b = mc.level.getBlockState(pos(a, 1)).getBlock();
         Scriptable out = Js.obj();
         Js.set(out, "name", blockName(b));
         Js.set(out, "block", b);
         return out;
      });
      Js.def(t, "blockId", a -> mc.level == null ? 0 : Legacy18.blockId(mc.level.getBlockState(pos(a, 1)).getBlock()));
      Js.def(t, "isAir", a -> mc.level == null || mc.level.isEmptyBlock(pos(a, 1)));
      Js.def(t, "blockState", a -> mc.level == null ? null : mc.level.getBlockState(pos(a, 1)));
      // mouseOver()：准星指着的东西
      Js.def(t, "mouseOver", a -> hit(mc.hitResult));
      // raycast(x1, y1, z1, x2, y2, z2, liquids=false)
      Js.def(t, "raycast", a -> mc.level == null ? null : hit(raycast(
         new Vec3(a.d(1, 0), a.d(2, 0), a.d(3, 0)), new Vec3(a.d(4, 0), a.d(5, 0), a.d(6, 0)), a.b(7, false)
      )));
      Js.def(t, "time", a -> mc.level == null ? 0 : (double)mc.level.getOverworldClockTime());
      Js.def(t, "raining", a -> mc.level != null && mc.level.isRaining());
      // tabList() -> {{name, display, ping, gamemode, raw}, ...}
      Js.def(t, "tabList", a -> {
         List<Object> out = new ArrayList<>();
         if (mc.getConnection() == null) {
            return Js.arr(out);
         }

         Collection<PlayerInfo> infos = new ArrayList<>(mc.getConnection().getOnlinePlayers());
         for (PlayerInfo info : infos) {
            Scriptable e = Js.obj();
            Js.set(e, "name", info.getProfile().name());
            Js.set(e, "display", Legacy18.formatted(mc.gui.hud.getTabList().getNameForDisplay(info)));
            Js.set(e, "ping", info.getLatency());
            Js.set(e, "gamemode", info.getGameMode() == null ? "unknown" : info.getGameMode().getName());
            Js.set(e, "raw", info);
            out.add(e);
         }

         return Js.arr(out);
      });
      // sidebar() -> {title, lines}（行从上到下，已带队伍前后缀）
      Js.def(t, "sidebar", a -> {
         if (mc.level == null) {
            return null;
         }

         Scoreboard sb = mc.level.getScoreboard();
         Objective obj = sb.getDisplayObjective(DisplaySlot.SIDEBAR);
         if (obj == null) {
            return null;
         }

         // 和原版侧边栏同样的顺序：分数从大到小，同分按名字
         List<PlayerScoreEntry> scores = new ArrayList<>(sb.listPlayerScores(obj));
         scores.removeIf(PlayerScoreEntry::isHidden);
         scores.sort(java.util.Comparator.comparingInt(PlayerScoreEntry::value).reversed().thenComparing(PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER));
         List<String> lines = new ArrayList<>();
         for (PlayerScoreEntry s : scores) {
            if (lines.size() >= 15) {
               break;
            }

            lines.add(Legacy18.formatted(PlayerTeam.formatNameForTeam(sb.getPlayersTeam(s.owner()), s.ownerName())));
         }

         Scriptable out = Js.obj();
         Js.set(out, "title", Legacy18.formatted(obj.getDisplayName()));
         Js.set(out, "lines", Js.arr(lines));
         return out;
      });
      return t;
   }
}
