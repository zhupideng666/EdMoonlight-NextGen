package wtf.moonlight.script;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.mozilla.javascript.Scriptable;
import wtf.moonlight.Client;
import wtf.moonlight.events.misc.SendMessageEvent;
import wtf.moonlight.gui.notification.NotificationManager;
import wtf.moonlight.gui.notification.NotificationType;
import wtf.moonlight.module.impl.combat.AntiBot;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.PlayerUtil;

/** client.*：聊天、命令、通知、发包、计时器、声音、剪贴板、好友、杀戮光环目标等。 */
final class ScriptClientLib {
   private static final Minecraft mc = Minecraft.getInstance();

   private ScriptClientLib() {
   }

   static Scriptable create(Script script) {
      Scriptable t = Js.obj();
      // message(msg)：本地聊天栏显示（带客户端前缀）；print(msg)：不带前缀；chat(msg)：发到服务器（Raven 的写法）
      Js.defProc(t, "message", a -> main(() -> DebugUtil.sendMessage(Js.str(a.arg(1)))));
      Js.defProc(t, "print", a -> main(() -> {
         if (mc.player != null) {
            mc.gui.hud.getChat().addClientSystemMessage(Component.literal(Js.str(a.arg(1))));
         }
      }));
      // send(msg)：发到服务器（以 . 开头会被客户端命令拦下，和玩家自己打字一样）
      Js.defProc(t, "send", a -> main(() -> {
         // 1.8 EntityPlayerSP.sendChatMessage：斜杠开头是命令（26.2 单独的命令包）
         String msg = a.str(1);
         if (mc.player != null && mc.getConnection() != null) {
            if (msg.startsWith("/")) {
               mc.getConnection().sendCommand(msg.substring(1));
            } else {
               mc.getConnection().sendChat(msg);
            }
         }
      }));
      // command("toggle Sprint")：执行客户端命令（不带 . 也行）
      Js.defProc(t, "command", a -> {
         String c = a.str(1);
         main(() -> Client.INSTANCE.getCommandManager().onSendMessageEvent(new SendMessageEvent(c.startsWith(".") ? c : "." + c)));
      });
      // notify(title, text, type="info"|"okay"|"notify"|"warning", seconds=2)
      Js.defProc(t, "notify", a -> {
         NotificationType type = switch (a.s(3, "info").toLowerCase()) {
            case "okay", "success", "ok" -> NotificationType.OKAY;
            case "notify", "warn2" -> NotificationType.NOTIFY;
            case "warning", "warn", "error" -> NotificationType.WARNING;
            default -> NotificationType.INFO;
         };
         NotificationManager.post(type, a.str(1), a.s(2, ""), a.f(4, 2.0F));
      });
      Js.defProc(t, "sendPacket", a -> PacketUtils.sendPacket(a.java(1, Packet.class, "packet")));
      Js.defProc(t, "sendPacketNoEvent", a -> PacketUtils.sendPacketNoEvent(a.java(1, Packet.class, "packet")));
      Js.defProc(t, "receivePacket", a -> PacketUtils.receive(a.java(1, Packet.class, "packet")));
      Js.def(t, "fps", a -> mc.getFps());
      Js.def(t, "latency", a -> {
         if (mc.getConnection() == null || mc.player == null) {
            return 0;
         }

         PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
         return info == null ? 0 : info.getLatency();
      });
      Js.def(t, "server", a -> mc.hasSingleplayerServer() || mc.getCurrentServer() == null
         ? "singleplayer"
         : mc.getCurrentServer().ip);
      Js.def(t, "singleplayer", a -> mc.hasSingleplayerServer());
      Js.def(t, "inGame", a -> mc.player != null && mc.level != null);
      // screen() -> 当前界面类名（没有界面时 nil）；gui() -> 界面对象
      // 1.8 界面类名（"GuiChat"、"GuiInventory"...），见 ScreenNames
      Js.def(t, "screen", a -> mc.gui.screen() == null ? null : ScreenNames.name(mc.gui.screen()));
      Js.def(t, "gui", a -> mc.gui.screen());
      Js.defProc(t, "openScreen", a -> main(() -> mc.gui.setScreen(a.nil(1) ? null : a.java(1, Screen.class, "Screen"))));
      Js.defProc(t, "closeScreen", a -> main(() -> mc.gui.setScreen(null)));
      Js.def(t, "timer", a -> wtf.moonlight.util.misc.GameTimer.getSpeed());
      Js.defProc(t, "setTimer", a -> wtf.moonlight.util.misc.GameTimer.setSpeed(Math.max(0.05F, Math.min(10.0F, a.f(1, 1)))));
      // sound("random.orb", pitch=1)
      Js.defProc(t, "sound", a -> main(() -> {
         net.minecraft.sounds.SoundEvent sound = Legacy18.sound(a.str(1));
         if (sound != null) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, a.f(2, 1.0F)));
         }
      }));
      Js.def(t, "clipboard", a -> mc.keyboardHandler.getClipboard());
      Js.defProc(t, "setClipboard", a -> mc.keyboardHandler.setClipboard(a.str(1)));
      // schedule(fn)：放到主线程下一次循环执行（网络线程的 packetReceive 里碰世界 / 界面要用它）
      Js.defProc(t, "schedule", a -> {
         Object fn = a.fn(1);
         mc.execute(() -> script.invoke("schedule", fn, null, new Object[0]));
      });
      Js.def(t, "isFriend", a -> Client.INSTANCE.getFriendManager().isFriend(name(a.arg1())));
      Js.defProc(t, "addFriend", a -> Client.INSTANCE.getFriendManager().add(name(a.arg1())));
      Js.defProc(t, "removeFriend", a -> Client.INSTANCE.getFriendManager().remove(name(a.arg1())));
      Js.def(t, "isBot", a -> {
         AntiBot bot = Client.INSTANCE.getModuleManager().getModule(AntiBot.class);
         return bot != null && bot.isEnabled() && bot.isBot(a.java(1, Player.class, "player"));
      });
      Js.def(t, "isTeam", a -> PlayerUtil.isInTeam(a.java(1, Entity.class, "entity")));
      // target()：KillAura 当前目标（没有时 nil）
      Js.def(t, "target", a -> {
         KillAura ka = Client.INSTANCE.getModuleManager().getModule(KillAura.class);
         return ka == null || !ka.isEnabled() ? null : ka.target;
      });
      Js.set(t, "name", Client.INSTANCE.getClientName());
      Js.set(t, "version", Client.INSTANCE.getVersion());
      Js.def(t, "time", a -> (double)System.currentTimeMillis());
      Js.def(t, "nanoTime", a -> (double)System.nanoTime());
      Js.def(t, "mc", a -> mc);
      Js.set(t, "dataDir", Client.INSTANCE.getMainDir().getAbsolutePath());
      return t;
   }

   private static String name(Object v) {
      return Js.isJava(v) && Js.java(v) instanceof Entity e ? e.getName().getString() : Js.str(v);
   }

   /** 在主线程执行（已经在主线程就立刻执行）。 */
   static void main(Runnable r) {
      if (mc.isSameThread()) {
         r.run();
      } else {
         mc.execute(r);
      }
   }
}
