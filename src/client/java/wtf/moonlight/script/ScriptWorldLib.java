package wtf.moonlight.script;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.scoreboard.Score;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Vec3;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;

/** world.*：实体、方块、射线、Tab 列表、记分板。不在游戏里时列表为空、查询返回 nil。 */
final class ScriptWorldLib {
   private static final Minecraft mc = Minecraft.getMinecraft();

   private ScriptWorldLib() {
   }

   private static BlockPos pos(Varargs a, int i) {
      return new BlockPos(Math.floor(Lua.d(a, i, 0)), Math.floor(Lua.d(a, i + 1, 0)), Math.floor(Lua.d(a, i + 2, 0)));
   }

   static String blockName(Block b) {
      ResourceLocation r = Block.blockRegistry.getNameForObject(b);
      return r == null ? "unknown" : r.getResourcePath();
   }

   /** 射线结果 → 表：{type="block"|"entity"|"miss", x, y, z, side, entity, hitX, hitY, hitZ}。 */
   static LuaValue hit(MovingObjectPosition m) {
      if (m == null) {
         return LuaValue.NIL;
      }

      LuaTable t = new LuaTable();
      t.set("type", m.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK ? "block" : m.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY ? "entity" : "miss");
      if (m.getBlockPos() != null) {
         t.set("x", m.getBlockPos().getX());
         t.set("y", m.getBlockPos().getY());
         t.set("z", m.getBlockPos().getZ());
         if (mc.theWorld != null) {
            t.set("block", blockName(mc.theWorld.getBlockState(m.getBlockPos()).getBlock()));
         }
      }

      if (m.sideHit != null) {
         t.set("side", m.sideHit.getName());
      }

      if (m.hitVec != null) {
         t.set("hitX", LuaValue.valueOf(m.hitVec.xCoord));
         t.set("hitY", LuaValue.valueOf(m.hitVec.yCoord));
         t.set("hitZ", LuaValue.valueOf(m.hitVec.zCoord));
      }

      if (m.entityHit != null) {
         t.set("entity", Lua.of(m.entityHit));
      }

      t.set("raw", Lua.of(m));
      return t;
   }

   static LuaTable create() {
      LuaTable t = new LuaTable();
      t.set("raw", Lua.fn("raw", a -> Lua.of(mc.theWorld)));
      t.set("players", Lua.fn("players", a -> mc.theWorld == null ? new LuaTable() : Lua.list(new ArrayList<>(mc.theWorld.playerEntities))));
      t.set("entities", Lua.fn("entities", a -> mc.theWorld == null ? new LuaTable() : Lua.list(new ArrayList<>(mc.theWorld.loadedEntityList))));
      t.set("living", Lua.fn("living", a -> {
         List<Entity> out = new ArrayList<>();
         if (mc.theWorld != null) {
            for (Entity e : new ArrayList<>(mc.theWorld.loadedEntityList)) {
               if (e instanceof EntityLivingBase && e != mc.thePlayer) {
                  out.add(e);
               }
            }
         }

         return Lua.list(out);
      }));
      t.set("tileEntities", Lua.fn("tileEntities", a -> mc.theWorld == null ? new LuaTable() : Lua.list(new ArrayList<>(mc.theWorld.loadedTileEntityList))));
      t.set("entity", Lua.fn("entity", a -> mc.theWorld == null ? LuaValue.NIL : Lua.of(mc.theWorld.getEntityByID(Lua.i(a, 1, -1)))));
      // nearest(range=6, filter="player"|"living"|fn) -> 离自己最近的实体（不含自己）
      t.set("nearest", Lua.fn("nearest", a -> {
         if (mc.theWorld == null || mc.thePlayer == null) {
            return LuaValue.NIL;
         }

         double range = Lua.d(a, 1, 6.0);
         LuaValue filter = a.arg(2);
         Entity best = null;
         double bestD = range;
         for (Entity e : new ArrayList<>(mc.theWorld.loadedEntityList)) {
            if (e == mc.thePlayer || !(e instanceof EntityLivingBase)) {
               continue;
            }

            if (filter.isstring() && filter.tojstring().equals("player") && !(e instanceof EntityPlayer)) {
               continue;
            }

            if (filter.isfunction() && !filter.call(Lua.of(e)).toboolean()) {
               continue;
            }

            double d = mc.thePlayer.getDistanceToEntity(e);
            if (d <= bestD) {
               bestD = d;
               best = e;
            }
         }

         return Lua.of(best);
      }));
      // block(x, y, z) -> 方块名（"stone"、"air"...）, 方块对象
      t.set("block", Lua.fn("block", a -> {
         if (mc.theWorld == null) {
            return LuaValue.NIL;
         }

         Block b = mc.theWorld.getBlockState(pos(a, 1)).getBlock();
         return LuaValue.varargsOf(LuaValue.valueOf(blockName(b)), Lua.of(b));
      }));
      t.set("blockId", Lua.fn("blockId", a -> mc.theWorld == null ? LuaValue.valueOf(0) : LuaValue.valueOf(Block.getIdFromBlock(mc.theWorld.getBlockState(pos(a, 1)).getBlock()))));
      t.set("isAir", Lua.fn("isAir", a -> LuaValue.valueOf(mc.theWorld == null || mc.theWorld.isAirBlock(pos(a, 1)))));
      t.set("blockState", Lua.fn("blockState", a -> mc.theWorld == null ? LuaValue.NIL : Lua.of(mc.theWorld.getBlockState(pos(a, 1)))));
      // mouseOver()：准星指着的东西
      t.set("mouseOver", Lua.fn("mouseOver", a -> hit(mc.objectMouseOver)));
      // raycast(x1, y1, z1, x2, y2, z2, liquids=false)
      t.set("raycast", Lua.fn("raycast", a -> mc.theWorld == null ? LuaValue.NIL : hit(mc.theWorld.rayTraceBlocks(
         new Vec3(Lua.d(a, 1, 0), Lua.d(a, 2, 0), Lua.d(a, 3, 0)), new Vec3(Lua.d(a, 4, 0), Lua.d(a, 5, 0), Lua.d(a, 6, 0)), Lua.b(a, 7, false)
      ))));
      t.set("time", Lua.fn("time", a -> mc.theWorld == null ? LuaValue.valueOf(0) : LuaValue.valueOf((double)mc.theWorld.getWorldTime())));
      t.set("raining", Lua.fn("raining", a -> LuaValue.valueOf(mc.theWorld != null && mc.theWorld.isRaining())));
      // tabList() -> {{name, display, ping, gamemode, raw}, ...}
      t.set("tabList", Lua.fn("tabList", a -> {
         LuaTable out = new LuaTable();
         if (mc.getNetHandler() == null) {
            return out;
         }

         Collection<NetworkPlayerInfo> infos = new ArrayList<>(mc.getNetHandler().getPlayerInfoMap());
         int i = 1;
         for (NetworkPlayerInfo info : infos) {
            LuaTable e = new LuaTable();
            e.set("name", info.getGameProfile().getName());
            e.set("display", mc.ingameGUI.getTabList().getPlayerName(info));
            e.set("ping", info.getResponseTime());
            e.set("gamemode", info.getGameType() == null ? "unknown" : info.getGameType().getName());
            e.set("raw", Lua.of(info));
            out.set(i++, e);
         }

         return out;
      }));
      // sidebar() -> 标题, {行（从上到下，已带队伍前后缀）}
      t.set("sidebar", Lua.fn("sidebar", a -> {
         if (mc.theWorld == null) {
            return LuaValue.NIL;
         }

         Scoreboard sb = mc.theWorld.getScoreboard();
         ScoreObjective obj = sb.getObjectiveInDisplaySlot(1);
         if (obj == null) {
            return LuaValue.NIL;
         }

         List<Score> scores = new ArrayList<>(sb.getSortedScores(obj));
         LuaTable lines = new LuaTable();
         int n = 1;
         for (int i = scores.size() - 1; i >= 0 && n <= 15; i--) {
            Score s = scores.get(i);
            if (s.getPlayerName() == null || s.getPlayerName().startsWith("#")) {
               continue;
            }

            lines.set(n++, ScorePlayerTeam.formatPlayerName(sb.getPlayersTeam(s.getPlayerName()), s.getPlayerName()));
         }

         return LuaValue.varargsOf(LuaValue.valueOf(obj.getDisplayName()), lines);
      }));
      return t;
   }
}
