package wtf.moonlight.script;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.Packet;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ResourceLocation;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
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
   private static final Minecraft mc = Minecraft.getMinecraft();

   private ScriptClientLib() {
   }

   static LuaTable create(Script script) {
      LuaTable t = new LuaTable();
      // message(msg)：本地聊天栏显示（带客户端前缀）；print(msg)：不带前缀；chat(msg)：发到服务器（Raven 的写法）
      t.set("message", Lua.proc("message", a -> main(() -> DebugUtil.sendMessage(a.tojstring(1)))));
      t.set("print", Lua.proc("print", a -> main(() -> {
         if (mc.thePlayer != null) {
            mc.thePlayer.addChatMessage(new ChatComponentText(a.tojstring(1)));
         }
      })));
      // send(msg)：发到服务器（以 . 开头会被客户端命令拦下，和玩家自己打字一样）
      t.set("send", Lua.proc("send", a -> main(() -> {
         if (mc.thePlayer != null) {
            mc.thePlayer.sendChatMessage(a.checkjstring(1));
         }
      })));
      // command("toggle Sprint")：执行客户端命令（不带 . 也行）
      t.set("command", Lua.proc("command", a -> {
         String c = a.checkjstring(1);
         main(() -> Client.INSTANCE.getCommandManager().onSendMessageEvent(new SendMessageEvent(c.startsWith(".") ? c : "." + c)));
      }));
      // notify(title, text, type="info"|"okay"|"notify"|"warning", seconds=2)
      t.set("notify", Lua.proc("notify", a -> {
         NotificationType type = switch (Lua.s(a, 3, "info").toLowerCase()) {
            case "okay", "success", "ok" -> NotificationType.OKAY;
            case "notify", "warn2" -> NotificationType.NOTIFY;
            case "warning", "warn", "error" -> NotificationType.WARNING;
            default -> NotificationType.INFO;
         };
         NotificationManager.post(type, a.checkjstring(1), Lua.s(a, 2, ""), Lua.f(a, 4, 2.0F));
      }));
      t.set("sendPacket", Lua.proc("sendPacket", a -> PacketUtils.sendPacket(Lua.userdata(a.arg1(), Packet.class, "packet"))));
      t.set("sendPacketNoEvent", Lua.proc("sendPacketNoEvent", a -> PacketUtils.sendPacketNoEvent(Lua.userdata(a.arg1(), Packet.class, "packet"))));
      t.set("receivePacket", Lua.proc("receivePacket", a -> PacketUtils.receive(Lua.userdata(a.arg1(), Packet.class, "packet"))));
      t.set("fps", Lua.fn("fps", a -> LuaValue.valueOf(Minecraft.getDebugFPS())));
      t.set("latency", Lua.fn("latency", a -> {
         if (mc.getNetHandler() == null || mc.thePlayer == null) {
            return LuaValue.valueOf(0);
         }

         NetworkPlayerInfo info = mc.getNetHandler().getPlayerInfo(mc.thePlayer.getUniqueID());
         return LuaValue.valueOf(info == null ? 0 : info.getResponseTime());
      }));
      t.set("server", Lua.fn("server", a -> mc.hasSingleplayerServer() || mc.getCurrentServerData() == null
         ? LuaValue.valueOf("singleplayer")
         : LuaValue.valueOf(mc.getCurrentServerData().serverIP)));
      t.set("singleplayer", Lua.fn("singleplayer", a -> LuaValue.valueOf(mc.hasSingleplayerServer())));
      t.set("inGame", Lua.fn("inGame", a -> LuaValue.valueOf(mc.thePlayer != null && mc.theWorld != null)));
      // screen() -> 当前界面类名（没有界面时 nil）；gui() -> 界面对象
      t.set("screen", Lua.fn("screen", a -> mc.currentScreen == null ? LuaValue.NIL : LuaValue.valueOf(mc.currentScreen.getClass().getSimpleName())));
      t.set("gui", Lua.fn("gui", a -> Lua.of(mc.currentScreen)));
      t.set("openScreen", Lua.proc("openScreen", a -> main(() -> mc.displayGuiScreen(a.arg1().isnil() ? null : Lua.userdata(a.arg1(), GuiScreen.class, "GuiScreen")))));
      t.set("closeScreen", Lua.proc("closeScreen", a -> main(() -> mc.displayGuiScreen(null))));
      t.set("timer", Lua.fn("timer", a -> LuaValue.valueOf(mc.timer.timerSpeed)));
      t.set("setTimer", Lua.proc("setTimer", a -> mc.timer.timerSpeed = Math.max(0.05F, Math.min(10.0F, Lua.f(a, 1, 1)))));
      // sound("random.orb", pitch=1)
      t.set("sound", Lua.proc("sound", a -> main(() -> mc.getSoundHandler().playSound(
         PositionedSoundRecord.create(new ResourceLocation(a.checkjstring(1)), Lua.f(a, 2, 1.0F))
      ))));
      t.set("clipboard", Lua.fn("clipboard", a -> LuaValue.valueOf(GuiScreen.getClipboardString())));
      t.set("setClipboard", Lua.proc("setClipboard", a -> GuiScreen.setClipboardString(a.checkjstring(1))));
      // schedule(fn)：放到主线程下一次循环执行（网络线程的 packetReceive 里碰世界 / 界面要用它）
      t.set("schedule", Lua.proc("schedule", a -> {
         LuaValue fn = a.checkfunction(1);
         mc.addScheduledTask(() -> script.invoke("schedule", fn, LuaValue.NONE));
      }));
      t.set("isFriend", Lua.fn("isFriend", a -> LuaValue.valueOf(Client.INSTANCE.getFriendManager().isFriend(name(a.arg1())))));
      t.set("addFriend", Lua.proc("addFriend", a -> Client.INSTANCE.getFriendManager().add(name(a.arg1()))));
      t.set("removeFriend", Lua.proc("removeFriend", a -> Client.INSTANCE.getFriendManager().remove(name(a.arg1()))));
      t.set("isBot", Lua.fn("isBot", a -> {
         AntiBot bot = Client.INSTANCE.getModuleManager().getModule(AntiBot.class);
         return LuaValue.valueOf(bot != null && bot.isEnabled() && bot.isBot(Lua.userdata(a.arg1(), EntityPlayer.class, "player")));
      }));
      t.set("isTeam", Lua.fn("isTeam", a -> LuaValue.valueOf(PlayerUtil.isInTeam(Lua.userdata(a.arg1(), Entity.class, "entity")))));
      // target()：KillAura 当前目标（没有时 nil）
      t.set("target", Lua.fn("target", a -> {
         KillAura ka = Client.INSTANCE.getModuleManager().getModule(KillAura.class);
         return ka == null || !ka.isEnabled() ? LuaValue.NIL : Lua.of(ka.target);
      }));
      t.set("name", LuaValue.valueOf(Client.INSTANCE.getClientName()));
      t.set("version", LuaValue.valueOf(Client.INSTANCE.getVersion()));
      t.set("time", Lua.fn("time", a -> LuaValue.valueOf((double)System.currentTimeMillis())));
      t.set("nanoTime", Lua.fn("nanoTime", a -> LuaValue.valueOf((double)System.nanoTime())));
      t.set("mc", Lua.fn("mc", a -> Lua.of(mc)));
      t.set("dataDir", LuaValue.valueOf(Client.INSTANCE.getMainDir().getAbsolutePath()));
      return t;
   }

   private static String name(LuaValue v) {
      return v.isuserdata() && v.touserdata() instanceof Entity e ? e.getName() : v.checkjstring();
   }

   /** 在主线程执行（已经在主线程就立刻执行）。 */
   static void main(Runnable r) {
      if (mc.isCallingFromMinecraftThread()) {
         r.run();
      } else {
         mc.addScheduledTask(r);
      }
   }
}
