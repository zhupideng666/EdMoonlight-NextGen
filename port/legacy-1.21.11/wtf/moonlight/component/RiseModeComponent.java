package wtf.moonlight.component;

import com.cubk.EventTarget;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.module.rise.ModeHost;

/** 每 tick 同步所有 Rise 子模式的注册状态（模块开着时切换模式 / 加载配置 / 进出世界）。 */
public final class RiseModeComponent {
   @EventTarget
   public void onTick(TickEvent event) {
      ModeHost.syncAll();
   }
}
