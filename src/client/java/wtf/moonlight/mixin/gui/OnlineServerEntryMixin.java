package wtf.moonlight.mixin.gui;

import java.net.UnknownHostException;
import java.util.Arrays;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.FaviconTexture;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.network.EventLoopGroupHolder;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import wtf.moonlight.gui.ext.OnlineServerEntryExt;

/**
 * The orbit page (MultiplayerPage) draws server rows itself, so vanilla's extractContent never runs: ed$prepare is the
 * ping start and icon upload from the head and middle of OnlineServerEntry.extractContent (26.2), unchanged.
 */
@Mixin(ServerSelectionList.OnlineServerEntry.class)
public abstract class OnlineServerEntryMixin implements OnlineServerEntryExt {
   @Shadow
   @Final
   private JoinMultiplayerScreen screen;
   @Shadow
   @Final
   private Minecraft minecraft;
   @Shadow
   @Final
   private ServerData serverData;
   @Shadow
   @Final
   private FaviconTexture icon;
   @Shadow
   private byte @Nullable [] lastIconBytes;

   @Shadow
   public abstract void updateServerList();

   @Shadow
   private void refreshStatus() {
      throw new AssertionError();
   }

   @Shadow
   private boolean uploadServerIcon(byte @Nullable [] serverIconBytes) {
      throw new AssertionError();
   }

   @Override
   public void ed$prepare() {
      if (this.serverData.state() == ServerData.State.INITIAL) {
         this.serverData.setState(ServerData.State.PINGING);
         this.serverData.motd = CommonComponents.EMPTY;
         this.serverData.status = CommonComponents.EMPTY;
         ServerSelectionListAccessor.ed$threadPool().submit(() -> {
            try {
               this.screen.getPinger().pingServer(this.serverData, () -> this.minecraft.execute(this::updateServerList), () -> {
                  this.serverData.setState(
                     this.serverData.protocol == SharedConstants.getCurrentVersion().protocolVersion() ? ServerData.State.SUCCESSFUL : ServerData.State.INCOMPATIBLE
                  );
                  this.minecraft.execute(this::refreshStatus);
               }, EventLoopGroupHolder.remote(this.minecraft.options.useNativeTransport()));
            } catch (UnknownHostException ignored) {
               this.serverData.setState(ServerData.State.UNREACHABLE);
               this.serverData.motd = ServerSelectionListAccessor.ed$cantResolve();
               this.minecraft.execute(this::refreshStatus);
            } catch (Exception ignored) {
               this.serverData.setState(ServerData.State.UNREACHABLE);
               this.serverData.motd = ServerSelectionListAccessor.ed$cantConnect();
               this.minecraft.execute(this::refreshStatus);
            }
         });
      }

      byte[] currentIconBytes = this.serverData.getIconBytes();
      if (!Arrays.equals(currentIconBytes, this.lastIconBytes)) {
         if (this.uploadServerIcon(currentIconBytes)) {
            this.lastIconBytes = currentIconBytes;
         } else {
            this.serverData.setIconBytes(null);
            this.updateServerList();
         }
      }
   }

   @Override
   public Identifier ed$icon() {
      return this.icon.textureLocation();
   }
}
