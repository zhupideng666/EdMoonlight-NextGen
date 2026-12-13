package wtf.moonlight.script.brisk;

import com.mojang.blaze3d.pipeline.RenderTarget;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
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
import wtf.moonlight.script.Legacy18;
import wtf.moonlight.script.BriskSupport;
import wtf.moonlight.util.misc.GameTimer;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.InventoryUtil;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.RotationUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.engine.Draw2D;
import wtf.moonlight.util.render.shader.KawaseBlur;

/**  ScriptBridge behaviour implemented with EdMoonlight's 26.2 APIs. */
final class BriskBridge {
   private static final Minecraft mc = Minecraft.getInstance();
   static final String[] DIRECTIONS = {"SOUTH", "SOUTHWEST", "WEST", "NORTHWEST", "NORTH", "NORTHEAST", "EAST", "SOUTHEAST"};

   private BriskBridge() {
   }

   static String direction8(float yaw) {
      int i = Math.floorMod(Math.round(Mth.wrapDegrees(yaw) / 45.0F), 8);
      return DIRECTIONS[i];
   }

   static boolean isEnabled(String name) {
      Module m = BriskSupport.find(name);
      return m != null && m.isEnabled();
   }

   static void enable(String name) {
      Module m = BriskSupport.find(name);
      if (m != null && !m.isEnabled()) {
         m.setEnabled(true);
      }
   }

   static void disable(String name) {
      Module m = BriskSupport.find(name);
      if (m != null && m.isEnabled()) {
         m.setEnabled(false);
      }
   }

   static boolean isHidden(String name) {
      Module m = BriskSupport.find(name);
      return m != null && m.isHidden();
   }

   static void registerButton(String name, boolean def) {
      BriskSupport.registerButton(name, def);
   }

   static void registerSlider(String name, String suffix, double def, double min, double max, double interval) {
      BriskSupport.registerSlider(name, suffix, def, min, max, interval);
   }

   static void registerSlider(String name, String suffix, int def, String[] modes) {
      BriskSupport.registerSlider(name, suffix, def, modes);
   }

   static void registerDescription(String text) {
      BriskSupport.registerDescription(text);
   }

   static Object[] getSlider(String module, String name) {
      Value v = BriskSupport.value(module, name);
      if (v instanceof SliderValue s) {
         double val = s.getValue();
         String disp = (val == Math.floor(val) ? String.valueOf((long)val) : String.valueOf(BriskUtil.round(val, 2))) + BriskSupport.suffix(s);
         return new Object[]{val, disp, (double)s.getMin(), (double)s.getMax(), (double)s.getIncrement()};
      }
      if (v instanceof ListValue l) {
         return new Object[]{(double)Math.max(0, l.getIndex()), l.getValue(), 0.0, (double)(l.getModes().length - 1), 1.0};
      }
      return null;
   }

   static void setSlider(String module, String name, double value) {
      Value v = BriskSupport.value(module, name);
      if (v instanceof SliderValue s) {
         s.setValue((float)value);
      } else if (v instanceof ListValue l) {
         l.setIndex(Math.max(0, Math.min(l.getModes().length - 1, (int)Math.round(value))));
      }
   }

   static boolean getButton(String module, String name) {
      return BriskSupport.value(module, name) instanceof BoolValue b && b.get();
   }

   static void setButton(String module, String name, boolean on) {
      if (BriskSupport.value(module, name) instanceof BoolValue b) {
         b.set(on);
      }
   }

   static boolean getKeyPressed(String module, String name) {
      if (!(BriskSupport.value(module, name) instanceof KeyValue k) || k.get() == 0) {
         return false;
      }
      int key = k.get();
      return key < 0 ? wtf.moonlight.util.input.Mouse.isButtonDown(key + 100)
         : wtf.moonlight.util.input.Keyboard.isKeyDown(Legacy18.toGlfw(key));
   }

   static void setKey(String module, String name, int code) {
      if (BriskSupport.value(module, name) instanceof KeyValue k) {
         k.set(code);
      }
   }

   static Map<String, Object> getSettings(String module) {
      Module m = BriskSupport.find(module);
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
      return BriskSupport.scriptName();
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
      Module m = BriskSupport.find("BedNuker");
      return m instanceof wtf.moonlight.module.impl.player.BedNuker b && b.isEnabled() ? b.bedPos : null;
   }

   static float[] getBedAuraProgress() {
      Module m = BriskSupport.find("BedNuker");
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
      BriskSupport.addEnemy(name);
   }

   static void removeEnemy(String name) {
      BriskSupport.removeEnemy(name);
   }

   static boolean isEnemy(String name) {
      return BriskSupport.isEnemy(name);
   }

   static String getUser() {
      return mc.getUser().getName();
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
      return mc.gui.screen() == null ? "" : mc.gui.screen().getClass().getSimpleName();
   }

   static void sendMessageNoPrefix(Object o) {
      Runnable r = () -> {
         if (mc.player != null) {
            Component message = o instanceof Brisk.Message m ? m.component()
               : Component.literal(wtf.moonlight.script.Js.str(o).replace('&', '§'));
            mc.gui.hud.getChat().addClientSystemMessage(message);
         }
      };
      if (mc.isSameThread()) {
         r.run();
      } else {
         mc.execute(r);
      }
   }

   static String stripString(String s) {
      return s == null ? "" : s.replaceAll("(?i)§[0-9A-FK-OR]", "");
   }

   static String debug(String key) {
      switch (key == null ? "" : key.toLowerCase()) {
         case "hitboxes", "b" -> {
            return String.valueOf(mc.debugEntries.toggleStatus(DebugScreenEntries.ENTITY_HITBOXES));
         }
         case "chunks", "a" -> {
            if (mc.level != null) {
               mc.levelRenderer.invalidateCompiledGeometry(mc.level, mc.options, mc.gameRenderer.mainCamera(), mc.getBlockColors());
            }
            return "reloaded";
         }
         case "tooltips", "h" -> {
            mc.options.advancedItemTooltips = !mc.options.advancedItemTooltips;
            return String.valueOf(mc.options.advancedItemTooltips);
         }
         case "pause", "p" -> {
            mc.options.pauseOnLostFocus = !mc.options.pauseOnLostFocus;
            return String.valueOf(mc.options.pauseOnLostFocus);
         }
         default -> {
            return "";
         }
      }
   }

   static boolean runBriskCommand(String command) {
      String c = command.startsWith(".") ? command : "." + command;
      wtf.moonlight.events.misc.SendMessageEvent e = new wtf.moonlight.events.misc.SendMessageEvent(c);
      Client.INSTANCE.getCommandManager().onSendMessageEvent(e);
      return e.isCancelled();
   }

   static void setTimer(double speed) {
      GameTimer.setSpeed((float)Math.max(0.05, Math.min(10.0, speed)));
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
      if (entity != null && mc.player != null) {
         mc.player.swing(InteractionHand.MAIN_HAND);
         mc.gameMode.attack(mc.player, entity);
      }
   }

   static void leftClick() {
      invokeMinecraft("startAttack");
   }

   static void rightClick() {
      invokeMinecraft("startUseItem");
   }

   private static void invokeMinecraft(String name) {
      try {
         java.lang.reflect.Method m = Minecraft.class.getDeclaredMethod(name);
         m.setAccessible(true);
         m.invoke(mc);
      } catch (ReflectiveOperationException ignored) {
      }
   }

   static void guiClick(int slot, int button, int mode) {
      if (mc.player != null) {
         ContainerInput input = mode >= 0 && mode < ContainerInput.values().length ? ContainerInput.values()[mode] : ContainerInput.PICKUP;
         mc.gameMode.handleContainerInput(mc.player.containerMenu.containerId, slot, button, input, mc.player);
      }
   }

   static void pling() {
      net.minecraft.sounds.SoundEvent sound = Legacy18.sound("note.pling");
      if (sound != null) {
         mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, 1.0F));
      }
   }

   static boolean isHoldingWeapon(LivingEntity e) {
      ItemStack s = e == null ? null : e.getMainHandItem();
      return s != null && (InventoryUtil.isSword(s) || InventoryUtil.isAxe(s));
   }

   static boolean isConsuming(Player p) {
      if (p == null || !p.isUsingItem()) {
         return false;
      }
      ItemUseAnimation action = p.getUseItem().getUseAnimation();
      return action == ItemUseAnimation.EAT || action == ItemUseAnimation.DRINK;
   }

   static boolean canSeeEntity(Entity e) {
      if (e == null || mc.player == null || mc.level == null) {
         return false;
      }
      Vec3 from = mc.player.getEyePosition(1.0F);
      Vec3 to = new Vec3(e.getX(), e.getY() + e.getEyeHeight(), e.getZ());
      return mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player)).getType() == HitResult.Type.MISS;
   }

   static boolean isOnEdge(Entity e) {
      return e != null && e.onGround() && e.level().isEmptyBlock(BlockPos.containing(e.getX(), e.getBoundingBox().minY - 0.01, e.getZ()));
   }

   static double distanceToGround(Entity e) {
      if (e == null || e.onGround()) {
         return 0.0;
      }
      double y = e.getBoundingBox().minY;
      for (int i = 0; i < 256 && y - i > e.level().getMinY(); i++) {
         BlockPos p = BlockPos.containing(e.getX(), y - i - 1, e.getZ());
         BlockState state = e.level().getBlockState(p);
         VoxelShape shape = state.getCollisionShape(e.level(), p);
         if (!state.isAir() && !shape.isEmpty()) {
            return y - p.getY() - shape.max(Direction.Axis.Y);
         }
      }
      return -1.0;
   }

   static boolean isDiagonal() {
      return mc.player != null && mc.player.input.getMoveVector().x != 0.0F && mc.player.input.getMoveVector().y != 0.0F;
   }

   static boolean isFacingDiagonal() {
      if (mc.player == null) {
         return false;
      }
      float y = Math.abs(Mth.wrapDegrees(mc.player.getYRot())) % 90.0F;
      return Math.abs(y - 45.0F) < 22.5F;
   }

   static String getDirection() {
      return mc.player == null ? null : direction8(mc.player.getYRot());
   }

   static String getServerDirection(Brisk.PlayerState state) {
      return direction8(state.yaw);
   }

   static List<String> getBookContents() {
      List<String> out = new ArrayList<>();
      ItemStack s = mc.player == null ? null : mc.player.getMainHandItem();
      if (s == null) {
         return out;
      }
      WrittenBookContent written = s.get(DataComponents.WRITTEN_BOOK_CONTENT);
      if (written != null) {
         for (Component page : written.getPages(false)) {
            out.add(page.getString());
         }
         return out;
      }
      WritableBookContent writable = s.get(DataComponents.WRITABLE_BOOK_CONTENT);
      if (writable != null) {
         writable.getPages(false).forEach(out::add);
      }
      return out;
   }

   static boolean canInteract(Block b) {
      return b instanceof BaseEntityBlock || b instanceof CraftingTableBlock || b instanceof DoorBlock || b instanceof TrapDoorBlock || b instanceof FenceGateBlock
         || b instanceof ButtonBlock || b instanceof LeverBlock || b instanceof BedBlock || b instanceof AnvilBlock;
   }

   static List<String> getSidebarLines() {
      List<String> out = new ArrayList<>();
      if (mc.level == null) {
         return out;
      }
      Scoreboard sb = mc.level.getScoreboard();
      Objective obj = sb.getDisplayObjective(DisplaySlot.SIDEBAR);
      if (obj == null) {
         return out;
      }
      out.add(obj.getDisplayName().getString());
      List<PlayerScoreEntry> scores = new ArrayList<>(sb.listPlayerScores(obj));
      scores.removeIf(PlayerScoreEntry::isHidden);
      scores.sort(Comparator.comparingInt(PlayerScoreEntry::value).thenComparing(PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER));
      for (int i = scores.size() - 1; i >= 0 && out.size() <= 15; i--) {
         PlayerScoreEntry s = scores.get(i);
         if (!s.owner().startsWith("#")) {
            out.add(Legacy18.formatted(PlayerTeam.formatNameForTeam(sb.getPlayersTeam(s.owner()), s.ownerName())));
         }
      }
      return out;
   }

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

   static float[] getRotationsToBlock(BlockPos pos, Direction face) {
      double x = pos.getX() + 0.5, y = pos.getY() + 0.5, z = pos.getZ() + 0.5;
      if (face != null) {
         x += face.getStepX() * 0.5;
         y += face.getStepY() * 0.5;
         z += face.getStepZ() * 0.5;
      }
      return fix(RotationUtil.getRotations(x, y, z));
   }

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
      Draw2D.setPass(Draw2D.Pass.SHADOW, 8.0F);
   }

   static void applyBloom(int passes, float radius) {
      Draw2D.setPass(Draw2D.Pass.SHADOW, Math.max(1.0F, radius));
      Draw2D.setPass(Draw2D.Pass.NORMAL, 8.0F);
   }
}
