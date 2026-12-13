// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core;



import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import wtf.moonlight.music.core.api.DeviceCookies;
import wtf.moonlight.music.core.api.DirectNeteaseApi;
import wtf.moonlight.music.core.api.JdkHttpTransport;
import wtf.moonlight.music.core.api.NeteaseApi;
import wtf.moonlight.music.core.auth.LoginManager;
import wtf.moonlight.music.core.auth.SessionStore;
import wtf.moonlight.music.core.cache.ImageCache;
import wtf.moonlight.music.core.config.MusicConfig;
import wtf.moonlight.music.core.lyric.LyricStore;
import wtf.moonlight.music.core.player.AudioEngine;
import wtf.moonlight.music.core.player.PlayerController;

/**
 * 音乐模块门面。init 之前 get() 返回 null，调用方（Island、命令、热键）都要判空：初始化失败时客户端照常运行，只是没有音乐功能。
 */
public final class MusicCore {
   private static final Logger LOGGER = LogManager.getLogger("MoonlightMusic");
   private static volatile MusicCore instance;
   private final ExecutorService io;
   private final ScheduledExecutorService scheduler;
   private final JdkHttpTransport transport;
   private final DirectNeteaseApi api;
   private final LoginManager login;
   private final AudioEngine engine;
   private final PlayerController player;
   private final ImageCache images;
   private final MusicConfig config;
   private final LyricStore lyrics;

   private MusicCore(Path dir) {
      this.io = Executors.newCachedThreadPool(daemon("Moonlight-Music-IO"));
      this.scheduler = Executors.newSingleThreadScheduledExecutor(daemon("Moonlight-Music-Timer"));
      this.config = MusicConfig.load(dir.resolve("config.json"));
      this.transport = new JdkHttpTransport(this.io, DeviceCookies.loadOrCreate(dir.resolve("device.json")));
      this.api = new DirectNeteaseApi(this.transport);
      this.login = new LoginManager(this.api, this.transport.cookies(), new SessionStore(dir), this.scheduler, LoginManager.POLL_MS);
      this.api.setUnauthorizedListener(this.login::onUnauthorized);
      this.engine = new AudioEngine();
      this.engine.start();
      this.player = new PlayerController(this.api, this.engine, this.login::isLoggedIn);
      this.player.setVolume(this.config.volume);
      this.player.setMode(this.config.mode);
      this.player.setQuality(this.config.defaultQuality);
      this.images = new ImageCache(this.io);
      this.lyrics = new LyricStore(this.api);
      this.player.addTrackListener(() -> {
         var song = this.player.snapshot().song();
         this.lyrics.request(song == null ? 0L : song.id());
      });
      if (this.config.autoLogin) {
         this.login.restore();
      }
   }

  /** dir = EdMoonlight/music。重复调用无效果。 */
   public static synchronized void init(Path dir) {
      if (instance != null) {
         return;
      }

      try {
         instance = new MusicCore(dir);
         LOGGER.info("Music core initialized at {}", dir);
      } catch (Throwable t) {
         LOGGER.error("Music core failed to initialize; music features are disabled", t);
      }
   }

   public static MusicCore get() {
      return instance;
   }

   public static synchronized void shutdown() {
      MusicCore core = instance;
      if (core == null) {
         return;
      }

      instance = null;
      core.config.volume = core.player.volume();
      core.config.mode = core.player.mode();
      core.config.save();
      core.engine.shutdown();
      core.scheduler.shutdownNow();
      core.io.shutdownNow();
   }

   private static ThreadFactory daemon(String name) {
      AtomicInteger n = new AtomicInteger();
      return r -> {
         Thread t = new Thread(r, name + "-" + n.incrementAndGet());
         t.setDaemon(true);
         return t;
      };
   }

   public NeteaseApi api() {
      return this.api;
   }

   public LoginManager login() {
      return this.login;
   }

   public PlayerController player() {
      return this.player;
   }

   public ImageCache images() {
      return this.images;
   }

   public LyricStore lyrics() {
      return this.lyrics;
   }

   public MusicConfig config() {
      return this.config;
   }
}
