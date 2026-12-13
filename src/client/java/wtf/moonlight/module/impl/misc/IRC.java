package wtf.moonlight.module.impl.misc;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import wtf.moonlight.Client;
import wtf.moonlight.irc.IrcAuth;
import wtf.moonlight.irc.IrcClient;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ButtonValue;

/**
 * Chat between EdMoonlight users (relay: server/irc). Messages: {@code .irc chat <text>}, online list: {@code .irc list},
 * {@code .irc login} signs in with the edmoonlight.store account (its username becomes the IRC name), {@code .irc logout}.
 * Connection lifecycle: {@code .irc status}, {@code join}, {@code leave}, {@code reconnect}; {@code .irc exit} closes the game locally.
 * IRC Friend: players whose Minecraft name belongs to another online IRC user count as friends for every module
 * (KillAura, AimAssist, ...) and any attack on them is dropped before it is sent, manual hits included.
 */
@ModuleInfo(
   name = "IRC",
   category = Categor.Misc
)
public class IRC extends Module {
   public final BoolValue ircFriend = new BoolValue("IRC Friend", false, this);
   public final BoolValue joinLeave = new BoolValue("Join/Leave Messages", true, this);
  /** [EdMoonlight user] / [account] before IRC users' names in nametags and the tab list */
   public final BoolValue showPrefix = new BoolValue("Show Prefix", true, this);
  /** the same prefix in front of IRC users' names in server chat (any chat plugin format, see IrcChatTags) */
   public final BoolValue chatPrefix = new BoolValue("Chat Prefix", true, this);

  /** attacks dropped by IRC Friend since launch (gametest "irc" reads it) */
   public static final java.util.concurrent.atomic.AtomicInteger BLOCKED = new java.util.concurrent.atomic.AtomicInteger();
   private static IRC instance;
   private final IrcAuth auth = new IrcAuth();
   private final IrcClient client = new IrcClient(IRC::print, this.auth);
  // ClickGUI buttons: one of the two is shown, depending on whether a token is saved
   private final ButtonValue loginButton = new ButtonValue("Login", this, () -> this.auth.getToken() == null,
      () -> this.auth.isLoggingIn() ? "Waiting for the browser..." : "Not signed in", this::login);
   private final ButtonValue logoutButton = new ButtonValue("Logout", this, () -> this.auth.getToken() != null,
      () -> "Signed in as " + (this.auth.getUsername() == null || this.auth.getUsername().isEmpty() ? "?" : this.auth.getUsername()), this::logout);

   public IRC() {
      instance = this;
      this.client.setRichOutput(IRC::print);
  // 登录 / 登出 / 跳过登录后即时生效：已开着的 IRC 用新身份重连（受限模式下 connect 会拒绝）
      wtf.moonlight.auth.AuthService.get().addListener(state -> {
         if (this.isEnabled() && state != wtf.moonlight.auth.AuthState.UNKNOWN) {
            this.client.reconnect();
         }
      });
   }

   @Override
   public void onEnable() {
      if (!wtf.moonlight.auth.OnlineGuard.check("IRC")) {
         print("§c✖ IRC：需要登录后使用（主菜单 → 登录）。");
      }
      this.client.showJoinLeave = this.joinLeave.get();
      this.client.start();
      print("§7Connecting to §f" + IrcClient.URL + "§7…");
   }

   @Override
   public void onDisable() {
      this.client.stop();
   }

   public void join() {
      if (!this.isEnabled()) {
         this.setEnabled(true);
      } else {
         this.client.start();
      }
   }

   public void leave() {
      if (this.isEnabled()) {
         this.setEnabled(false);
      }
   }

   public void reconnect() {
      if (this.isEnabled()) {
         this.client.reconnect();
      } else {
         this.join();
      }
   }

  /** Local command only: use Minecraft's normal shutdown path, never the relay. */
   public void exitGame() {
      Minecraft mc = Minecraft.getInstance();
      mc.execute(mc::stop);
   }

  /** Called by Client.onStop before configurations are saved. */
   public void shutdown() {
      this.client.shutdown();
   }

   public void login() {
      this.auth.login(IRC::print, IRC::printLink, () -> {
  // 重连由 AuthService 监听器完成
         if (!this.isEnabled()) {
            print("§7Turn on Misc > IRC to join.");
         }
      });
   }

   public void logout() {
      boolean had = this.auth.getToken() != null;
      this.auth.cancelLogin();
      this.auth.logout();
      print(had ? "§7Signed out §8· §7you chat as a guest now." : "§7You were not signed in.");
   }

   public IrcClient getClient() {
      return this.client;
   }

   public static IRC get() {
      return instance;
   }

  /** 网站账号登录状态（在线配置市场也用这一个登录）。 */
   public IrcAuth getAuth() {
      return this.auth;
   }

  /**
  * Legacy prefix for § string renderers: the worn title in its colour, else "[account]" (gold) for website accounts,
  * else "[EdMoonlight user]" (dark aqua) for guests; null for non-IRC players.
  */
   public static String prefix(String mcName) {
      IRC irc = instance;
      if (irc == null || !irc.isEnabled() || !irc.showPrefix.get()) {
         return null;
      }

      IrcClient.User user = irc.client.userByMcName(mcName);
      if (user == null) {
         return null;
      }

      return user.tagLegacy();
   }

  /** Server chat line with the IRC prefix before the sender's name; the same object when nothing applies. */
   public static Component decorateChat(Component message) {
      IRC irc = instance;
      if (irc == null || !irc.isEnabled() || !irc.showPrefix.get() || !irc.chatPrefix.get() || message == null) {
         return message;
      }
      try {
         return wtf.moonlight.irc.IrcChatTags.decorate(message, irc.client.usersByMcName(), nickAliases(irc));
      } catch (RuntimeException e) {
         Client.LOGGER.warn("[IRC] chat prefix failed: {}", e.toString());
         return message;
      }
   }

  /**
  * Nicknames that chat plugins show instead of the Minecraft name: the last word of the tab list display name of
  * an online IRC user, when it differs from the profile name (Essentials /nick, CMI, TAB usually set both).
  */
   private static java.util.Map<String, IrcClient.User> nickAliases(IRC irc) {
      Minecraft mc = Minecraft.getInstance();
      java.util.Map<String, IrcClient.User> users = irc.client.usersByMcName();
      if (mc.getConnection() == null || users.isEmpty()) {
         return java.util.Map.of();
      }
      java.util.Map<String, IrcClient.User> out = new java.util.HashMap<>();
      for (net.minecraft.client.multiplayer.PlayerInfo info : mc.getConnection().getOnlinePlayers()) {
         IrcClient.User user = users.get(info.getProfile().name().toLowerCase(java.util.Locale.ROOT));
         Component shown = user == null ? null : info.getTabListDisplayName();
         if (shown == null) {
            continue;
         }
         String[] words = ChatFormatting.stripFormatting(shown.getString()).trim().split("\\s+");
         String nick = words.length == 0 ? "" : words[words.length - 1].replaceAll("[^A-Za-z0-9_]", "");
         if (nick.length() >= 3 && !nick.equalsIgnoreCase(info.getProfile().name())) {
            out.putIfAbsent(nick.toLowerCase(java.util.Locale.ROOT), user);
         }
      }
      return out;
   }

  /** {@code name} with the IRC prefix in front, or {@code name} itself for non-IRC players. */
   public static Component withPrefix(String mcName, Component name) {
      IRC irc = instance;
      if (irc == null || !irc.isEnabled() || !irc.showPrefix.get() || name == null) {
         return name;
      }

      IrcClient.User user = irc.client.userByMcName(mcName);
      if (user == null) {
         return name;
      }

  // tab list and nametags have no hover; the title (or account / guest tag) is enough
      Component tag = user.tag(false);
  // siblings of an empty root: the name keeps its own (team) colour instead of inheriting the tag's
      return Component.empty().append(tag).append(name);
   }

  /** IRC Friend is on and another online EdMoonlight user plays as this name. Cheap: a hash set lookup. */
   public static boolean isIrcFriend(String name) {
      IRC irc = instance;
      if (irc == null || !irc.isEnabled() || !irc.ircFriend.get() || name == null) {
         return false;
      }

      Minecraft mc = Minecraft.getInstance();
      if (mc.player != null && name.equalsIgnoreCase(mc.player.getGameProfile().name())) {
         return false;
      }

      return irc.client.isOnline(name);
   }

   public static boolean isIrcFriend(Entity entity) {
      return entity instanceof Player player && isIrcFriend(player.getGameProfile().name());
   }

  /** Attack on this entity must not happen (IRC Friend); counts what it blocks. */
   public static boolean blocksAttack(Entity entity) {
      if (!isIrcFriend(entity)) {
         return false;
      }

      BLOCKED.incrementAndGet();
      return true;
   }

  /** Attack packet on this entity id must not leave the client (IRC Friend). */
   public static boolean blocksAttack(int entityId) {
      IRC irc = instance;
      if (irc == null || !irc.isEnabled() || !irc.ircFriend.get()) {
         return false;
      }

      Minecraft mc = Minecraft.getInstance();
      try {
  // can run off the render thread (netty flush); a racy lookup only risks missing one packet
         return mc.level != null && blocksAttack(mc.level.getEntity(entityId));
      } catch (RuntimeException e) {
         return false;
      }
   }

  /** Clickable link line, for when the browser did not open by itself. */
   public static void printLink(String url) {
      Minecraft mc = Minecraft.getInstance();
      if (!mc.isSameThread()) {
         mc.execute(() -> printLink(url));
         return;
      }

      if (mc.gui != null) {
         Component link = Component.literal(url).withStyle(style -> style.withColor(ChatFormatting.AQUA).withUnderlined(true)
            .withClickEvent(new net.minecraft.network.chat.ClickEvent.OpenUrl(java.net.URI.create(url))));
         mc.gui.hud.getChat().addClientSystemMessage(tag("§b").append(Component.literal("§7Browser didn't open? Click: ").append(link)));
      }
   }

  /**
  * 聊天栏里的 IRC 标签：默认青色 [IRC]，悬浮显示常用命令。
  * 错误行（§c）用红标签、提醒（§e）用黄标签，其余保持青色，扫一眼就知道是不是要处理的事情。
  */
   private static net.minecraft.network.chat.MutableComponent tag(String color) {
      return Component.literal(color + "[IRC] §r").withStyle(style -> style.withHoverEvent(
         new net.minecraft.network.chat.HoverEvent.ShowText(Component.literal(
            "EdMoonlight IRC\n§7.irc chat <message> §8send\n§7.irc list §8who is online\n§7.irc status §8connection status\n"
               + "§7.irc join §8/ §7.irc leave §8/ §7.irc reconnect\n§7.irc login §8/ §7.irc logout\n§7.irc title §8titles\n§7.irc exit §8close the game"))));
   }

   private static Component tag(String color, Component body) {
      return Component.empty().append(tag(color)).append(body);
   }

  /** Rich IRC line (sender names with a hover on the title). */
   public static void print(Component line) {
      Minecraft mc = Minecraft.getInstance();
      if (!mc.isSameThread()) {
         mc.execute(() -> print(line));
         return;
      }

      if (instance != null) {
         instance.client.showJoinLeave = instance.joinLeave.get();
      }

      Client.LOGGER.info("[IRC] {}", line.getString());
      if (mc.gui != null) {
         mc.gui.hud.getChat().addClientSystemMessage(tag("§b", line));
      }
   }

   public static void print(String message) {
      Minecraft mc = Minecraft.getInstance();
      if (!mc.isSameThread()) {
         mc.execute(() -> print(message));
         return;
      }

      if (instance != null) {
         instance.client.showJoinLeave = instance.joinLeave.get();
      }

      Client.LOGGER.info("[IRC] {}", ChatFormatting.stripFormatting(message));
      if (mc.gui != null) {
         String color = message.startsWith("§c") ? "§c" : message.startsWith("§e") ? "§e" : "§b";
         mc.gui.hud.getChat().addClientSystemMessage(tag(color, Component.literal(message)));
      }
   }
}
