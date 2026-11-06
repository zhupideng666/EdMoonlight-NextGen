package wtf.moonlight.gui.ext;

import net.minecraft.client.User;

/** Alt manager login: switches Minecraft's session user (implemented by {@code mixin.gui.MinecraftUserMixin}). */
public interface UserSwitchExt {
   /** Sets the user and rebuilds the session-bound services (profile, user API service, chat signing keys). */
   void ed$setUser(User user);

   static UserSwitchExt of(net.minecraft.client.Minecraft mc) {
      return (UserSwitchExt)mc;
   }
}
