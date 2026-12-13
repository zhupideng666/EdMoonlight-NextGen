package wtf.moonlight.module.impl.combat;

import net.minecraft.ChatFormatting;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;

import com.cubk.EventTarget;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.util.Workers;
import wtf.moonlight.util.player.InventoryUtil;
import wtf.moonlight.util.render.RenderUtil;

@ModuleInfo(
   name = "AntiBot",
   category = Categor.Combat
)
public class AntiBot extends Module {
   public final MultiBoolValue options = new MultiBoolValue(
      "Options",
      Arrays.asList(
         new BoolValue("Tab", false),
         new BoolValue("Matrix Test", false),
         new BoolValue("Matrix Armor", false),
         new BoolValue("HYT Get Name", false),
         new BoolValue("Hypixel", false),
         new BoolValue("Miniblox", false)
      ),
      this
   );
   private final ListValue hytGetNameModes = new ListValue(
      "Get Name Mode", new String[]{"BW 4v4", "BW 1v1", "BW 32", "BW 16"}, "BW 4v4", this, () -> this.options.isEnabled("HYT Get Name")
   );
   public final Set<Player> bots = new HashSet<>();
   private final Set<String> playerName = ConcurrentHashMap.newKeySet();
   private static final Pattern BW4_KILL_PATTERN = Pattern.compile("杀死了 (.*?)\\(");
   private static final Pattern BW4_DEATH_PATTERN = Pattern.compile("起床战争>> (.*?) (\\((((.*?) 死了!)))");
   private static final Pattern BW16_KILL_PATTERN = Pattern.compile("击败了 (.*?)!");
   private static final Pattern BW16_DEATH_PATTERN = Pattern.compile("玩家 (.*?)死了！");
   private static final String VALID_USERNAME_REGEX = "^[a-zA-Z0-9_]{1,16}+$";

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      for (Player player : mc.level.players()) {
         if (player != mc.player && this.isBot(player)) {
            this.bots.add(player);
         }
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (mc.player != null && mc.level != null) {
         Packet<?> packet = event.getPacket();
         if (this.options.isEnabled("HYT Get Name") && packet instanceof ClientboundSystemChatPacket s02PacketChat) {
            String text = s02PacketChat.content().getString();
            if (text.contains("获得胜利!") || text.contains("游戏开始 ...")) {
               this.playerName.clear();
            }

            String var4 = this.hytGetNameModes.getValue();
            switch (var4) {
               case "BW 4v4":
               case "BW 1v1":
               case "BW 32":
                  if (!text.contains(": 起床战争>>") && !text.contains(": 杀死了")) {
                     this.rememberName(BW4_KILL_PATTERN.matcher(text), 6000L);
                     this.rememberName(BW4_DEATH_PATTERN.matcher(text), 6000L);
                  }
                  break;
               case "BW 16":
                  if (!text.contains(": 击败了")) {
                     this.rememberName(BW16_KILL_PATTERN.matcher(text), 10000L);
                  }

                  if (!text.contains(": 玩家 ")) {
                     this.rememberName(BW16_DEATH_PATTERN.matcher(text), 10000L);
                  }
            }
         }

         if (this.options.isEnabled("Matrix Test") && packet instanceof ClientboundPlayerInfoUpdatePacket s38) {
            for (ClientboundPlayerInfoUpdatePacket.Entry data : s38.entries()) {
               if (s38.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER)
                  && data.profile().properties().isEmpty()
                  && s38.entries().size() == 1
                  && mc.getConnection() != null
                  && mc.getConnection().getPlayerInfo(data.profile().name()) != null
                  && !this.bots.contains(data.profile().id())) {
                  this.bots.add(mc.level.players().stream().filter(p -> p.getGameProfile().name().equals(data.profile().name())).findFirst().orElse(null));
               }
            }
         }
      }
   }

   private void rememberName(Matcher matcher, long durationMs) {
      if (!matcher.find()) {
         return;
      }

      String name = matcher.group(1).trim();
      if (!name.isEmpty() && this.playerName.add(name)) {
         Workers.IO.execute(() -> {
            try {
               Thread.sleep(durationMs);
               this.playerName.remove(name);
            } catch (InterruptedException e) {
               Thread.currentThread().interrupt();
            }
         });
      }
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.bots.clear();
   }

   @Override
   public void onDisable() {
      this.bots.clear();
   }

   public boolean isBot(Player player) {
      if (!this.isEnabled()) {
         return false;
      } else if (this.options.isEnabled("Tab")) {
         String targetName = RenderUtil.stripColor(player.getDisplayName().getString());
         boolean shouldReturn = true;

         for (PlayerInfo networkPlayerInfo : mc.getConnection().getOnlinePlayers()) {
            String fullName = networkPlayerInfo.getTabListDisplayName() != null
               ? networkPlayerInfo.getTabListDisplayName().getString()
               : networkPlayerInfo.getProfile().name();
            shouldReturn = !RenderUtil.stripColor(fullName).contains(targetName);
         }

         return !shouldReturn;
      } else {
         if (this.options.isEnabled("Hypixel")) {
            Iterator helmet = mc.getConnection().getOnlinePlayers().iterator();
            if (helmet.hasNext()) {
               PlayerInfo info = (PlayerInfo)helmet.next();
               return info.getProfile().id().compareTo(player.getUUID()) != 0
                  || this.nameStartsWith(player, "[NPC] ")
                  || !player.getName().getString().matches("^[a-zA-Z0-9_]{1,16}+$");
            }
         }

         if (this.options.isEnabled("Miniblox")) {
            Iterator var6 = mc.getConnection().getOnlinePlayers().iterator();
            if (var6.hasNext()) {
               PlayerInfo info = (PlayerInfo)var6.next();
               return this.nameEqualsTo(player, "BOT");
            }
         }

         if (!this.options.isEnabled("Matrix Armor")) {
            return this.options.isEnabled("HYT Get Name") ? this.playerName.contains(player.getName().getString()) : false;
         } else {
            ItemStack[] armor = InventoryUtil.armor(player);
            ItemStack helmet = armor[3];
            ItemStack chestplate = armor[2];
            if (helmet.isEmpty() || chestplate.isEmpty()) {
               return true;
            } else {
               int helmetColor = armorColor(helmet);
               int chestplateColor = armorColor(chestplate);
               return helmetColor <= 0 || chestplateColor != helmetColor;
            }
         }
      }
   }

   private static int armorColor(ItemStack stack) {
      return stack.has(net.minecraft.core.component.DataComponents.DYED_COLOR) ? DyedItemColor.getOrDefault(stack, 10511680) & 0xFFFFFF : -1;
   }

   private boolean nameStartsWith(Player player, String prefix) {
      return ChatFormatting.stripFormatting(player.getDisplayName().getString()).startsWith(prefix);
   }

   private boolean nameEqualsTo(Player player, String name) {
      return ChatFormatting.stripFormatting(player.getDisplayName().getString()).equals(name);
   }
}
