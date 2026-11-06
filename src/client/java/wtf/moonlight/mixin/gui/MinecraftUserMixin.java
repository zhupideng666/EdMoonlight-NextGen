package wtf.moonlight.mixin.gui;

import com.mojang.authlib.minecraft.UserApiService;
import com.mojang.authlib.yggdrasil.ProfileResult;
import com.mojang.authlib.yggdrasil.YggdrasilAuthenticationService;
import com.mojang.logging.LogUtils;
import java.io.File;
import java.net.Proxy;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.multiplayer.ProfileKeyPairManager;
import net.minecraft.server.Services;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import wtf.moonlight.gui.ext.UserSwitchExt;

/**
 * 1.8 set Minecraft.session by reflection. On 26.2 the profile, the user API service and the chat signing keys are
 * bound to the user, so they are rebuilt the way the Minecraft constructor builds them.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftUserMixin implements UserSwitchExt {
   @Shadow
   @Final
   @Mutable
   private User user;
   @Shadow
   @Final
   @Mutable
   private CompletableFuture<@Nullable ProfileResult> profileFuture;
   @Shadow
   @Final
   @Mutable
   private UserApiService userApiService;
   @Shadow
   @Final
   @Mutable
   private ProfileKeyPairManager profileKeyPairManager;
   @Shadow
   @Final
   private boolean offlineDeveloperMode;
   @Shadow
   @Final
   private Proxy proxy;
   @Shadow
   @Final
   private Services services;
   @Shadow
   @Final
   public File gameDirectory;

   @Override
   public void ed$setUser(User user) {
      this.user = user;
      boolean offline = this.offlineDeveloperMode || user.getAccessToken().isEmpty() || "0".equals(user.getAccessToken());
      this.profileFuture = offline
         ? CompletableFuture.completedFuture(null)
         : CompletableFuture.supplyAsync(() -> this.services.sessionService().fetchProfile(user.getProfileId(), true), Util.nonCriticalIoPool());
      UserApiService api;
      try {
         api = offline ? UserApiService.OFFLINE : new YggdrasilAuthenticationService(this.proxy).createUserApiService(user.getAccessToken());
      } catch (Exception e) {
         LogUtils.getLogger().warn("Failed to create user API service for {}", user.getName(), e);
         api = UserApiService.OFFLINE;
      }

      this.userApiService = api;
      this.profileKeyPairManager = api == UserApiService.OFFLINE
         ? ProfileKeyPairManager.EMPTY_KEY_MANAGER
         : ProfileKeyPairManager.create(api, user, this.gameDirectory.toPath());
   }
}
