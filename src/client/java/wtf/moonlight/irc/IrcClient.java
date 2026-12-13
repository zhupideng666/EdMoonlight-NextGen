package wtf.moonlight.irc;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import wtf.moonlight.Client;
import static wtf.moonlight.util.JsonUtil.str;

/**
 * EdMoonlight IRC connection: WebSocket to wss://edmoonlight.store/irc (relay in server/irc/irc_server.py).
 * Everything network-side runs on one daemon thread; chat lines are handed to {@code output}, which posts them to the
 * render thread. Users are keyed by nick; {@link #isOnline(String)} looks up their Minecraft names.
 */
public final class IrcClient {
   public static final String URL = "wss://edmoonlight.store/irc";
   private static final long PING_MS = 20_000L;
   private static final long MAX_BACKOFF_MS = 60_000L;

  /**
  * nick: unique key on the relay; name: Minecraft name; account: website username when signed in.
  * titleText / titleColor: the custom title the backend says this user wears (null = none); original: "[account]name".
  */
   public record User(String nick, String name, String server, boolean auth, String account, String titleText,
                      String titleColor, String original) {
  /** Legacy-coloured string for list output: the title when worn, else [account]/[EdMoonlight user]. */
      public String display() {
         if (this.titleText != null) {
            ChatFormatting c = IrcClient.titleColor(this.titleColor);
            return c + "[" + this.titleText + "]§f" + (this.name.isEmpty() ? this.nick : this.name);
         }
         return IrcClient.display(this.auth, this.account, this.name, this.nick);
      }

  /**
  * The prefix alone, as shown before a player's name in chat, tab list and nametags: the worn title in its
  * colour (hover = original "[account]name" when {@code hover}), else gold [account], else dark aqua
  * [EdMoonlight user].
  */
      public Component tag(boolean hover) {
         if (this.titleText != null) {
            String original = this.original != null && !this.original.isEmpty() ? this.original
               : (this.auth && !this.account.isEmpty() ? "[" + this.account + "]" : "[EdMoonlight user]") + this.name;
            return Component.literal("[" + this.titleText + "]").withStyle(style -> {
               Style s = style.withColor(IrcClient.titleColor(this.titleColor));
               return hover ? s.withHoverEvent(new HoverEvent.ShowText(Component.literal(original))) : s;
            });
         }
         return this.auth && !this.account.isEmpty()
            ? Component.literal("[" + this.account + "]").withStyle(ChatFormatting.GOLD)
            : Component.literal("[EdMoonlight user]").withStyle(ChatFormatting.DARK_AQUA);
      }

  /** {@link #tag} as legacy text for the font renderers that draw § strings (NameTags), ending in white. */
      public String tagLegacy() {
         if (this.titleText != null) {
            return IrcClient.titleColor(this.titleColor) + "[" + this.titleText + "]§f";
         }
         return this.auth && !this.account.isEmpty() ? "§6[" + this.account + "]§f" : "§3[EdMoonlight user]§f";
      }

  /** Visible text of {@link #tag}, to recognise a prefix that is already there. */
      public String tagText() {
         return this.titleText != null ? "[" + this.titleText + "]"
            : this.auth && !this.account.isEmpty() ? "[" + this.account + "]" : "[EdMoonlight user]";
      }

  /** "[title]name" with the title coloured and a hover showing the original "[account]name"; no title: original. */
      public Component nameComponent() {
         return IrcClient.nameComponent(this.auth, this.account, this.name.isEmpty() ? this.nick : this.name,
            this.titleText, this.titleColor, this.original);
      }
   }

  /**
  * Colours the backend may send (titles.COLORS); anything else is drawn light purple. No gold: gold is the
  * signed-in "[account]" prefix, a title must never look like one.
  */
   private static final java.util.Set<String> TITLE_COLORS = java.util.Set.of("white", "gray", "yellow", "red",
      "dark_red", "green", "dark_green", "aqua", "dark_aqua", "blue", "light_purple", "dark_purple");

   static ChatFormatting titleColor(String id) {
      if (id != null && TITLE_COLORS.contains(id)) {
  // the whitelist holds only colour names, so the enum constant is always a colour
         return ChatFormatting.valueOf(id.toUpperCase(Locale.ROOT));
      }
      return ChatFormatting.LIGHT_PURPLE;
   }

  /**
  * Text from the network as plain text: drops "§x" formatting codes (Minecraft renders them even inside
  * Component.literal) and control characters. The backend and relay already refuse/strip them; this is the last line.
  */
   static String plain(String s) {
      if (s == null) {
         return null;
      }
      StringBuilder b = new StringBuilder();
      int[] cps = s.codePoints().toArray();
      for (int i = 0; i < cps.length; i++) {
         if (cps[i] == 0xA7) {
            i++; // skip the code character too
         } else if (!Character.isISOControl(cps[i])) {
            b.appendCodePoint(cps[i]);
         }
      }
      return b.length() == 0 ? null : b.toString();
   }

   private static String plainOr(String s, String fallback) {
      String p = plain(s);
      return p == null ? fallback : p;
   }

  /** Builds the sender name. Only the title part carries the hover; the name keeps the plain white style. */
   static Component nameComponent(boolean auth, String account, String name, String titleText, String titleColor, String original) {
      MutableComponent out = Component.empty();
      if (titleText != null) {
         String hover = original == null || original.isEmpty() ? (auth ? "[" + account + "]" : "[EdMoonlight user]") + name : original;
         out.append(Component.literal("[" + titleText + "]").withStyle(style -> style.withColor(titleColor(titleColor))
            .withHoverEvent(new HoverEvent.ShowText(Component.literal(hover)))));
      } else if (auth && account != null && !account.isEmpty()) {
         out.append(Component.literal("[" + account + "]").withStyle(ChatFormatting.GOLD));
      } else {
         out.append(Component.literal("[EdMoonlight user]").withStyle(ChatFormatting.DARK_AQUA));
      }
      return out.append(Component.literal(name).withStyle(ChatFormatting.WHITE));
   }

  /** Signed in: gold [account]mcname. Guest: dark aqua [EdMoonlight user]mcname. */
   public static String display(boolean auth, String account, String mcName, String fallback) {
      String name = mcName == null || mcName.isEmpty() ? fallback : mcName;
      return auth && account != null && !account.isEmpty()
         ? "§6[" + account + "]§f" + name
         : "§3[EdMoonlight user]§f" + name;
   }

   private final Consumer<String> output;
  /** rich chat lines (names with hover); falls back to the plain string output when not set */
   private volatile Consumer<Component> richOutput;
   private final IrcAuth auth;
   private final ScheduledExecutorService exec = Executors.newSingleThreadScheduledExecutor(r -> {
      Thread t = new Thread(r, "EdMoonlight-IRC");
      t.setDaemon(true);
      return t;
   });
   private final Map<String, User> users = new ConcurrentHashMap<>();
  /** lower-case Minecraft names of the other online IRC users */
   private volatile java.util.Set<String> names = java.util.Set.of();
  /** lower-case Minecraft name -> IRC user, self included (name prefixes in nametags / tab list) */
   private volatile Map<String, User> byName = Map.of();

   private volatile WebSocket socket;
   private volatile boolean running;
   private volatile String nick;
   private long backoff = 3_000L;
   private ScheduledFuture<?> pingTask;
   private String sentName = "";
   private String sentServer = "";
  /** bumps on every connect so callbacks of an old socket are ignored */
   private int generation;
   public volatile boolean showJoinLeave = true;
  /** Lines already shown locally, waiting for the relay's echo so it is not printed twice. */
   private static final long ECHO_TTL_MS = 12_000L;
   private final java.util.ArrayDeque<Echo> echoes = new java.util.ArrayDeque<>();

   private record Echo(String msg, long at) {
   }

   public IrcClient(Consumer<String> output, IrcAuth auth) {
      this.output = output;
      this.auth = auth;
   }

   public IrcAuth getAuth() {
      return this.auth;
   }

   public void setRichOutput(Consumer<Component> richOutput) {
      this.richOutput = richOutput;
   }

   private void emit(Component line) {
      Consumer<Component> rich = this.richOutput;
      if (rich != null) {
         rich.accept(line);
      } else {
         this.output.accept(line.getString());
      }
   }

  /** Reconnect now, e.g. after signing in or out (the relay reads the token in hello). */
   public void reconnect() {
      this.exec.execute(() -> {
         if (!this.running) {
            return;
         }

         this.generation++;
         this.closeSocket();
         this.clearUsers();
         this.backoff = 3_000L;
         this.connect();
      });
   }

   public void start() {
      this.exec.execute(() -> {
         if (!this.running) {
            this.running = true;
            this.backoff = 3_000L;
            this.connect();
         }
      });
   }

   public void stop() {
      this.exec.execute(() -> {
         this.running = false;
         this.generation++;
         this.closeSocket();
         this.clearUsers();
      });
   }

  /** Final game shutdown: stop reconnecting, close the relay socket and release the IRC thread. */
   public void shutdown() {
      this.stop();
      this.exec.shutdown();
   }

   public boolean isRunning() {
      return this.running;
   }

   public boolean isConnected() {
      return this.socket != null && this.nick != null;
   }

  /** Connected with a website account; only these may chat (the relay enforces it too). */
   public boolean isSignedIn() {
      String nick = this.nick;
      User me = nick == null ? null : this.users.get(nick);
      return me != null && me.auth();
   }

   public String getNick() {
      return this.nick;
   }

   public Collection<User> getUsers() {
      return new ArrayList<>(this.users.values());
   }

   public int getOnlineCount() {
      return this.users.size();
   }

  /** Website username after the relay accepted the token, or null for guests / disconnected clients. */
   public String getAccount() {
      return this.isSignedIn() ? this.auth.getUsername() : null;
   }

  /** Current multiplayer server, "singleplayer", or an empty string outside a world. */
   public String getServer() {
      return currentServer();
   }

  /** Another online IRC user plays under this Minecraft name. */
   public boolean isOnline(String mcName) {
      return mcName != null && this.names.contains(mcName.toLowerCase(Locale.ROOT));
   }

  /** lower-case Minecraft name -> IRC user (self included); an immutable snapshot. */
   public Map<String, User> usersByMcName() {
      return this.byName;
   }

  /** gametest only: apply a relay message as if it had arrived on the socket. */
   public void testHandle(String json) {
      this.handle(this.generation, json);
   }

  /** IRC user playing under this Minecraft name (self included), or null. A hash lookup, safe every frame. */
   public User userByMcName(String mcName) {
      return mcName == null ? null : this.byName.get(mcName.toLowerCase(Locale.ROOT));
   }

   public void sendChat(String message) {
      String clean = cleanOutgoing(message);
      if (clean.isEmpty()) {
         return;
      }

      String nick = this.nick;
      if (nick != null) {
  // show the line at once; the relay's echo is dropped when it arrives
         this.showLocal(nick, clean);
         synchronized (this.echoes) {
            this.echoes.addLast(new Echo(clean, System.currentTimeMillis()));
            while (this.echoes.size() > 16) {
               this.echoes.removeFirst();
            }
         }
      }

      JsonObject o = new JsonObject();
      o.addProperty("t", "chat");
      o.addProperty("msg", clean);
      this.exec.execute(() -> this.send(o));
   }

  /** Same cleanup the relay applies, so the local line and the echo are identical. */
   private static String cleanOutgoing(String message) {
      if (message == null) {
         return "";
      }

      String s = message.replaceAll("[\\x00-\\x1f\\x7f\\u00a7]", "").trim();
      return s.length() > 256 ? s.substring(0, 256) : s;
   }

   private void showLocal(String nick, String message) {
      User me = this.users.get(nick);
      Component sender = me != null ? me.nameComponent() : Component.literal("[EdMoonlight user]" + nick);
      this.emit(Component.empty().append(sender)
         .append(Component.literal(": ").withStyle(ChatFormatting.DARK_GRAY))
         .append(Component.literal(message).withStyle(ChatFormatting.WHITE)));
   }

  /** True when this line was already shown by {@link #sendChat} and is now coming back as an echo. */
   private boolean consumeEcho(String message) {
      long now = System.currentTimeMillis();
      synchronized (this.echoes) {
         while (!this.echoes.isEmpty() && now - this.echoes.peekFirst().at() > ECHO_TTL_MS) {
            this.echoes.removeFirst();
         }

         java.util.Iterator<Echo> it = this.echoes.iterator();
         while (it.hasNext()) {
            if (it.next().msg().equals(message)) {
               it.remove();
               return true;
            }
         }
      }

      return false;
   }

  // ---- network thread ----

   private void connect() {
      if (!this.running) {
         return;
      }

  // 受限模式（跳过登录）：不连中继。登录成功后 IRC 模块的监听器会 reconnect()
      if (!wtf.moonlight.auth.OnlineGuard.check("IRC")) {
         this.output.accept("§cIRC：需要登录后使用（主菜单 → 登录）。");
         return;
      }

      int gen = ++this.generation;
      this.sentName = currentName();
      this.sentServer = currentServer();
      // 跟随系统代理（直连时 JDK 只连 DNS 第一个地址，有的 Cloudflare IP 不通）
      HttpClient.newBuilder().proxy(wtf.moonlight.util.net.NetHttp.proxySelector()).connectTimeout(Duration.ofSeconds(10)).build()
         .newWebSocketBuilder()
         .header("User-Agent", "EdMoonlight-IRC/" + Client.INSTANCE.getVersion())
         .connectTimeout(Duration.ofSeconds(10))
         .buildAsync(URI.create(URL), new Listener(gen))
         .whenCompleteAsync((ws, error) -> {
            if (gen != this.generation) {
               if (ws != null) {
                  ws.abort();
               }
               return;
            }

            if (error != null) {
               Client.LOGGER.warn("[IRC] Connect failed: {}", error.toString());
               this.scheduleReconnect(gen);
               return;
            }

            this.socket = ws;
            JsonObject hello = new JsonObject();
            hello.addProperty("t", "hello");
            hello.addProperty("name", this.sentName);
            hello.addProperty("server", this.sentServer);
            hello.addProperty("ver", Client.INSTANCE.getVersion());
            if (this.auth.getToken() != null) {
               hello.addProperty("token", this.auth.getToken());
            }
            this.send(hello);
            this.pingTask = this.exec.scheduleAtFixedRate(this::tick, 1_000L, 1_000L, TimeUnit.MILLISECONDS);
         }, this.exec);
   }

   private long lastPing;

  /** every second: keepalive ping and account / server changes */
   private void tick() {
      if (this.socket == null) {
         return;
      }

      long now = System.currentTimeMillis();
      if (now - this.lastPing >= PING_MS) {
         this.lastPing = now;
         JsonObject ping = new JsonObject();
         ping.addProperty("t", "ping");
         this.send(ping);
      }

      String name = currentName();
      String server = currentServer();
      if (this.nick != null && (!name.equals(this.sentName) || !server.equals(this.sentServer))) {
         this.sentName = name;
         this.sentServer = server;
         JsonObject update = new JsonObject();
         update.addProperty("t", "update");
         update.addProperty("name", name);
         update.addProperty("server", server);
         this.send(update);
      }
   }

   private void send(JsonObject o) {
      WebSocket ws = this.socket;
      if (ws == null || ws.isOutputClosed()) {
         return;
      }

      try {
         ws.sendText(o.toString(), true).get(10, TimeUnit.SECONDS);
      } catch (Exception e) {
         Client.LOGGER.warn("[IRC] Send failed: {}", e.toString());
         this.lost(this.generation);
      }
   }

   private void lost(int gen) {
      if (gen != this.generation) {
         return;
      }

      boolean wasOnline = this.nick != null;
      this.closeSocket();
      this.clearUsers();
      if (wasOnline && this.running) {
         this.output.accept("§cDisconnected, reconnecting...");
      }

      this.scheduleReconnect(gen);
   }

   private void scheduleReconnect(int gen) {
      if (!this.running || gen != this.generation) {
         return;
      }

      long delay = this.backoff;
      this.backoff = Math.min(MAX_BACKOFF_MS, this.backoff * 2L);
      this.exec.schedule(() -> {
         if (gen == this.generation) {
            this.connect();
         }
      }, delay, TimeUnit.MILLISECONDS);
   }

   private void closeSocket() {
      if (this.pingTask != null) {
         this.pingTask.cancel(false);
         this.pingTask = null;
      }

      WebSocket ws = this.socket;
      this.socket = null;
      this.nick = null;
      if (ws != null) {
         try {
            ws.sendClose(WebSocket.NORMAL_CLOSURE, "bye").orTimeout(2, TimeUnit.SECONDS);
         } catch (Exception ignored) {
         }

         ws.abort();
      }
   }

   private void clearUsers() {
      this.users.clear();
      this.names = java.util.Set.of();
      this.byName = Map.of();
   }

   private void rebuildNames() {
      java.util.Set<String> set = new java.util.HashSet<>();
      Map<String, User> map = new java.util.HashMap<>();
      for (User user : this.users.values()) {
         if (!user.name().isEmpty()) {
  // several IRC users on one MC name: prefer the signed-in one
            map.merge(user.name().toLowerCase(Locale.ROOT), user, (a, b) -> a.auth() ? a : b);
         }

         if (!user.nick().equals(this.nick) && !user.name().isEmpty()) {
            set.add(user.name().toLowerCase(Locale.ROOT));
         }
      }

      this.names = java.util.Set.copyOf(set);
      this.byName = Map.copyOf(map);
   }

   private void handle(int gen, String text) {
      if (gen != this.generation) {
         return;
      }

      JsonObject o;
      try {
         o = JsonParser.parseString(text).getAsJsonObject();
      } catch (Exception e) {
         return;
      }

      switch (str(o, "t")) {
         case "welcome" -> {
            this.nick = str(o, "nick");
            this.backoff = 3_000L;
            this.users.clear();
            for (JsonElement e : arr(o, "users")) {
               this.putUser(e);
            }
            this.rebuildNames();
            for (JsonElement e : arr(o, "history")) {
               if (e.isJsonObject()) {
                  this.emit(chatLine(e.getAsJsonObject(), true));
               }
            }
            JsonElement authResult = o.get("auth");
            if (authResult instanceof JsonObject a) {
               if (a.has("ok") && a.get("ok").getAsBoolean()) {
                  this.auth.setUsername(str(a, "username"));
               } else if (str(a, "error").equals("unauthorized") || str(a, "error").equals("account_disabled")) {
  // the site no longer accepts this token: forget it so the next connect is a clean guest
                  this.auth.forget();
                  this.output.accept("§c✖ Your IRC sign-in has expired" + (str(a, "error").equals("account_disabled") ? " (account disabled)" : "")
                     + ". Type §f.irc login§c to sign in again.");
               } else {
                  this.output.accept("§e! §7Account check is unavailable right now, joined as a guest.");
               }
            }
            User me = this.users.get(this.nick);
            boolean signedIn = me != null && me.auth();
            this.output.accept("§a✔ §7Connected as " + (me == null ? "§f" + this.nick : me.display())
               + "§8 · §7" + this.users.size() + " online");
            this.output.accept(signedIn
               ? "§7Chat with §f.irc chat <message>§7, who is online: §f.irc list§7."
               : "§7Guests can only read IRC. §f.irc login§7 signs you in on edmoonlight.store.");
         }
         case "join" -> {
            User user = this.putUser(o.get("user"));
            this.rebuildNames();
            if (user != null && this.showJoinLeave) {
               this.emit(joinLeave(user, true, this.users.size()));
            }
         }
         case "update" -> {
            this.putUser(o.get("user"));
            this.rebuildNames();
         }
         case "leave" -> {
            User user = this.users.remove(str(o, "nick"));
            this.rebuildNames();
            if (user != null && this.showJoinLeave) {
               this.emit(joinLeave(user, false, this.users.size()));
            }
         }
         case "chat" -> {
            String from = str(o, "from");
            String msg = str(o, "msg");
            if (from.equals(this.nick) && this.consumeEcho(msg)) {
               return;
            }

            this.emit(chatLine(o, false));
         }
         case "error" -> this.output.accept("§c✖ " + str(o, "msg"));
         default -> {
         }
      }
   }

   private User putUser(JsonElement e) {
      if (e == null || !e.isJsonObject()) {
         return null;
      }

      JsonObject u = e.getAsJsonObject();
      String nick = str(u, "nick");
      if (nick.isEmpty()) {
         return null;
      }

      String[] d = displayOf(u);
      User user = new User(nick, str(u, "name"), str(u, "server"), bool(u, "auth"), str(u, "account"), d[0], d[1], d[2]);
      this.users.put(nick, user);
      return user;
   }

  /**
  * 上线 / 下线行，和普通聊天行一眼分开：
  * <pre>§a+ §r[称号]Steve §7joined IRC §8(play.example.net) §8· §712 online</pre>
  * <pre>§c- §r[称号]Steve §7left IRC §8(play.example.net) §8· §711 online</pre>
  * 绿色 "+" 与红色 "-" 是唯一的区别点，服务器的灰字和在线人数只是补充信息，不影响扫读。
  * 名字沿用 {@link User#nameComponent()}，称号仍然带原始 "[account]name" 的悬浮提示。
  */
   static Component joinLeave(User user, boolean joined, int online) {
      MutableComponent out = Component.empty();
      out.append(Component.literal(joined ? "+ " : "- ").withStyle(joined ? ChatFormatting.GREEN : ChatFormatting.RED));
      out.append(user.nameComponent());
      out.append(Component.literal(joined ? " joined IRC" : " left IRC").withStyle(ChatFormatting.GRAY));
      if (!user.server().isEmpty()) {
         out.append(Component.literal(" (" + user.server() + ")").withStyle(ChatFormatting.DARK_GRAY));
      }
      out.append(Component.literal(" · " + online + " online").withStyle(ChatFormatting.DARK_GRAY));
      return out;
   }

  /** {titleText or null, titleColor, original} from the "display" object the relay copies from the backend. */
   private static String[] displayOf(JsonObject o) {
      JsonElement e = o.get("display");
      if (!(e instanceof JsonObject d)) {
         return new String[]{null, null, null};
      }
      String original = plain(str(d, "original"));
      JsonElement t = d.get("title");
      if (t instanceof JsonObject title) {
         String text = plain(str(title, "text"));
         if (text != null && text.length() <= 16) {
            return new String[]{text, str(title, "color"), original};
         }
      }
      return new String[]{null, null, original};
   }

  /** "[title]name: msg" (hover on the title shows "[account]name"); without a title "[account]name: msg". */
   private Component chatLine(JsonObject o, boolean old) {
      return renderChat(o, old);
   }

  /** Chat line as the relay sends it -> Component. Public for the gametest "irctitle". */
   public static Component renderChat(JsonObject o, boolean old) {
      String name = plainOr(str(o, "name"), "");
      String[] d = displayOf(o);
      Component sender = nameComponent(bool(o, "auth"), plainOr(str(o, "account"), ""), name.isEmpty() ? plainOr(str(o, "from"), "?") : name,
         d[0], d[1], d[2]);
  // the message is plain text: § codes are removed, so a message can't recolour or obfuscate anything
      return Component.empty().append(sender).append(Component.literal(": ").withStyle(ChatFormatting.DARK_GRAY))
         .append(Component.literal(plainOr(str(o, "msg"), "")).withStyle(old ? ChatFormatting.GRAY : ChatFormatting.WHITE));
   }

   private static boolean bool(JsonObject o, String key) {
      JsonElement e = o.get(key);
      return e != null && e.isJsonPrimitive() && e.getAsBoolean();
   }

   private static List<JsonElement> arr(JsonObject o, String key) {
      JsonElement e = o.get(key);
      List<JsonElement> list = new ArrayList<>();
      if (e instanceof JsonArray a) {
         a.forEach(list::add);
      }
      return list;
   }

   private static String currentName() {
      Minecraft mc = Minecraft.getInstance();
      return mc.getUser() == null ? "" : mc.getUser().getName();
   }

   private static String currentServer() {
      Minecraft mc = Minecraft.getInstance();
      if (mc.hasSingleplayerServer()) {
         return "singleplayer";
      }

      ServerData server = mc.getCurrentServer();
      return server == null || server.ip == null ? "" : server.ip.toLowerCase(Locale.ROOT);
   }

   private final class Listener implements WebSocket.Listener {
      private final int gen;
      private final StringBuilder buffer = new StringBuilder();

      Listener(int gen) {
         this.gen = gen;
      }

      @Override
      public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
         this.buffer.append(data);
         if (last) {
            String text = this.buffer.toString();
            this.buffer.setLength(0);
            IrcClient.this.exec.execute(() -> IrcClient.this.handle(this.gen, text));
         }

         ws.request(1L);
         return null;
      }

      @Override
      public CompletionStage<?> onClose(WebSocket ws, int statusCode, String reason) {
         IrcClient.this.exec.execute(() -> IrcClient.this.lost(this.gen));
         return null;
      }

      @Override
      public void onError(WebSocket ws, Throwable error) {
         Client.LOGGER.warn("[IRC] Connection error: {}", error.toString());
         IrcClient.this.exec.execute(() -> IrcClient.this.lost(this.gen));
      }
   }
}
