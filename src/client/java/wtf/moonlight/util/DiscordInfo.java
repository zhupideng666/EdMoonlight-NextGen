package wtf.moonlight.util;

import com.google.gson.JsonObject;
import java.io.IOException;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import wtf.moonlight.component.BackgroundProcess;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.misc.InstanceAccess;

public class DiscordInfo implements InstanceAccess {
   private static final String CLIENT_ID = "1266031153572479107";
   /** discord-rpc 断线后的重连间隔（毫秒），和原库一样从 0.5 秒翻倍到 60 秒。 */
   private static final long MIN_RECONNECT_DELAY = 500L;
   private static final long MAX_RECONNECT_DELAY = 60000L;
   // EdMoonlight: discord-rpc（native + 旧 JNA，和游戏冲突）换成直接走 IPC 管道的 DiscordIpc
   private volatile DiscordIpc ipc;
   private long nextConnectAttempt = 0L;
   private long reconnectDelay = MIN_RECONNECT_DELAY;
   private boolean running = true;
   private long timeElapsed = 0L;
   private String name;
   private String id;
   private String smallImageText;

   public int getTotal() {
      return INSTANCE.getModuleManager().getModules().size();
   }

   public long getCount() {
      return INSTANCE.getModuleManager().getModules().stream().filter(Module::isEnabled).count();
   }

   public void init() {
      this.timeElapsed = System.currentTimeMillis();
      Workers.IO
         .execute(
            () -> {
               // DiscordRPC.discordInitialize：先连一次
               this.runCallbacks();

               for (; this.running; this.runCallbacks()) {
                  int killed = BackgroundProcess.killed;
                  int win = BackgroundProcess.won;
                  if (mc.player != null) {
                     if (mc.hasSingleplayerServer()) {
                        this.update("Ig: " + this.detectUsername(), "is in SinglePlayer", true);
                        this.updateSmallImageText(this.getCount() + "/" + this.getTotal() + " modules Enabled");
                     } else if (mc.getCurrentServer() != null) {
                        if (ServerUtil.isOnHypixel()) {
                           this.update("Ig: " + this.detectUsername(), "Kills: " + killed + " Wins: " + win, true);
                           this.updateSmallImageText(
                              "playing on '" + mc.getCurrentServer().ip + "' with " + this.getCount() + "/" + this.getTotal() + " modules Enabled"
                           );
                        } else {
                           this.update("Ig: " + this.detectUsername(), "is playing on " + mc.getCurrentServer().ip, true);
                           this.updateSmallImageText("raping kids | " + this.getCount() + "/" + this.getTotal() + " modules Enabled");
                        }
                     } else if (mc.gui.screen() instanceof LevelLoadingScreen) {
                        this.update("...", "", false);
                     }
                  } else if (mc.gui.screen() instanceof SelectWorldScreen) {
                     this.update("Selecting World...", "", false);
                  } else if (mc.gui.screen() instanceof JoinMultiplayerScreen) {
                     this.update("Selecting Server...", "", false);
                  } else if (mc.gui.screen() instanceof LevelLoadingScreen) {
                     this.update("...", "", false);
                  } else {
                     this.update("Idling...", "", false);
                  }

                  try {
                     Thread.sleep(1000L);
                  } catch (InterruptedException var4) {
                     break;
                  }
               }
            }
         );
   }

   /** 对应 DiscordRPC.discordRunCallbacks()：没连上时按退避间隔重连，连上时触发 ready 回调。 */
   private void runCallbacks() {
      if (!this.running || this.ipc != null || System.currentTimeMillis() < this.nextConnectAttempt) {
         return;
      }

      JsonObject[] user = new JsonObject[1];
      try {
         this.ipc = DiscordIpc.connect(CLIENT_ID, user);
         this.reconnectDelay = MIN_RECONNECT_DELAY;
      } catch (IOException e) {
         this.nextConnectAttempt = System.currentTimeMillis() + this.reconnectDelay;
         this.reconnectDelay = Math.min(this.reconnectDelay * 2L, MAX_RECONNECT_DELAY);
         return;
      }

      this.onReady(user[0]);
   }

   private void onReady(JsonObject discordUser) {
      String username = discordUser != null && discordUser.has("username") ? discordUser.get("username").getAsString() : "";
      String discriminator = discordUser != null && discordUser.has("discriminator") ? discordUser.get("discriminator").getAsString() : "0";
      System.out.println("[Discord] Connected to user " + username + "#" + discriminator);
      if (discordUser != null && discordUser.has("id")) {
         this.name = username + (discriminator.equals("0") ? "" : discriminator);
      } else {
         System.exit(0);
      }
   }

   public void stop() {
      this.running = false;
      DiscordIpc current = this.ipc;
      this.ipc = null;
      if (current != null) {
         current.close();
      }
   }

   public String detectUsername() {
      return mc.player.getName().getString();
   }

   public void update(String line1, String line2, Boolean smallImage) {
      DiscordIpc current = this.ipc;
      if (current == null) {
         return;
      }

      // 和 discord-rpc 一样：空字符串 / null 的字段不发（Discord 拒收空的 state）
      JsonObject activity = new JsonObject();
      putOptional(activity, "state", line2);
      putOptional(activity, "details", line1);
      JsonObject assets = new JsonObject();
      putOptional(assets, "large_image", "logo");
      putOptional(assets, "large_text", "EdMoonlight [#" + "Latest" + "]");
      if (smallImage) {
         putOptional(assets, "small_image", "closer");
         putOptional(assets, "small_text", this.smallImageText);
      }

      activity.add("assets", assets);
      JsonObject timestamps = new JsonObject();
      timestamps.addProperty("start", this.timeElapsed);
      activity.add("timestamps", timestamps);
      try {
         current.setActivity(activity);
      } catch (IOException e) {
         // 断线：下一轮 runCallbacks 重连
         this.ipc = null;
         current.close();
         this.nextConnectAttempt = System.currentTimeMillis() + this.reconnectDelay;
      }
   }

   private static void putOptional(JsonObject object, String key, String value) {
      if (value != null && !value.isEmpty()) {
         object.addProperty(key, value);
      }
   }

   public void updateSmallImageText(String text) {
      this.smallImageText = text;
   }

   public String getName() {
      return this.name;
   }

   public String getId() {
      return this.id;
   }

   public String getSmallImageText() {
      return this.smallImageText;
   }
}
