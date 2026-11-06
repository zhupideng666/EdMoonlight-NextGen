package wtf.moonlight.script;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.Client;
import wtf.moonlight.gui.notification.Notification;
import wtf.moonlight.gui.notification.NotificationManager;
import wtf.moonlight.module.Module;

/** 各个内置 HUD 给脚本样式的数据（ctx 字段）。 */
public final class HudStyleData {
   private static final Minecraft mc = Minecraft.getInstance();

   private HudStyleData() {
   }

   public static LuaValue stackOf(ItemStack s) {
      return ScriptInventoryLib.stack(s);
   }

   private static LuaTable player(Player p) {
      LuaTable t = new LuaTable();
      t.set("name", p.getPlainTextName());
      t.set("display", Legacy18.formatted(p.getDisplayName()));
      t.set("health", LuaValue.valueOf(p.getHealth()));
      t.set("maxHealth", LuaValue.valueOf(p.getMaxHealth()));
      t.set("absorption", LuaValue.valueOf(p.getAbsorptionAmount()));
      t.set("hurtTime", LuaValue.valueOf(p.hurtTime));
      t.set("armor", LuaValue.valueOf(p.getArmorValue()));
      t.set("distance", LuaValue.valueOf(mc.player == null ? 0.0 : mc.player.distanceTo(p)));
      t.set("held", ScriptInventoryLib.stack(p.getMainHandItem()));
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
      List<Player> ps = mc.level == null ? new ArrayList<>() : new ArrayList<>(mc.level.players());
      ps.remove(mc.player);
      if (mc.player != null) {
         ps.sort((a, b) -> Float.compare(mc.player.distanceTo(a), mc.player.distanceTo(b)));
      }

      LuaTable list = new LuaTable();
      for (int i = 0; i < ps.size(); i++) {
         list.set(i + 1, player(ps.get(i)));
      }

      ctx.rawset("players", list);
   }

   /** targethud：targets = 正在显示的目标 {..., anim 0..1}（第一个是主目标），target = 第一个或 nil。 */
   public static void targethud(LuaTable ctx, java.util.Map<Player, ? extends wtf.moonlight.util.render.animations.advanced.Animation> map) {
      LuaTable list = new LuaTable();
      int i = 1;
      for (java.util.Map.Entry<Player, ? extends wtf.moonlight.util.render.animations.advanced.Animation> en : map.entrySet()) {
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
      if (mc.player != null) {
         int i = 1;
         float tickrate = mc.level == null ? 20.0F : mc.level.tickRateManager().tickrate();
         for (MobEffectInstance e : new ArrayList<>(mc.player.getActiveEffects())) {
            MobEffect p = e.getEffect().value();
            LuaTable t = new LuaTable();
            t.set("name", p.getDisplayName().getString());
            t.set("level", e.getAmplifier() + 1);
            t.set("duration", e.getDuration());
            t.set("time", MobEffectUtil.formatDuration(e, 1.0F, tickrate).getString());
            // id：1.8 的药水编号（1 速度 ... 23 饱和；26.2 新加的效果接着往后编）
            t.set("id", Legacy18.potionId(e.getEffect()));
            t.set("good", LuaValue.valueOf(p.isBeneficial()));
            t.set("color", LuaValue.valueOf(0xFF000000 | p.getColor()));
            list.set(i++, t);
         }
      }

      ctx.rawset("effects", list);
   }

   /** armor：armor[1..4] = 头盔 .. 靴子（空为 nil），held = 手持物品。 */
   public static void armor(LuaTable ctx) {
      LuaTable list = new LuaTable();
      if (mc.player != null) {
         EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
         for (int i = 0; i < 4; i++) {
            list.set(i + 1, ScriptInventoryLib.stack(mc.player.getItemBySlot(slots[i])));
         }

         ctx.rawset("held", ScriptInventoryLib.stack(mc.player.getMainHandItem()));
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

      mods.sort((a, b) -> Integer.compare(mc.font.width(b.getName() + b.getTag()), mc.font.width(a.getName() + a.getTag())));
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
   public static void scoreboard(LuaTable ctx, Objective obj) {
      Scoreboard sb = obj.getScoreboard();
      // 原版侧边栏的顺序：分数从大到小，同分按名字；隐藏的分数（1.8 的 "#" 开头）不显示
      List<PlayerScoreEntry> scores = new ArrayList<>(sb.listPlayerScores(obj));
      scores.removeIf(PlayerScoreEntry::isHidden);
      scores.sort(java.util.Comparator.comparingInt(PlayerScoreEntry::value).reversed().thenComparing(PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER));
      LuaTable lines = new LuaTable();
      int n = 1;
      for (PlayerScoreEntry s : scores) {
         if (n > 15) {
            break;
         }

         LuaTable l = new LuaTable();
         l.set("text", Legacy18.formatted(PlayerTeam.formatNameForTeam(sb.getPlayersTeam(s.owner()), s.ownerName())));
         l.set("score", s.value());
         lines.set(n++, l);
      }

      ctx.rawset("title", LuaValue.valueOf(Legacy18.formatted(obj.getDisplayName())));
      ctx.rawset("lines", lines);
   }
}
