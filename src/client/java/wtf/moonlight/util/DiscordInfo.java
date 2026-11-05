package wtf.moonlight.util;

import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import wtf.moonlight.component.BackgroundProcess;
import wtf.moonlight.module.Module;
import wtf.moonlight.util.misc.InstanceAccess;

public class DiscordInfo implements InstanceAccess {
   private static final String CLIENT_ID = "1266031153572479107";
   private volatile DiscordIpc ipc;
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
               // EdMoonlight: discord-rpc (native + old JNA) replaced by a direct IPC connection
               com.google.gson.JsonObject[] user = new com.google.gson.JsonObject[1];
               try {
                  this.ipc = DiscordIpc.connect(CLIENT_ID, user);
               } catch (java.io.IOException e) {
                  System.out.println("[Discord] Not connected: " + e.getMessage());
                  return;
               }

               if (user[0] != null) {
                  String username = user[0].has("username") ? user[0].get("username").getAsString() : "";
                  String discriminator = user[0].has("discriminator") ? user[0].get("discriminator").getAsString() : "0";
                  System.out.println("[Discord] Connected to user " + username + "#" + discriminator);
                  if (user[0].has("id")) {
                     this.id = user[0].get("id").getAsString();
                     this.name = username + (discriminator.equals("0") ? "" : discriminator);
                  } else {
                     System.exit(0);
                  }
               }

               for (; this.running; ) {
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

      com.google.gson.JsonObject activity = new com.google.gson.JsonObject();
      activity.addProperty("state", line2);
      activity.addProperty("details", line1);
      com.google.gson.JsonObject assets = new com.google.gson.JsonObject();
      assets.addProperty("large_image", "logo");
      assets.addProperty("large_text", "EdMoonlight [#" + "Latest" + "]");
      if (smallImage) {
         assets.addProperty("small_image", "closer");
         assets.addProperty("small_text", this.smallImageText);
      }

      activity.add("assets", assets);
      com.google.gson.JsonObject timestamps = new com.google.gson.JsonObject();
      timestamps.addProperty("start", this.timeElapsed);
      activity.add("timestamps", timestamps);
      try {
         current.setActivity(activity);
      } catch (java.io.IOException e) {
         this.ipc = null;
         current.close();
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
