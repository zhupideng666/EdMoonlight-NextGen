package wtf.moonlight.component;

import com.cubk.EventTarget;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.module.submode.ModeHost;

/** 每 tick 同步所有 Prime 子模式的注册状态（模块开着时切换模式 / 加载配置 / 进出世界）。 */
public final class SubModeComponent {
   @EventTarget
   public void onTick(TickEvent event) {
      ModeHost.syncAll();
   }
}
