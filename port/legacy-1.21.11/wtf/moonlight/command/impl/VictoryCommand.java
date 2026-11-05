package wtf.moonlight.command.impl;

import net.minecraft.client.Minecraft;
import wtf.moonlight.Client;
import wtf.moonlight.command.Command;
import wtf.moonlight.command.CommandExecutionException;
import wtf.moonlight.module.impl.misc.AutoPlay;
import wtf.moonlight.module.impl.misc.VictoryBanner;
import wtf.moonlight.util.DebugUtil;

/** .victory：预览 AutoPlay 胜利动画（不截图、不发消息、不计胜场，AutoPlay 关着也能用）。 */
public final class VictoryCommand extends Command {
   @Override
   public String[] getAliases() {
      return new String[]{"victory"};
   }

   @Override
   public String getUsage() {
      return "victory";
   }

   @Override
   public void execute(String[] args) throws CommandExecutionException {
      Minecraft mc = Minecraft.getInstance();
      if (mc.player == null || mc.level == null) {
         throw new CommandExecutionException("Join a world first.");
      }

      AutoPlay autoPlay = Client.INSTANCE.getModuleManager().getModule(AutoPlay.class);
      int wins = autoPlay == null ? 0 : autoPlay.getWins();
      VictoryBanner.INSTANCE.play(mc.player.getName().getString(), Math.max(1, wins));
      DebugUtil.sendMessage("Playing victory animation.");
   }
}
