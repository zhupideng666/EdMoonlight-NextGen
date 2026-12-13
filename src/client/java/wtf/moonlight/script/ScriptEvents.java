package wtf.moonlight.script;

import com.cubk.EventTarget;
import com.cubk.impl.Cancellable;
import com.cubk.impl.Event;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import wtf.moonlight.util.input.Mouse;
import wtf.moonlight.events.misc.KeyPressEvent;
import wtf.moonlight.events.misc.SendMessageEvent;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.events.player.JumpEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.StrafeEvent;
import wtf.moonlight.events.player.TeleportEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.events.render.RenderNameTagEvent;
import wtf.moonlight.events.render.Shader2DEvent;

/**
 * 客户端事件 → 脚本事件。没有脚本监听某个事件时不创建任何 JS 对象。
 * 处理函数返回 false 会取消可取消的事件（和 e.setCancelled(true) 一样）。
 */
final class ScriptEvents {
   private static final Minecraft mc = Minecraft.getInstance();
   private final ScriptManager manager;
   private final boolean[] mouse = new boolean[3];
   private int ticks;
   private String lastScreen;

   ScriptEvents(ScriptManager manager) {
      this.manager = manager;
   }

  /** 分发给所有监听 name 的脚本；参数懒创建。返回 false = 有人要取消。 */
   private static final Object[] NONE = new Object[0];

   private boolean fire(String name, Supplier<Object[]> args) {
      Script[] list = this.manager.active();
      if (list.length == 0) {
         return true;
      }

      Object[] a = null;
      boolean keep = true;
      for (Script s : list) {
         if (s.listens(name)) {
            if (a == null) {
               a = args.get();
            }

            keep &= s.dispatch(name, a);
         }
      }

      return keep;
   }

   private void simple(String name, Event e) {
      if (!this.fire(name, () -> new Object[]{e}) && e instanceof Cancellable c) {
         c.setCancelled(true);
      }
   }

   @EventTarget
   public void onTick(TickEvent e) {
      this.ticks++;
      for (Script s : this.manager.active()) {
         s.scheduler.run();
         if (s.storage != null && this.ticks % 100 == 0) {
            s.storage.tick();
         }
      }

      if (this.ticks % 20 == 0 && this.manager.state.autoReload()) {
         this.manager.rescan(true);
      }

      if (this.ticks % 600 == 0) {
         for (Script s : this.manager.active()) {
            this.manager.state.capture(s);
         }

         this.manager.state.save();
      }

  // 1.8 脚本按 1.8 的界面类名判断（"GuiChat"、"GuiInventory"...）
      String screen = mc.gui.screen() == null ? null : ScreenNames.name(mc.gui.screen());
      if (!java.util.Objects.equals(screen, this.lastScreen)) {
         String old = this.lastScreen;
         this.lastScreen = screen;
         this.fire("screen", () -> new Object[]{screen, old});
         if (old != null) {
            BriskRuntime.fire("onGuiUpdate", () -> new Object[]{old, false});
         }

         if (screen != null) {
            BriskRuntime.fire("onGuiUpdate", () -> new Object[]{screen, true});
         }
      }

      if (this.ticks % 800 == 0 && mc.level != null) {
         wtf.moonlight.script.brisk.Brisk.Access.resetCache(true);
      }

      this.fire("tick", () -> NONE);
      ScriptSettingWatch.tick();
      this.lifeEvents();
   }

   private float lastHealth = -1.0F;
   private boolean wasDead;

  /** damage(amount, health) / death() / respawn()：按本地玩家血量每 tick 对比（服务器同步血量后才算）。 */
   private void lifeEvents() {
      if (mc.player == null) {
         this.lastHealth = -1.0F;
         this.wasDead = false;
         return;
      }

      float hp = mc.player.getHealth();
      boolean dead = hp <= 0.0F || mc.player.isDeadOrDying();
      if (this.lastHealth >= 0.0F && hp < this.lastHealth && !dead) {
         float amount = this.lastHealth - hp;
         this.fire("damage", () -> new Object[]{amount, hp});
      }

      if (dead && !this.wasDead) {
         this.fire("death", () -> NONE);
      } else if (!dead && this.wasDead) {
         this.fire("respawn", () -> NONE);
      }

      this.wasDead = dead;
      this.lastHealth = hp;
   }

   @EventTarget
   public void onUpdate(UpdateEvent e) {
      this.fire("update", () -> NONE);
      BriskRuntime.fire0("onPreUpdate");
      float[] rot = BriskRuntime.rotations();
      if (rot != null) {
         wtf.moonlight.util.player.RotationUtil.setRotation(
            new float[]{rot[0], Math.max(-90.0F, Math.min(90.0F, rot[1]))},
            BriskRuntime.movementFix ? wtf.moonlight.util.MovementCorrection.SILENT : wtf.moonlight.util.MovementCorrection.OFF,
            1
         );
      }
   }

   @EventTarget
   public void onMotion(MotionEvent e) {
      this.simple(e.isPre() ? "preMotion" : "postMotion", e);
      if (e.isPost()) {
         BriskRuntime.fire0("onPostMotion");
      } else if (BriskRuntime.any("onPreMotion") && mc.player != null) {
         wtf.moonlight.script.brisk.Brisk.PlayerState st = new wtf.moonlight.script.brisk.Brisk.PlayerState(
            e.getX(), e.getY(), e.getZ(), e.getYaw(), e.getPitch(), e.isOnGround(),
            e.sprinting != null ? e.sprinting : mc.player.isSprinting(), e.sneaking != null ? e.sneaking : mc.player.isShiftKeyDown()
         );
         boolean sprint = st.isSprinting;
         boolean sneak = st.isSneaking;
         BriskRuntime.fire("onPreMotion", () -> new Object[]{st});
         e.setX(st.x);
         e.setY(st.y);
         e.setZ(st.z);
         e.setYaw(st.yaw);
         e.setPitch(st.pitch);
         e.setOnGround(st.onGround);
         if (st.isSprinting != sprint) {
            e.sprinting = st.isSprinting;
         }

         if (st.isSneaking != sneak) {
            e.sneaking = st.isSneaking;
         }
      }
   }

   @EventTarget
   public void onMove(MoveEvent e) {
      this.simple("move", e);
      if (BriskRuntime.any("onPlayerMove")) {
         wtf.moonlight.script.brisk.Brisk.Vec3 v = new wtf.moonlight.script.brisk.Brisk.Vec3(e.x, e.y, e.z);
         BriskRuntime.fire("onPlayerMove", () -> new Object[]{v});
         e.x = v.x;
         e.y = v.y;
         e.z = v.z;
      }
   }

   @EventTarget
   public void onMoveInput(MoveInputEvent e) {
      this.simple("moveInput", e);
      if (BriskRuntime.any("onPrePlayerInput")) {
         wtf.moonlight.script.brisk.Brisk.MovementInput in = new wtf.moonlight.script.brisk.Brisk.MovementInput(e.getForward(), e.getStrafe(), e.isJumping(), e.isSneaking());
         BriskRuntime.fire("onPrePlayerInput", () -> new Object[]{in});
         e.setForward(in.forward);
         e.setStrafe(in.strafe);
         e.setJumping(in.jump);
         e.setSneaking(in.sneak);
      }
   }

   @EventTarget
   public void onStrafe(StrafeEvent e) {
      this.simple("strafe", e);
   }

   @EventTarget
   public void onJump(JumpEvent e) {
      this.simple("jump", e);
   }

   @EventTarget
   public void onAttack(AttackEvent e) {
      if (!this.fire("attack", () -> new Object[]{e.getTargetEntity(), e})) {
         e.setCancelled(true);
      }

      if (!BriskRuntime.fire("onAttackEntity", () -> new Object[]{BriskRuntime.wrap(e.getTargetEntity()), BriskRuntime.wrap(mc.player)})) {
         e.setCancelled(true);
      }
   }

   @EventTarget
   public void onTeleport(TeleportEvent e) {
      this.simple("teleport", e);
   }

   @EventTarget
   public void onNameTag(RenderNameTagEvent e) {
      if (!this.fire("nameTag", () -> new Object[]{e.getEntity(), e})) {
         e.setCancelled(true);
      }
   }

   @EventTarget
   public void onWorld(WorldEvent e) {
      java.util.Arrays.fill(this.mouse, false);
      this.fire("worldChange", () -> new Object[]{e.newWorld(), e.oldWorld()});
      if (e.newWorld() == null && e.oldWorld() != null) {
         BriskRuntime.fire0("onDisconnect");
      }
   }

  /** 网络线程上调用（收包）。chat：(纯文本, 带格式文本, 包事件)。 */
   @EventTarget
   public void onPacket(PacketEvent e) {
      boolean in = e.getState() == PacketEvent.State.INCOMING;
      net.minecraft.network.chat.Component chat = in ? Legacy18.chatComponent(e.getPacket()) : null;
      if (chat != null) {
         if (!this.fire("chat", () -> new Object[]{Legacy18.plain(chat), Legacy18.formatted(chat), e})) {
            e.setCancelled(true);
         }
      }

      if (!this.fire(in ? "packetReceive" : "packetSend", () -> new Object[]{e.getPacket(), e})) {
         e.setCancelled(true);
      }

      String ev = in ? "onPacketReceived" : "onPacketSent";
      if (!e.isCancelled() && BriskRuntime.any(ev)) {
         Object wrapped = in ? wtf.moonlight.script.brisk.Brisk.Access.received(e.getPacket()) : wtf.moonlight.script.brisk.Brisk.Access.sent(e.getPacket());
         if (wrapped != null && !BriskRuntime.fire(ev, () -> new Object[]{wrapped})) {
            e.setCancelled(true);
         }
      }
   }

   @EventTarget
   public void onSendMessage(SendMessageEvent e) {
      if (!this.fire("sendMessage", () -> new Object[]{e.getMessage(), e})) {
         e.setCancelled(true);
      }
   }

   @EventTarget
   public void onKey(KeyPressEvent e) {
  // 脚本拿到的是 1.8 LWJGL 键码（和 input.keyCode("R") 一样）
      int key = Legacy18.toLwjgl(e.getKey());
      if (!this.fire("key", () -> new Object[]{key, e})) {
         e.setCancelled(true);
      }

      if (BriskRuntime.any("onKeyPress")) {
         char c = Legacy18.keyChar(e.getKey());
         if (!BriskRuntime.fire("onKeyPress", () -> new Object[]{String.valueOf(c), key})) {
            e.setCancelled(true);
         }
      }
   }

  /** 每帧：定时器、鼠标按键、脚本 HUD 元素、render2D 事件。 */
   @EventTarget
   public void onRender2D(Render2DEvent e) {
      ScriptDraw.beginFrame(e.scaledResolution());
      ScriptRenderLib.partialTicks = e.partialTicks();
      Script[] list = this.manager.active();
      if (list.length == 0) {
         return;
      }

      for (Script s : list) {
         s.scheduler.run();
      }

      if (mc.gui.screen() == null) {
         for (int b = 0; b < 3; b++) {
            boolean down = Mouse.isButtonDown(b);
            if (down != this.mouse[b]) {
               this.mouse[b] = down;
               int button = b;
               this.fire("mouse", () -> new Object[]{button, down});
            }
         }
      }

      if (mc.debugEntries.isOverlayVisible()) {
         return;
      }

      ScriptModes.drawCounter(e.scaledResolution(), e.partialTicks());

      for (Script s : list) {
         if (!s.huds.isEmpty() && s.active()) {
            for (ScriptHud h : s.huds.toArray(new ScriptHud[0])) {
               this.drawHud(s, h, e);
            }
         }
      }

      if (BriskRuntime.any("onRenderTick")) {
         ScriptDraw.beginLocal(0.0F, 0.0F, 1.0F);
         try {
            BriskRuntime.fire("onRenderTick", () -> new Object[]{e.partialTicks()});
         } finally {
            ScriptDraw.endLocal();
         }
      }

      for (Script s : list) {
         if (s.listens("render2D")) {
            ScriptDraw.beginLocal(0.0F, 0.0F, 1.0F);
            try {
               s.dispatch("render2D", e.partialTicks(), e.scaledResolution().getScaledWidth(), e.scaledResolution().getScaledHeight());
            } finally {
               ScriptDraw.endLocal();
            }
         }
      }
   }

   private void drawHud(Script s, ScriptHud h, Render2DEvent e) {
      if (!h.visible()) {
         h.lastBounds = null;
         return;
      }

      Object fn = h.drawFn();
      if (!Js.isFn(fn)) {
         return;
      }

      float[] b = h.place(e.scaledResolution());
      h.lastBounds = b;
      ScriptDraw.beginLocal(b[0], b[1], h.scale.getValue());
      try {
         s.invoke("hud " + h.name, fn, h.handle, new Object[]{h.width(), h.height(), e.partialTicks()}, Script.FRAME_BUDGET);
      } finally {
         ScriptDraw.endLocal();
      }
   }

   @EventTarget
   public void onRender3D(Render3DEvent e) {
      ScriptRenderLib.partialTicks = e.partialTicks();
      for (Script s : this.manager.active()) {
         if (s.listens("render3D")) {
            wtf.moonlight.util.render.legacy.GlStateManager.pushMatrix();
            try {
               s.dispatch("render3D", e.partialTicks());
            } finally {
               wtf.moonlight.util.render.legacy.GlStateManager.popMatrix();
               wtf.moonlight.util.render.legacy.GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            }
         }
      }

      if (BriskRuntime.any("onRenderWorld")) {
         wtf.moonlight.util.render.legacy.GlStateManager.pushMatrix();
         try {
            BriskRuntime.fire("onRenderWorld", () -> new Object[]{e.partialTicks()});
         } finally {
            wtf.moonlight.util.render.legacy.GlStateManager.popMatrix();
            wtf.moonlight.util.render.legacy.GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
         }
      }
   }

  /** PostProcessing 的模糊 / 阴影阶段：先画 draw.panel / blur / shadow 记下的遮罩，再给脚本自己画（参数 "blur" / "shadow"）。 */
   @EventTarget
   public void onShader2D(Shader2DEvent e) {
      if (e.getShaderType() == Shader2DEvent.ShaderType.GLOW) {
         return;
      }

      boolean blur = e.getShaderType() == Shader2DEvent.ShaderType.BLUR;
      ScriptDraw.drawMasks(blur);
      for (Script s : this.manager.active()) {
         if (s.listens("shader2D")) {
            ScriptDraw.beginLocal(0.0F, 0.0F, 1.0F);
            try {
               s.dispatch("shader2D", blur ? "blur" : "shadow");
            } finally {
               ScriptDraw.endLocal();
            }
         }
      }
   }
}
