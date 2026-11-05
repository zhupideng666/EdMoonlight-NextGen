package wtf.moonlight.script.raven;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.block.BlockAnvil;
import net.minecraft.block.BlockBed;
import net.minecraft.block.BlockButton;
import net.minecraft.block.BlockContainer;
import net.minecraft.block.BlockDoor;
import net.minecraft.block.BlockFenceGate;
import net.minecraft.block.BlockLever;
import net.minecraft.block.BlockTrapDoor;
import net.minecraft.block.BlockWorkbench;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemAxe;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.network.Packet;
import net.minecraft.util.BlockPos;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import wtf.moonlight.Client;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.impl.combat.BackTrack;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.KeyValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.script.RavenSupport;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.RotationUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.shader.KawaseBloom;
import wtf.moonlight.util.render.shader.KawaseBlur;

/** OpenB4 的 ScriptBridge / ScriptProtected 换成 EdMoonlight 的实现（模块、好友、转头、模糊、发包 ...）。 */
final class RavenBridge {
   private static final Minecraft mc = Minecraft.getMinecraft();
   static final String[] DIRECTIONS = {"SOUTH", "SOUTHWEST", "WEST", "NORTHWEST", "NORTH", "NORTHEAST", "EAST", "SOUTHEAST"};
   private static Framebuffer bloomBuffer;

   private RavenBridge() {
   }

   static String direction8(float yaw) {
      int i = Math.floorMod(Math.round(net.minecraft.util.MathHelper.wrapAngleTo180_float(yaw) / 45.0F), 8);
      return DIRECTIONS[i];
   }

   // ---------------------------------------------------------------- 模块和设置

   static boolean isEnabled(String name) {
      Module m = RavenSupport.find(name);
      return m != null && m.isEnabled();
   }

   static void enable(String name) {
      Module m = RavenSupport.find(name);
      if (m != null && !m.isEnabled()) {
         m.setEnabled(true);
      }
   }

   static void disable(String name) {
      Module m = RavenSupport.find(name);
      if (m != null && m.isEnabled()) {
         m.setEnabled(false);
      }
   }

   static boolean isHidden(String name) {
      Module m = RavenSupport.find(name);
      return m != null && m.isHidden();
   }

   static void registerButton(String name, boolean def) {
      RavenSupport.registerButton(name, def);
   }

   static void registerSlider(String name, String suffix, double def, double min, double max, double interval) {
      RavenSupport.registerSlider(name, suffix, def, min, max, interval);
   }

   static void registerSlider(String name, String suffix, int def, String[] modes) {
      RavenSupport.registerSlider(name, suffix, def, modes);
   }

   static void registerDescription(String text) {
      RavenSupport.registerDescription(text);
   }

   /** {input, display, min, max, interval}；模式滑块（ListValue）的 input 是下标。 */
   static Object[] getSlider(String module, String name) {
      Value v = RavenSupport.value(module, name);
      if (v instanceof SliderValue s) {
         double val = s.getValue();
         String disp = (val == Math.floor(val) ? String.valueOf((long)val) : String.valueOf(RavenUtil.round(val, 2))) + RavenSupport.suffix(s);
         return new Object[]{val, disp, (double)s.getMin(), (double)s.getMax(), (double)s.getIncrement()};
      }

      if (v instanceof ListValue l) {
         return new Object[]{(double)Math.max(0, l.getIndex()), l.getValue(), 0.0, (double)(l.getModes().length - 1), 1.0};
      }

      return null;
   }

   static void setSlider(String module, String name, double value) {
      Value v = RavenSupport.value(module, name);
      if (v instanceof SliderValue s) {
         s.setValue((float)value);
      } else if (v instanceof ListValue l) {
         l.setIndex(Math.max(0, Math.min(l.getModes().length - 1, (int)Math.round(value))));
      }
   }

   static boolean getButton(String module, String name) {
      return RavenSupport.value(module, name) instanceof BoolValue b && b.get();
   }

   static void setButton(String module, String name, boolean on) {
      if (RavenSupport.value(module, name) instanceof BoolValue b) {
         b.set(on);
      }
   }

   static boolean getKeyPressed(String module, String name) {
      if (!(RavenSupport.value(module, name) instanceof KeyValue k) || k.get() == 0) {
         return false;
      }

      int key = k.get();
      return key < 0 ? org.lwjglx.input.Mouse.isButtonDown(key + 100) : org.lwjglx.input.Keyboard.isKeyDown(key);
   }

   static void setKey(String module, String name, int code) {
      if (RavenSupport.value(module, name) instanceof KeyValue k) {
         k.set(code);
      }
   }

   static Map<String, Object> getSettings(String module) {
      Module m = RavenSupport.find(module);
      if (m == null) {
         return null;
      }

      Map<String, Object> out = new LinkedHashMap<>();
      for (Value v : m.getValues()) {
         if (v instanceof SliderValue s) {
            out.put(v.getName(), (double)s.getValue());
         } else if (v instanceof BoolValue b) {
            out.put(v.getName(), b.get());
         } else if (v instanceof ListValue l) {
            out.put(v.getName(), (double)Math.max(0, l.getIndex()));
         } else if (v instanceof KeyValue k) {
            out.put(v.getName(), k.get());
         } else if (!(v instanceof LabelValue)) {
            out.put(v.getName(), String.valueOf(wtf.moonlight.script.ScriptValues.get(v)));
         }
      }

      return out;
   }

   static Map<String, List<String>> getCategories() {
      Map<String, List<String>> out = new HashMap<>();
      for (Categor c : Categor.values()) {
         if (c == Categor.Search || c == Categor.Config) {
            continue;
         }

         List<String> names = new ArrayList<>();
         for (Module m : Client.INSTANCE.getModuleManager().getModulesByCategory(c)) {
            names.add(m.getName());
         }

         out.put(c.getName(), names);
      }

      return Collections.unmodifiableMap(out);
   }

   static String getScriptName() {
      return RavenSupport.scriptName();
   }

   static boolean isScaffolding() {
      return isEnabled("Scaffold");
   }

   static boolean isTowering() {
      Scaffold s = Client.INSTANCE.getModuleManager().getModule(Scaffold.class);
      return s != null && s.isEnabled() && s.towering();
   }

   static Entity getKillAuraTarget() {
      KillAura ka = Client.INSTANCE.getModuleManager().getModule(KillAura.class);
      return ka != null && ka.isEnabled() ? ka.target : null;
   }

   static Entity getBacktrackTarget() {
      BackTrack bt = Client.INSTANCE.getModuleManager().getModule(BackTrack.class);
      return bt != null && bt.isEnabled() ? bt.target : null;
   }

   static Entity getLagRangeTarget() {
      return null;
   }

   static Entity getAimAssistTarget() {
      return null;
   }

   static BlockPos getBedAuraPosition() {
      Module m = RavenSupport.find("BedNuker");
      return m instanceof wtf.moonlight.module.impl.player.BedNuker b && b.isEnabled() ? b.bedPos : null;
   }

   static float[] getBedAuraProgress() {
      Module m = RavenSupport.find("BedNuker");
      float p = 0.0F;
      try {
         java.lang.reflect.Field f = wtf.moonlight.module.impl.player.BedNuker.class.getDeclaredField("breakProgress");
         f.setAccessible(true);
         p = m == null ? 0.0F : f.getFloat(m);
      } catch (Exception ignored) {
      }

      return new float[]{p, p};
   }

   static BlockPos getWhitelistedBedPos() {
      return null;
   }

   static int getThemeRGB(String name) {
      Interface ui = Client.INSTANCE.getModuleManager().getModule(Interface.class);
      return ui == null ? -1 : ui.color(0);
   }

   // ---------------------------------------------------------------- 玩家 / 客户端

   static void addFriend(String name) {
      Client.INSTANCE.getFriendManager().add(name);
   }

   static void removeFriend(String name) {
      Client.INSTANCE.getFriendManager().remove(name);
   }

   static boolean isFriend(String name) {
      return Client.INSTANCE.getFriendManager().isFriend(name);
   }

   static void addEnemy(String name) {
      RavenSupport.addEnemy(name);
   }

   static void removeEnemy(String name) {
      RavenSupport.removeEnemy(name);
   }

   static boolean isEnemy(String name) {
      return RavenSupport.isEnemy(name);
   }

   static String getUser() {
      return mc.getSession().getUsername();
   }

   static int getUID() {
      return 0;
   }

   static String getVersion() {
      return Client.INSTANCE.getClientName() + " " + Client.INSTANCE.getVersion();
   }

   static String getMode() {
      return "";
   }

   static String getScreen() {
      return mc.currentScreen == null ? "" : mc.currentScreen.getClass().getSimpleName();
   }

   static void sendMessageNoPrefix(Object o) {
      Runnable r = () -> {
         if (mc.thePlayer != null) {
            if (o instanceof Raven.Message m) {
               mc.thePlayer.addChatMessage(m.component());
            } else {
               mc.thePlayer.addChatMessage(new ChatComponentText(String.valueOf(o instanceof org.luaj.vm2.LuaValue v ? v.tojstring() : o).replace('&', '§')));
            }
         }
      };
      if (mc.isCallingFromMinecraftThread()) {
         r.run();
      } else {
         mc.addScheduledTask(r);
      }
   }

   static String stripString(String s) {
      return s == null ? "" : s.replaceAll("(?i)§[0-9A-FK-OR]", "");
   }

   static String debug(String key) {
      switch (key == null ? "" : key.toLowerCase()) {
         case "hitboxes":
         case "b":
            mc.getRenderManager().setDebugBoundingBox(!mc.getRenderManager().isDebugBoundingBox());
            return String.valueOf(mc.getRenderManager().isDebugBoundingBox());
         case "chunks":
         case "a":
            mc.renderGlobal.loadRenderers();
            return "reloaded";
         case "tooltips":
         case "h":
            mc.gameSettings.advancedItemTooltips = !mc.gameSettings.advancedItemTooltips;
            return String.valueOf(mc.gameSettings.advancedItemTooltips);
         case "pause":
         case "p":
            mc.gameSettings.pauseOnLostFocus = !mc.gameSettings.pauseOnLostFocus;
            return String.valueOf(mc.gameSettings.pauseOnLostFocus);
         default:
            return "";
      }
   }

   static boolean runRavenCommand(String command) {
      String c = command.startsWith(".") ? command : "." + command;
      wtf.moonlight.events.misc.SendMessageEvent e = new wtf.moonlight.events.misc.SendMessageEvent(c);
      Client.INSTANCE.getCommandManager().onSendMessageEvent(e);
      return e.isCancelled();
   }

   static void setTimer(double speed) {
      mc.timer.timerSpeed = (float)Math.max(0.05, Math.min(10.0, speed));
   }

   static void setSpeed(double speed) {
      MovementUtil.strafe(speed);
   }

   static void setSpeedForward(double speed) {
      MovementUtil.setSpeed(speed);
   }

   static void sendPacket(Packet<?> packet) {
      PacketUtils.sendPacket(packet);
   }

   static void sendPacketNoEvent(Packet<?> packet) {
      PacketUtils.sendPacketNoEvent(packet);
   }

   static void attack(Entity entity) {
      if (entity != null && mc.thePlayer != null) {
         mc.thePlayer.swingItem();
         mc.playerController.attackEntity(mc.thePlayer, entity);
      }
   }

   static void leftClick() {
      try {
         java.lang.reflect.Method m = Minecraft.class.getDeclaredMethod("clickMouse");
         m.setAccessible(true);
         m.invoke(mc);
      } catch (Exception ignored) {
      }
   }

   static void rightClick() {
      mc.rightClickMouse();
   }

   static void guiClick(int slot, int button, int mode) {
      if (mc.thePlayer != null) {
         mc.playerController.windowClick(mc.thePlayer.openContainer.windowId, slot, button, mode, mc.thePlayer);
      }
   }

   static void pling() {
      mc.getSoundHandler().playSound(PositionedSoundRecord.create(new ResourceLocation("note.pling"), 1.0F));
   }

   static boolean isHoldingWeapon(EntityLivingBase e) {
      ItemStack s = e == null ? null : e.getHeldItem();
      return s != null && (s.getItem() instanceof ItemSword || s.getItem() instanceof ItemAxe);
   }

   static boolean isConsuming(EntityPlayer p) {
      return p != null && p.isUsingItem() && p.getItemInUse() != null
         && (p.getItemInUse().getItemUseAction() == net.minecraft.item.EnumAction.EAT || p.getItemInUse().getItemUseAction() == net.minecraft.item.EnumAction.DRINK);
   }

   static boolean canSeeEntity(Entity e) {
      return e != null && mc.thePlayer != null && mc.thePlayer.canEntityBeSeen(e);
   }

   /** 站在方块边缘：在地上，但脚下中心是空的。 */
   static boolean isOnEdge(Entity e) {
      return e != null && e.onGround && e.worldObj.isAirBlock(new BlockPos(e.posX, e.getEntityBoundingBox().minY - 0.01, e.posZ));
   }

   static double distanceToGround(Entity e) {
      if (e == null || e.onGround) {
         return 0.0;
      }

      double y = e.getEntityBoundingBox().minY;
      for (int i = 0; i < 256 && y - i > 0; i++) {
         BlockPos p = new BlockPos(e.posX, y - i - 1, e.posZ);
         Block b = e.worldObj.getBlockState(p).getBlock();
         if (!e.worldObj.isAirBlock(p) && b.getCollisionBoundingBox(e.worldObj, p, e.worldObj.getBlockState(p)) != null) {
            return y - b.getCollisionBoundingBox(e.worldObj, p, e.worldObj.getBlockState(p)).maxY;
         }
      }

      return -1.0;
   }

   static boolean isDiagonal() {
      return mc.thePlayer != null && mc.thePlayer.movementInput.moveForward != 0.0F && mc.thePlayer.movementInput.moveStrafe != 0.0F;
   }

   static boolean isFacingDiagonal() {
      if (mc.thePlayer == null) {
         return false;
      }

      float y = Math.abs(net.minecraft.util.MathHelper.wrapAngleTo180_float(mc.thePlayer.rotationYaw)) % 90.0F;
      return Math.abs(y - 45.0F) < 22.5F;
   }

   static String getDirection() {
      return mc.thePlayer == null ? null : direction8(mc.thePlayer.rotationYaw);
   }

   static String getServerDirection(Raven.PlayerState state) {
      return direction8(state.yaw);
   }

   static List<String> getBookContents() {
      List<String> out = new ArrayList<>();
      ItemStack s = mc.thePlayer == null ? null : mc.thePlayer.getHeldItem();
      if (s != null && s.hasTagCompound() && s.getTagCompound().hasKey("pages", 9)) {
         net.minecraft.nbt.NBTTagList pages = s.getTagCompound().getTagList("pages", 8);
         for (int i = 0; i < pages.tagCount(); i++) {
            String page = pages.getStringTagAt(i);
            try {
               out.add(net.minecraft.util.IChatComponent.Serializer.jsonToComponent(page).getUnformattedText());
            } catch (Exception e) {
               out.add(page);
            }
         }
      }

      return out;
   }

   static boolean canInteract(Block b) {
      return b instanceof BlockContainer || b instanceof BlockWorkbench || b instanceof BlockDoor || b instanceof BlockTrapDoor || b instanceof BlockFenceGate
         || b instanceof BlockButton || b instanceof BlockLever || b instanceof BlockBed || b instanceof BlockAnvil;
   }

   static List<String> getSidebarLines() {
      List<String> out = new ArrayList<>();
      if (mc.theWorld == null) {
         return out;
      }

      net.minecraft.scoreboard.Scoreboard sb = mc.theWorld.getScoreboard();
      net.minecraft.scoreboard.ScoreObjective obj = sb.getObjectiveInDisplaySlot(1);
      if (obj == null) {
         return out;
      }

      out.add(obj.getDisplayName());
      List<net.minecraft.scoreboard.Score> scores = new ArrayList<>(sb.getSortedScores(obj));
      for (int i = scores.size() - 1; i >= 0 && out.size() <= 15; i--) {
         net.minecraft.scoreboard.Score s = scores.get(i);
         if (s.getPlayerName() != null && !s.getPlayerName().startsWith("#")) {
            out.add(net.minecraft.scoreboard.ScorePlayerTeam.formatPlayerName(sb.getPlayersTeam(s.getPlayerName()), s.getPlayerName()));
         }
      }

      return out;
   }

   // ---------------------------------------------------------------- 转头

   private static float[] fix(float[] r) {
      float[] last = RotationUtil.serverRotation;
      return r == null || last == null || last.length < 2 ? r : RotationUtil.applyGCDFix(last, r);
   }

   static float[] getRotationsToPos(double x, double y, double z) {
      return fix(RotationUtil.getRotations(x, y, z));
   }

   static float[] getRotationsToEntity(Entity e) {
      return fix(RotationUtil.getAngles(e));
   }

   static float[] getRotationsToBlock(BlockPos pos, EnumFacing face) {
      double x = pos.getX() + 0.5, y = pos.getY() + 0.5, z = pos.getZ() + 0.5;
      if (face != null) {
         x += face.getFrontOffsetX() * 0.5;
         y += face.getFrontOffsetY() * 0.5;
         z += face.getFrontOffsetZ() * 0.5;
      }

      return fix(RotationUtil.getRotations(x, y, z));
   }

   // ---------------------------------------------------------------- 渲染

   static void roundedRect(float x1, float y1, float x2, float y2, float radius, int color) {
      RoundedUtil.drawRound(x1, y1, x2 - x1, y2 - y1, radius, new java.awt.Color(color, true));
   }

   static void renderItem(ItemStack stack, float x, float y) {
      RenderUtil.renderItemStack(stack, x, y, 1.0F);
   }

   static void renderBlock(int x, int y, int z, int color, boolean outline, boolean shade) {
      RenderUtil.renderBlock(new BlockPos(x, y, z), color, outline, shade);
   }

   static void prepareBlur() {
      KawaseBlur.startBlur();
   }

   static void applyBlur(int passes, float radius) {
      KawaseBlur.endBlur(Math.max(1.0F, radius), Math.max(1, passes));
   }

   static void prepareBloom() {
      bloomBuffer = RenderUtil.createFrameBuffer(bloomBuffer, true);
      bloomBuffer.framebufferClear();
      bloomBuffer.bindFramebuffer(true);
   }

   static void applyBloom(int passes, float radius) {
      if (bloomBuffer == null) {
         return;
      }

      mc.getFramebuffer().bindFramebuffer(true);
      KawaseBloom.renderBloom(bloomBuffer.framebufferTexture, Math.max(1, Math.round(radius)), Math.max(1, passes));
   }
}
