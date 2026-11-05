package wtf.moonlight;

import com.cubk.EventManager;
import java.io.File;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import wtf.moonlight.command.CommandManager;
import wtf.moonlight.component.BackgroundProcess;
import wtf.moonlight.component.BadPacketsComponent;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.component.FallDistanceComponent;
import wtf.moonlight.component.FreeLookComponent;
import wtf.moonlight.component.PingSpoofComponent;
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.component.StuckComponent;
import wtf.moonlight.config.ConfigManager;
import wtf.moonlight.config.impl.friend.FriendManager;
import wtf.moonlight.gui.click.dropdown.DropdownGUI;
import wtf.moonlight.gui.widget.WidgetManager;
import wtf.moonlight.hook.ClientHookHandler;
import wtf.moonlight.hook.Hooks;
import wtf.moonlight.module.ModuleManager;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.display.island.IslandManager;
import wtf.moonlight.util.DiscordInfo;
import wtf.moonlight.util.player.RotationUtil;
import wtf.moonlight.util.render.engine.BlurEngine;
import wtf.moonlight.util.render.engine.Draw3D;
import wtf.moonlight.util.render.engine.MoonPipelines;

public class Client {
   public static final Logger LOGGER = LogManager.getLogger(Client.class);
   public static final Client INSTANCE = new Client();
   public final String clientName = "EdMoonlight";
   /** 资源命名空间：jar 内字体/贴图都在 assets/moonlight/ 下（1.8 时在 assets/minecraft/moonlight/）。 */
   public static final String RESOURCE_ID = "moonlight";
   /** 游戏目录下的数据目录名（配置、KillSay 等）。NextGen 与 1.8 版分开存放。 */
   public static final String DATA_DIR = "EdMoonlight-NextGen";
   public final String version = "NextGen";
   private File mainDir;
   private File configDir;
   private File killSayDir;
   private File spammerDir;
   private File autoPlayDir;
   private EventManager eventManager;
   private ModuleManager moduleManager;
   private ConfigManager configManager;
   private WidgetManager widgetManager;
   private CommandManager commandManager;
   private FriendManager friendManager;
   private IslandManager islandManager;
   private DropdownGUI dropdownGUI;
   private DiscordInfo discordRP;
   private boolean loaded;
   private Path dataFolder;

   /** Identifier in the client's resource namespace, e.g. {@code id("texture/logo.png")}. */
   public static Identifier id(String path) {
      return Identifier.fromNamespaceAndPath(RESOURCE_ID, path);
   }

   public static String getCustomClientName() {
      return INSTANCE.getModuleManager().getModule(Interface.class).clientName.getValue();
   }

   /** Called from the Minecraft constructor before resources load: registers render pipelines and the event bus. */
   public void bootstrap() {
      MoonPipelines.bootstrap();
      wtf.moonlight.util.render.entity.EntityFx.bootstrap();
      // touch the classes so their pipelines are registered before the first shader reload
      Draw3D.depthTest(false);
      BlurEngine.setStrength(3);
      this.eventManager = new EventManager();
      ClientHookHandler handler = new ClientHookHandler();
      this.eventManager.register(handler);
      Hooks.install(this.eventManager, handler);
   }

   public void init() {
      this.loaded = false;
      LOGGER.info("Client starting up...");
      long start = System.currentTimeMillis();
      this.setupMainDirectory();
      LOGGER.info("Initializing managers...");
      this.moduleManager = new ModuleManager();
      this.widgetManager = new WidgetManager();
      this.configManager = new ConfigManager();
      this.commandManager = new CommandManager();
      this.friendManager = new FriendManager();
      this.islandManager = new IslandManager();
      this.dropdownGUI = new DropdownGUI();
      // 网易云音乐核心：EdMoonlight-NextGen/music；失败只禁用音乐功能，不影响启动
      wtf.moonlight.music.core.MusicCore.init(new File(this.mainDir, "music").toPath().toAbsolutePath());
      this.registerEventHandlers();
      this.setupDiscordRPC();
      this.loaded = true;
      this.dataFolder = this.mainDir.toPath().toAbsolutePath();
      Minecraft.getInstance().getWindow().setTitle(getCustomClientName());
      LOGGER.info("Finished loading in {} seconds.", (float)(System.currentTimeMillis() - start) / 1000.0F);
   }

   private void registerEventHandlers() {
      LOGGER.info("Registering...");
      this.eventManager.register(new BackgroundProcess());
      this.eventManager.register(new RotationUtil());
      this.eventManager.register(new FallDistanceComponent());
      this.eventManager.register(new BadPacketsComponent());
      this.eventManager.register(new PingSpoofComponent());
      this.eventManager.register(new StuckComponent());
      this.eventManager.register(new FreeLookComponent());
      this.eventManager.register(new BlinkComponent());
      this.eventManager.register(new SpoofSlotComponent());
      this.eventManager.register(new wtf.moonlight.component.BlockRateComponent());
      this.eventManager.register(new wtf.moonlight.component.TargetBlockRate());
      this.eventManager.register(new wtf.moonlight.component.EntityTickComponent());
      this.eventManager.register(new wtf.moonlight.component.RiseModeComponent());
      this.eventManager.register(new wtf.moonlight.component.GrimPlaceComponent());
      this.eventManager.register(new wtf.moonlight.component.LowEndOptimizerComponent());
      this.eventManager.register(new wtf.moonlight.music.hotkey.MusicHotkeys());
   }

   private void setupMainDirectory() {
      File gameDir = Minecraft.getInstance().gameDirectory;
      this.mainDir = new File(gameDir, DATA_DIR);
      this.configDir = new File(this.mainDir, "configs");
      this.killSayDir = new File(this.mainDir, "killsay");
      this.spammerDir = new File(this.mainDir, "spammer");
      this.autoPlayDir = new File(this.mainDir, "autoplay");
      if (!this.mainDir.exists()) {
         if (this.mainDir.mkdirs()) {
            LOGGER.info("Created main directory at {}", this.mainDir.getAbsolutePath());
         } else {
            LOGGER.warn("Failed to create main directory at {}", this.mainDir.getAbsolutePath());
         }

         Minecraft.getInstance().options.getSoundSourceOptionInstance(SoundSource.MUSIC).set(0.0);
      } else {
         LOGGER.info("Main directory already exists at {}", this.mainDir.getAbsolutePath());
      }

      // 首次启动：导入 1.8 EdMoonlight 的配置、HUD 布局、账号、KillSay 等（只做一次）
      wtf.moonlight.config.LegacyImport.run(gameDir, this.mainDir);
      this.dataFolder = this.mainDir.toPath().toAbsolutePath();
      for (File dir : new File[]{this.configDir, this.killSayDir, this.spammerDir, this.autoPlayDir}) {
         if (!dir.exists() && !dir.mkdirs()) {
            LOGGER.warn("Failed to create directory at {}", dir.getAbsolutePath());
         }
      }
   }

   private void setupDiscordRPC() {
      try {
         this.discordRP = new DiscordInfo();
         this.discordRP.init();
         LOGGER.info("Discord Rich Presence initialized.");
      } catch (Throwable var2) {
         LOGGER.error("Failed to set up Discord RPC.", var2);
      }
   }

   public void onStop() {
      if (this.discordRP != null) {
         this.discordRP.stop();
         LOGGER.info("Discord Rich Presence stopped.");
      }

      if (this.configManager != null) {
         this.configManager.saveConfigs();
         LOGGER.info("All configurations saved.");
      }

      try {
         wtf.moonlight.music.core.MusicCore.shutdown();
      } catch (Throwable t) {
         LOGGER.warn("Music core shutdown failed", t);
      }
   }

   public String getClientName() {
      return this.clientName;
   }

   public String getVersion() {
      return this.version;
   }

   public File getMainDir() {
      return this.mainDir;
   }

   public File getConfigDir() {
      return this.configDir;
   }

   public File getKillSayDir() {
      return this.killSayDir;
   }

   public File getSpammerDir() {
      return this.spammerDir;
   }

   public File getAutoPlayDir() {
      return this.autoPlayDir;
   }

   public EventManager getEventManager() {
      return this.eventManager;
   }

   public ModuleManager getModuleManager() {
      return this.moduleManager;
   }

   public ConfigManager getConfigManager() {
      return this.configManager;
   }

   public WidgetManager getWidgetManager() {
      return this.widgetManager;
   }

   public CommandManager getCommandManager() {
      return this.commandManager;
   }

   public FriendManager getFriendManager() {
      return this.friendManager;
   }

   public IslandManager getIslandManager() {
      return this.islandManager;
   }

   public DropdownGUI getDropdownGUI() {
      return this.dropdownGUI;
   }

   public DiscordInfo getDiscordRP() {
      return this.discordRP;
   }

   public boolean isLoaded() {
      return this.loaded;
   }

   public Path getDataFolder() {
      return this.dataFolder;
   }
}
