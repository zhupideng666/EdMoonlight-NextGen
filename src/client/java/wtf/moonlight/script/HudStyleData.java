package wtf.moonlight.script;

import org.mozilla.javascript.Scriptable;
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

   public static Object stackOf(ItemStack s) {
      return ScriptInventoryLib.stack(s);
   }

   private static Scriptable player(Player p) {
      Scriptable t = Js.obj();
      Js.set(t, "name", p.getPlainTextName());
      Js.set(t, "display", Legacy18.formatted(p.getDisplayName()));
      Js.set(t, "health", p.getHealth());
      Js.set(t, "maxHealth", p.getMaxHealth());
      Js.set(t, "absorption", p.getAbsorptionAmount());
      Js.set(t, "hurtTime", p.hurtTime);
      Js.set(t, "armor", p.getArmorValue());
      Js.set(t, "distance", mc.player == null ? 0.0 : mc.player.distanceTo(p));
      Js.set(t, "held", ScriptInventoryLib.stack(p.getMainHandItem()));
      Js.set(t, "friend", Client.INSTANCE.getFriendManager().isFriend(p));
      Js.set(t, "raw", p);
      return t;
   }

   /** keybind：modules = 绑了按键的模块 {name, key, enabled, category, raw}。 */
   public static void keybind(Scriptable ctx) {
      Scriptable list = Js.newArr();
      int i = 0;
      for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
         if (m.getKeyBind() > 0) {
            Scriptable e = Js.obj();
            Js.set(e, "name", m.getName());
            Js.set(e, "key", Keyboard.getKeyName(m.getKeyBind()));
            Js.set(e, "enabled", m.isEnabled());
            Js.set(e, "category", m.getCategory().getName());
            Js.set(e, "raw", m);
            Js.set(list, i++, e);
         }
      }

      Js.set(ctx, "modules", list);
   }

   /** playerlist：players = 附近的玩家（近的在前）。 */
   public static void playerlist(Scriptable ctx) {
      List<Player> ps = mc.level == null ? new ArrayList<>() : new ArrayList<>(mc.level.players());
      ps.remove(mc.player);
      if (mc.player != null) {
         ps.sort((a, b) -> Float.compare(mc.player.distanceTo(a), mc.player.distanceTo(b)));
      }

      Scriptable list = Js.newArr();
      for (int i = 0; i < ps.size(); i++) {
         Js.set(list, i, player(ps.get(i)));
      }

      Js.set(ctx, "players", list);
   }

   /** targethud：targets = 正在显示的目标 {..., anim 0..1}（第一个是主目标），target = 第一个或 nil。 */
   public static void targethud(Scriptable ctx, java.util.Map<Player, ? extends wtf.moonlight.util.render.animations.advanced.Animation> map) {
      Scriptable list = Js.newArr();
      int i = 0;
      for (java.util.Map.Entry<Player, ? extends wtf.moonlight.util.render.animations.advanced.Animation> en : map.entrySet()) {
         float a = (float)en.getValue().getOutput();
         if (a > 0.01F) {
            Scriptable t = player(en.getKey());
            Js.set(t, "anim", a);
            Js.set(list, i++, t);
         }
      }

      Js.set(ctx, "targets", list);
      Js.set(ctx, "target", Js.get(list, 0));
   }

   /** potion：effects = {name, level, duration (tick), time ("1:23"), id, good}。 */
   public static void potion(Scriptable ctx) {
      Scriptable list = Js.newArr();
      if (mc.player != null) {
         int i = 0;
         float tickrate = mc.level == null ? 20.0F : mc.level.tickRateManager().tickrate();
         for (MobEffectInstance e : new ArrayList<>(mc.player.getActiveEffects())) {
            MobEffect p = e.getEffect().value();
            Scriptable t = Js.obj();
            Js.set(t, "name", p.getDisplayName().getString());
            Js.set(t, "level", e.getAmplifier() + 1);
            Js.set(t, "duration", e.getDuration());
            Js.set(t, "time", MobEffectUtil.formatDuration(e, 1.0F, tickrate).getString());
            // id：1.8 的药水编号（1 速度 ... 23 饱和；26.2 新加的效果接着往后编）
            Js.set(t, "id", Legacy18.potionId(e.getEffect()));
            Js.set(t, "good", p.isBeneficial());
            Js.set(t, "color", 0xFF000000 | p.getColor());
            Js.set(list, i++, t);
         }
      }

      Js.set(ctx, "effects", list);
   }

   /** armor：armor[1..4] = 头盔 .. 靴子（空为 nil），held = 手持物品。 */
   public static void armor(Scriptable ctx) {
      Scriptable list = Js.newArr();
      if (mc.player != null) {
         EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
         for (int i = 0; i < 4; i++) {
            Js.set(list, i, ScriptInventoryLib.stack(mc.player.getItemBySlot(slots[i])));
         }

         Js.set(ctx, "held", ScriptInventoryLib.stack(mc.player.getMainHandItem()));
      }

      Js.set(ctx, "armor", list);
   }

   /** progressbar：rows = {title, value, progress 0..1, anim 0..1}。 */
   public static void progressbar(Scriptable ctx, List<wtf.moonlight.util.render.ProgressBarRenderer> rows) {
      Scriptable list = Js.newArr();
      for (int i = 0; i < rows.size(); i++) {
         wtf.moonlight.util.render.ProgressBarRenderer r = rows.get(i);
         Scriptable t = Js.obj();
         Js.set(t, "title", r.title == null ? "" : r.title);
         Js.set(t, "value", r.valueText == null ? Math.round(r.progress * 100.0F) + "%" : r.valueText);
         Js.set(t, "progress", r.progress);
         Js.set(t, "anim", r.appear);
         Js.set(list, i, t);
      }

      Js.set(ctx, "rows", list);
   }

   /** notifications：list = {title, description, type ("info"/"okay"/"notify"/"warning"), progress 0..1 剩余时间比例, anim 0..1, toggle}。 */
   public static void notifications(Scriptable ctx) {
      Scriptable list = Js.newArr();
      int i = 0;
      for (Notification n : NotificationManager.notifications) {
         n.getAnimation().setDirection(n.isExpired() ? wtf.moonlight.util.render.animations.advanced.Direction.BACKWARDS
            : wtf.moonlight.util.render.animations.advanced.Direction.FORWARDS);
         if (n.getAnimation().finished(wtf.moonlight.util.render.animations.advanced.Direction.BACKWARDS)) {
            NotificationManager.notifications.remove(n);
            continue;
         }

         Scriptable t = Js.obj();
         Js.set(t, "title", n.getTitle());
         Js.set(t, "description", n.getDescription());
         Js.set(t, "type", n.getNotificationType().getName());
         Js.set(t, "color", n.getNotificationType().getColor().getRGB());
         Js.set(t, "progress", Math.max(0.0F, 1.0F - Math.min(1.0F, (float)n.getTimerUtil().getTime() / Math.max(1.0F, n.getTime()))));
         Js.set(t, "anim", n.getAnimation().getOutput());
         Js.set(t, "toggle", n.isToggle());
         Js.set(list, i++, t);
      }

      Js.set(ctx, "list", list);
   }

   /** arraylist：modules = 开着（或正在淡出）的模块，按名字宽度从长到短 {name, tag, category, enabled, anim}。 */
   public static void arraylist(Scriptable ctx) {
      List<Module> mods = new ArrayList<>();
      for (Module m : Client.INSTANCE.getModuleManager().getModules()) {
         m.getAnimation().setDirection(m.isEnabled() ? wtf.moonlight.util.render.animations.advanced.Direction.FORWARDS
            : wtf.moonlight.util.render.animations.advanced.Direction.BACKWARDS);
         if (!m.isHidden() && (m.isEnabled() || !m.getAnimation().finished(wtf.moonlight.util.render.animations.advanced.Direction.BACKWARDS))) {
            mods.add(m);
         }
      }

      mods.sort((a, b) -> Integer.compare(mc.font.width(b.getName() + b.getTag()), mc.font.width(a.getName() + a.getTag())));
      Scriptable list = Js.newArr();
      for (int i = 0; i < mods.size(); i++) {
         Module m = mods.get(i);
         Scriptable t = Js.obj();
         Js.set(t, "name", m.getName());
         Js.set(t, "tag", m.getTag().replaceAll("§.", "").trim());
         Js.set(t, "category", m.getCategory().getName());
         Js.set(t, "enabled", m.isEnabled());
         Js.set(t, "anim", m.getAnimation().getOutput());
         Js.set(t, "raw", m);
         Js.set(list, i, t);
      }

      Js.set(ctx, "modules", list);
      wtf.moonlight.gui.hud.HudTransform tr = wtf.moonlight.gui.hud.HudManager.get().arraylist;
      Js.set(ctx, "offsetX", tr.offsetX);
      Js.set(ctx, "offsetY", tr.offsetY);
      Js.set(ctx, "scale", tr.scale.getValue());
   }

   /** scoreboard：title、lines（从上到下，已带队伍前后缀和 § 颜色）。 */
   public static void scoreboard(Scriptable ctx, Objective obj) {
      Scoreboard sb = obj.getScoreboard();
      // 原版侧边栏的顺序：分数从大到小，同分按名字；隐藏的分数（1.8 的 "#" 开头）不显示
      List<PlayerScoreEntry> scores = new ArrayList<>(sb.listPlayerScores(obj));
      scores.removeIf(PlayerScoreEntry::isHidden);
      scores.sort(java.util.Comparator.comparingInt(PlayerScoreEntry::value).reversed().thenComparing(PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER));
      Scriptable lines = Js.newArr();
      int n = 0;
      for (PlayerScoreEntry s : scores) {
         if (n >= 15) {
            break;
         }

         Scriptable l = Js.obj();
         Js.set(l, "text", Legacy18.formatted(PlayerTeam.formatNameForTeam(sb.getPlayersTeam(s.owner()), s.ownerName())));
         Js.set(l, "score", s.value());
         Js.set(lines, n++, l);
      }

      Js.set(ctx, "title", Legacy18.formatted(obj.getDisplayName()));
      Js.set(ctx, "lines", lines);
   }
}
