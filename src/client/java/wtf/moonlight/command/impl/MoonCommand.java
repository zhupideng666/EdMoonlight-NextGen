package wtf.moonlight.command.impl;

import java.time.LocalDate;
import java.util.List;
import net.minecraft.client.Minecraft;
import wtf.moonlight.command.Command;

/** A personal, client-only note from the moon; the same player gets the same note all day. */
public final class MoonCommand extends Command {
   private static final List<String> NOTES = List.of(
      "今晚的月亮替你看过了：下一段路，值得走走。",
      "背包可以满，心里记得留一格放好心情。",
      "今天适合挖到钻石，也适合为小事开心。",
      "月亮没有满格的时候也很好看，你也是。",
      "如果前面都是苦力怕，就绕条有花的路。",
      "床会记住你的重生点，月亮会记住你抬头的这一秒。",
      "今天的隐藏成就：记得喝水，记得伸个懒腰。",
      "夜再长也只有一万多 tick，天总会亮。",
      "不必每次都赢。平安带着背包回家，也算通关。",
      "据月面不可靠消息：你放下的下一支火把会很温暖。",
      "末影人不喜欢对视，月亮倒是欢迎你多看两眼。",
      "即使今天只有半颗心，也可以先回家吃点东西。",
      "月亮正在加载好运。进度不显示，但一直在走。",
      "给今天存个档吧。你已经走了很远。"
   );

   @Override
   public String[] getAliases() {
      return new String[]{"moon"};
   }

   @Override
   public String getUsage() {
      return "moon [help]";
   }

   @Override
   public List<String> getCompletions(String[] args) {
      return args.length == 1 ? List.of("help") : List.of();
   }

   @Override
   public void execute(String[] arguments) {
      if (arguments.length == 2 && arguments[1].equalsIgnoreCase("help")) {
         this.info("§d月亮签语 §8· §7输入 §f.moon §7领取今天的悄悄话，每人每天固定一条。仅你自己可见。");
         return;
      }
      if (arguments.length != 1) {
         this.usage();
         return;
      }

      LocalDate today = LocalDate.now();
      int seed = 31 * Minecraft.getInstance().getUser().getProfileId().hashCode() + today.hashCode();
      this.info("§d月亮签语 §8· §7" + today);
      this.info("§f" + NOTES.get(Math.floorMod(seed, NOTES.size())));
   }
}
