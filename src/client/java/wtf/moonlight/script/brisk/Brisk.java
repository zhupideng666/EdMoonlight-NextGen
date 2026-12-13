package wtf.moonlight.script.brisk;

import com.google.common.collect.Iterables;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.properties.Property;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.FileAttribute;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.HashedStack;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundClearTitlesPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundContainerSlotStateChangedPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSetCreativeModeSlotPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import wtf.moonlight.script.Legacy18;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.ScaledResolution;
import wtf.moonlight.util.render.engine.Draw3D;
import wtf.moonlight.util.render.engine.Projection;
import wtf.moonlight.util.render.legacy.DefaultVertexFormats;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.util.render.legacy.LegacyGL;
import wtf.moonlight.util.render.legacy.RenderHelper;
import wtf.moonlight.util.render.legacy.Tessellator;
import wtf.moonlight.util.render.legacy.Tessellator.WorldRenderer;

public class Brisk implements Defaults {
   private static ExecutorService f117391;
   private static final EquipmentSlot[] ARMOR = {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};

   public static void protected_resetCache(boolean prune) {
      if (prune) {
         Iterator<Map.Entry<Integer, Entity>> iterator = Entity.cacheMap.entrySet().iterator();
         while (iterator.hasNext()) {
            Map.Entry<Integer, Entity> entry = iterator.next();
            if (mc.level != null && mc.level.getEntity(entry.getValue().entityId) != null) {
               continue;
            }
            iterator.remove();
         }
      } else {
         Entity.cacheMap.clear();
      }
   }

   static ExecutorService access$200() {
      return f117391;
   }

   static ExecutorService access$202(ExecutorService executorService) {
      f117391 = executorService;
      return f117391;
   }

   public static String getScriptName() {
      return wtf.moonlight.script.BriskSupport.scriptName();
   }

   public static void protected_setupCache() {
      if (keybinds.keyMap.isEmpty()) {
         for (KeyMapping mapping : mc.options.keyMappings) {
            keybinds.keyMap.put(mapping.getName().replaceFirst("key\\.", ""), mapping);
         }
      }
   }

   private static Input input(ClientInput input, float forward, float strafe, boolean jump, boolean sneak) {
      Input old = input.keyPresses;
      return new Input(forward > 0.0F, forward < 0.0F, strafe > 0.0F, strafe < 0.0F, jump, sneak, old.sprint());
   }

   private static void setMoveVector(ClientInput input, float forward, float strafe) {
      input.moveVector = new net.minecraft.world.phys.Vec2(strafe, forward);
   }

   private static String componentField(BriskReflection.Ref ref) {
      try {
         Object value = ref.get().get(mc.gui.hud);
         return value instanceof Component c ? Legacy18.formatted(c) : "";
      } catch (Exception e) {
         return "";
      }
   }

   public static class Response {
      String contents;
      int responseCode;

      public Json json() {
         return this.contents == null ? null : new Json(this.contents);
      }

      public Response(int code, String contents) {
         this.responseCode = code;
         this.contents = contents;
      }

      public String toString() {
         return "Response(" + this.responseCode + ")";
      }

      public String string() {
         return this.contents;
      }

      public int code() {
         return this.responseCode;
      }
   }

   public static class inventory {
      public static int getSlot() {
         return mc.player.getInventory().getSelectedSlot();
      }

      public static void setSlot(int slot) {
         mc.player.getInventory().setSelectedSlot(slot);
      }

      public static String getChest() {
         if (!(mc.player.containerMenu instanceof ChestMenu)) {
            return "";
         }
         return mc.gui.screen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?> screen ? screen.getTitle().getString() : "";
      }

      public static ItemStack getStackInSlot(int slot) {
         return ItemStack.of(mc.player.getInventory().getItem(slot));
      }

      public static int getSize() {
         return mc.player.getInventory().getContainerSize();
      }

      public static void open() {
         mc.gui.setScreen(new InventoryScreen(mc.player));
      }

      public static List<String> getBookContents() {
         return BriskBridge.getBookContents();
      }

      public static int getChestSize() {
         return mc.player.containerMenu instanceof ChestMenu chest ? chest.getContainer().getContainerSize() : 0;
      }

      public static String getContainer() {
         return mc.player.containerMenu == null ? "" : mc.player.containerMenu.getClass().getSimpleName();
      }

      public static void click(int slot, int button, int mode) {
         BriskBridge.guiClick(slot, button, mode);
      }

      public static ItemStack getStackInChestSlot(int slot) {
         if (!(mc.player.containerMenu instanceof ChestMenu chest) || slot < 0 || slot >= chest.getContainer().getContainerSize()) {
            return null;
         }
         return ItemStack.of(chest.getContainer().getItem(slot));
      }
   }

   public static class Json {
      public enum Type { OBJECT, ARRAY, STRING, NUMBER, BOOLEAN, NULL }
      JsonElement json;

      public Json(String string) {
         this.json = JsonParser.parseString(string);
      }

      Json(byte ignored, JsonElement element) {
         this.json = element == null ? com.google.gson.JsonNull.INSTANCE : element;
      }

      public static Json parse(String string) {
         return new Json(string);
      }

      public static Json object() {
         return new Json((byte)0, new JsonObject());
      }

      public static Json array() {
         return new Json((byte)0, new com.google.gson.JsonArray());
      }

      public Type type() {
         if (this.json == null || this.json.isJsonNull()) return Type.NULL;
         if (this.json.isJsonObject()) return Type.OBJECT;
         if (this.json.isJsonArray()) return Type.ARRAY;
         com.google.gson.JsonPrimitive p = this.json.getAsJsonPrimitive();
         return p.isBoolean() ? Type.BOOLEAN : p.isNumber() ? Type.NUMBER : Type.STRING;
      }

      public Json get(String key) {
         return new Json((byte)0, this.json != null && this.json.isJsonObject() ? this.json.getAsJsonObject().get(key) : null);
      }

      public String get(String key, String def) {
         Json v = this.get(key);
         return v.type() == Type.NULL ? def : v.asString();
      }

      public boolean has(String key) {
         return this.json != null && this.json.isJsonObject() && this.json.getAsJsonObject().has(key);
      }

      public Set<String> keys() {
         Set<String> out = new java.util.LinkedHashSet<>();
         if (this.json != null && this.json.isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : this.json.getAsJsonObject().entrySet()) out.add(e.getKey());
         }
         return out;
      }

      private static JsonElement element(Object v) {
         if (v instanceof Json j) return j.json;
         if (v instanceof Number n) return new com.google.gson.JsonPrimitive(n);
         if (v instanceof Boolean b) return new com.google.gson.JsonPrimitive(b);
         return v == null ? com.google.gson.JsonNull.INSTANCE : new com.google.gson.JsonPrimitive(String.valueOf(v));
      }

      public Json add(String key, Json value) { this.json.getAsJsonObject().add(key, element(value)); return this; }
      public Json add(String key, String value) { this.json.getAsJsonObject().add(key, element(value)); return this; }
      public Json add(String key, Number value) { this.json.getAsJsonObject().add(key, element(value)); return this; }
      public Json add(String key, boolean value) { this.json.getAsJsonObject().add(key, element(value)); return this; }
      public Json add(Json value) { this.json.getAsJsonArray().add(element(value)); return this; }
      public Json add(String value) { this.json.getAsJsonArray().add(element(value)); return this; }
      public Json add(Number value) { this.json.getAsJsonArray().add(element(value)); return this; }
      public Json add(boolean value) { this.json.getAsJsonArray().add(element(value)); return this; }

      public List<Json> asArray() {
         List<Json> out = new ArrayList<>();
         if (this.json != null && this.json.isJsonArray()) {
            for (JsonElement e : this.json.getAsJsonArray()) out.add(new Json((byte)0, e));
         }
         return out;
      }

      public boolean asBoolean() { return this.json.getAsBoolean(); }
      public double asDouble() { return this.json.getAsDouble(); }
      public int asInt() { return this.json.getAsInt(); }
      public long asLong() { return this.json.getAsLong(); }
      public String asString() { return this.json == null || this.json.isJsonNull() ? "" : this.json.isJsonPrimitive() ? this.json.getAsString() : this.json.toString(); }
      public boolean exists() { return this.json != null && !this.json.isJsonNull(); }
      public String string() { return this.asString(); }
      public List<Json> array(String key) { return key == null ? this.asArray() : this.get(key).asArray(); }
      public Json object(String key) { return key == null ? this : this.get(key); }

      public Map<String, Json> map() {
         Map<String, Json> out = new LinkedHashMap<>();
         for (String k : this.keys()) out.put(k, this.get(k));
         return out;
      }

      public boolean equals(Object o) { return o instanceof Json j && Objects.equals(this.json, j.json); }
      public int hashCode() { return Objects.hashCode(this.json); }
      public String toString() { return this.json == null ? "null" : this.json.toString(); }
   }

   public static class modules {
      public static double getSliderMin(String module, String name) { return (Double)getSliderData(module, name, 2, 0); }
      public static Entity getBacktrackTarget() { return Entity.of(BriskBridge.getBacktrackTarget()); }
      public static float[] getBedAuraProgress() { return BriskBridge.getBedAuraProgress(); }
      public static double getSliderMax(String module, String name) { return (Double)getSliderData(module, name, 3, 0); }
      public static boolean isEnabled(String name) { return BriskBridge.isEnabled(name); }
      public static void registerSlider(String name, String suffix, double def, double min, double max, double interval) { BriskBridge.registerSlider(name, suffix, def, min, max, interval); }
      public static boolean isTowering() { return BriskBridge.isTowering(); }
      public static Entity getLagRangeTarget() { return Entity.of(BriskBridge.getLagRangeTarget()); }
      public static boolean isScaffolding() { return BriskBridge.isScaffolding(); }
      public static double getSliderInterval(String module, String name) { return (Double)getSliderData(module, name, 4, 0); }
      public static Map<String, Object> getSettings(String module) { return BriskBridge.getSettings(module); }
      public static boolean isHidden(String name) { return BriskBridge.isHidden(name); }
      public static Vec3 getWhitelistedBedPos() { BlockPos pos = BriskBridge.getWhitelistedBedPos(); return pos == null ? null : new Vec3(pos); }
      public static void setSlider(String module, String name, double value) { BriskBridge.setSlider(module, name, value); }
      public static void disable(String name) { BriskBridge.disable(name); }
      public static Entity getAimAssistTarget() { return Entity.of(BriskBridge.getAimAssistTarget()); }
      public static Vec3 getBedAuraPosition() { BlockPos pos = BriskBridge.getBedAuraPosition(); return pos == null ? null : new Vec3(pos); }
      private static Object getSliderData(String module, String name, int index, Object def) { Object[] data = BriskBridge.getSlider(module, name); return data == null ? def : data[index]; }
      public static double getSlider(String module, String name) { return (Double)getSliderData(module, name, 0, 0); }
      public static void enable(String name) { BriskBridge.enable(name); }
      public static Map<String, List<String>> getCategories() { return BriskBridge.getCategories(); }
      public static void setButton(String module, String name, boolean on) { BriskBridge.setButton(module, name, on); }
      public static void registerSlider(String name, String suffix, int def, String[] modes) { BriskBridge.registerSlider(name, suffix, def, modes); }
      public static String getSliderString(String module, String name) { return (String)getSliderData(module, name, 1, ""); }
      public static void registerButton(String name, boolean def) { BriskBridge.registerButton(name, def); }
      public static boolean getButton(String module, String name) { return BriskBridge.getButton(module, name); }
      public static Entity getKillAuraTarget() { return Entity.of(BriskBridge.getKillAuraTarget()); }
      public static void registerGroup(String name) { wtf.moonlight.script.BriskSupport.registerGroup(name); }
      public static void registerKey(String name, int key) { wtf.moonlight.script.BriskSupport.registerKey(name, key); }
      public static boolean getKeyPressed(String module, String name) { return BriskBridge.getKeyPressed(module, name); }
      public static void setKey(String module, String name, int key) { BriskBridge.setKey(module, name, key); }
      public static void registerDescription(String text) { BriskBridge.registerDescription(text); }
   }

   public static class config {
      private static final long MAX_CONFIG_SIZE_BYTES = 0x100000L;
      private static final String CONFIG_DIR = wtf.moonlight.Client.INSTANCE.getMainDir() + File.separator + "scripts" + File.separator + "data" + File.separator + "script_config.txt";
      private static final String SEPARATOR = ":";
      private static final String SEPARATOR_FULL = ": ";

      public static String get(String key) {
         if (key == null || key.isEmpty()) return null;
         try {
            ensureConfigFileExists();
            Path path = new File(CONFIG_DIR).toPath();
            if (Files.size(path) < MAX_CONFIG_SIZE_BYTES) {
               try (java.util.stream.Stream<String> lines = Files.lines(path)) {
                  return lines.filter(line -> line.startsWith(key + SEPARATOR_FULL)).findFirst().map(line -> line.substring((key + SEPARATOR_FULL).length())).orElse(null);
               }
            }
         } catch (IOException ignored) {
         }
         return null;
      }

      private static void ensureConfigFileExists() throws IOException {
         Path path = Paths.get(CONFIG_DIR);
         if (Files.notExists(path, new LinkOption[0])) {
            Files.createDirectories(path.getParent(), new FileAttribute[0]);
            Files.createFile(path, new FileAttribute[0]);
         }
      }

      public static String getDirectory() { return CONFIG_DIR; }

      public static boolean set(String key, String value) {
         if (key == null || key.isEmpty()) return false;
         key = key.replace(SEPARATOR, "");
         String entry = key + SEPARATOR_FULL + value;
         try {
            ensureConfigFileExists();
            Path path = new File(CONFIG_DIR).toPath();
            if (Files.size(path) < MAX_CONFIG_SIZE_BYTES) {
               ArrayList<String> lines = new ArrayList<>(Files.readAllLines(path));
               boolean replaced = false;
               for (int i = 0; i < lines.size(); i++) {
                  if (lines.get(i).startsWith(key + SEPARATOR_FULL)) {
                     lines.set(i, entry);
                     replaced = true;
                     break;
                  }
               }
               if (!replaced) lines.add(entry);
               Files.write(path, lines, new OpenOption[0]);
               return true;
            }
         } catch (IOException ignored) {
         }
         return false;
      }
   }

   public static class C10 extends CPacket {
      public ItemStack itemStack;
      public int slot;

      public C10(int slot, ItemStack itemStack) {
         super(new ServerboundSetCreativeModeSlotPacket(slot, itemStack == null ? net.minecraft.world.item.ItemStack.EMPTY : itemStack.itemStack));
         this.slot = slot;
         this.itemStack = itemStack;
      }

      public C10(byte ignored, ServerboundSetCreativeModeSlotPacket packet) {
         super(packet);
         this.slot = packet.slotNum();
         this.itemStack = ItemStack.of(packet.itemStack());
      }
   }

   public static class Entity {
      public boolean isLiving;
      private static final HashMap<Integer, Entity> cacheMap = new HashMap<>();
      public boolean isPlayer;
      public int entityId;
      net.minecraft.world.entity.Entity entity;
      public String type;
      public boolean isUser;

      public void setYaw(float yaw) { this.entity.setYRot(yaw); }
      public boolean isHoldingWeapon() { return this.isLiving && BriskBridge.isHoldingWeapon((LivingEntity)this.entity); }
      public void setPitch(float pitch) { this.entity.setXRot(pitch); }
      public int getStackSize() { return this.entity instanceof ItemEntity item ? item.getItem().getCount() : -1; }
      public boolean isSleeping() { return this.isPlayer && ((Player)this.entity).isSleeping(); }
      public String getDisplayName() { return this.entity instanceof ItemEntity item ? item.getItem().getHoverName().getString() : Legacy18.plain(this.entity.getDisplayName()); }
      public double getSpeed() { net.minecraft.world.phys.Vec3 m = this.entity.getDeltaMovement(); return Math.sqrt(m.x * m.x + m.z * m.z); }
      public float getPrevYaw() { return this.entity.yRotO; }
      public float getHealth() { return this.isLiving ? ((LivingEntity)this.entity).getHealth() : -1.0F; }
      public void setPrevYaw(float yaw) { this.entity.yRotO = yaw; }
      public int getMaxHurtTime() { return this.isLiving ? ((LivingEntity)this.entity).hurtDuration : -1; }
      public boolean isCollided() { return this.entity.horizontalCollision || this.entity.verticalCollision; }
      public String getUUID() { return this.entity.getUUID().toString(); }
      public float getPrevPitch() { return this.entity.xRotO; }
      public boolean isInLava() { return this.entity.isInLava(); }

      public List<Object[]> getPotionEffects() {
         if (!this.isLiving) return null;
         List<Object[]> out = new ArrayList<>();
         for (MobEffectInstance effect : ((LivingEntity)this.entity).getActiveEffects()) {
            out.add(new Object[]{Legacy18.potionId(effect.getEffect()), effect.getDescriptionId(), effect.getAmplifier(), effect.getDuration()});
         }
         return out;
      }

      public NetworkPlayer getNetworkPlayer() { return NetworkPlayer.of(mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(this.entity.getUUID())); }
      public boolean isCollidedHorizontally() { return this.entity.horizontalCollision; }

      protected Entity(net.minecraft.world.entity.Entity entity) {
         this.entity = entity;
         this.type = entity.getClass().getSimpleName();
         this.entityId = entity.getId();
         this.isLiving = entity instanceof LivingEntity;
         if (this.isLiving && (this.isPlayer = entity instanceof Player)) {
            this.isUser = mc.player != null && entity.getUUID().equals(mc.player.getUUID());
         }
      }

      public float getMoveAttribute() { return this.isLiving ? ((LivingEntity)this.entity).getSpeed() : -1.0F; }
      public Vec3 getPosition() { return new Vec3(this.entity.getX(), this.entity.getY(), this.entity.getZ()); }
      public float getPitch() { return this.entity.getXRot(); }
      public int getTicksExisted() { return this.entity.tickCount; }
      public boolean isInLiquid() { return this.isInWater() || this.isInLava(); }
      public boolean isSprinting() { return this.entity.isSprinting(); }
      public boolean isInvisible() { return this.entity.isInvisible(); }
      public void setPrevPitch(float pitch) { this.entity.xRotO = pitch; }
      public double getBPS() { if (!this.isLiving) return 0.0; double x = this.entity.getX() - this.entity.xo, z = this.entity.getZ() - this.entity.zo; return Math.sqrt(x * x + z * z) * 20.0; }
      public float getMaxHealth() { return this.isLiving ? ((LivingEntity)this.entity).getMaxHealth() : -1.0F; }
      public boolean isDead() { return this.entity.isRemoved() || this.isLiving && ((LivingEntity)this.entity).deathTime > 0; }
      public boolean isConsuming() { return this.isPlayer && BriskBridge.isConsuming((Player)this.entity); }
      public Vec3 getBlockPosition() { Vec3 p = this.getPosition(); return new Vec3(Mth.floor(p.x), Mth.floor(p.y + 0.5), Mth.floor(p.z)); }
      public String toString() { return "Entity(" + this.entityId + "," + this.type + "," + this.getName() + ")"; }
      public boolean isOnLadder() { return this.isLiving && ((LivingEntity)this.entity).onClimbable(); }
      public String getName() { return this.entity instanceof ItemEntity item ? BriskUtil.stripNamespace(BriskUtil.itemName(item.getItem().getItem())) : this.entity.getName().getString(); }
      public float getHeight() { return this.entity.getBbHeight(); }
      public boolean isOnEdge() { return BriskBridge.isOnEdge(this.entity); }
      public float getEyeHeight() { return this.entity.getEyeHeight(); }
      static net.minecraft.world.entity.Entity access$300(Entity entity) { return entity.entity; }
      public boolean isSwinging() { return this.isLiving && ((LivingEntity)this.entity).swinging; }
      public int getHurtTime() { return this.isLiving ? ((LivingEntity)this.entity).hurtTime : -1; }
      public Vec3 getLastPosition() { return new Vec3(this.entity.xOld, this.entity.yOld, this.entity.zOld); }
      public boolean isHoldingBlock() { return this.isLiving && ((LivingEntity)this.entity).getMainHandItem().getItem() instanceof BlockItem; }
      public boolean isHoldingSword() { return this.isLiving && wtf.moonlight.util.player.InventoryUtil.isSword(((LivingEntity)this.entity).getMainHandItem()); }
      public boolean isUsingItem() { return this.isPlayer && ((Player)this.entity).isUsingItem(); }
      public void setPosition(Vec3 position) { this.setPosition(position.x, position.y, position.z); }
      public int getSwingProgress() { return this.isLiving ? ((LivingEntity)this.entity).swingTime : -1; }
      public float getFallDistance() { return (float)this.entity.fallDistance; }
      public float getAbsorption() { return this.isLiving ? ((LivingEntity)this.entity).getAbsorptionAmount() : -1.0F; }
      public boolean isCollidedVertically() { return this.entity.verticalCollision; }
      public float getYaw() { return this.entity.getYRot(); }
      public boolean isSneaking() { return this.entity.isShiftKeyDown(); }
      public boolean onGround() { return this.entity.onGround(); }
      public double distanceToGround() { return BriskBridge.distanceToGround(this.entity); }

      protected static Entity of(net.minecraft.world.entity.Entity entity) {
         if (entity == null) return null;
         int key = entity.getId() + System.identityHashCode(entity);
         Entity wrapped = cacheMap.get(key);
         if (wrapped == null || wrapped.entity != entity) {
            wrapped = new Entity(entity);
            cacheMap.put(key, wrapped);
         }
         return wrapped;
      }

      public ItemStack getArmorInSlot(int slot) { return this.isPlayer && slot >= 0 && slot <= 3 ? ItemStack.of(((Player)this.entity).getItemBySlot(ARMOR[slot])) : null; }
      public static Entity protected_of(net.minecraft.world.entity.Entity entity) { return Entity.of(entity); }
      public boolean isInWater() { return this.entity.isInWater(); }
      public float getWidth() { return this.entity.getBbWidth(); }
      public void setPosition(double x, double y, double z) { this.entity.setPos(x, y, z); }
      public String getFacing() { return this.entity.getDirection().name(); }
      public boolean isRiding() { return this.entity.isPassenger(); }
      public boolean isBurning() { return this.entity.isOnFire(); }
      public int getAir() { return this.entity.getAirSupply(); }
      public float getExperience() { return this.isPlayer ? ((Player)this.entity).experienceProgress : 0.0F; }
      public int getExperienceLevel() { return this.isPlayer ? ((Player)this.entity).experienceLevel : 0; }
      public int getFireResistance() { return Math.max(0, -this.entity.getRemainingFireTicks()); }
      public Entity getFisher() { return this.entity instanceof FishingHook hook ? Entity.of(hook.getPlayerOwner()) : null; }
      public int getHunger() { return this.isPlayer ? ((Player)this.entity).getFoodData().getFoodLevel() : 0; }
      public float getSaturation() { return this.isPlayer ? ((Player)this.entity).getFoodData().getSaturationLevel() : 0.0F; }
      public Entity getRiddenByEntity() { return Entity.of(this.entity.getPassengers().isEmpty() ? null : this.entity.getPassengers().get(0)); }
      public Entity getRidingEntity() { return Entity.of(this.entity.getVehicle()); }
      public Vec3 getServerPosition() { return new Vec3(this.entity.getPositionCodec().getBase()); }
      public boolean isCreative() { return this.isPlayer && ((Player)this.entity).isCreative(); }
      public double distanceTo(Entity other) { return other == null ? -1.0 : this.getPosition().distanceTo(other.getPosition()); }
      public double distanceToSq(Entity other) { return other == null ? -1.0 : this.getPosition().distanceToSq(other.getPosition()); }
      public net.minecraft.world.entity.Entity raw() { return this.entity; }
      public ItemStack getHeldItem() { return this.isLiving ? ItemStack.of(((LivingEntity)this.entity).getMainHandItem()) : null; }
   }

   public static class render {
      public static int getFontWidth(String text) { return mc.font.width(text); }
      public static void block(int x, int y, int z, int color, boolean outline, boolean shade) { BriskBridge.renderBlock(x, y, z, color, outline, shade); }
      public static void line3D(Vec3 from, Vec3 to, float width, int color) { line3D(from.x, from.y, from.z, to.x, to.y, to.z, width, color); }

      public static void entity(Entity entity, int color, float partialTicks, boolean outline, boolean filled) {
         net.minecraft.world.entity.Entity raw = entity.entity;
         net.minecraft.world.phys.Vec3 p = raw.getPosition(partialTicks);
         AABB box = raw.getBoundingBox().move(p.subtract(raw.position()));
         RenderUtil.drawSelectionBoundingBox(box, outline, false, color);
         if (filled) {
            RenderUtil.drawSelectionBoundingBox(box, false, true, color & 0x00FFFFFF | 0x38000000);
         }
      }

      public static boolean isInView(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
         return RenderUtil.isBBInFrustum(new AABB(minX, minY, minZ, maxX, maxY, maxZ));
      }

      public static int getFontHeight() { return mc.font.lineHeight; }

      public static void item(ItemStack itemStack, float x, float y, float scale) {
         if (itemStack == null || itemStack.itemStack == null) return;
         if (scale != 1.0F) {
            GlStateManager.pushMatrix();
            GlStateManager.scale(scale, scale, scale);
         }
         BriskBridge.renderItem(itemStack.itemStack, x / scale, y / scale);
         if (scale != 1.0F) GlStateManager.popMatrix();
      }

      public static void draw3DPolygon(Vec3 center, double radius, int sides, double lineWidth, int color) {
         draw3DPolygon(center.x, center.y, center.z, radius, sides, lineWidth, color);
      }

      public static void drawBeam(double x, double y, double z, double radius, double height, int color, float alpha) {
         net.minecraft.world.phys.Vec3 camera = mc.gameRenderer.mainCamera().position();
         x -= camera.x;
         y -= camera.y;
         z -= camera.z;
         float r = (color >> 16 & 255) / 255.0F, g = (color >> 8 & 255) / 255.0F, b = (color & 255) / 255.0F;
         Tessellator tessellator = Tessellator.getInstance();
         WorldRenderer buffer = tessellator.getWorldRenderer();
         GlStateManager.disableTexture2D();
         GlStateManager.enableBlend();
         GlStateManager.disableCull();
         GlStateManager.depthMask(false);
         GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
         GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
         double minX = x + 0.3 - radius, maxX = x + 0.3 + radius;
         double minZ = z + 0.3 - radius, maxZ = z + 0.3 + radius;
         buffer.begin(7, DefaultVertexFormats.POSITION_COLOR);
         buffer.pos(minX, y + height, minZ).color(r, g, b, alpha).endVertex();
         buffer.pos(minX, y, minZ).color(r, g, b, alpha).endVertex();
         buffer.pos(maxX, y, minZ).color(r, g, b, alpha).endVertex();
         buffer.pos(maxX, y + height, minZ).color(r, g, b, alpha).endVertex();
         buffer.pos(maxX, y + height, maxZ).color(r, g, b, alpha).endVertex();
         buffer.pos(maxX, y, maxZ).color(r, g, b, alpha).endVertex();
         buffer.pos(minX, y, maxZ).color(r, g, b, alpha).endVertex();
         buffer.pos(minX, y + height, maxZ).color(r, g, b, alpha).endVertex();
         buffer.pos(minX, y + height, maxZ).color(r, g, b, alpha).endVertex();
         buffer.pos(minX, y, maxZ).color(r, g, b, alpha).endVertex();
         buffer.pos(minX, y, minZ).color(r, g, b, alpha).endVertex();
         buffer.pos(minX, y + height, minZ).color(r, g, b, alpha).endVertex();
         buffer.pos(maxX, y + height, minZ).color(r, g, b, alpha).endVertex();
         buffer.pos(maxX, y, minZ).color(r, g, b, alpha).endVertex();
         buffer.pos(maxX, y, maxZ).color(r, g, b, alpha).endVertex();
         buffer.pos(maxX, y + height, maxZ).color(r, g, b, alpha).endVertex();
         tessellator.draw();
         GlStateManager.depthMask(true);
         GlStateManager.enableCull();
         GlStateManager.disableBlend();
         GlStateManager.enableTexture2D();
      }

      public static void draw3DPolygon(double x, double y, double z, double radius, int sides, double lineWidth, int color) {
         if (sides < 3) return;
         net.minecraft.world.phys.Vec3 camera = mc.gameRenderer.mainCamera().position();
         GlStateManager.disableTexture2D();
         GlStateManager.enableBlend();
         GlStateManager.disableDepth();
         LegacyGL.setEnabled(2848, true);
         GlStateManager.depthMask(false);
         LegacyGL.lineWidth((float)lineWidth);
         GlStateManager.color((color >> 16 & 255) / 255.0F, (color >> 8 & 255) / 255.0F, (color & 255) / 255.0F, (color >> 24 & 255) / 255.0F);
         LegacyGL.begin(LegacyGL.LINES);
         for (int i = 0; i < sides * 2; i++) {
            double angle = Math.PI * 2.0 * i / sides + Math.toRadians(180.0);
            LegacyGL.vertex(x + Math.cos(angle) * radius - camera.x, y - camera.y, z + Math.sin(angle) * radius - camera.z);
         }
         LegacyGL.end();
         gl.resetColor();
         GlStateManager.depthMask(true);
         LegacyGL.setEnabled(2848, false);
         GlStateManager.enableDepth();
         GlStateManager.disableBlend();
         GlStateManager.enableTexture2D();
      }

      public static void block(Vec3 position, int color, boolean outline, boolean shade) {
         block(Mth.floor(position.x), Mth.floor(position.y), Mth.floor(position.z), color, outline, shade);
      }

      public static Vec3 worldToScreen(double x, double y, double z, int scale, float partialTicks) {
         float[] projected = Projection.project2D(x, y, z);
         if (projected == null) return null;
         float multiplier = scale == 0 ? 1.0F : mc.getWindow().getGuiScale() / scale;
         return new Vec3(projected[0] * multiplier, projected[1] * multiplier, projected[2]);
      }

      public static boolean isInView(Entity entity) { return RenderUtil.isBBInFrustum(entity.entity.getBoundingBox()); }

      public static void rect(float left, float top, float right, float bottom, int color) {
         if (left < right) { float t = left; left = right; right = t; }
         if (top < bottom) { float t = top; top = bottom; bottom = t; }
         Tessellator tessellator = Tessellator.getInstance();
         WorldRenderer buffer = tessellator.getWorldRenderer();
         GlStateManager.enableBlend();
         GlStateManager.disableTexture2D();
         GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
         GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
         buffer.begin(7, DefaultVertexFormats.POSITION_COLOR);
         buffer.pos(left, bottom, 0.0).color((color >> 16 & 255) / 255.0F, (color >> 8 & 255) / 255.0F, (color & 255) / 255.0F, (color >> 24 & 255) / 255.0F).endVertex();
         buffer.pos(right, bottom, 0.0).color((color >> 16 & 255) / 255.0F, (color >> 8 & 255) / 255.0F, (color & 255) / 255.0F, (color >> 24 & 255) / 255.0F).endVertex();
         buffer.pos(right, top, 0.0).color((color >> 16 & 255) / 255.0F, (color >> 8 & 255) / 255.0F, (color & 255) / 255.0F, (color >> 24 & 255) / 255.0F).endVertex();
         buffer.pos(left, top, 0.0).color((color >> 16 & 255) / 255.0F, (color >> 8 & 255) / 255.0F, (color & 255) / 255.0F, (color >> 24 & 255) / 255.0F).endVertex();
         tessellator.draw();
         gl.resetColor();
         GlStateManager.enableTexture2D();
         GlStateManager.disableBlend();
      }

      public static void tracer(Vec3 target, float width, int color, float partialTicks) { tracer(target.x, target.y, target.z, width, color, partialTicks); }
      public static void tracer(double x, double y, double z, float width, int color, float partialTicks) { line3D(mc.player.getX(), mc.player.getY() + mc.player.getEyeHeight(), mc.player.getZ(), x, y, z, width, color); }
      public static Vec3 getPosition() { return new Vec3(mc.gameRenderer.mainCamera().position()); }

      public static void line3D(double x1, double y1, double z1, double x2, double y2, double z2, float width, int color) {
         net.minecraft.world.phys.Vec3 camera = mc.gameRenderer.mainCamera().position();
         x2 -= camera.x;
         y2 -= camera.y;
         z2 -= camera.z;
         GlStateManager.enableBlend();
         LegacyGL.setEnabled(2848, true);
         GlStateManager.disableDepth();
         GlStateManager.disableTexture2D();
         LegacyGL.lineWidth(width);
         GlStateManager.color((color >> 16 & 255) / 255.0F, (color >> 8 & 255) / 255.0F, (color & 255) / 255.0F, (color >> 24 & 255) / 255.0F);
         LegacyGL.begin(LegacyGL.LINE_LOOP);
         LegacyGL.vertex(x1 - mc.player.getX(), y1 - mc.player.getY(), z1 - mc.player.getZ());
         LegacyGL.vertex(x2, y2, z2);
         LegacyGL.end();
         gl.resetColor();
         GlStateManager.enableTexture2D();
         GlStateManager.enableDepth();
         LegacyGL.setEnabled(2848, false);
         GlStateManager.disableBlend();
      }

      public static void image(Image image, float x, float y, float width, float height) {
         if (image == null || !image.isLoaded()) return;
         if (image.textureId == -1) {
            image.textureId = GlStateManager.generateTexture();
            GlStateManager.bindTexture(image.textureId);
            int[] pixels = image.bufferedImage.getRGB(0, 0, image.width, image.height, null, 0, image.width);
            wtf.moonlight.util.render.legacy.LegacyTextures.uploadArgb(image.width, image.height, java.nio.IntBuffer.wrap(pixels));
            wtf.moonlight.util.render.legacy.LegacyTextures.setLinear(image.textureId, false);
         }
         GlStateManager.enableTexture2D();
         GlStateManager.bindTexture(image.textureId);
         GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
         Tessellator tessellator = Tessellator.getInstance();
         WorldRenderer buffer = tessellator.getWorldRenderer();
         buffer.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
         buffer.pos(x, y + height, 0.0).tex(0.0, 1.0).color(255, 255, 255, 255).endVertex();
         buffer.pos(x + width, y + height, 0.0).tex(1.0, 1.0).color(255, 255, 255, 255).endVertex();
         buffer.pos(x + width, y, 0.0).tex(1.0, 0.0).color(255, 255, 255, 255).endVertex();
         buffer.pos(x, y, 0.0).tex(0.0, 0.0).color(255, 255, 255, 255).endVertex();
         tessellator.draw();
         gl.resetColor();
      }

      public static void entityGui(Entity entity, int x, int y, float mouseX, float mouseY, int scale) {
         if (entity.isLiving) RenderUtil.drawEntityOnScreen(x, y, scale, mouseX, mouseY, (LivingEntity)entity.entity);
      }

      public static void roundedRect(float x1, float y1, float x2, float y2, float radius, int color) { BriskBridge.roundedRect(x1, y1, x2, y2, radius, color); }
      public static void drawBeam(Vec3 position, double radius, double height, int color, float alpha) { drawBeam(position.x, position.y, position.z, radius, height, color, alpha); }
      public static void tracer(Entity entity, float width, int color, float partialTicks) {
         net.minecraft.world.entity.Entity raw = entity.entity;
         net.minecraft.world.phys.Vec3 p = raw.getPosition(partialTicks);
         tracer(p.x, p.y + raw.getEyeHeight(), p.z, width, color, partialTicks);
      }
      public static double[] getRotations() { return getCameraRotations(); }

      public static void text2d(String text, float x, float y, float scale, int color, boolean shadow) { render.text(text, x, y, scale, color, shadow); }

      public static void text3d(String text, Vec3 position, float scale, boolean shadow, boolean depth, int color) {
         net.minecraft.world.phys.Vec3 camera = mc.gameRenderer.mainCamera().position();
         double[] rotations = getCameraRotations();
         GlStateManager.pushMatrix();
         GlStateManager.translate(position.x - camera.x, position.y - camera.y, position.z - camera.z);
         GlStateManager.rotate((float)-rotations[0], 0.0F, 1.0F, 0.0F);
         GlStateManager.rotate((mc.options.getCameraType().isMirrored() ? -1.0F : 1.0F) * (float)rotations[1], 1.0F, 0.0F, 0.0F);
         float k = 0.02666667F * scale;
         GlStateManager.scale(-k, -k, k);
         GlStateManager.disableLighting();
         if (!depth) { GlStateManager.disableDepth(); GlStateManager.depthMask(false); }
         GlStateManager.enableBlend();
         GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
         RenderUtil.drawVanillaString(mc.font, text, -mc.font.width(text) / 2.0F, 0.0F, color, shadow);
         if (!depth) { GlStateManager.enableDepth(); GlStateManager.depthMask(true); }
         GlStateManager.disableBlend();
         gl.resetColor();
         GlStateManager.popMatrix();
      }

      public static double[] getCameraRotations() {
         net.minecraft.world.entity.Entity e = mc.getCameraEntity();
         if (e == null) return new double[]{0.0, 0.0};
         float pt = wtf.moonlight.script.BriskSupport.partialTicks();
         return new double[]{e.yRotO + (e.getYRot() - e.yRotO) * pt, e.xRotO + (e.getXRot() - e.xRotO) * pt};
      }

      public static void resetEquippedProgress() { mc.gameRenderer.itemInHandRenderer.itemUsed(InteractionHand.MAIN_HAND); }

      public static void text(String text, float x, float y, float scale, int color, boolean shadow) {
         if (scale != 1.0F) { GlStateManager.pushMatrix(); GlStateManager.scale(scale, scale, scale); }
         GlStateManager.enableBlend();
         GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
         RenderUtil.drawVanillaString(mc.font, text, x / scale, y / scale, color, shadow);
         GlStateManager.disableBlend();
         if (scale != 1.0F) GlStateManager.popMatrix();
      }

      public static void line2D(double x1, double y1, double x2, double y2, float width, int color) {
         GlStateManager.enableBlend();
         LegacyGL.setEnabled(2848, true);
         GlStateManager.disableDepth();
         GlStateManager.disableTexture2D();
         LegacyGL.lineWidth(width);
         GlStateManager.color((color >> 16 & 255) / 255.0F, (color >> 8 & 255) / 255.0F, (color & 255) / 255.0F, (color >> 24 & 255) / 255.0F);
         LegacyGL.begin(LegacyGL.LINE_LOOP);
         LegacyGL.vertex(x1, y1, 0.0);
         LegacyGL.vertex(x2, y2, 0.0);
         LegacyGL.end();
         gl.resetColor();
         GlStateManager.enableTexture2D();
         GlStateManager.enableDepth();
         LegacyGL.setEnabled(2848, false);
         GlStateManager.disableBlend();
      }

      public static int getThemeRGB(String name) { return BriskBridge.getThemeRGB(name); }
      public static Vec3 worldToScreen(Vec3 position, int scale, float partialTicks) { return worldToScreen(position.x, position.y, position.z, scale, partialTicks); }

      public static class blur {
         public static void prepare() { BriskBridge.prepareBlur(); }
         public static void apply(int passes, float radius) { BriskBridge.applyBlur(passes, radius); }
      }

      public static class bloom {
         public static void apply(int passes, float radius) { BriskBridge.applyBloom(passes, radius); }
         public static void prepare() { BriskBridge.prepareBloom(); }
      }
   }

   public static class C0F extends CPacket {
      public int windowId;
      public short uid;

      public C0F(int windowId, short uid) {
         super(new ServerboundContainerSlotStateChangedPacket(uid, windowId, true));
         this.windowId = windowId;
         this.uid = uid;
      }

      public C0F(byte ignored, ServerboundContainerSlotStateChangedPacket packet) {
         super(packet);
         this.windowId = packet.containerId();
         this.uid = (short)packet.slotId();
      }
   }

   public static class C03 extends CPacket {
      public boolean ground;
      public boolean moving;
      public float yaw;
      public boolean rotating;
      public float pitch;
      public Vec3 position;

      public C03(byte ignored, ServerboundMovePlayerPacket packet) {
         super(packet);
         net.minecraft.world.entity.Entity player = mc.player;
         this.position = new Vec3(packet.getX(player == null ? 0.0 : player.getX()), packet.getY(player == null ? 0.0 : player.getY()), packet.getZ(player == null ? 0.0 : player.getZ()));
         this.yaw = packet.getYRot(player == null ? 0.0F : player.getYRot());
         this.pitch = packet.getXRot(player == null ? 0.0F : player.getXRot());
         this.ground = packet.isOnGround();
         this.moving = packet.hasPosition();
         this.rotating = packet.hasRotation();
      }

      public C03(Vec3 position, boolean ground) {
         super(new ServerboundMovePlayerPacket.Pos(position.x, position.y, position.z, ground, mc.player != null && mc.player.horizontalCollision));
         this.position = position;
         this.ground = ground;
         this.moving = true;
      }

      public C03(Vec3 position, float yaw, float pitch, boolean ground) {
         super(new ServerboundMovePlayerPacket.PosRot(position.x, position.y, position.z, yaw, pitch, ground, mc.player != null && mc.player.horizontalCollision));
         this.position = position;
         this.yaw = yaw;
         this.pitch = pitch;
         this.ground = ground;
         this.moving = true;
         this.rotating = true;
      }

      public C03(float yaw, float pitch, boolean ground) {
         super(new ServerboundMovePlayerPacket.Rot(yaw, pitch, ground, mc.player != null && mc.player.horizontalCollision));
         this.yaw = yaw;
         this.pitch = pitch;
         this.ground = ground;
         this.rotating = true;
      }

      public C03(boolean ground) {
         super(new ServerboundMovePlayerPacket.StatusOnly(ground, mc.player != null && mc.player.horizontalCollision));
         this.ground = ground;
      }
   }

   public static class C02 extends CPacket {
      public String action;
      public Vec3 hitVec;
      public Entity entity;

      public C02(byte ignored, ServerboundAttackPacket packet) {
         super(packet);
         this.entity = Entity.of(mc.level == null ? null : mc.level.getEntity(packet.entityId()));
         this.action = "ATTACK";
      }

      public C02(byte ignored, ServerboundInteractPacket packet) {
         super(packet);
         this.entity = Entity.of(mc.level == null ? null : mc.level.getEntity(packet.entityId()));
         this.action = packet.location() == null ? "INTERACT" : "INTERACT_AT";
         if (packet.location() != null) this.hitVec = new Vec3(packet.location());
      }

      private static Packet<?> create(Entity entity, String action, Vec3 hitVec) {
         if ("ATTACK".equalsIgnoreCase(action)) return new ServerboundAttackPacket(entity.entityId);
         if (hitVec != null || "INTERACT_AT".equalsIgnoreCase(action)) {
            return new ServerboundInteractPacket(entity.entityId, InteractionHand.MAIN_HAND, Vec3.getVec3(hitVec == null ? new Vec3() : hitVec), false);
         }
         return wtf.moonlight.util.packet.PacketUtils.interactPacket(entity.entity, false, InteractionHand.MAIN_HAND);
      }

      public C02(Entity entity, String action, Vec3 hitVec) {
         super(create(entity, action, hitVec));
         this.entity = entity;
         this.action = action;
         this.hitVec = hitVec;
      }
   }

   public static class S27 extends SPacket {
      public float strength;
      public Vec3 position;
      public Vec3 motion;

      public S27(ClientboundExplodePacket packet) {
         super(packet);
         this.strength = packet.radius();
         this.position = new Vec3(packet.center());
         this.motion = packet.playerKnockback().map(Vec3::new).orElse(null);
      }
   }

   public static class client {
  /**
  * Brisk bS：拿着 item 能不能贴着 pos 这个方块的 face 面（"UP" "DOWN" "NORTH" ...）放方块：
  * 手里是方块物品、被贴的方块不是空气 / 可替换、放上去的位置可替换且不和实体碰撞。
  */
      public static boolean canPlaceBlock(ItemStack item, Vec3 pos, String face) {
         if (item == null || item.itemStack == null || !(item.itemStack.getItem() instanceof net.minecraft.world.item.BlockItem bi) || mc.level == null || pos == null) {
            return false;
         }

         net.minecraft.core.Direction dir;
         try {
            dir = net.minecraft.core.Direction.valueOf(face == null ? "UP" : face.toUpperCase());
         } catch (IllegalArgumentException e) {
            return false;
         }

         net.minecraft.core.BlockPos against = net.minecraft.core.BlockPos.containing(pos.x, pos.y, pos.z);
         net.minecraft.world.level.block.state.BlockState support = mc.level.getBlockState(against);
         if (support.isAir() || support.canBeReplaced() || !support.getFluidState().isEmpty() && support.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) {
            return false;
         }

         net.minecraft.core.BlockPos target = against.relative(dir);
         if (!mc.level.getBlockState(target).canBeReplaced() || !mc.level.getWorldBorder().isWithinBounds(target)) {
            return false;
         }

         net.minecraft.world.level.block.state.BlockState place = bi.getBlock().defaultBlockState();
         net.minecraft.world.phys.shapes.VoxelShape shape = place.getCollisionShape(mc.level, target);
         return shape.isEmpty() || mc.level.isUnobstructed(null, shape.move(target.getX(), target.getY(), target.getZ()));
      }

      public static void setSneak(boolean sneak) { mc.player.input.keyPresses = input(mc.player.input, mc.player.input.getMoveVector().y, mc.player.input.getMoveVector().x, mc.player.input.keyPresses.jump(), sneak); }
      public static void attack(Entity entity) { BriskBridge.attack(Entity.access$300(entity)); }
      public static void setForward(float forward) { ClientInput in = mc.player.input; setMoveVector(in, forward, in.getMoveVector().x); in.keyPresses = input(in, forward, in.getMoveVector().x, in.keyPresses.jump(), in.keyPresses.shift()); }
      public static int getFPS() { return mc.getFps(); }
      public static void sendPacketNoEvent(CPacket packet) { BriskBridge.sendPacketNoEvent(packet.packet); }
      public static void setStrafe(float strafe) { ClientInput in = mc.player.input; setMoveVector(in, in.getMoveVector().y, strafe); in.keyPresses = input(in, in.getMoveVector().y, strafe, in.keyPresses.jump(), in.keyPresses.shift()); }
      public static void removeFriend(String name) { BriskBridge.removeFriend(name); }
      public static boolean isFlying() { return mc.player.getAbilities().flying; }
      public static boolean isMoving() { return getForward() != 0.0F || getStrafe() != 0.0F; }

      public static Object[] raycastEntity(double range, float yaw, float pitch) {
         net.minecraft.world.entity.Entity hit = null;
         HitResult blockHit = mc.player.pick(range, 1.0F, false);
         net.minecraft.world.phys.Vec3 eye = mc.player.getEyePosition(1.0F);
         net.minecraft.world.phys.Vec3 look = BriskUtil.lookVec(yaw, pitch);
         net.minecraft.world.phys.Vec3 end = eye.add(look.scale(range));
         net.minecraft.world.phys.Vec3 hitVec = null;
         net.minecraft.world.entity.Entity camera = mc.getCameraEntity();
         List<net.minecraft.world.entity.Entity> entities = mc.level.getEntities(camera, camera.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0));
         double closest = range;
         for (net.minecraft.world.entity.Entity candidate : entities) {
            if (!(candidate instanceof LivingEntity living) || !candidate.isPickable() || living.deathTime != 0) continue;
            AABB box = candidate.getBoundingBox().inflate(candidate.getPickRadius());
            java.util.Optional<net.minecraft.world.phys.Vec3> intercept = box.clip(eye, end);
            if (box.contains(eye)) {
               if (closest > 0.0 || closest == 0.0) {
                  hit = candidate;
                  hitVec = intercept.orElse(eye);
                  closest = 0.0;
               }
               continue;
            }
            if (intercept.isEmpty()) continue;
            double distance = eye.distanceTo(intercept.get());
            if (distance >= closest && closest != 0.0) continue;
            if (candidate == camera.getVehicle()) {
               if (closest != 0.0) continue;
               hit = candidate;
               hitVec = intercept.get();
               continue;
            }
            hit = candidate;
            hitVec = intercept.get();
            closest = distance;
         }
         if (hit != null && (closest < range || blockHit.getType() == HitResult.Type.MISS)) {
            Vec3 relative = new Vec3(hitVec.x - hit.getX(), hitVec.y - hit.getY(), hitVec.z - hit.getZ());
            return new Object[]{new Entity(hit), relative, eye.distanceToSqr(hitVec)};
         }
         return null;
      }

      public static void processPacket(SPacket packet) { wtf.moonlight.util.packet.PacketUtils.receive(packet.packet); }
      public static long getMaxMemory() { return Runtime.getRuntime().maxMemory(); }
      public static boolean sleep(long millis) {
         try {
            return wtf.moonlight.script.BriskSupport.blocking(() -> { Thread.sleep(Math.max(0L, millis)); return true; });
         } catch (Exception e) {
            return false;
         }
      }
      public static boolean isFriend(String name) { return BriskBridge.isFriend(name); }
      public static void log(Object object) { BriskUtil.LOGGER.info(object); }
      public static void setTimer(double speed) { BriskBridge.setTimer(speed); }
      public static boolean isJump() { return mc.player.input.keyPresses.jump(); }
      public static int[] getDisplaySize() { ScaledResolution resolution = new ScaledResolution(mc); return new int[]{resolution.getScaledWidth(), resolution.getScaledHeight(), resolution.getScaleFactor()}; }
      public static float getForward() { return mc.player.input.getMoveVector().y; }
      public static void setRenderArmPitch(float pitch) { mc.player.setXRot(pitch); mc.player.xRotO = pitch; }
      public static Object[] raycastEntity(double range) { return raycastEntity(range, mc.player.getYRot(), mc.player.getXRot()); }
      public static void jump() { mc.player.jumpFromGround(); }
      public static void swingReset() { swing(); resetEquippedProgress(); }
      private static void resetEquippedProgress() { mc.gameRenderer.itemInHandRenderer.itemUsed(InteractionHand.MAIN_HAND); }
      public static void enableMovementFix() { wtf.moonlight.script.BriskSupport.movementFix(); }

      public static String getRecordPlaying() {
         try {
            int time = BriskReflection.RECORD_TIMER.get().getInt(mc.gui.hud);
            Object value = BriskReflection.RECORD.get().get(mc.gui.hud);
            return time > 0 && value instanceof Component c ? Legacy18.formatted(c) : "";
         } catch (Exception e) {
            return "";
         }
      }

      public static float getRenderArmYaw() { return mc.player.getYRot(); }
      public static void setRenderArmYaw(float yaw) { mc.player.setYRot(yaw); }

      public static List<String[]> getResourcePacks() {
         List<String[]> out = new ArrayList<>();
         for (net.minecraft.server.packs.repository.Pack pack : mc.getResourcePackRepository().getSelectedPacks()) {
            out.add(new String[]{pack.getId(), pack.getDescription().getString()});
         }
         return out;
      }

      public static String getTitle() { return client.titleField(BriskReflection.TITLE); }
      public static String getSubTitle() { return client.titleField(BriskReflection.SUBTITLE); }
      private static String titleField(BriskReflection.Ref ref) {
         try {
            int time = BriskReflection.TITLE_TIMER.get().getInt(mc.gui.hud);
            Object value = ref.get().get(mc.gui.hud);
            return time > 0 && value instanceof Component c ? Legacy18.formatted(c) : "";
         } catch (Exception e) {
            return "";
         }
      }
      public static String getTabHeader() { return componentField(BriskReflection.HEADER); }
      public static String getTabFooter() { return componentField(BriskReflection.FOOTER); }
      public static boolean inFocus() { return mc.isWindowActive(); }
      public static boolean isRiding() { return mc.player != null && mc.player.isPassenger(); }
      public static boolean isSinglePlayer() { return mc.hasSingleplayerServer(); }
      public static boolean isSpectator() { return mc.player != null && mc.player.isSpectator(); }
      public static void ping() { BriskBridge.pling(); }

      public static void processPacketNoEvent(SPacket packet) { processDirect(packet.packet); }
      private static void processDirect(Packet packet) {
         try {
            if (mc.getConnection() != null) packet.handle(mc.getConnection().getConnection().getPacketListener());
         } catch (Exception ignored) {
         }
      }

      public static void setItemInUse(int count) {
         if (mc.player != null && !mc.player.getMainHandItem().isEmpty()) {
            mc.player.startUsingItem(InteractionHand.MAIN_HAND);
            try {
               java.lang.reflect.Field field = LivingEntity.class.getDeclaredField("useItemRemaining");
               field.setAccessible(true);
               field.setInt(mc.player, count);
            } catch (ReflectiveOperationException ignored) {
            }
         }
      }
      public static float getRenderArmPitch() { return mc.player.getXRot(); }
      public static boolean allowFlying() { return mc.player.getAbilities().mayfly; }
      public static void removeEnemy(String name) { BriskBridge.removeEnemy(name); }
      public static void setMotion(double x, double y, double z) { mc.player.setDeltaMovement(x, y, z); }
      public static int getUID() { return BriskBridge.getUID(); }
      public static void playSound(String sound, float volume, float pitch) { net.minecraft.sounds.SoundEvent event = Legacy18.sound(sound); if (event != null) mc.player.playSound(event, volume, pitch); }
      public static boolean allowEditing() { return mc.player.getAbilities().mayBuild; }
      public static void setMotion(Vec3 motion) { setMotion(motion.x, motion.y, motion.z); }
      public static String getServerIP() { return mc.hasSingleplayerServer() || mc.getCurrentServer() == null ? "" : mc.getCurrentServer().ip; }
      public static Entity getPlayer() { return Entity.of(mc.player); }
      public static boolean isSingleplayer() { return mc.hasSingleplayerServer(); }
      public static long getFreeMemory() { return Runtime.getRuntime().freeMemory(); }
      public static void addFriend(String name) { BriskBridge.addFriend(name); }
      public static void setSpeed(double speed) { BriskBridge.setSpeed(speed); }
      public static void setTabName(String name, String display) {
         PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(name);
         if (info != null) info.setTabListDisplayName(display == null ? null : Component.literal(util.color(display)));
      }
      public static void setFlying(boolean flying) { mc.player.getAbilities().flying = flying; }
      public static void sendPacket(CPacket packet) { BriskBridge.sendPacket(packet.packet); }
      public static long nanoTime() { return System.nanoTime(); }
      public static boolean isSneak() { return mc.player.input.keyPresses.shift(); }
      public static Object[] raycastBlock(double range) { return raycastBlock(range, mc.player.getYRot(), mc.player.getXRot()); }
      public static void setJump(boolean jump) { ClientInput in = mc.player.input; in.keyPresses = input(in, in.getMoveVector().y, in.getMoveVector().x, jump, in.keyPresses.shift()); }
      public static boolean canSeeEntity(Entity entity) { return entity != null && BriskBridge.canSeeEntity(entity.entity); }
      public static boolean isEnemy(String name) { return BriskBridge.isEnemy(name); }
      public static void pling() { BriskBridge.pling(); }
      public static void addEnemy(String name) { BriskBridge.addEnemy(name); }
      public static long getTotalMemory() { return Runtime.getRuntime().totalMemory(); }
      public static void multiplyMotion(double factor) { net.minecraft.world.phys.Vec3 m = mc.player.getDeltaMovement(); mc.player.setDeltaMovement(m.x * factor, m.y, m.z * factor); }

      public static boolean runForgeCommand(String command) {
         net.minecraft.client.server.IntegratedServer server = mc.getSingleplayerServer();
         if (server == null) return false;
         try {
            return server.getCommands().getDispatcher().execute(command, server.createCommandSourceStack()) != 0;
         } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            return false;
         }
      }
      public static String getServerDirection(PlayerState state) { return BriskBridge.getServerDirection(state); }
      public static void setSpeedForward(double speed) { BriskBridge.setSpeedForward(speed); }
      public static void swing() { mc.player.swing(InteractionHand.MAIN_HAND); }
      public static void dropItem(boolean all) { mc.player.drop(all); }

      public static Object[] raycastBlock(double range, float yaw, float pitch) {
         net.minecraft.world.phys.Vec3 eye = mc.player.getEyePosition(1.0F);
         net.minecraft.world.phys.Vec3 end = eye.add(BriskUtil.lookVec(yaw, pitch).scale(range));
         BlockHitResult hit = mc.level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
         if (hit.getType() != HitResult.Type.BLOCK) return null;
         Vec3 pos = new Vec3(hit.getBlockPos());
         Vec3 offset = new Vec3(hit.getLocation().x - pos.x, hit.getLocation().y - pos.y, hit.getLocation().z - pos.z);
         return new Object[]{pos, offset, hit.getDirection().name()};
      }

      public static boolean placeBlock(Vec3 position, String facing, Vec3 offset) {
         return mc.gameMode.onPlayerRightClick(mc.player, mc.level, mc.player.getMainHandItem(), Vec3.getBlockPos(position), BriskUtil.enumByName(Direction.class, facing), Vec3.getVec3(offset));
      }
      public static void closeScreen() { if (getScreen().contains("GuiBrisk")) mc.gui.setScreen(null); else mc.player.closeContainer(); }
      public static float getStrafe() { return mc.player.input.getMoveVector().x; }
      public static float[] getRotationsToEntity(Entity entity) { return BriskBridge.getRotationsToEntity(entity.entity); }
      public static Vec3 getMotion() { return new Vec3(mc.player.getDeltaMovement()); }
      public static String getUser() { return BriskBridge.getUser(); }
      public static void async(Runnable runnable) { wtf.moonlight.script.BriskSupport.async(runnable); }
      public static float[] getRotationsToBlock(Vec3 position, String facing) { return BriskBridge.getRotationsToBlock(Vec3.getBlockPos(position), BriskUtil.enumByName(Direction.class, facing)); }
      public static int timeTag() { return (int)(time() % 10000L); }
      public static boolean isCreative() { return mc.player.getAbilities().instabuild; }
      public static String debug(String key) { return BriskBridge.debug(key); }
      public static void print(Object object) { BriskBridge.sendMessageNoPrefix(object); }
      public static String getVersion() { return BriskBridge.getVersion(); }
      public static boolean isFacingDiagonal() { return BriskBridge.isFacingDiagonal(); }
      public static String getDirection() { return BriskBridge.getDirection(); }
      public static float[] getRotationsToBlock(Vec3 position) { return getRotationsToBlock(position, null); }
      public static String getScreen() { return BriskBridge.getScreen(); }
      public static float[] getRotations(Vec3 position) { return BriskBridge.getRotationsToPos(position.x, position.y, position.z); }
      public static void chat(String message) {
         if (BriskUtil.inGame() && mc.getConnection() != null) {
            if (message.startsWith("/")) mc.getConnection().sendCommand(message.substring(1)); else mc.getConnection().sendChat(message);
         }
      }
      public static boolean isDiagonal() { return BriskBridge.isDiagonal(); }
      public static long time() { return System.currentTimeMillis(); }
      public static boolean runBriskCommand(String command) { return BriskBridge.runBriskCommand(command); }
      public static void removePotionEffect(int id) { Holder<net.minecraft.world.effect.MobEffect> effect = Legacy18.potion(id); if (effect != null) mc.player.removeEffect(effect); }
      public static void setSprinting(boolean sprinting) { mc.player.setSprinting(sprinting); }
   }

   public static class bridge {
      private static final Map<String, Object> dataMap = new HashMap<>();
      public static Object get(String key) { return dataMap.get(key); }
      public static void add(String key, Object value) { dataMap.put(key, value); }
      public static boolean has(String key) { return dataMap.containsKey(key); }
      public static void add(String key) { add(key, null); }
      public static Object remove(String key) { return dataMap.remove(key); }
      public static void clear() { dataMap.clear(); }
   }

   public static class S08 extends SPacket {
      public float yaw;
      public Vec3 position;
      public float pitch;

      public S08(ClientboundPlayerPositionPacket packet) {
         super(packet);
         this.position = new Vec3(packet.change().position());
         this.yaw = packet.change().yRot();
         this.pitch = packet.change().xRot();
      }
   }

   public static class S06 extends SPacket {
      public int food;
      public float health;
      public float saturation;

      public S06(ClientboundSetHealthPacket packet) {
         super(packet);
         this.health = packet.getHealth();
         this.saturation = packet.getSaturation();
         this.food = packet.getFood();
      }
   }

   public static class S2A extends SPacket {
      public String type;
      public int count;
      public float speed;
      public int[] args;
      public Vec3 offset;
      public Vec3 position;

      public S2A(ClientboundLevelParticlesPacket packet) {
         super(packet);
         Identifier id = BuiltInRegistries.PARTICLE_TYPE.getKey(packet.getParticle().getType());
         this.type = id == null ? "null" : id.getPath();
         this.position = new Vec3(packet.getX(), packet.getY(), packet.getZ());
         this.offset = new Vec3(packet.getXDist(), packet.getYDist(), packet.getZDist());
         this.speed = packet.getMaxSpeed();
         this.count = packet.getCount();
         this.args = new int[0];
      }
   }

   public static class C0B extends CPacket {
      public int horsepower;
      public String action;

      public C0B(String action, int horsepower) {
         super(create(action, horsepower));
         this.action = action;
         this.horsepower = horsepower;
      }

      public C0B(byte ignored, ServerboundPlayerCommandPacket packet) {
         super(packet);
         this.action = packet.getAction().name();
         this.horsepower = packet.getData();
      }

      public C0B(byte ignored, net.minecraft.network.protocol.game.ServerboundPlayerInputPacket packet) {
         super(packet);
         this.action = packet.input().shift() ? "START_SNEAKING" : "STOP_SNEAKING";
      }

      private static Packet<?> create(String action, int horsepower) {
         if ("START_SNEAKING".equalsIgnoreCase(action) || "STOP_SNEAKING".equalsIgnoreCase(action)) {
            Input old = mc.player.input.keyPresses;
            return new net.minecraft.network.protocol.game.ServerboundPlayerInputPacket(new Input(old.forward(), old.backward(), old.left(), old.right(), old.jump(), "START_SNEAKING".equalsIgnoreCase(action), old.sprint()));
         }
         return new ServerboundPlayerCommandPacket(mc.player, BriskUtil.enumByName(ServerboundPlayerCommandPacket.Action.class, action), horsepower);
      }
   }

   public static class Block {
      public double height;
      private final BlockState state;
      public double length;
      public String name;
      public double width;
      public String type;
      public boolean interactable;
      public int variant;

      public String toString() { return "Block(" + this.type + "," + this.name + ")"; }

      public Block(BlockState state) {
         this.state = state;
         net.minecraft.world.level.block.Block block = state.getBlock();
         this.type = block.getClass().getSimpleName();
         this.name = BriskUtil.blockName(block);
         this.variant = net.minecraft.world.level.block.Block.getId(state);
         this.interactable = BriskBridge.canInteract(block);
         net.minecraft.world.phys.shapes.VoxelShape shape = state.getShape(mc.level == null ? net.minecraft.world.level.EmptyBlockGetter.INSTANCE : mc.level, BlockPos.ZERO);
         if (shape.isEmpty()) {
            this.height = this.width = this.length = 0.0;
         } else {
            AABB bounds = shape.bounds();
            this.height = bounds.maxY;
            this.width = bounds.maxX;
            this.length = bounds.maxZ;
         }
      }

      public Block(int x, int y, int z) { this(mc.level.getBlockState(new BlockPos(x, y, z))); }
   }

   public static class C09 extends CPacket {
      public int slot;
      public C09(byte ignored, ServerboundSetCarriedItemPacket packet) { super(packet); this.slot = packet.getSlot(); }
      public C09(int slot) { super(new ServerboundSetCarriedItemPacket(slot)); this.slot = slot; }
   }

   public static class PlayerState {
      public double x;
      public double z;
      public boolean isSneaking;
      public double y;
      public float yaw;
      public float pitch;
      public boolean isSprinting;
      public boolean onGround;

      public PlayerState(Object[] values) {
         this.x = (Double)values[0];
         this.y = (Double)values[1];
         this.z = (Double)values[2];
         this.yaw = (Float)values[3];
         this.pitch = (Float)values[4];
         this.onGround = (Boolean)values[5];
         this.isSprinting = (Boolean)values[6];
         this.isSneaking = (Boolean)values[7];
      }

      public Object[] asArray() { return new Object[]{x, y, z, yaw, pitch, onGround, isSprinting, isSneaking}; }
      public PlayerState(double x, double y, double z, float yaw, float pitch, boolean ground, boolean sprinting, boolean sneaking) { this.x = x; this.y = y; this.z = z; this.yaw = yaw; this.pitch = pitch; this.onGround = ground; this.isSprinting = sprinting; this.isSneaking = sneaking; }
   }

   public static class S12 extends SPacket {
      public Vec3 motion;
      public int entityId;
      public S12(ClientboundSetEntityMotionPacket packet) { super(packet); this.entityId = packet.id(); this.motion = new Vec3(packet.movement()); }
   }

   public static class C0E extends CPacket {
      public int slot;
      public int windowId;
      public int mode;
      public int button;
      public short action;
      public ItemStack itemStack;

      private static ServerboundContainerClickPacket create(int windowId, int slot, int button, int mode, ItemStack itemStack) {
         ContainerInput input = mode >= 0 && mode < ContainerInput.values().length ? ContainerInput.values()[mode] : ContainerInput.PICKUP;
         HashedStack carried = HashedStack.create(itemStack == null ? net.minecraft.world.item.ItemStack.EMPTY : itemStack.itemStack, mc.getConnection().decoratedHashOpsGenenerator());
         return new ServerboundContainerClickPacket(windowId, mc.player.containerMenu.getStateId(), (short)slot, (byte)button, input, new Int2ObjectOpenHashMap<>(), carried);
      }

      public C0E(int windowId, int slot, int button, int mode, ItemStack itemStack) {
         super(create(windowId, slot, button, mode, itemStack));
         this.windowId = windowId;
         this.slot = slot;
         this.button = button;
         this.mode = mode;
         this.action = (short)mc.player.containerMenu.getStateId();
         this.itemStack = itemStack;
      }

      public C0E(byte ignored, ServerboundContainerClickPacket packet) {
         super(packet);
         this.windowId = packet.containerId();
         this.slot = packet.slotNum();
         this.button = packet.buttonNum();
         this.mode = packet.containerInput().ordinal();
         this.action = (short)packet.stateId();
         if (packet.carriedItem() instanceof HashedStack.ActualItem actual) {
            this.itemStack = ItemStack.of(new net.minecraft.world.item.ItemStack(actual.item(), actual.count()));
         }
      }
   }

   public static class C0D extends CPacket {
      public int windowId;
      public C0D(int windowId) { super(new ServerboundContainerClosePacket(windowId)); this.windowId = windowId; }
      public C0D(byte ignored, ServerboundContainerClosePacket packet) { super(packet); this.windowId = packet.getContainerId(); }
   }

   public static class S29 extends SPacket {
      public float volume;
      public Vec3 position;
      public String sound;
      public float pitch;
      public S29(ClientboundSoundPacket packet) {
         super(packet);
         this.sound = packet.getSound().unwrapKey().map(key -> key.identifier().toString()).orElse("");
         this.position = new Vec3(packet.getX(), packet.getY(), packet.getZ());
         this.volume = packet.getVolume();
         this.pitch = packet.getPitch();
      }
   }

   public static class C08 extends CPacket {
      public Vec3 position;
      public Vec3 offset;
      public int direction;
      public ItemStack itemStack;

      public C08(byte ignored, ServerboundUseItemOnPacket packet) {
         super(packet);
         BlockHitResult hit = packet.getHitResult();
         this.itemStack = ItemStack.of(mc.player == null ? null : mc.player.getMainHandItem());
         this.position = new Vec3(hit.getBlockPos());
         this.offset = new Vec3(hit.getLocation().x - hit.getBlockPos().getX(), hit.getLocation().y - hit.getBlockPos().getY(), hit.getLocation().z - hit.getBlockPos().getZ());
         this.direction = hit.getDirection().get3DDataValue();
      }

      public C08(byte ignored, ServerboundUseItemPacket packet) {
         super(packet);
         this.itemStack = ItemStack.of(mc.player == null ? null : mc.player.getMainHandItem());
         this.direction = 255;
      }

      public C08(ItemStack itemStack, Vec3 position, int direction, Vec3 offset) {
         super(wtf.moonlight.util.packet.PacketUtils.useItemOnPacket(Vec3.getBlockPos(position), direction, (float)offset.x, (float)offset.y, (float)offset.z));
         this.itemStack = itemStack;
         this.position = position;
         this.offset = offset;
         this.direction = direction;
      }

      public C08(ItemStack itemStack) {
         super(wtf.moonlight.util.packet.PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
         this.itemStack = itemStack;
         this.direction = 255;
      }
   }

   public static class NetworkPlayer {
      private final PlayerInfo playerInfo;

      public String getCape() {
         net.minecraft.core.ClientAsset.Texture cape = this.playerInfo.getSkin().cape();
         return cape == null ? "" : cape.texturePath().getPath();
      }
      public int getPing() { return this.playerInfo.getLatency(); }
      public String getSkinData() {
         Property property = Iterables.getFirst(this.playerInfo.getProfile().properties().get("textures"), null);
         if (property == null) return null;
         return new String(Base64.getDecoder().decode(property.value().getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8);
      }
      public String getDisplayName() {
         if (mc.player != null && this.playerInfo.getProfile().equals(mc.player.getGameProfile())) return Legacy18.plain(mc.player.getDisplayName());
         return Legacy18.formatted(PlayerTeam.formatNameForTeam(this.playerInfo.getTeam(), Component.literal(this.getName())));
      }
      public String getName() { return this.playerInfo.getProfile().name(); }
      protected static NetworkPlayer of(PlayerInfo info) { return info == null ? null : new NetworkPlayer(info); }
      public String toString() { return "NetworkPlayer(" + this.getName() + "," + this.getUUID() + ")"; }
      public String getUUID() { return this.playerInfo.getProfile().id().toString(); }
      public NetworkPlayer(PlayerInfo info) { this.playerInfo = info; }
   }

   public static class util {
      public static String colorSymbol = "§";
      public static double round(double value, int digits) { return BriskUtil.round(value, digits); }
      public static String encodeb64(String value) { try { return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8)); } catch (Exception e) { return ""; } }
      public static double randomDouble(double min, double max) { return BriskUtil.randomDouble(min, max); }
      public static String decodeb64(String value) { try { return new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8); } catch (Exception e) { return ""; } }
      public static String strip(String value) { return BriskBridge.stripString(value); }
      public static int randomInt(int min, int max) { return BriskUtil.randomInt(min, max); }
      public static String color(String value) { return value.replace("&", colorSymbol); }
   }

   public static class S23 extends SPacket {
      public Block block;
      public Vec3 position;
      public S23(ClientboundBlockUpdatePacket packet) { super(packet); this.position = new Vec3(packet.getPos()); this.block = new Block(packet.getBlockState()); }
   }

   public static class C01 extends CPacket {
      public String message;
      public C01(byte ignored, ServerboundChatPacket packet) { super(packet); this.message = packet.message(); }
      public C01(byte ignored, net.minecraft.network.protocol.game.ServerboundChatCommandPacket packet) { super(packet); this.message = "/" + packet.command(); }
      public C01(byte ignored, net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket packet) { super(packet); this.message = "/" + packet.command(); }
      public C01(String message) {
         super(create(message));
         this.message = message;
      }
      private static Packet<?> create(String message) {
         if (message.startsWith("/")) return new net.minecraft.network.protocol.game.ServerboundChatCommandPacket(message.substring(1));
         return new ServerboundChatPacket(message, java.time.Instant.now(), 0L, null, new net.minecraft.network.chat.LastSeenMessages.Update(0, new java.util.BitSet(), (byte)0));
      }
   }

   public static class Image {
      BufferedImage bufferedImage;
      int width;
      private static final HashMap<String, BufferedImage> imageCache = new HashMap<>();
      int textureId = -1;
      String url;
      int height;
      boolean cached;

      public String toString() { return "Image(" + this.height + "," + this.width + "," + this.url + ")"; }
      public float[] getDimensions() { int scale = new ScaledResolution(mc).getScaleFactor(); return new float[]{(float)this.width / scale, (float)this.height / scale}; }
      public boolean isLoaded() { return this.bufferedImage != null; }

      private void download(String url, boolean cache) {
         BufferedImage loaded = null;
         try {
            java.net.URLConnection connection = new URL(url).openConnection();
            connection.setRequestProperty("User-Agent", "EdMoonlight");
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(15000);
            try (InputStream in = connection.getInputStream()) {
               loaded = javax.imageio.ImageIO.read(in);
            }
         } catch (Exception ignored) {
         }
         if (loaded != null) {
            this.height = loaded.getHeight();
            this.width = loaded.getWidth();
            this.bufferedImage = loaded;
            if (cache) imageCache.put(url, loaded);
         }
      }

      public Image(String url, boolean cache) {
         this.url = url;
         this.cached = cache;
         BufferedImage cachedImage = cache ? imageCache.get(url) : null;
         if (cachedImage == null) {
            wtf.moonlight.script.BriskSupport.download(() -> this.download(url, cache));
         } else {
            this.bufferedImage = cachedImage;
            this.height = cachedImage.getHeight();
            this.width = cachedImage.getWidth();
         }
      }
   }

   public static class gl {
      public static boolean bindTexture(String id) { try { RenderUtil.bindTexture(Identifier.parse(id)); return true; } catch (Exception e) { return false; } }
      public static void polygonOffset(float factor, float units) { GlStateManager.doPolygonOffset(factor, units); }
      public static void pop() { GlStateManager.popMatrix(); }
      public static void rotate(double angle, double x, double y, double z) { GlStateManager.rotate((float)angle, (float)x, (float)y, (float)z); }
      public static void enableItemLighting(boolean gui) { if (gui) RenderHelper.enableGUIStandardItemLighting(); else RenderHelper.enableStandardItemLighting(); }
      public static void scissor(int x, int y, int width, int height) { LegacyGL.scissor(x, y, width, height); }
      public static void resetColor() { color(1.0F, 1.0F, 1.0F, 1.0F); }
      public static void texCoord2(float u, float v) { LegacyGL.texCoord(u, v); }
      public static void rotate(float angle, float x, float y, float z) { GlStateManager.rotate(angle, x, y, z); }
      public static void push() { GlStateManager.pushMatrix(); }
      public static void translate(float x, float y, float z) { GlStateManager.translate(x, y, z); }
      public static void texture2d(boolean enabled) { if (enabled) GlStateManager.enableTexture2D(); else GlStateManager.disableTexture2D(); }
      public static void normal(double x, double y, double z) { Tessellator.getInstance().getWorldRenderer().normal((float)x, (float)y, (float)z); }
      public static void disableItemLighting() { RenderHelper.disableStandardItemLighting(); }
      public static int getBoundTexture() {
         try {
            java.lang.reflect.Field field = wtf.moonlight.util.render.legacy.LegacyTextures.class.getDeclaredField("bound");
            field.setAccessible(true);
            return field.getInt(null);
         } catch (ReflectiveOperationException e) {
            return 0;
         }
      }
      public static void color(int argb) { color((argb >> 16 & 255) / 255.0F, (argb >> 8 & 255) / 255.0F, (argb & 255) / 255.0F, (argb >> 24 & 255) / 255.0F); }
      public static void begin(int mode) { LegacyGL.begin(mode); }
      public static void end() { LegacyGL.end(); }
      public static void color(int r, int g, int b, int a) { GlStateManager.color(r / 255.0F, g / 255.0F, b / 255.0F, a / 255.0F); }
      public static void scale(double x, double y, double z) { GlStateManager.scale(x, y, z); }
      public static void vertex3(double x, double y, double z) { LegacyGL.vertex(x, y, z); }
      public static void polygonOffset(boolean enabled) { if (enabled) GlStateManager.enablePolygonOffset(); else GlStateManager.disablePolygonOffset(); }
      public static void alpha(boolean enabled) { if (enabled) GlStateManager.enableAlpha(); else GlStateManager.disableAlpha(); }
      public static void color(float r, float g, float b, float a) { GlStateManager.color(r, g, b, a); }
      public static void scale(float x, float y, float z) { GlStateManager.scale(x, y, z); }
      public static void vertex2(double x, double y) { LegacyGL.vertex(x, y, 0.0); }
      public static void lineSmooth(boolean enabled) { LegacyGL.setEnabled(2848, enabled); }
      public static void lineWidth(double width) { LegacyGL.lineWidth((float)width); }
      public static void depthMask(boolean enabled) { GlStateManager.depthMask(enabled); }
      public static void normal(float x, float y, float z) { Tessellator.getInstance().getWorldRenderer().normal(x, y, z); }
      public static void depthFunc(int function) { GlStateManager.depthFunc(function); }
      public static void bindTextureId(int id) { GlStateManager.bindTexture(id); }
      public static void vertex2(float x, float y) { LegacyGL.vertex(x, y, 0.0); }
      public static void enable(int capability) { LegacyGL.setEnabled(capability, true); }
      public static void translate(double x, double y, double z) { GlStateManager.translate(x, y, z); }
      public static void texCoord2(double u, double v) { LegacyGL.texCoord((float)u, (float)v); }
      public static void vertex3(float x, float y, float z) { LegacyGL.vertex(x, y, z); }
      public static void disable(int capability) { LegacyGL.setEnabled(capability, false); }
      public static void depth(boolean enabled) { if (enabled) GlStateManager.enableDepth(); else GlStateManager.disableDepth(); }
      public static void lighting(boolean enabled) { if (enabled) GlStateManager.enableLighting(); else GlStateManager.disableLighting(); }
      public static void cull(boolean enabled) { if (enabled) GlStateManager.enableCull(); else GlStateManager.disableCull(); }
      public static void blend(boolean enabled) { if (enabled) { GlStateManager.enableBlend(); GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0); } else GlStateManager.disableBlend(); }
      public static void scissor(boolean enabled) { LegacyGL.setEnabled(3089, enabled); }
      public static void lineWidth(float width) { LegacyGL.lineWidth(width); }
      public static void colorMask(boolean r, boolean g, boolean b, boolean a) { GlStateManager.colorMask(r, g, b, a); }
      public static void color(double r, double g, double b, double a) { GlStateManager.color((float)r, (float)g, (float)b, (float)a); }
   }

   public static class world {
      public static boolean isValidEntity(Entity entity) { return exists() && entity != null && mc.level.getEntity(entity.entityId) != null; }
      public static String getSubtitleText() {
         try {
            int time = BriskReflection.TITLE_TIMER.get().getInt(mc.gui.hud);
            Object value = BriskReflection.TITLE.get().get(mc.gui.hud);
            return time > 0 && value instanceof Component c ? c.getString() : "";
         } catch (Exception e) { return ""; }
      }
      public static String getMode() { return BriskBridge.getMode(); }
      public static Map<String, List<String>> getTeams() {
         Scoreboard scoreboard = mc.level.getScoreboard();
         if (scoreboard == null) return null;
         Map<String, List<String>> out = new HashMap<>();
         for (PlayerTeam team : scoreboard.getPlayerTeams()) out.put(team.getName(), new ArrayList<>(team.getPlayers()));
         return out;
      }
      public static List<Entity> getEntities() { List<Entity> out = new ArrayList<>(); for (net.minecraft.world.entity.Entity entity : mc.level.entitiesForRendering()) out.add(Entity.of(entity)); return out; }
      public static List<TileEntity> getTileEntities() { List<TileEntity> out = new ArrayList<>(); for (BlockEntity entity : wtf.moonlight.util.player.BlockUtil.blockEntities()) out.add(TileEntity.of(entity)); return out; }
      public static Block getBlockAt(Vec3 position) { return getBlockAt(Mth.floor(position.x), Mth.floor(position.y), Mth.floor(position.z)); }
      public static void clearTitleText() { mc.gui.hud.clearTitles(); }
      public static String getTabFooter() {
         try { Object value = BriskReflection.HEADER.get().get(mc.gui.hud.getTabList()); return value instanceof Component c ? c.getString() : ""; } catch (Exception e) { return ""; }
      }
      public static Block getBlockAt(int x, int y, int z) { return new Block(x, y, z); }
      public static List<Entity> getPlayerEntities() { List<Entity> out = new ArrayList<>(); for (Player player : mc.level.players()) out.add(Entity.of(player)); return out; }
      public static List<String> getScoreboard() { return BriskBridge.getSidebarLines(); }
      public static void displayTitleText(String title, String subtitle, int fadeIn, int stay, int fadeOut) {
         mc.gui.hud.setTimes(fadeIn, stay, fadeOut);
         if (subtitle != null && !subtitle.isEmpty()) mc.gui.hud.setSubtitle(Component.literal(util.color(subtitle)));
         if (title != null && !title.isEmpty()) mc.gui.hud.setTitle(Component.literal(util.color(title)));
      }
      public static Entity getEntityById(int id) { return exists() ? Entity.of(mc.level.getEntity(id)) : null; }
      public static boolean exists() { return mc.level != null; }
      public static String getTitleText() {
         try {
            int time = BriskReflection.TITLE_TIMER.get().getInt(mc.gui.hud);
            Object value = BriskReflection.SUBTITLE.get().get(mc.gui.hud);
            return time > 0 && value instanceof Component c ? c.getString() : "";
         } catch (Exception e) { return ""; }
      }
      public static List<NetworkPlayer> getNetworkPlayers() {
         List<NetworkPlayer> out = new ArrayList<>();
         if (mc.getConnection() == null) return out;
         ArrayList<PlayerInfo> infos = new ArrayList<>(mc.getConnection().getOnlinePlayers());
         BriskUtil.dedupe(infos);
         for (PlayerInfo info : infos) out.add(NetworkPlayer.of(info));
         return out;
      }
      public static String getTabHeader() {
         try { Object value = BriskReflection.FOOTER.get().get(mc.gui.hud.getTabList()); return value instanceof Component c ? c.getString() : ""; } catch (Exception e) { return ""; }
      }
      public static String getDimension() {
         if (!exists()) return null;
         if (mc.level.dimension() == Level.OVERWORLD) return "Overworld";
         if (mc.level.dimension() == Level.NETHER) return "Nether";
         if (mc.level.dimension() == Level.END) return "The End";
         return mc.level.dimension().identifier().getPath();
      }
   }

   public static class keybinds {
      private static final HashMap<String, KeyMapping> keyMap = new HashMap<>();
      public static boolean isMouseDown(int button) { return wtf.moonlight.util.input.Mouse.isButtonDown(button); }
      public static boolean isPressed(String name) { KeyMapping mapping = keyMap.get(name); return mapping != null && mapping.isDown(); }
      public static boolean isKeyDown(int key) { return wtf.moonlight.util.input.Keyboard.isKeyDown(Legacy18.toGlfw(key)); }
      public static int getKeyIndex(String name) { return Legacy18.toLwjgl(wtf.moonlight.util.input.Keyboard.getKeyIndex(name == null ? "" : name.toUpperCase())); }
  /** Brisk bS 的写法（B4 是 getKeycode）。 */
      public static int getKeyCode(String name) { return getKeycode(name); }
      public static int getKeycode(String name) {
         KeyMapping mapping = keyMap.get(name);
         if (mapping == null) return -1;
         com.mojang.blaze3d.platform.InputConstants.Key key = com.mojang.blaze3d.platform.InputConstants.getKey(mapping.saveString());
         if (key.getType() == com.mojang.blaze3d.platform.InputConstants.Type.MOUSE) return -100 + key.getValue();
         return Legacy18.toLwjgl(key.getValue());
      }
      public static void leftClick() { BriskBridge.leftClick(); }
      public static void rightClick() { BriskBridge.rightClick(); }
      public static int[] getMousePosition() { return new int[]{wtf.moonlight.util.input.Mouse.getX(), wtf.moonlight.util.input.Mouse.getY()}; }
      public static void setPressed(String name, boolean pressed) {
         KeyMapping mapping = keyMap.get(name);
         if (mapping != null) {
            mapping.setDown(pressed);
            if (pressed) KeyMapping.click(com.mojang.blaze3d.platform.InputConstants.getKey(mapping.saveString()));
         }
      }
   }

   public static class S09 extends SPacket {
      public int slot;
      public S09(ClientboundSetHeldSlotPacket packet) { super(packet); this.slot = packet.slot(); }
   }

   public static class C13 extends CPacket {
      public boolean creativeMode;
      public float flySpeed;
      public boolean flying;
      public boolean invulnerable;
      public float walkSpeed;
      public boolean allowFlying;

      public C13(boolean invulnerable, boolean flying, boolean allowFlying, boolean creativeMode, float flySpeed, float walkSpeed) {
         super(create(invulnerable, flying, allowFlying, creativeMode, flySpeed, walkSpeed));
         this.invulnerable = invulnerable;
         this.flying = flying;
         this.allowFlying = allowFlying;
         this.creativeMode = creativeMode;
         this.flySpeed = flySpeed;
         this.walkSpeed = walkSpeed;
      }

      public C13(byte ignored, ServerboundPlayerAbilitiesPacket packet) {
         super(packet);
         this.flying = packet.isFlying();
         if (mc.player != null) {
            Abilities abilities = mc.player.getAbilities();
            this.invulnerable = abilities.invulnerable;
            this.allowFlying = abilities.mayfly;
            this.creativeMode = abilities.instabuild;
            this.flySpeed = abilities.getFlyingSpeed();
            this.walkSpeed = abilities.getWalkingSpeed();
         }
      }

      private static ServerboundPlayerAbilitiesPacket create(boolean invulnerable, boolean flying, boolean allowFlying, boolean creativeMode, float flySpeed, float walkSpeed) {
         Abilities abilities = new Abilities();
         abilities.invulnerable = invulnerable;
         abilities.flying = flying;
         abilities.mayfly = allowFlying;
         abilities.instabuild = creativeMode;
         abilities.setFlyingSpeed(flySpeed);
         abilities.setWalkingSpeed(walkSpeed);
         return new ServerboundPlayerAbilitiesPacket(abilities);
      }
   }

   public static class Vec3 {
      public double z;
      public double y;
      public double x;
      public Vec3 translate(Vec3 value) { return translate(value.x, value.y, value.z); }
      protected Vec3(net.minecraft.world.phys.Vec3 value) { this(value.x, value.y, value.z); }
      public double distanceTo(Vec3 value) { return Math.sqrt(distanceToSq(value)); }
      public Vec3 floor() { return new Vec3(Mth.floor(x), Mth.floor(y), Mth.floor(z)); }
      public Vec3(double x, double y, double z) { this.x = x; this.y = y; this.z = z; }
      public Vec3 ceil() { return new Vec3(Mth.ceil(x), Mth.ceil(y), Mth.ceil(z)); }
      public Vec3 offset(Vec3 value) { return offset(value.x, value.y, value.z); }
      public String toString() { return "Vec3(" + x + "," + y + "," + z + ")"; }
      public double distanceToSq(Vec3 value) { double dx = x - value.x, dy = y - value.y, dz = z - value.z; return dx * dx + dy * dy + dz * dz; }
      public Vec3() { }
      protected Vec3(BlockPos pos) { this(pos.getX(), pos.getY(), pos.getZ()); }
      protected static BlockPos getBlockPos(Vec3 value) { return BlockPos.containing(value.x, value.y, value.z); }
      public Vec3 translate(double x, double y, double z) { this.x += x; this.y += y; this.z += z; return this; }
      public boolean equals(Object object) { return object == this || object instanceof Vec3 v && v.x == x && v.y == y && v.z == z; }
      public Vec3 offset(double x, double y, double z) { return new Vec3(this.x + x, this.y + y, this.z + z); }
      public int hashCode() { return Objects.hash(x, y, z); }
      protected static net.minecraft.world.phys.Vec3 getVec3(Vec3 value) { return new net.minecraft.world.phys.Vec3(value.x, value.y, value.z); }
      public Vec3 inverse() { return new Vec3(-x, -y, -z); }
   }

   public static class TileEntity {
      public String name;
      public String type;
      private final BlockEntity tileEntity;

      public Object[] getSkullData() {
         if (!(this.tileEntity instanceof SkullBlockEntity skull)) return null;
         Object[] out = new Object[5];
         if (skull.getBlockState().getBlock() instanceof SkullBlock block && block.getType() instanceof Enum<?> type) out[0] = type.ordinal();
         out[1] = skull.getBlockState().hasProperty(SkullBlock.ROTATION) ? skull.getBlockState().getValue(SkullBlock.ROTATION) : 0;
         if (skull.getOwnerProfile() == null) {
            out[2] = null;
            out[3] = null;
         } else {
            com.mojang.authlib.GameProfile profile = skull.getOwnerProfile().partialProfile();
            out[2] = profile.name();
            out[3] = profile.id();
         }
         return out;
      }
      protected static TileEntity of(BlockEntity entity) { return entity == null ? null : new TileEntity(entity); }
      protected TileEntity(BlockEntity entity) { this.tileEntity = entity; this.type = entity.getBlockState().getBlock().getClass().getSimpleName(); this.name = BriskUtil.blockName(entity.getBlockState().getBlock()); }
      public String toString() { return "TileEntity(" + type + "," + name + ")"; }
      public Vec3 getPosition() { return new Vec3(this.tileEntity.getBlockPos()); }
   }

   public static class ItemStack {
      public int maxStackSize;
      protected net.minecraft.world.item.ItemStack itemStack;
      public int durability;
      public boolean isBlock;
      public String name;
      public int meta;
      public int maxDurability;
      public String displayName;
      public String type;
      public int stackSize;

      public ItemStack(String name) { this((byte)0, new net.minecraft.world.item.ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(name)))); }
      protected ItemStack(byte ignored, net.minecraft.world.item.ItemStack stack) {
         if (stack == null) return;
         this.itemStack = stack;
         Item item = stack.getItem();
         this.type = item.getClass().getSimpleName();
         this.name = BriskUtil.itemName(item);
         this.meta = stack.getDamageValue();
         this.displayName = stack.getHoverName().getString();
         this.stackSize = stack.getCount();
         this.maxStackSize = stack.getMaxStackSize();
         this.maxDurability = stack.getMaxDamage();
         this.durability = this.maxDurability - stack.getDamageValue();
         this.isBlock = item instanceof BlockItem;
      }
      public List<Object[]> getEnchantments() {
         if (this.itemStack.getEnchantments().isEmpty()) return null;
         List<Object[]> out = new ArrayList<>();
         for (Holder<net.minecraft.world.item.enchantment.Enchantment> enchantment : this.itemStack.getEnchantments().keySet()) {
            out.add(new Object[]{Legacy18.enchantName(enchantment), this.itemStack.getEnchantments().getLevel(enchantment)});
         }
         return out;
      }
      protected static ItemStack of(net.minecraft.world.item.ItemStack stack) { return stack == null || stack.isEmpty() ? null : new ItemStack((byte)0, stack); }
      public List<String> getTooltip() {
         List<String> out = new ArrayList<>();
         for (Component line : this.itemStack.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.ADVANCED)) out.add(Legacy18.formatted(line));
         return out;
      }
      public String toString() { return "ItemStack(" + type + "," + name + ")"; }
   }

   public static class C16 extends CPacket {
      public String status;
      public C16(byte ignored, ServerboundClientCommandPacket packet) { super(packet); this.status = packet.getAction().name(); }
      public C16(String status) { super(new ServerboundClientCommandPacket(BriskUtil.enumByName(ServerboundClientCommandPacket.Action.class, status))); this.status = status; }
   }

   public static class C07 extends CPacket {
      public Vec3 position;
      public String facing;
      public String status;
      public C07(Vec3 position, String status, String facing) {
         super(new ServerboundPlayerActionPacket(BriskUtil.enumByName(ServerboundPlayerActionPacket.Action.class, status), Vec3.getBlockPos(position), BriskUtil.enumByName(Direction.class, facing)));
         this.position = position;
         this.status = status;
         this.facing = facing;
      }
      public C07(byte ignored, ServerboundPlayerActionPacket packet) { super(packet); this.position = new Vec3(packet.getPos()); this.facing = packet.getDirection().name(); this.status = packet.getAction().name(); }
   }

   public static class CPacket {
      public String name;
      protected Packet<?> packet;
      public CPacket(Packet<?> packet) { this.packet = packet; this.name = BriskPackets.legacyName(packet); }
      public String toString() { return "CPacket(" + name + ")"; }
   }

   public static class SPacket {
      public String name;
      protected Packet<?> packet;
      public SPacket(Packet<?> packet) { this.packet = packet; this.name = BriskPackets.legacyName(packet); }
      public String toString() { return "SPacket(" + name + ")"; }
   }

   public static class Request {
      String type;
      int readTimeout;
      String content;
      int connectTimeout;
      String userAgent;
      List<String[]> headerList;
      String url;
      public void setContent(String content) { this.content = content; }
      public void setConnectTimeout(int timeout) { this.connectTimeout = timeout; }
      public void addHeader(String key, String value) { if (this.headerList == null) this.headerList = new ArrayList<>(); this.headerList.add(new String[]{key, value}); }
      public String toString() { return "Request(" + type + "," + url + ")"; }
      public void setReadTimeout(int timeout) { this.readTimeout = timeout; }
      public Response fetch() { try { return wtf.moonlight.script.BriskSupport.blocking(this::doFetch); } catch (Exception e) { return new Response(0, null); } }

      private Response doFetch() throws IOException {
         java.net.HttpURLConnection connection = (java.net.HttpURLConnection)new URL(url).openConnection();
         connection.setRequestMethod(type);
         connection.setConnectTimeout(connectTimeout);
         connection.setReadTimeout(readTimeout);
         connection.setRequestProperty("User-Agent", userAgent == null || userAgent.isEmpty() ? "EdMoonlight" : userAgent);
         if (headerList != null) for (String[] header : headerList) connection.setRequestProperty(header[0], header[1]);
         if ("POST".equals(type) && content != null) {
            connection.setDoOutput(true);
            try (OutputStream out = connection.getOutputStream()) { out.write(content.getBytes(StandardCharsets.UTF_8)); }
         }
         int code = connection.getResponseCode();
         InputStream in = code >= 400 ? connection.getErrorStream() : connection.getInputStream();
         String body = "";
         if (in != null) try (InputStream stream = in) { body = new String(stream.readAllBytes(), StandardCharsets.UTF_8); }
         return new Response(code, body);
      }
      public void setUserAgent(String userAgent) { this.userAgent = userAgent; }
      public Request(String type, String url) {
         type = type.toUpperCase();
         if (!type.equals("GET") && !type.equals("POST")) type = "GET";
         this.type = type;
         this.url = url;
         this.content = "";
         this.userAgent = "";
         this.readTimeout = 5000;
         this.connectTimeout = 5000;
      }
   }

   public static class C0A extends CPacket {
      public C0A(byte ignored, ServerboundSwingPacket packet) { super(packet); }
      public C0A() { super(new ServerboundSwingPacket(InteractionHand.MAIN_HAND)); }
   }

   public static class S3E extends SPacket {
      public String prefix;
      public int friendlyFlags;
      public int color;
      public String suffix;
      public String name;
      public Collection<String> playerList;
      public int action;
      public String nametagVisibility;
      public String displayName;

      public S3E(ClientboundSetPlayerTeamPacket packet) {
         super(packet);
         this.name = packet.getName();
         this.playerList = packet.getPlayers();
         if (packet.getTeamAction() != null) this.action = packet.getTeamAction() == ClientboundSetPlayerTeamPacket.Action.ADD ? 0 : 1;
         else if (packet.getPlayerAction() != null) this.action = packet.getPlayerAction() == ClientboundSetPlayerTeamPacket.Action.ADD ? 3 : 4;
         else this.action = 2;
         if (packet.getParameters().isPresent()) {
            ClientboundSetPlayerTeamPacket.Parameters parameters = packet.getParameters().get();
            this.displayName = Legacy18.formatted(parameters.displayName());
            this.prefix = Legacy18.formatted(parameters.playerPrefix());
            this.suffix = Legacy18.formatted(parameters.playerSuffix());
            this.nametagVisibility = parameters.nameTagVisibility().name();
            this.friendlyFlags = parameters.options();
            this.color = parameters.color().map(c -> c.ordinal()).orElse(-1);
         } else {
            this.displayName = this.prefix = this.suffix = "";
            this.nametagVisibility = "ALWAYS";
            this.color = -1;
         }
      }
   }

   public static final class Access {
      private Access() { }
      public static Object unwrap(Object o) {
         if (o instanceof Entity e) return e.entity;
         if (o instanceof ItemStack s) return s.itemStack;
         if (o instanceof Vec3 v) return new net.minecraft.world.phys.Vec3(v.x, v.y, v.z);
         if (o instanceof CPacket p) return p.packet;
         if (o instanceof SPacket p) return p.packet;
         return o;
      }
      public static Object wrap(Object o) {
         if (o instanceof net.minecraft.world.entity.Entity e) return Entity.of(e);
         if (o instanceof net.minecraft.world.item.ItemStack s) return ItemStack.of(s);
         if (o instanceof net.minecraft.world.phys.Vec3 v) return new Vec3(v);
         if (o instanceof BlockPos p) return new Vec3(p);
         if (o instanceof Packet<?> p) return p.type().flow() == net.minecraft.network.protocol.PacketFlow.CLIENTBOUND ? received(p) : sent(p);
         return o;
      }
      public static CPacket sent(Packet<?> packet) { return BriskPackets.wrapSent(packet); }
      public static SPacket received(Packet<?> packet) { return BriskPackets.wrapReceived(packet); }
      public static void resetCache(boolean prune) { Brisk.protected_resetCache(prune); }
      public static void setupCache() { Brisk.protected_setupCache(); }
   }

   public static class MovementInput {
      public float forward;
      public float strafe;
      public boolean jump;
      public boolean sneak;
      public MovementInput(float forward, float strafe, boolean jump, boolean sneak) { this.forward = forward; this.strafe = strafe; this.jump = jump; this.sneak = sneak; }
      public String toString() { return "MovementInput(" + forward + "," + strafe + "," + jump + "," + sneak + ")"; }
   }

   public static class Message {
      private final MutableComponent root = Component.literal("");
      public Message() { }
      public Message(String text) { append(text); }
      public Message append(String text) { root.append(Component.literal(util.color(text))); return this; }

      public Message appendStyle(String style, String action, String actionValue, String text) {
         MutableComponent part = Component.literal(util.color(text));
         Style chatStyle = Style.EMPTY;
         ClickEvent.Action clickAction = BriskUtil.enumByName(ClickEvent.Action.class, action);
         if (clickAction != null && actionValue != null) {
            ClickEvent event = switch (clickAction) {
               case OPEN_URL -> new ClickEvent.OpenUrl(java.net.URI.create(actionValue));
               case OPEN_FILE -> new ClickEvent.OpenFile(actionValue);
               case RUN_COMMAND -> new ClickEvent.RunCommand(actionValue);
               case SUGGEST_COMMAND -> new ClickEvent.SuggestCommand(actionValue);
               case CHANGE_PAGE -> new ClickEvent.ChangePage(Integer.parseInt(actionValue));
               case COPY_TO_CLIPBOARD -> new ClickEvent.CopyToClipboard(actionValue);
               default -> null;
            };
            if (event != null) chatStyle = chatStyle.withClickEvent(event);
         }
         if (style != null && !style.isEmpty()) chatStyle = chatStyle.withHoverEvent(new HoverEvent.ShowText(Component.literal(util.color(style))));
         part.setStyle(chatStyle);
         root.append(part);
         return this;
      }
      Component component() { return root; }
      public String toString() { return Legacy18.formatted(root); }
   }

   public static class Simulation {
      private final wtf.moonlight.util.SimulatedPlayer sim;
      private final ClientInput input;

      private Simulation() {
         ClientInput current = mc.player.input;
         this.input = new ClientInput();
         setMoveVector(this.input, current.getMoveVector().y, current.getMoveVector().x);
         this.input.keyPresses = current.keyPresses;
         this.sim = wtf.moonlight.util.SimulatedPlayer.fromClientPlayer(this.input);
      }
      public static Simulation create() { return new Simulation(); }
      public void setForward(float forward) { setMoveVector(this.sim.movementInput, forward, this.sim.movementInput.getMoveVector().x); }
      public void setStrafe(float strafe) { setMoveVector(this.sim.movementInput, this.sim.movementInput.getMoveVector().y, strafe); }
      public void setJump(boolean jump) { Input old = this.sim.movementInput.keyPresses; this.sim.movementInput.keyPresses = new Input(old.forward(), old.backward(), old.left(), old.right(), jump, old.shift(), old.sprint()); }
      public void setSneak(boolean sneak) { Input old = this.sim.movementInput.keyPresses; this.sim.movementInput.keyPresses = new Input(old.forward(), old.backward(), old.left(), old.right(), old.jump(), sneak, old.sprint()); }
      public void setYaw(float yaw) { this.sim.rotationYaw = yaw; }
      public void tick() { this.sim.tick(); }
      public Vec3 getPosition() { return new Vec3(this.sim.getPos()); }
      public Vec3 getMotion() { return new Vec3(this.sim.motionX, this.sim.motionY, this.sim.motionZ); }
      public boolean onGround() { return this.sim.onGround; }
   }

   public static class S02 extends SPacket {
      public byte type;
      public String message;
      public S02(Packet<?> packet) {
         super(packet);
         this.type = (byte)Legacy18.chatType(packet);
         Component component = Legacy18.chatComponent(packet);
         this.message = component == null ? "" : Legacy18.formatted(component);
      }
      public S02(byte type, String message) {
         super(new ClientboundSystemChatPacket(Component.literal(util.color(message)), type == 2));
         this.type = type;
         this.message = message;
      }
   }

   public static class S25 extends SPacket {
      public int entityId;
      public Vec3 position;
      public int progress;
      public S25(ClientboundBlockDestructionPacket packet) { super(packet); this.entityId = packet.getId(); this.position = new Vec3(packet.getPos()); this.progress = packet.getProgress(); }
      public S25(int entityId, Vec3 position, int progress) { super(new ClientboundBlockDestructionPacket(entityId, Vec3.getBlockPos(position), progress)); this.entityId = entityId; this.position = position; this.progress = progress; }
   }

   public static class S45 extends SPacket {
      public String type;
      public String message;
      public int fadeInTime;
      public int displayTime;
      public int fadeOutTime;

      public S45(Packet<?> packet) {
         super(packet);
         this.message = "";
         if (packet instanceof ClientboundSetTitleTextPacket p) { this.type = "TITLE"; this.message = Legacy18.formatted(p.text()); }
         else if (packet instanceof ClientboundSetSubtitleTextPacket p) { this.type = "SUBTITLE"; this.message = Legacy18.formatted(p.text()); }
         else if (packet instanceof ClientboundSetActionBarTextPacket p) { this.type = "ACTIONBAR"; this.message = Legacy18.formatted(p.text()); }
         else if (packet instanceof ClientboundSetTitlesAnimationPacket p) { this.type = "TIMES"; this.fadeInTime = p.getFadeIn(); this.displayTime = p.getStay(); this.fadeOutTime = p.getFadeOut(); }
         else if (packet instanceof ClientboundClearTitlesPacket) { this.type = "CLEAR"; }
      }

      public S45(String type, String message, int fadeInTime, int displayTime, int fadeOutTime) {
         super(createTitle(type, message, fadeInTime, displayTime, fadeOutTime));
         this.type = type;
         this.message = message;
         this.fadeInTime = fadeInTime;
         this.displayTime = displayTime;
         this.fadeOutTime = fadeOutTime;
      }

      private static Packet<?> createTitle(String type, String message, int fadeIn, int stay, int fadeOut) {
         Component text = Component.literal(util.color(message));
         if ("SUBTITLE".equalsIgnoreCase(type)) return new ClientboundSetSubtitleTextPacket(text);
         if ("ACTIONBAR".equalsIgnoreCase(type)) return new ClientboundSetActionBarTextPacket(text);
         if ("TIMES".equalsIgnoreCase(type)) return new ClientboundSetTitlesAnimationPacket(fadeIn, stay, fadeOut);
         if ("CLEAR".equalsIgnoreCase(type)) return new ClientboundClearTitlesPacket(false);
         if ("RESET".equalsIgnoreCase(type)) return new ClientboundClearTitlesPacket(true);
         return new ClientboundSetTitleTextPacket(text);
      }
   }
}
