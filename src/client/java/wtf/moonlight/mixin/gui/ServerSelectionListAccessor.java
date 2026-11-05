package wtf.moonlight.mixin.gui;

import java.util.concurrent.ThreadPoolExecutor;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Statics of ServerSelectionList used by {@link OnlineServerEntryMixin#ed$prepare()}. */
@Mixin(ServerSelectionList.class)
public interface ServerSelectionListAccessor {
   @Accessor("THREAD_POOL")
   static ThreadPoolExecutor ed$threadPool() {
      throw new AssertionError();
   }

   @Accessor("CANT_RESOLVE_TEXT")
   static Component ed$cantResolve() {
      throw new AssertionError();
   }

   @Accessor("CANT_CONNECT_TEXT")
   static Component ed$cantConnect() {
      throw new AssertionError();
   }
}
