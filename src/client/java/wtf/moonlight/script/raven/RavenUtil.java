package wtf.moonlight.script.raven;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashSet;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.item.Item;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Vec3;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Raven B4 API 的小工具（OpenB4 ScriptUtil 的移植，注册名改成原版注册表查询）。 */
final class RavenUtil {
   static final Logger LOGGER = LogManager.getLogger("EdMoonlight Lua");

   private RavenUtil() {
   }

   static String stripNamespace(String s) {
      return s == null ? "" : s.replaceFirst("minecraft:", "");
   }

   static String blockName(Block block) {
      ResourceLocation r = block == null ? null : Block.blockRegistry.getNameForObject(block);
      return r == null ? "air" : r.getResourcePath();
   }

   static String itemName(Item item) {
      ResourceLocation r = item == null ? null : Item.itemRegistry.getNameForObject(item);
      return r == null ? "air" : r.getResourcePath();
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
      float cosY = MathHelper.cos(y);
      float sinY = MathHelper.sin(y);
      float cosP = -MathHelper.cos(p);
      return new Vec3(sinY * cosP, MathHelper.sin(p), cosY * cosP);
   }

   static boolean inGame() {
      Minecraft mc = Minecraft.getMinecraft();
      return mc.thePlayer != null && mc.theWorld != null;
   }

   @SuppressWarnings({"rawtypes", "unchecked"})
   static void dedupe(ArrayList list) {
      HashSet set = new HashSet(list);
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
