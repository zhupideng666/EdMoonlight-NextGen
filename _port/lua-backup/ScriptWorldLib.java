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
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;

/** world.*：实体、方块、射线、Tab 列表、记分板。不在游戏里时列表为空、查询返回 nil。 */
final class ScriptWorldLib {
   private static final Minecraft mc = Minecraft.getInstance();

   private ScriptWorldLib() {
   }

   private static BlockPos pos(Varargs a, int i) {
      return BlockPos.containing(Lua.d(a, i, 0), Lua.d(a, i + 1, 0), Lua.d(a, i + 2, 0));
   }

   static String blockName(Block b) {
      return Legacy18.blockName(b);
   }

   /** 射线结果 → 表：{type="block"|"entity"|"miss", x, y, z, side, entity, hitX, hitY, hitZ}。 */
   static LuaValue hit(HitResult m) {
      if (m == null) {
         return LuaValue.NIL;
      }

      LuaTable t = new LuaTable();
      t.set("type", m.getType() == HitResult.Type.BLOCK ? "block" : m.getType() == HitResult.Type.ENTITY ? "entity" : "miss");
      // 1.8：方块命中和未命中（MISS 也带方块坐标和面）都有 x/y/z/side；实体命中没有
      if (m instanceof BlockHitResult bh) {
         t.set("x", bh.getBlockPos().getX());
         t.set("y", bh.getBlockPos().getY());
         t.set("z", bh.getBlockPos().getZ());
         if (mc.level != null) {
            t.set("block", blockName(mc.level.getBlockState(bh.getBlockPos()).getBlock()));
         }

         t.set("side", bh.getDirection().getName());
      }

      Vec3 hv = m.getLocation();
      if (hv != null) {
         t.set("hitX", LuaValue.valueOf(hv.x));
         t.set("hitY", LuaValue.valueOf(hv.y));
         t.set("hitZ", LuaValue.valueOf(hv.z));
      }

      if (m instanceof EntityHitResult eh) {
         t.set("entity", Lua.of(eh.getEntity()));
      }

      t.set("raw", Lua.of(m));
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

   static LuaTable create() {
      LuaTable t = new LuaTable();
      t.set("raw", Lua.fn("raw", a -> Lua.of(mc.level)));
      t.set("players", Lua.fn("players", a -> mc.level == null ? new LuaTable() : Lua.list(new ArrayList<>(mc.level.players()))));
      t.set("entities", Lua.fn("entities", a -> mc.level == null ? new LuaTable() : Lua.list(entities())));
      t.set("living", Lua.fn("living", a -> {
         List<Entity> out = new ArrayList<>();
         if (mc.level != null) {
            for (Entity e : entities()) {
               if (e instanceof LivingEntity && e != mc.player) {
                  out.add(e);
               }
            }
         }

         return Lua.list(out);
      }));
      t.set("tileEntities", Lua.fn("tileEntities", a -> mc.level == null ? new LuaTable() : Lua.list(wtf.moonlight.util.player.BlockUtil.blockEntities())));
      t.set("entity", Lua.fn("entity", a -> mc.level == null ? LuaValue.NIL : Lua.of(mc.level.getEntity(Lua.i(a, 1, -1)))));
      // nearest(range=6, filter="player"|"living"|fn) -> 离自己最近的实体（不含自己）
      t.set("nearest", Lua.fn("nearest", a -> {
         if (mc.level == null || mc.player == null) {
            return LuaValue.NIL;
         }

         double range = Lua.d(a, 1, 6.0);
         LuaValue filter = a.arg(2);
         Entity best = null;
         double bestD = range;
         for (Entity e : entities()) {
            if (e == mc.player || !(e instanceof LivingEntity)) {
               continue;
            }

            if (filter.isstring() && filter.tojstring().equals("player") && !(e instanceof Player)) {
               continue;
            }

            if (filter.isfunction() && !filter.call(Lua.of(e)).toboolean()) {
               continue;
            }

            double d = mc.player.distanceTo(e);
            if (d <= bestD) {
               bestD = d;
               best = e;
            }
         }

         return Lua.of(best);
      }));
      // block(x, y, z) -> 方块名（"stone"、"air"...）, 方块对象
      t.set("block", Lua.fn("block", a -> {
         if (mc.level == null) {
            return LuaValue.NIL;
         }

         Block b = mc.level.getBlockState(pos(a, 1)).getBlock();
         return LuaValue.varargsOf(LuaValue.valueOf(blockName(b)), Lua.of(b));
      }));
      t.set("blockId", Lua.fn("blockId", a -> mc.level == null ? LuaValue.valueOf(0) : LuaValue.valueOf(Legacy18.blockId(mc.level.getBlockState(pos(a, 1)).getBlock()))));
      t.set("isAir", Lua.fn("isAir", a -> LuaValue.valueOf(mc.level == null || mc.level.isEmptyBlock(pos(a, 1)))));
      t.set("blockState", Lua.fn("blockState", a -> mc.level == null ? LuaValue.NIL : Lua.of(mc.level.getBlockState(pos(a, 1)))));
      // mouseOver()：准星指着的东西
      t.set("mouseOver", Lua.fn("mouseOver", a -> hit(mc.hitResult)));
      // raycast(x1, y1, z1, x2, y2, z2, liquids=false)
      t.set("raycast", Lua.fn("raycast", a -> mc.level == null ? LuaValue.NIL : hit(raycast(
         new Vec3(Lua.d(a, 1, 0), Lua.d(a, 2, 0), Lua.d(a, 3, 0)), new Vec3(Lua.d(a, 4, 0), Lua.d(a, 5, 0), Lua.d(a, 6, 0)), Lua.b(a, 7, false)
      ))));
      t.set("time", Lua.fn("time", a -> mc.level == null ? LuaValue.valueOf(0) : LuaValue.valueOf((double)mc.level.getOverworldClockTime())));
      t.set("raining", Lua.fn("raining", a -> LuaValue.valueOf(mc.level != null && mc.level.isRaining())));
      // tabList() -> {{name, display, ping, gamemode, raw}, ...}
      t.set("tabList", Lua.fn("tabList", a -> {
         LuaTable out = new LuaTable();
         if (mc.getConnection() == null) {
            return out;
         }

         Collection<PlayerInfo> infos = new ArrayList<>(mc.getConnection().getOnlinePlayers());
         int i = 1;
         for (PlayerInfo info : infos) {
            LuaTable e = new LuaTable();
            e.set("name", info.getProfile().name());
            e.set("display", Legacy18.formatted(mc.gui.hud.getTabList().getNameForDisplay(info)));
            e.set("ping", info.getLatency());
            e.set("gamemode", info.getGameMode() == null ? "unknown" : info.getGameMode().getName());
            e.set("raw", Lua.of(info));
            out.set(i++, e);
         }

         return out;
      }));
      // sidebar() -> 标题, {行（从上到下，已带队伍前后缀）}
      t.set("sidebar", Lua.fn("sidebar", a -> {
         if (mc.level == null) {
            return LuaValue.NIL;
         }

         Scoreboard sb = mc.level.getScoreboard();
         Objective obj = sb.getDisplayObjective(DisplaySlot.SIDEBAR);
         if (obj == null) {
            return LuaValue.NIL;
         }

         // 和原版侧边栏同样的顺序：分数从大到小，同分按名字
         List<PlayerScoreEntry> scores = new ArrayList<>(sb.listPlayerScores(obj));
         scores.removeIf(PlayerScoreEntry::isHidden);
         scores.sort(java.util.Comparator.comparingInt(PlayerScoreEntry::value).reversed().thenComparing(PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER));
         LuaTable lines = new LuaTable();
         int n = 1;
         for (PlayerScoreEntry s : scores) {
            if (n > 15) {
               break;
            }

            lines.set(n++, Legacy18.formatted(PlayerTeam.formatNameForTeam(sb.getPlayersTeam(s.owner()), s.ownerName())));
         }

         return LuaValue.varargsOf(LuaValue.valueOf(Legacy18.formatted(obj.getDisplayName())), lines);
      }));
      return t;
   }
}
