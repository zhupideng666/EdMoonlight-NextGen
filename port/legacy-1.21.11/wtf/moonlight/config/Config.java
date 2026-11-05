package wtf.moonlight.config;

import com.google.gson.JsonObject;
import java.io.File;
import wtf.moonlight.Client;

public class Config {
   private final File file;
   private final String name;

   public Config(String name) {
      this.name = name;
      this.file = new File(Client.INSTANCE.getConfigDir(), name + ".json");
   }

   public void loadConfig(JsonObject object) {
   }

   public JsonObject saveConfig() {
      return null;
   }

   public File getFile() {
      return this.file;
   }

   public String getName() {
      return this.name;
   }
}
