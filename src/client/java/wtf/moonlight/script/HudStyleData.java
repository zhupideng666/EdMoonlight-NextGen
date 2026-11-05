package wtf.moonlight.script;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.lwjglx.input.Keyboard;
import wtf.moonlight.Client;
import wtf.moonlight.gui.notification.Notification;
import wtf.moonlight.gui.notification.NotificationManager;
import wtf.moonlight.module.Module;

/** 各个内置 HUD 给脚本样式的数据（ctx 字段）。 */
public final class HudStyleData {
   private static final Minecraft mc = Minecraft.getMinecraft();

   private HudStyleData() {
   }

   public static LuaValue stackOf(ItemStack s) {
      return ScriptInventoryLib.stack(s);
   }

   private static LuaTable player(EntityPlayer p) {
      LuaTable t = new LuaTable();
      t.set("name", p.getName());
      t.set("display", p.getDisplayName().getFormattedText());
      t.set("health", LuaValue.valueOf(p.getHealth()));
      t.set("maxHealth", LuaValue.valueOf(p.getMaxHealth()));
      t.set("absorption", LuaValue.valueOf(p.getAbsorptionAmount()));
      t.set("hurtTime", LuaValue.valueOf(p.hurtTime));
      t.set("armor", LuaValue.valueOf(p.getTotalArmorValue()));
      t.set("distance", LuaValue.valueOf(mc.thePlayer == null ? 0.0 : mc.thePlayer.getDistanceToEntity(p)));
      t.set("held", p.getHeldItem() == null ? LuaValue.NIL : ScriptInventoryLib.stack(p.getHeldItem()));
      t.set("friend", LuaValue.valueOf(Client.INSTANCE.getFriendManager().isFriend(p)));
      t.set("raw", Lua.of(p));
      return t;
   }

   /** keybind：modules = 绑了按键的模块 {name, key, enabled, category, raw}。 */
   public static void keybind(LuaTable ctx) {
      LuaTable list = new LuaTable();
      int i = 1;
      for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
         if (m.getKeyBind() > 0) {
            LuaTable e = new LuaTable();
            e.set("name", m.getName());
            e.set("key", Keyboard.getKeyName(m.getKeyBind()));
            e.set("enabled", LuaValue.valueOf(m.isEnabled()));
            e.set("category", m.getCategory().getName());
            e.set("raw", Lua.of(m));
            list.set(i++, e);
         }
      }

      ctx.rawset("modules", list);
   }

   /** playerlist：players = 附近的玩家（近的在前）。 */
   public static void playerlist(LuaTable ctx) {
      List<EntityPlayer> ps = mc.theWorld == null ? new ArrayList<>() : new ArrayList<>(mc.theWorld.playerEntities);
      ps.remove(mc.thePlayer);
      if (mc.thePlayer != null) {
         ps.sort((a, b) -> Float.compare(mc.thePlayer.getDistanceToEntity(a), mc.thePlayer.getDistanceToEntity(b)));
      }

      LuaTable list = new LuaTable();
      for (int i = 0; i < ps.size(); i++) {
         list.set(i + 1, player(ps.get(i)));
      }

      ctx.rawset("players", list);
   }

   /** targethud：targets = 正在显示的目标 {..., anim 0..1}（第一个是主目标），target = 第一个或 nil。 */
   public static void targethud(LuaTable ctx, java.util.Map<EntityPlayer, ? extends wtf.moonlight.util.render.animations.advanced.Animation> map) {
      LuaTable list = new LuaTable();
      int i = 1;
      for (java.util.Map.Entry<EntityPlayer, ? extends wtf.moonlight.util.render.animations.advanced.Animation> en : map.entrySet()) {
         float a = (float)en.getValue().getOutput();
         if (a > 0.01F) {
            LuaTable t = player(en.getKey());
            t.set("anim", LuaValue.valueOf(a));
            list.set(i++, t);
         }
      }

      ctx.rawset("targets", list);
      ctx.rawset("target", list.get(1));
   }

   /** potion：effects = {name, level, duration (tick), time ("1:23"), id, good}。 */
   public static void potion(LuaTable ctx) {
      LuaTable list = new LuaTable();
      if (mc.thePlayer != null) {
         int i = 1;
         for (PotionEffect e : new ArrayList<>(mc.thePlayer.getActivePotionEffects())) {
            Potion p = Potion.potionTypes[e.getPotionID()];
            LuaTable t = new LuaTable();
            t.set("name", I18n.format(e.getEffectName()));
            t.set("level", e.getAmplifier() + 1);
            t.set("duration", e.getDuration());
            t.set("time", Potion.getDurationString(e));
            t.set("id", e.getPotionID());
            t.set("good", LuaValue.valueOf(p != null && !p.isBadEffect()));
            t.set("color", LuaValue.valueOf(p == null ? -1 : 0xFF000000 | p.getLiquidColor()));
            list.set(i++, t);
         }
      }

      ctx.rawset("effects", list);
   }

   /** armor：armor[1..4] = 头盔 .. 靴子（空为 nil），held = 手持物品。 */
   public static void armor(LuaTable ctx) {
      LuaTable list = new LuaTable();
      if (mc.thePlayer != null) {
         ItemStack[] inv = mc.thePlayer.inventory.armorInventory;
         for (int i = 0; i < 4; i++) {
            list.set(i + 1, ScriptInventoryLib.stack(inv[3 - i]));
         }

         ctx.rawset("held", ScriptInventoryLib.stack(mc.thePlayer.getHeldItem()));
      }

      ctx.rawset("armor", list);
   }

   /** progressbar：rows = {title, value, progress 0..1, anim 0..1}。 */
   public static void progressbar(LuaTable ctx, List<wtf.moonlight.util.render.ProgressBarRenderer> rows) {
      LuaTable list = new LuaTable();
      for (int i = 0; i < rows.size(); i++) {
         wtf.moonlight.util.render.ProgressBarRenderer r = rows.get(i);
         LuaTable t = new LuaTable();
         t.set("title", r.title == null ? "" : r.title);
         t.set("value", r.valueText == null ? Math.round(r.progress * 100.0F) + "%" : r.valueText);
         t.set("progress", LuaValue.valueOf(r.progress));
         t.set("anim", LuaValue.valueOf(r.appear));
         list.set(i + 1, t);
      }

      ctx.rawset("rows", list);
   }

   /** notifications：list = {title, description, type ("info"/"okay"/"notify"/"warning"), progress 0..1 剩余时间比例, anim 0..1, toggle}。 */
   public static void notifications(LuaTable ctx) {
      LuaTable list = new LuaTable();
      int i = 1;
      for (Notification n : NotificationManager.notifications) {
         n.getAnimation().setDirection(n.isExpired() ? wtf.moonlight.util.render.animations.advanced.Direction.BACKWARDS
            : wtf.moonlight.util.render.animations.advanced.Direction.FORWARDS);
         if (n.getAnimation().finished(wtf.moonlight.util.render.animations.advanced.Direction.BACKWARDS)) {
            NotificationManager.notifications.remove(n);
            continue;
         }

         LuaTable t = new LuaTable();
         t.set("title", n.getTitle());
         t.set("description", n.getDescription());
         t.set("type", n.getNotificationType().getName());
         t.set("color", LuaValue.valueOf(n.getNotificationType().getColor().getRGB()));
         t.set("progress", LuaValue.valueOf(Math.max(0.0F, 1.0F - Math.min(1.0F, (float)n.getTimerUtil().getTime() / Math.max(1.0F, n.getTime())))));
         t.set("anim", LuaValue.valueOf(n.getAnimation().getOutput()));
         t.set("toggle", LuaValue.valueOf(n.isToggle()));
         list.set(i++, t);
      }

      ctx.rawset("list", list);
   }

   /** arraylist：modules = 开着（或正在淡出）的模块，按名字宽度从长到短 {name, tag, category, enabled, anim}。 */
   public static void arraylist(LuaTable ctx) {
      List<Module> mods = new ArrayList<>();
      for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
         m.getAnimation().setDirection(m.isEnabled() ? wtf.moonlight.util.render.animations.advanced.Direction.FORWARDS
            : wtf.moonlight.util.render.animations.advanced.Direction.BACKWARDS);
         if (!m.isHidden() && (m.isEnabled() || !m.getAnimation().finished(wtf.moonlight.util.render.animations.advanced.Direction.BACKWARDS))) {
            mods.add(m);
         }
      }

      mods.sort((a, b) -> Integer.compare(mc.fontRendererObj.getStringWidth(b.getName() + b.getTag()), mc.fontRendererObj.getStringWidth(a.getName() + a.getTag())));
      LuaTable list = new LuaTable();
      for (int i = 0; i < mods.size(); i++) {
         Module m = mods.get(i);
         LuaTable t = new LuaTable();
         t.set("name", m.getName());
         t.set("tag", m.getTag().replaceAll("§.", "").trim());
         t.set("category", m.getCategory().getName());
         t.set("enabled", LuaValue.valueOf(m.isEnabled()));
         t.set("anim", LuaValue.valueOf(m.getAnimation().getOutput()));
         t.set("raw", Lua.of(m));
         list.set(i + 1, t);
      }

      ctx.rawset("modules", list);
      wtf.moonlight.gui.hud.HudTransform tr = wtf.moonlight.gui.hud.HudManager.get().arraylist;
      ctx.rawset("offsetX", LuaValue.valueOf(tr.offsetX));
      ctx.rawset("offsetY", LuaValue.valueOf(tr.offsetY));
      ctx.rawset("scale", LuaValue.valueOf(tr.scale.getValue()));
   }

   /** scoreboard：title、lines（从上到下，已带队伍前后缀和 § 颜色）。 */
   public static void scoreboard(LuaTable ctx, net.minecraft.scoreboard.ScoreObjective obj) {
      net.minecraft.scoreboard.Scoreboard sb = obj.getScoreboard();
      List<net.minecraft.scoreboard.Score> scores = new ArrayList<>(sb.getSortedScores(obj));
      LuaTable lines = new LuaTable();
      int n = 1;
      for (int i = scores.size() - 1; i >= 0 && n <= 15; i--) {
         net.minecraft.scoreboard.Score s = scores.get(i);
         if (s.getPlayerName() != null && !s.getPlayerName().startsWith("#")) {
            LuaTable l = new LuaTable();
            l.set("text", net.minecraft.scoreboard.ScorePlayerTeam.formatPlayerName(sb.getPlayersTeam(s.getPlayerName()), s.getPlayerName()));
            l.set("score", s.getScorePoints());
            lines.set(n++, l);
         }
      }

      ctx.rawset("title", LuaValue.valueOf(obj.getDisplayName()));
      ctx.rawset("lines", lines);
   }
}
