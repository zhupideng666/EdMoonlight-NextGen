// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.hotkey;

import net.minecraft.client.Minecraft;

import com.cubk.EventTarget;
import wtf.moonlight.Client;
import wtf.moonlight.events.misc.KeyPressEvent;
import wtf.moonlight.module.Module;
import wtf.moonlight.music.core.MusicCore;
import wtf.moonlight.music.core.config.MusicConfig;
import wtf.moonlight.music.core.player.PlayerController;

/**
 * 全局音乐快捷键。约束：
 * - 打开任何界面（聊天、背包、菜单）时都不触发，即使派发方哪天改了也显式判断；
 * - 全部可在 config.json 重绑（`.music bind`），hotkeysEnabled 总开关，openPanelKeyEnabled 单独关 M 键；
 * - 与模块键位冲突时让位给模块，不取消事件。
 */
public final class MusicHotkeys {
   private static final float VOLUME_STEP = 0.1F;

   @EventTarget
   public void onKey(KeyPressEvent event) {
      Minecraft mc = Minecraft.getInstance();
      MusicCore core = MusicCore.get();
      if (mc.gui.screen() != null || core == null) {
         return;
      }

      MusicConfig config = core.config();
      int key = event.getKey();
      if (!config.hotkeysEnabled || key <= 0 || this.boundToModule(key)) {
         return;
      }

      PlayerController player = core.player();
      if (key == config.key(MusicConfig.TOGGLE_PLAY)) {
         player.toggle();
      } else if (key == config.key(MusicConfig.NEXT)) {
         player.next();
      } else if (key == config.key(MusicConfig.PREV)) {
         player.prev();
      } else if (key == config.key(MusicConfig.VOL_UP)) {
         player.setVolume(player.volume() + VOLUME_STEP);
      } else if (key == config.key(MusicConfig.VOL_DOWN)) {
         player.setVolume(player.volume() - VOLUME_STEP);
      } else if (config.openPanelKeyEnabled && key == config.key(MusicConfig.OPEN_PANEL)) {
         this.openPanel(mc, core);
      }
   }

   /** 打开 ClickGUI 并停在 Music 页。 */
   private void openPanel(Minecraft mc, MusicCore core) {
      wtf.moonlight.gui.click.dropdown.DropdownGUI gui = Client.INSTANCE.getDropdownGUI();
      gui.revealMusic();
      mc.gui.setScreen(gui);
   }

   private boolean boundToModule(int key) {
      for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
         if (module.getKeyBind() == key) {
            return true;
         }
      }

      return false;
   }
}
