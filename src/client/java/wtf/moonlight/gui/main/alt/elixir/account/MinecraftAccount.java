// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main.alt.elixir.account;

import net.minecraft.resources.Identifier;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URL;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;
import javax.imageio.ImageIO;
import wtf.moonlight.gui.main.alt.elixir.compat.Session;
import wtf.moonlight.gui.main.alt.elixir.exception.LoginException;

public abstract class MinecraftAccount {
   private final String type;
   private Identifier headResource;
   private BufferedImage headImage;
   private static final ThreadPoolExecutor threadPool = (ThreadPoolExecutor)Executors.newFixedThreadPool(10);

   public MinecraftAccount(String type) {
      this.type = type;
   }

   public Identifier getHeadResource() {
      return this.headResource;
   }

   public BufferedImage getHeadImage() {
      return this.headImage;
   }

   public void setHeadResource(Identifier headResource) {
      this.headResource = headResource;
   }

   protected void loadHeadResource(String name) {
      if (this.getHeadResource() == null) {
         threadPool.execute(() -> {
            try {
               this.headImage = ImageIO.read(new URL(String.format("https://minotar.net/avatar/%s", name)));
            } catch (IOException var3) {
            }
         });
      }
   }

   public final String getType() {
      return this.type;
   }

   public abstract String getName();

   public abstract void setName(String var1);

   public abstract Session getSession();

   public abstract void update() throws LoginException, IOException;

   public abstract void toRawYML(Map<String, String> var1);

   public abstract void fromRawYML(Map<String, String> var1);
}
