package wtf.moonlight.script.brisk;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Brisk B4 API 的小工具。 */
final class BriskUtil {
   static final Logger LOGGER = LogManager.getLogger("EdMoonlight Lua");

   private BriskUtil() {
   }

   static String stripNamespace(String s) {
      return s == null ? "" : s.replaceFirst("minecraft:", "");
   }

   static String blockName(Block block) {
      return block == null ? "air" : wtf.moonlight.script.Legacy18.blockName(block);
   }

   static String itemName(Item item) {
      return item == null ? "air" : wtf.moonlight.script.Legacy18.itemName(item);
   }

   static <T extends Enum<T>> T enumByName(Class<T> clazz, String name) {
      for (T e : clazz.getEnumConstants()) {
         if (e.name().equalsIgnoreCase(name)) {
            return e;
         }
      }

      return null;
   }

   static Vec3 lookVec(float yaw, float pitch) {
      float y = -yaw * (float)(Math.PI / 180.0) - (float)Math.PI;
      float p = -pitch * (float)(Math.PI / 180.0);
      float cosY = Mth.cos(y);
      float sinY = Mth.sin(y);
      float cosP = -Mth.cos(p);
      return new Vec3(sinY * cosP, Mth.sin(p), cosY * cosP);
   }

   static boolean inGame() {
      Minecraft mc = Minecraft.getInstance();
      return mc.player != null && mc.level != null;
   }

   static <T> void dedupe(ArrayList<T> list) {
      HashSet<T> set = new HashSet<>(list);
      list.clear();
      list.addAll(set);
   }

   static int randomInt(int min, int max) {
      return (int)(Math.random() * (max - min + 1)) + min;
   }

   static double round(double v, int digits) {
      if (digits == 0) {
         return Math.round(v);
      }

      double k = Math.pow(10.0, digits);
      return Math.round(v * k) / k;
   }

   static double randomDouble(double min, double max) {
      return min + (max - min) * Math.random();
   }

   static String jsonString(JsonObject o, String key) {
      try {
         return o.get(key).getAsString();
      } catch (Exception e) {
         return "";
      }
   }
}
