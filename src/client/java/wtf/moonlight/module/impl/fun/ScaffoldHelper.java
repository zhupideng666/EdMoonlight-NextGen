package wtf.moonlight.module.impl.fun;

import com.cubk.EventTarget;
import java.util.concurrent.ThreadLocalRandom;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.SliderValue;

/**
 * Scaffold Helper：把 Scaffold 不停地开、关、开、关，间隔自己设。
 * 用途是把“刚开启 Scaffold 的那一下”放大到能看清——每次 onEnable 都会重置转头、放置计数、塔模式状态，
 * 所以这个模块相当于一个反复冷启动的开关机测试台（harness），只动客户端的模块状态，不发额外包。
 * <p>
 * 关掉 Scaffold Helper 时一定会把 Scaffold 也关掉（{@link #onDisable()}），不会留一个开着但没人管的 Scaffold。
 * 计时用系统毫秒，TickEvent 每 tick 检查一次，所以实际最小间隔受 20 TPS 限制（同一 tick 内最多切一次）。
 */
@ModuleInfo(
   name = "Scaffold Helper",
   category = Categor.Fun
)
public class ScaffoldHelper extends Module {
  /** 开、关各自持续多久（ms）。开关间隔就这一个滑块，最常用。 */
   private final SliderValue interval = new SliderValue("Interval", 500.0F, 50.0F, 5000.0F, 10.0F, this);
  /** 想让“开”和“关”停留时间不一样时用：关着的那段时间单独给一个值。 */
   private final BoolValue separateOff = new BoolValue("Separate Off Time", false, this);
   private final SliderValue offInterval = new SliderValue("Off Interval", 500.0F, 50.0F, 5000.0F, 10.0F, this, this.separateOff::get);
  /** 间隔加随机抖动，避免固定节奏（纯手感/测试用）。 */
   private final BoolValue randomize = new BoolValue("Randomize", false, this);
   private final SliderValue randomRange = new SliderValue("Random Range", 200.0F, 0.0F, 2000.0F, 10.0F, this, this.randomize::get);
  /** 默认关掉通知和提示音，否则高频切换会刷满屏幕；调试时可以打开确认每次切换确实发生了。 */
   private final BoolValue notify = new BoolValue("Notify", false, this);
  /** 切到主菜单/断线时暂停，避免在世界外空转。 */
   private final BoolValue pauseOutOfWorld = new BoolValue("Pause Out Of World", true, this);

  /** 下一次切换的时间点（System.currentTimeMillis）。 */
   private long nextToggleAt;
  /** 刚开启、还没做过第一次切换：等进世界后再把 Scaffold 拉起来。 */
   private boolean pendingStart;
  /** 上次已知的 Scaffold 状态，用来在 HUD tag 上显示当前相位。 */
   private boolean lastState;

   @Override
   public void onEnable() {
      this.pendingStart = true;
      this.nextToggleAt = 0L;
      this.setTag("Start");
   }

  /**
  * 关闭时必须连带关掉 Scaffold（本模块的存在意义就是替它开关，不能关了自己留下它开着）。
  */
   @Override
   public void onDisable() {
      this.pendingStart = false;
      this.nextToggleAt = 0L;
      this.setTag("");
      Scaffold scaffold = this.getModule(Scaffold.class);
      if (scaffold != null && scaffold.isEnabled()) {
         this.apply(scaffold, false);
      }
   }

   @EventTarget
   public void onTick(TickEvent event) {
      Scaffold scaffold = this.getModule(Scaffold.class);
      if (scaffold == null) {
         return;
      }

      if (mc.player == null || mc.level == null) {
  // 世界外不空转：回到“刚开启”的状态，进世界后从开 Scaffold 开始
         if (this.pauseOutOfWorld.get()) {
            this.pendingStart = true;
            this.nextToggleAt = 0L;
         }
         return;
      }

      long now = System.currentTimeMillis();
      if (this.pendingStart) {
         this.pendingStart = false;
         this.apply(scaffold, true);
         this.nextToggleAt = now + this.delayMillis(scaffold.isEnabled());
         return;
      }

      if (now < this.nextToggleAt) {
         return;
      }

      this.apply(scaffold, !scaffold.isEnabled());
      this.nextToggleAt = now + this.delayMillis(scaffold.isEnabled());
   }

  /**
  * 切换 Scaffold，默认静音：quietToggle 会同时压掉通知、提示音和 [Toggle] 日志，不然 100ms 一次的节奏会刷屏。
  * Notify 打开时就按普通开关走，便于确认切换。
  */
   private void apply(Scaffold scaffold, boolean enabled) {
      if (scaffold.isEnabled() != enabled) {
         boolean quiet = Module.quietToggle;
         if (!this.notify.get()) {
            Module.quietToggle = true;
         }

         try {
            scaffold.setEnabled(enabled);
         } finally {
            Module.quietToggle = quiet;
         }
      }

      this.lastState = scaffold.isEnabled();
      this.setTag(this.lastState ? "On" : "Off");
   }

  /** 当前相位要停多久：开着看 Interval，关着看 Off Interval（没开 Separate Off Time 就还是 Interval）。 */
   private long delayMillis(boolean scaffoldEnabled) {
      float base = scaffoldEnabled || !this.separateOff.get() ? this.interval.getValue() : this.offInterval.getValue();
      long delay = (long)base;
      if (this.randomize.get()) {
         int range = this.randomRange.getValue().intValue();
         if (range > 0) {
            delay += ThreadLocalRandom.current().nextInt(range + 1);
         }
      }

      return Math.max(50L, delay);
   }

  /** ArrayList/HUD 上显示当前相位（Arraylist 的 Tag 样式打开时才看得到）。 */
   public boolean scaffoldState() {
      return this.lastState;
   }
}
