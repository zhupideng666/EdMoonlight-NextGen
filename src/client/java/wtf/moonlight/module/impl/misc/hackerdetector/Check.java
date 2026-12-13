package wtf.moonlight.module.impl.misc.hackerdetector;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import wtf.moonlight.gui.notification.NotificationManager;
import wtf.moonlight.gui.notification.NotificationType;
import wtf.moonlight.module.impl.misc.HackerDetector;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.misc.InstanceAccess;

public abstract class Check implements InstanceAccess {
  /** 同一玩家同一检测两次提示的最短间隔（秒）。 */
   public int time = 2;

   public abstract String getName();

  /** 每 tick，玩家采样之后调用。 */
   public void onTick(PlayerData data) {
   }

  /** 近战命中（已归属攻击者，延后 3 tick 评估，视角/位置都已到齐）。attacker 为 null 表示是我们自己打的。 */
   public void onHit(PlayerData attacker, PlayerData victim, HitInfo hit) {
   }

  /** 远端玩家挥手（S0B type 0）。 */
   public void onSwing(PlayerData data) {
   }

  /** 判定为该玩家在脚下附近放了方块。 */
   public void onPlace(PlayerData data, BlockPos pos, int tick) {
   }

  /** 世界切换/模块关闭。 */
   public void reset() {
   }

   protected boolean enabled() {
      return detector().options.isEnabled(this.getName());
   }

   protected static HackerDetector detector() {
      return INSTANCE.getModuleManager().getModule(HackerDetector.class);
   }

   protected static int tick() {
      return detector().tick();
   }

   protected String key(String sub) {
      return this.getName() + ":" + sub;
   }

   public void flag(PlayerData data, String verbose) {
      if (!detector().shouldCheck(data) || !data.canFlag(this.getName(), this.time * 1000L)) {
         return;
      }

      Player player = data.player;
      int level = data.addVL(this.getName());
      wtf.moonlight.script.BriskHooks.antiCheatFlag(this.getName(), player);
      DebugUtil.sendMessage(
         player.getGameProfile().name()
            + ChatFormatting.WHITE
            + " detected for "
            + ChatFormatting.GRAY
            + this.getName()
            + ChatFormatting.WHITE
            + ", "
            + verbose
            + ChatFormatting.DARK_GRAY
            + " (VL "
            + level
            + ")"
      );
      NotificationManager.post(
         NotificationType.WARNING,
         player.getGameProfile().name() + ChatFormatting.WHITE + " detected for " + ChatFormatting.GRAY + this.getName() + ChatFormatting.WHITE,
         verbose,
         2.0F
      );
      HackerDetector detector = detector();
      detector.mark(player);
      if (detector.autoMessage.get() && mc.player != null && player != mc.player && level >= detector.minVL.getValue().intValue()) {
         detector.trySendMessage(this.getName(), player.getGameProfile().name(), level);
      }
   }

   public static final class HitInfo {
      public final int tick;
  /** 攻击时受害者是否在地面（决定 1.9+ 是否有竖直击退）。 */
      public final boolean victimGround;
  /** 同 tick 附近还有别的玩家被打（1.9+ 横扫）。 */
      public final boolean sweep;

      public HitInfo(int tick, boolean victimGround, boolean sweep) {
         this.tick = tick;
         this.victimGround = victimGround;
         this.sweep = sweep;
      }
   }
}
