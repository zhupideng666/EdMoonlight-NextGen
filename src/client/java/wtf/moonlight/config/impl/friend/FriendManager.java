package wtf.moonlight.config.impl.friend;

import java.util.ArrayList;
import java.util.List;
import joptsimple.internal.Strings;
import net.minecraft.world.entity.player.Player;
import wtf.moonlight.util.DebugUtil;

public final class FriendManager {
   private final List<Friend> friends = new ArrayList<>();

   public void add(String name) {
      this.add(name, name);
   }

   public void remove(String name) {
      for (Friend friend : this.friends) {
         if (friend.getUsername().equalsIgnoreCase(name)) {
            this.friends.remove(friend);
            break;
         }
      }
   }

   public void add(String name, String alias) {
      this.friends.add(new Friend(name, alias));
   }

   public String getFriendsName() {
      ArrayList<String> list = new ArrayList<>();

      for (Friend friend : this.friends) {
         list.add(friend.getUsername());
      }

      return Strings.join(list.toArray(new String[0]), "");
   }

   public boolean isFriend(String name) {
      // IRC Friend: other online EdMoonlight IRC users count as friends everywhere
      if (wtf.moonlight.module.impl.misc.IRC.isIrcFriend(name)) {
         return true;
      }

      for (Friend friend : this.friends) {
         if (friend.getUsername().equals(name)) {
            return true;
         }
      }

      return false;
   }

   public void toggle(String name) {
      for (Friend friend : this.friends) {
         if (!this.isFriend(name)) {
            this.friends.add(friend);
            DebugUtil.sendMessage(name + " friended");
         } else {
            this.friends.removeIf(friend::equals);
            DebugUtil.sendMessage(name + " unfriended");
         }
      }
   }

   public boolean isFriend(Player player) {
      return this.isFriend(player.getGameProfile().name());
   }

   public List<Friend> getFriends() {
      return this.friends;
   }
}
