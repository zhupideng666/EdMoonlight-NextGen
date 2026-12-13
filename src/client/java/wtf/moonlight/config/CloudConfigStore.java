package wtf.moonlight.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import wtf.moonlight.Client;
import wtf.moonlight.config.impl.ModuleConfig;
import wtf.moonlight.config.impl.WidgetConfig;
import wtf.moonlight.module.impl.misc.IRC;
import wtf.moonlight.util.net.NetHttp;

/**
 * 配置市场（云配置）客户端。服务端是 edmoonlight.online 上的静态 nginx（deploy/edmoonlight-cloudcfg.conf），登录沿用 IRC 的网站账号：
 * 上传请求带 {@code Authorization: Bearer <IRC token>}，nginx 用 auth_request 交给已有的 /api/irc/cfg-auth 校验。
 * <pre>
 * GET /cfg/rev  版本号（max-age=10）
 * GET /cfg/index.jsonl  每行 {"id","n","by","s","t"}（max-age=300）
 * GET /cfg/b/xx/&lt;sha256&gt;.json  内容寻址的配置体（immutable）
 * PUT /cfg/upload/b/xx/&lt;sha256&gt;.json  上传配置体（需登录，幂等；服务端存进我自己的目录）
 * DELETE /cfg/upload/b/xx/&lt;sha256&gt;.json 下架（需登录；只删得到自己目录里的那份）
 * </pre>
 * 索引不靠客户端维护：cron 每分钟扫一遍各账号的目录，从配置体的 {@code name} 和文件的修改时间
 * 生成 {@code index.jsonl}，作者名取自目录（网站账号）。所以发布 = 一个 PUT，下架 = 一个 DELETE，
 * 客户端之间不会互相覆盖。
 * 浏览市场不需要登录。三级拉取，每级独立缓存（内存 + EdMoonlight-NextGen/cloud-cache）：{@link #refresh()} 先拿 rev，没变就结束；
 * 变了才拉索引；配置体只在 {@link #fetchEntry} 时拉，按哈希缓存，永不过期。
 * 全部异步，网络失败静默回退到本地缓存；回调在网络线程上，UI 侧自己 {@code mc.execute(...)} 回主线程。
 * 同步内容只有 ModuleConfig + WidgetConfig，account.json 永不参与。
 */
public final class CloudConfigStore {
   public static final String DEFAULT_SERVER = "https://edmoonlight.online";
  /** 没登录时发布显示的作者名。 */
   public static final String ANONYMOUS = "Anonymous";
   public static final int MAX_BYTES = 256 * 1024;
  /** 配置名：字母、数字、汉字、_、-，1–32 个字符。没有 . / \，既能当文件名也不会穿越目录。 */
   public static final Pattern NAME = Pattern.compile("[A-Za-z0-9_\\-\\p{IsHan}]{1,32}");
   private static final Pattern HASH = Pattern.compile("[0-9a-f]{64}");
   private static final long REV_MAX_AGE_MS = 10_000L;
  // 国内走 Cloudflare 光 TLS 握手就可能 1–5 秒，6 秒总超时会误报“连接超时”
   private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);
   private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
   private static final Gson PRETTY = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
   private static CloudConfigStore instance;

  /** 一条索引：id = 配置体的 SHA-256；n 名字；by 作者（网站账号名，服务端填写）；s 字节数；t 上传时间（秒）。 */
   public record Entry(String id, String name, String by, long size, long time) {
      JsonObject toJson() {
         JsonObject o = new JsonObject();
         o.addProperty("id", this.id);
         o.addProperty("n", this.name);
         o.addProperty("by", this.by);
         o.addProperty("s", this.size);
         o.addProperty("t", this.time);
         return o;
      }

  /** 服务端来的数据不可信：字段类型、哈希、名字全部校验，不合格返回 null。 */
      static Entry parse(String line) {
         try {
            JsonElement e = JsonParser.parseString(line);
            if (!e.isJsonObject()) {
               return null;
            }

            JsonObject o = e.getAsJsonObject();
            String id = o.get("id").getAsString();
            String n = o.get("n").getAsString();
            String by = o.get("by").getAsString();
            long s = o.get("s").getAsLong();
            long t = o.get("t").getAsLong();
            if (!HASH.matcher(id).matches() || !validName(n) || !validAuthor(by) || s < 0 || s > MAX_BYTES) {
               return null;
            }

            return new Entry(id, n, by, s, t);
         } catch (RuntimeException ignored) {
            return null;
         }
      }
   }

   public enum Status {
  /** 还没拉过。 */
      IDLE,
  /** 正在拉取。 */
      LOADING,
  /** 最近一次拉取成功。 */
      ONLINE,
  /** 最近一次拉取失败，显示的是本地缓存。 */
      OFFLINE
   }

   private final String server;
   private final Supplier<String> token;
   private final Supplier<String> account;
   private final File cacheDir;
  /** 发布用的归属密钥（32 位十六进制），第一次发布时生成并存到 cacheDir/secret.txt。
  *  服务端把它拼进路径，所以同一台机器能下架自己发的东西，别人猜不到也就删不掉。 */
   private volatile String secret;
   private volatile Status status = Status.IDLE;
  /** 默认实例：受限模式（跳过登录）下拒绝一切在线请求，见 {@link wtf.moonlight.auth.OnlineGuard}。测试实例不受限。 */
   private boolean guarded;
   private volatile String lastError = "";
  // 第一级：rev
   private volatile String rev;
   private volatile String revEtag;
   private volatile long revCheckedAt;
  // 第二级：index
   private volatile String indexEtag;
   private volatile List<Entry> index = List.of();
   private volatile boolean cacheLoaded;
   private CompletableFuture<Boolean> inflight;

  /** 默认实例：edmoonlight.online + IRC 模块的网站账号。-Dedmoonlight.cloudcfg.server 可换地址（只接受 https / 本机 http）。 */
   public static synchronized CloudConfigStore get() {
      if (instance == null) {
         String server = normalizeServer(System.getProperty("edmoonlight.cloudcfg.server", DEFAULT_SERVER));
         instance = new CloudConfigStore(server == null ? DEFAULT_SERVER : server, CloudConfigStore::ircToken, CloudConfigStore::ircAccount,
            new File(Client.INSTANCE.getMainDir(), "cloud-cache"));
         instance.guarded = true;
      }

      return instance;
   }

  /** gametest 用：让 ClickGUI 换成指向假服务端、带测试账号的实例。 */
   public static synchronized void replaceForTest(CloudConfigStore store) {
      instance = store;
   }

  /** 独立实例（自测用）。token / account 每次请求时读取，登录状态变了不用重建。 */
   public CloudConfigStore(String server, Supplier<String> token, Supplier<String> account, File cacheDir) {
      this.server = server;
      this.token = token;
      this.account = account;
      this.cacheDir = cacheDir;
   }

   private static String ircToken() {
      IRC irc = IRC.get();
      return irc == null ? null : irc.getAuth().getToken();
   }

   private static String ircAccount() {
      IRC irc = IRC.get();
      return irc == null ? null : irc.getAuth().getUsername();
   }

  /** 走 IRC 的网站登录（浏览器授权，同 .irc login）。返回是否已开始。 */
   public static boolean startLogin() {
      IRC irc = IRC.get();
      if (irc == null) {
         return false;
      }

      irc.login();
      return true;
   }

  /** IRC 那边正在等浏览器授权。 */
   public static boolean loggingIn() {
      IRC irc = IRC.get();
      return irc != null && irc.getAuth().isLoggingIn();
   }

  // ---------------------------------------------------------------- 账号

   public static boolean validName(String name) {
      return name != null && NAME.matcher(name).matches();
   }

  /** 作者名只用于显示：1–64 个字符，不含控制字符和 § 颜色码。 */
   static boolean validAuthor(String by) {
      if (by == null || by.isEmpty() || by.length() > 64) {
         return false;
      }

      for (int i = 0; i < by.length(); i++) {
         char c = by.charAt(i);
         if (Character.isISOControl(c) || c == '§') {
            return false;
         }
      }

      return true;
   }

   public boolean loggedIn() {
      String t = this.token.get();
      return t != null && !t.isEmpty();
   }

  /** 当前网站账号名（显示和判断“我的”用；没登录为 null）。 */
   public String account() {
      return this.loggedIn() ? this.account.get() : null;
   }

  /**
  * 发布用的归属密钥：第一次用到时随机生成，存在 {@code cacheDir/secret.txt}，之后一直复用。
  * 不依赖登录 —— 没账号的人也能发布和下架自己的东西，别人拿不到这个值就删不掉。
  */
   public String secret() {
      String s = this.secret;
      if (s != null && s.length() == 32) {
         return s;
      }

      synchronized (this) {
         if (this.secret != null && this.secret.length() == 32) {
            return this.secret;
         }

         File f = new File(this.cacheDir, "secret.txt");
         try {
            if (f.isFile()) {
               String read = Files.readString(f.toPath(), StandardCharsets.UTF_8).trim().toLowerCase(Locale.ROOT);
               if (read.matches("[0-9a-f]{32}")) {
                  this.secret = read;
                  return read;
               }
            }
         } catch (IOException ignored) {
         }

         String made = UUID.randomUUID().toString().replace("-", "");
         this.secret = made;
         try {
            Files.createDirectories(this.cacheDir.toPath());
            writeAtomic(f.toPath(), made.getBytes(StandardCharsets.UTF_8));
         } catch (IOException e) {
            Client.LOGGER.warn("[OnlineConfig] could not persist the publish secret: {}", e.toString());
         }

         return made;
      }
   }

  /** 发布时显示的作者名：登录了就是账号名，没登录统一显示为 Anonymous。 */
   public String author() {
      String me = this.account();
      return me == null || me.isBlank() ? ANONYMOUS : me;
   }

   public boolean isMine(Entry e) {
      String me = this.author();
      return me != null && !me.isEmpty() && e.by.equalsIgnoreCase(me);
   }

   public String server() {
      return this.server;
   }

   public Status status() {
      return this.status;
   }

   public String lastError() {
      return this.lastError;
   }

  /** 本地内存里的索引（按时间倒序，已校验）。排序 / 搜索 / 过滤全部在这份列表上做。 */
   public List<Entry> entries() {
      return this.index;
   }

  /** 按分享码（id 前缀，至少 8 位）或名字找；同名时优先自己的。 */
   public Entry find(String nameOrId) {
      if (nameOrId == null || nameOrId.isEmpty()) {
         return null;
      }

      String key = nameOrId.toLowerCase(Locale.ROOT);
      Entry own = null;
      Entry any = null;
      for (Entry e : this.index) {
         if (key.length() >= 8 && e.id.startsWith(key)) {
            return e;
         }

         if (e.name.equalsIgnoreCase(nameOrId)) {
            if (this.isMine(e) && own == null) {
               own = e;
            } else if (any == null) {
               any = e;
            }
         }
      }

      return own != null ? own : any;
   }

  /**
  * 服务地址只接受 https，或者本机回环地址上的 http（开发 / 自测）：token 走明文会泄露。
  * 返回规范化后的地址（去掉结尾 /），不合格返回 null。
  */
   public static String normalizeServer(String url) {
      if (url == null) {
         return null;
      }

      try {
         URI uri = URI.create(url.trim());
         String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
         String host = uri.getHost();
         if (host == null || uri.getUserInfo() != null || uri.getQuery() != null || uri.getFragment() != null) {
            return null;
         }

         boolean loopback = host.equals("localhost") || host.equals("127.0.0.1") || host.equals("[::1]");
         if (!scheme.equals("https") && !(scheme.equals("http") && loopback)) {
            return null;
         }

         String s = uri.toString();
         while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
         }

         return s;
      } catch (IllegalArgumentException e) {
         return null;
      }
   }

  /**
  * 走 {@link NetHttp}：跟随系统代理；直连时所有 Cloudflare 地址并发尝试（国内常有一个 IP 不通，
  * JDK HttpClient 只连第一个，于是部分配置永远加载不出来）。
  */
   private CompletableFuture<NetHttp.Response> send(String method, String path, Map<String, String> extra, byte[] body) {
      Map<String, String> h = new LinkedHashMap<>();
      h.put("User-Agent", "EdMoonlight-CloudConfig");
      if (path.startsWith("/cfg/upload/")) {
  // token 只发给上传接口，读公开内容不带
         h.put("Authorization", "Bearer " + this.token.get());
      }

      if (extra != null) {
         h.putAll(extra);
      }

      return NetHttp.sendAsync(method, URI.create(this.server + path), h, body, REQUEST_TIMEOUT);
   }

  // ---------------------------------------------------------------- 拉取（三级）

  /**
  * 打开市场时调用：最多 1 个约 20 字节的 rev 请求（10 秒内重复调用不发请求）；rev 变了才拉索引。
  * 浏览不需要登录。结果：索引是否有变化。永不异常完成。
  */
   public CompletableFuture<Boolean> refresh() {
      return this.refresh(false);
   }

  /** force：忽略 10 秒节流（Refresh 按钮）。仍然带 If-None-Match，没变化时服务端回 304。 */
   public synchronized CompletableFuture<Boolean> refresh(boolean force) {
      this.loadCacheOnce();
      if (this.guarded && !wtf.moonlight.auth.OnlineGuard.check("在线配置")) {
         this.status = Status.OFFLINE;
         this.lastError = wtf.moonlight.auth.OnlineGuard.hint("在线配置");
         return CompletableFuture.completedFuture(false);
      }

      if (this.inflight != null && !this.inflight.isDone()) {
         return this.inflight;
      }

      if (!force && this.status != Status.IDLE && System.currentTimeMillis() - this.revCheckedAt < REV_MAX_AGE_MS) {
         return CompletableFuture.completedFuture(false);
      }

      if (this.status == Status.IDLE) {
         this.status = Status.LOADING;
      }

      this.inflight = this.fetchRev().thenCompose(changed -> changed ? this.fetchIndex() : CompletableFuture.completedFuture(false)).handle((changed, err) -> {
         this.revCheckedAt = System.currentTimeMillis();
         if (err != null) {
            this.status = Status.OFFLINE;
            this.lastError = describe(err);
            return false;
         }

         this.status = Status.ONLINE;
         return changed;
      });
      return this.inflight;
   }

  /** 第一级：GET /cfg/rev（If-None-Match）。返回 rev 是否与本地不同。 */
   private CompletableFuture<Boolean> fetchRev() {
      Map<String, String> h = this.revEtag != null ? Map.of("If-None-Match", this.revEtag) : null;
      return this.send("GET", "/cfg/rev", h, null).thenApply(resp -> {
         if (resp.status() == 304) {
            return false;
         }

         if (resp.status() != 200) {
            throw new HttpStatus(resp.status());
         }

         String body = resp.text().trim();
         if (body.length() > 64) {
            throw new HttpStatus(-2);
         }

         this.revEtag = resp.header("ETag").orElse(null);
         boolean changed = !body.equals(this.rev) || this.index.isEmpty() && this.indexEtag == null;
         this.rev = body;
         this.writeCache("rev.txt", body);
         return changed;
      });
   }

  /** 第二级：GET /cfg/index.jsonl（If-None-Match）。304 = 用缓存。 */
   private CompletableFuture<Boolean> fetchIndex() {
      Map<String, String> h = this.indexEtag != null && !this.index.isEmpty() ? Map.of("If-None-Match", this.indexEtag) : null;
      return this.send("GET", "/cfg/index.jsonl", h, null).thenApply(resp -> {
         if (resp.status() == 304) {
            return false;
         }

         if (resp.status() != 200) {
            throw new HttpStatus(resp.status());
         }

         String text = resp.text();
         this.index = parseIndex(text);
         this.indexEtag = resp.header("ETag").orElse(null);
         this.writeCache("index.jsonl", text);
         this.writeCache("index.etag", this.indexEtag == null ? "" : this.indexEtag);
         return true;
      });
   }

  /** 逐行解析，坏行跳过；同一作者同名只留最新；按时间倒序。 */
   static List<Entry> parseIndex(String body) {
      Map<String, Entry> latest = new LinkedHashMap<>();
      for (String line : body.split("\n")) {
         if (line.isBlank()) {
            continue;
         }

         Entry e = Entry.parse(line);
         if (e != null) {
            String key = e.by.toLowerCase(Locale.ROOT) + "/" + e.name.toLowerCase(Locale.ROOT);
            Entry old = latest.get(key);
            if (old == null || e.time >= old.time) {
               latest.put(key, e);
            }
         }
      }

      List<Entry> list = new ArrayList<>(latest.values());
      list.sort((a, c) -> Long.compare(c.time, a.time));
      return Collections.unmodifiableList(list);
   }

  /** 第三级：配置体。先查磁盘缓存（按哈希校验），再 GET；哈希不符或不是 JSON 对象就整份丢弃。不需要登录。 */
   public CompletableFuture<JsonObject> fetchEntry(String id) {
      if (id == null || !HASH.matcher(id).matches()) {
         return CompletableFuture.failedFuture(new IllegalArgumentException("分享码不合法"));
      }

      if (this.guarded && !wtf.moonlight.auth.OnlineGuard.check("在线配置")) {
         return CompletableFuture.failedFuture(new wtf.moonlight.auth.OnlineGuard.LoginRequiredException("在线配置"));
      }

      File cached = new File(this.cacheDir, "b/" + id + ".json");
      if (cached.isFile()) {
         try {
            JsonObject parsed = parsePayload(Files.readAllBytes(cached.toPath()), id);
            if (parsed != null) {
               return CompletableFuture.completedFuture(parsed);
            }
         } catch (IOException ignored) {
         }

         cached.delete();
      }

      return this.send("GET", "/cfg/b/" + id.substring(0, 2) + "/" + id + ".json", null, null).thenApply(resp -> {
         if (resp.status() != 200) {
            throw new HttpStatus(resp.status());
         }

         JsonObject parsed = parsePayload(resp.body(), id);
         if (parsed == null) {
            throw new IllegalStateException("配置内容校验失败");
         }

         try {
            writeAtomic(cached.toPath(), resp.body());
         } catch (IOException ignored) {
         }

         return parsed;
      });
   }

  /** 大小、哈希、JSON 结构都对才返回；否则 null。 */
   static JsonObject parsePayload(byte[] bytes, String expectedId) {
      if (bytes == null || bytes.length == 0 || bytes.length > MAX_BYTES) {
         return null;
      }

      if (expectedId != null && !expectedId.equals(sha256(bytes))) {
         return null;
      }

      try {
         JsonElement e = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
         if (!e.isJsonObject()) {
            return null;
         }

         JsonObject o = e.getAsJsonObject();
         if (!o.has("modules") || !o.get("modules").isJsonObject()) {
            return null;
         }

         if (o.has("widgets") && !o.get("widgets").isJsonObject()) {
            return null;
         }

         return o;
      } catch (RuntimeException ex) {
         return null;
      }
   }

  // ---------------------------------------------------------------- 试用 / 收藏 / 发布 / 下架

  /** 试用：把下载的配置应用到内存（主线程调用）。只写 ModuleConfig + WidgetConfig 两部分，不写盘。 */
   public static void apply(JsonObject payload) {
      ConfigManager cm = Client.INSTANCE.getConfigManager();
      // 按键是本机习惯，不该被别人的配置改掉。发布时已经剥掉了 Key 字段，这里再兜一层：
      // 存量配置（12-08 之前发布的）里还带着 Key，应用完直接还原回来。
      java.util.Map<String, Integer> keys = new java.util.HashMap<>();
      for (wtf.moonlight.module.Module m : Client.INSTANCE.getModuleManager().getModules()) {
         keys.put(m.getName(), m.getKeyBind());
      }

      new ModuleConfig(cm.getCurrentConfig()).loadConfig(payload.getAsJsonObject("modules"));
      if (payload.has("widgets")) {
         new WidgetConfig("elements").loadConfig(payload.getAsJsonObject("widgets"));
      }

      for (wtf.moonlight.module.Module m : Client.INSTANCE.getModuleManager().getModules()) {
         Integer k = keys.get(m.getName());
         if (k != null && m.getKeyBind() != k) {
            m.setKeyBind(k);
         }
      }
   }

  /**
  * 收藏：把下载的配置存成本地配置 configs/&lt;name&gt;.json（只有模块部分；HUD 布局是全局的，不覆盖）。
  * 不覆盖已有文件，重名时加 -2、-3…；返回实际写入的名字。
  */
   public static String saveLocal(JsonObject payload, String name) throws IOException {
      if (!validName(name)) {
         throw new IOException("名字不合法");
      }

      File dir = Client.INSTANCE.getConfigDir();
      String target = name;
      for (int i = 2; new File(dir, target + ".json").exists() || target.equalsIgnoreCase("elements") || target.equalsIgnoreCase("account"); i++) {
         target = name + "-" + i;
      }

      // 收藏的也是别人的设置，同样不带按键：本机按键不该被一份云配置改掉。
      JsonObject mods = payload.getAsJsonObject("modules").deepCopy();
      for (String key : mods.keySet()) {
         JsonElement e = mods.get(key);
         if (e.isJsonObject()) {
            e.getAsJsonObject().remove("Key");
         }
      }

      byte[] bytes = PRETTY.toJson(mods).getBytes(StandardCharsets.UTF_8);
      Files.write(new File(dir, target + ".json").toPath(), bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
      return target;
   }

  /**
  * 某个本地配置 → 发布用的字节（主线程调用）。正在用的配置取内存状态，其他取磁盘文件。
  * 白名单：只有 modules（这份配置）与 widgets（当前 HUD 布局）。
  */
   public static byte[] snapshotLocal(String name) throws IOException {
      return snapshotLocal(name, name, "");
   }

  /** 同上，发布名与本地名可以不同；desc 是一行简介（最多 {@link #DESC_MAX} 字，去掉颜色码和控制字符），存在配置体里。 */
   public static byte[] snapshotLocal(String name, String publishName, String desc) throws IOException {
      ConfigManager cm = Client.INSTANCE.getConfigManager();
      JsonObject modules;
      if (name.equalsIgnoreCase(cm.getCurrentConfig())) {
         modules = new ModuleConfig(name).saveConfig();
      } else {
         File f = new File(Client.INSTANCE.getConfigDir(), name + ".json");
         if (!f.isFile()) {
            throw new IOException("本地没有这个配置");
         }

         if (f.length() > MAX_BYTES) {
            throw new IOException("配置超过 256 KB");
         }

         JsonElement e;
         try {
            e = JsonParser.parseString(Files.readString(f.toPath(), StandardCharsets.UTF_8));
         } catch (RuntimeException ex) {
            throw new IOException("本地配置文件已损坏");
         }

         if (!e.isJsonObject()) {
            throw new IOException("本地配置文件已损坏");
         }

         modules = e.getAsJsonObject();
      }

      JsonObject o = new JsonObject();
      o.addProperty("v", 1);
      o.addProperty("name", publishName);
      String d = cleanDesc(desc);
      if (!d.isEmpty()) {
         o.addProperty("desc", d);
      }

      // 发布出去的配置不带按键：按键是每台机器自己的习惯，别人应用时不该被改掉。
      for (String key : modules.keySet()) {
         JsonElement e = modules.get(key);
         if (e.isJsonObject()) {
            e.getAsJsonObject().remove("Key");
         }
      }

      o.addProperty("by", get().author());
      o.add("modules", modules);
      o.add("widgets", new WidgetConfig("elements").saveConfig());
      return GSON.toJson(o).getBytes(StandardCharsets.UTF_8);
   }

   public static final int DESC_MAX = 80;

  /** 简介：去掉 § 颜色码、控制字符和首尾空白，最多 DESC_MAX 字。 */
   public static String cleanDesc(String desc) {
      if (desc == null) {
         return "";
      }

      StringBuilder sb = new StringBuilder();
      for (int i = 0; i < desc.length() && sb.length() < DESC_MAX; i++) {
         char c = desc.charAt(i);
         if (c == '§') {
            i++;
         } else if (!Character.isISOControl(c)) {
            sb.append(c);
         }
      }

      return sb.toString().trim();
   }

  /** 配置体里的简介（别人写的，显示前同样清理）。 */
   public static String descOf(JsonObject payload) {
      return payload.has("desc") && payload.get("desc").isJsonPrimitive() ? cleanDesc(payload.get("desc").getAsString()) : "";
   }

  /** 不能直接当市场名字的本地名（空格、点等）换成 _，截到 32 字。 */
   public static String suggestName(String local) {
      StringBuilder sb = new StringBuilder();
      for (int i = 0; i < local.length() && sb.length() < 32; i++) {
         String c = local.substring(i, i + 1);
         sb.append(NAME.matcher(c).matches() ? c : "_");
      }

      return sb.length() == 0 ? "config" : sb.toString();
   }

  // ---------------------------------------------------------------- 试用（可撤销，永不写盘）

   private static Entry trialEntry;
   private static JsonObject trialBackupModules;
   private static JsonObject trialBackupWidgets;

  /** 正在试用的市场配置；没有为 null。 */
   public static Entry trial() {
      return trialEntry;
   }

  /**
  * 试用（主线程）：第一次试用前记下当前模块与 HUD 状态，之后连续试用别的也只回到最初那份。
  * 试用期间 ConfigManager 存盘时写的是记下的原状态（{@link #trialOverride}），所以试用永远不会落盘。
  */
   public static void startTrial(Entry e, JsonObject payload) {
      if (trialEntry == null) {
         trialBackupModules = new ModuleConfig(Client.INSTANCE.getConfigManager().getCurrentConfig()).saveConfig();
         trialBackupWidgets = new WidgetConfig("elements").saveConfig();
      }

  // 先标记再应用：应用到一半抛异常时调用方仍能 revertTrial 回到原状态
      trialEntry = e;
      apply(payload);
   }

  /** 撤销试用：回到试用前的状态。没有试用时返回 false。 */
   public static boolean revertTrial() {
      if (trialEntry == null) {
         return false;
      }

      new ModuleConfig(Client.INSTANCE.getConfigManager().getCurrentConfig()).loadConfig(trialBackupModules);
      new WidgetConfig("elements").loadConfig(trialBackupWidgets);
      clearTrial();
      return true;
   }

  /** 留下试用的配置：存成本地配置并切过去（原来的本地配置文件不变）。返回本地名。 */
   public static String keepTrial(JsonObject payload) throws IOException {
      if (trialEntry == null) {
         throw new IOException("没有正在试用的配置");
      }

      String saved = saveLocal(payload, trialEntry.name());
      clearTrial();
      Client.INSTANCE.getConfigManager().setCurrentConfig(saved);
      Client.INSTANCE.getConfigManager().saveConfig(Client.INSTANCE.getConfigManager().getSetting());
      Client.INSTANCE.getConfigManager().saveConfig(Client.INSTANCE.getConfigManager().getElements());
      return saved;
   }

  /** 结束试用但不回退（加载 / 保存了本地配置，内存已经是用户想要的状态）。 */
   public static void discardTrial() {
      clearTrial();
   }

   private static void clearTrial() {
      trialEntry = null;
      trialBackupModules = null;
      trialBackupWidgets = null;
   }

  /** 试用期间存盘：当前模块配置与 HUD 布局写试用前的状态；其他情况返回 null（照常保存）。 */
   static JsonObject trialOverride(Config config) {
      if (trialEntry == null) {
         return null;
      }

      ConfigManager cm = Client.INSTANCE.getConfigManager();
      if (config instanceof ModuleConfig && config.getName().equalsIgnoreCase(cm.getCurrentConfig())) {
         return trialBackupModules;
      }

      if (config instanceof WidgetConfig && config.getName().equals("elements")) {
         return trialBackupWidgets;
      }

      return null;
   }

  /**
  * 发布：校验 ≤ 256 KB 且能解析 → 算 SHA-256 → HEAD 公共地址命中 200 就跳过 PUT → 更新自己的 inbox。
  * bytes 由 {@link #snapshotLocal} 在主线程生成。
  */
   public CompletableFuture<Entry> upload(String name, byte[] bytes) {
      if (!validName(name)) {
         return CompletableFuture.failedFuture(new IllegalArgumentException("名字只能是 1–32 个字母、数字、汉字、_、-"));
      }

      if (bytes.length > MAX_BYTES) {
         return CompletableFuture.failedFuture(new IllegalArgumentException("配置超过 256 KB（" + bytes.length / 1024 + " KB）"));
      }

      if (parsePayload(bytes, null) == null) {
         return CompletableFuture.failedFuture(new IllegalArgumentException("配置不是合法 JSON"));
      }

      String id = sha256(bytes);
      String rel = id.substring(0, 2) + "/" + id + ".json";
      Entry entry = new Entry(id, name, this.author(), bytes.length, System.currentTimeMillis() / 1000L);
  // 内容存进“我自己的目录”，索引由服务端 cron 扫目录生成。不再读写自己的条目表，
  // 所以一次读失败不可能覆盖掉历史条目；内容寻址让重复发布变成幂等操作。
      return this.send("PUT", "/cfg/upload/b/" + this.secret() + "/" + rel, Map.of("Content-Type", "application/json"), bytes).thenApply(r -> {
         expect2xx(r);
         try {
            writeAtomic(new File(this.cacheDir, "b/" + id + ".json").toPath(), bytes);
         } catch (IOException ignored) {
         }

         this.mergeLocal(entry, null);
         return entry;
      });
   }

  /** 下架：删掉自己在服务端的那份内容。路径带自己的密钥，所以只会删到自己的。 */
   public CompletableFuture<Boolean> delete(String name) {
      if (!validName(name)) {
         return CompletableFuture.failedFuture(new IllegalArgumentException("名字不合法"));
      }

      Entry mine = null;
      for (Entry e : this.index) {
         if (this.isMine(e) && e.name().equalsIgnoreCase(name)) {
            mine = e;
         }
      }

      if (mine == null) {
         return CompletableFuture.completedFuture(false);
      }

      String rel = mine.id().substring(0, 2) + "/" + mine.id() + ".json";
      return this.send("DELETE", "/cfg/upload/b/" + this.secret() + "/" + rel, null, null).thenApply(r -> {
         if (r.status() != 404) {
            expect2xx(r);
         }

         this.mergeLocal(null, name);
         return true;
      });
   }

  /** 服务端每分钟才重建索引：发布 / 下架后先在本地索引里反映出来。 */
   private synchronized void mergeLocal(Entry added, String removedName) {
      List<Entry> list = new ArrayList<>(this.index);
      String n = added != null ? added.name : removedName;
      list.removeIf(e -> this.isMine(e) && e.name.equalsIgnoreCase(n));
      if (added != null) {
         list.add(0, added);
      }

      this.index = Collections.unmodifiableList(list);
   }

  /** 分享码：id 前 12 位，别人 .config get &lt;分享码&gt; 即可。 */
   public static String shareCode(Entry e) {
      return e.id.substring(0, 12);
   }

  // ---------------------------------------------------------------- 缓存 / 工具

   private synchronized void loadCacheOnce() {
      if (this.cacheLoaded) {
         return;
      }

      this.cacheLoaded = true;
      try {
         Path idx = new File(this.cacheDir, "index.jsonl").toPath();
         if (Files.isRegularFile(idx)) {
            this.index = parseIndex(Files.readString(idx, StandardCharsets.UTF_8));
            Path etag = new File(this.cacheDir, "index.etag").toPath();
            String tag = Files.isRegularFile(etag) ? Files.readString(etag, StandardCharsets.UTF_8).trim() : "";
            this.indexEtag = tag.isEmpty() ? null : tag;
         }

         Path revFile = new File(this.cacheDir, "rev.txt").toPath();
         if (Files.isRegularFile(revFile) && !this.index.isEmpty()) {
            this.rev = Files.readString(revFile, StandardCharsets.UTF_8).trim();
         }
      } catch (IOException | RuntimeException e) {
         this.index = List.of();
      }
   }

   private void writeCache(String name, String content) {
      try {
         writeAtomic(new File(this.cacheDir, name).toPath(), content.getBytes(StandardCharsets.UTF_8));
      } catch (IOException ignored) {
      }
   }

   private static void writeAtomic(Path target, byte[] bytes) throws IOException {
      Files.createDirectories(target.getParent());
      Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
      Files.write(tmp, bytes);
      try {
         Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
      } catch (IOException e) {
         Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
      }
   }

   public static String sha256(byte[] bytes) {
      try {
         return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
      } catch (NoSuchAlgorithmException e) {
         throw new IllegalStateException(e);
      }
   }

  /** 非 2xx 抛 HttpStatus。401 带 WWW-Authenticate: Basic 说明服务器还是旧的账号密码版，不是登录失效。 */
   private static void expect2xx(NetHttp.Response r) {
      int code = r.status();
      if (code / 100 != 2) {
         boolean legacy = code == 401 && r.header("WWW-Authenticate").orElse("").regionMatches(true, 0, "Basic", 0, 5);
         if (code == 401 && !legacy) {
  // 网站不再认这个 token：全局登出，界面提示重新登录
            wtf.moonlight.auth.AuthService.get().invalidate("登录已失效，请重新登录");
         }
         throw new HttpStatus(legacy ? -401 : code);
      }
   }

  /** 给用户看的错误说明。 */
   public static String describe(Throwable t) {
      Throwable c = t instanceof CompletionException && t.getCause() != null ? t.getCause() : t;
      if (c instanceof HttpStatus hs) {
         return switch (hs.code) {
            case 401 -> "登录已失效，请重新登录 (401)";
            case -401 -> "服务器还没升级到 IRC 登录，暂时不能发布 (401 Basic)";
            case 403 -> "账号被禁用或没有权限 (403)";
            case 404 -> "不存在 (404)";
            case 413 -> "配置太大 (413)";
            case -2 -> "服务端返回格式不对";
            default -> "服务端错误 (" + hs.code + ")";
         };
      }

      if (c instanceof java.net.http.HttpTimeoutException) {
         return "连接超时";
      }

      if (c instanceof java.net.ConnectException || c instanceof java.nio.channels.UnresolvedAddressException) {
         return "无法连接服务器";
      }

      String msg = c.getMessage();
      return msg == null || msg.isEmpty() ? c.getClass().getSimpleName() : msg;
   }

  /** 非 2xx 状态码。 */
   public static final class HttpStatus extends RuntimeException {
      public final int code;

      HttpStatus(int code) {
         super("HTTP " + code, null, false, false);
         this.code = code;
      }
   }
}
