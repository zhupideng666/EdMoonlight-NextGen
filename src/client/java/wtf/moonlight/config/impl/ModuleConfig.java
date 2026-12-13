package wtf.moonlight.config.impl;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.Color;
import java.util.Map;
import wtf.moonlight.Client;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.display.ProgressBarHud;
import wtf.moonlight.config.Config;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.KeyValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.module.values.impl.RangeValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.module.values.impl.StringValue;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.KeyUtil;
import static wtf.moonlight.util.JsonUtil.str;

public class ModuleConfig extends Config {
  /** 现值 = 模块现在的名字，映射到旧配置里的 key：Fun 分类的玩具从中文名改成英文名时，旧存档照样能读回来。 */
   private static final Map<String, String> LEGACY_MODULE_NAMES = Map.of(
      "KillSay", "KillSults",
      "Eyelid Blink", "眨眼",
      "Floaters", "飞蚊症",
      "Myopia", "近视",
      "Item Spin", "物品旋转");
  /** 26.2 用 GLFW 键码。没有这个字段的配置是 1.8（LWJGL2 键码），读取时转换。 */
   private static final String KEYBIND_VERSION = "$keybindVersion";
   private static final int GLFW_KEYBIND_VERSION = 2;

   public ModuleConfig(String name) {
      super(name);
   }

   @Override
   public void loadConfig(JsonObject object) {
      boolean legacyKeybinds = !object.has(KEYBIND_VERSION);
  // version 1 saved the @ModuleInfo defaults unconverted (Speed on '/', ClickGUI unbound)
      boolean rawDefaults = object.has(KEYBIND_VERSION) && object.get(KEYBIND_VERSION).getAsInt() < 2;
      for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
         JsonObject moduleObject = null;
         if (object.has(module.getName())) {
            moduleObject = object.get(module.getName()).getAsJsonObject();
         } else {
            String legacyName = LEGACY_MODULE_NAMES.get(module.getName());
            if (legacyName != null && object.has(legacyName)) {
               moduleObject = object.get(legacyName).getAsJsonObject();
               Client.LOGGER.info("Migrating config for module '{}' from legacy key '{}'.", module.getName(), legacyName);
            }
         }

         if (moduleObject != null) {
            if (moduleObject.has("State")) {
               module.setEnabled(moduleObject.get("State").getAsBoolean());
            }

            if (moduleObject.has("Key")) {
               int key = moduleObject.get("Key").getAsInt();
               ModuleInfo info = module.getClass().getAnnotation(ModuleInfo.class);
               if (rawDefaults && info != null && (key == -1 || key == info.key())) {
                  key = lwjgl2ToGlfw(info.key());
                  if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SHIFT && module instanceof wtf.moonlight.module.impl.visual.ClickGUI
                     && wtf.moonlight.util.LunarCompat.isLunar()) {
  // 同 ClickGUI 构造：Lunar 下默认键让出右 Shift
                     key = org.lwjgl.glfw.GLFW.GLFW_KEY_INSERT;
                  }
               } else if (legacyKeybinds) {
                  key = lwjgl2ToGlfw(key);
               }

               module.setKeyBind(key);
            }

            if (moduleObject.has("Hidden")) {
               module.setHidden(moduleObject.get("Hidden").getAsBoolean());
            }

            if (moduleObject.has("Values")) {
               JsonObject valuesObject = moduleObject.get("Values").getAsJsonObject();

  // Scaffold：几个引擎已合并成一个（Edge 核心），Mode 现在是放置风格
               if (module instanceof wtf.moonlight.module.impl.movement.Scaffold) {
                  migrateScaffold(valuesObject);
               }

  // Speed：Watchdog 的三种子模式已展开成 Mode 里的独立条目（Watchdog + Fast -> Watchdog Fast）
               if (module instanceof wtf.moonlight.module.impl.movement.Speed
                  && valuesObject.has("Mode") && valuesObject.get("Mode").isJsonPrimitive()
                  && "Watchdog".equals(valuesObject.get("Mode").getAsString())) {
                  String variant = valuesObject.has("Watchdog Mode") && valuesObject.get("Watchdog Mode").isJsonPrimitive()
                     ? valuesObject.get("Watchdog Mode").getAsString()
                     : "Fast";
                  valuesObject.addProperty("Mode", "Watchdog " + variant);
                  valuesObject.remove("Watchdog Mode");
               }

               for (Value value : module.getValues()) {
                  JsonElement saved = valuesObject.get(value.getName());
                  if (saved == null) {
  // 选择器改过名：按旧键继续读，旧配置不丢
                     for (String legacyName : wtf.moonlight.module.values.ModeNames.legacySelectorKeys(value.getName())) {
                        if (valuesObject.has(legacyName)) {
                           saved = valuesObject.get(legacyName);
                           break;
                        }
                     }
                  }

                  if (saved != null) {
                     applyValue(module, value, saved);
                  } else if (module instanceof wtf.moonlight.module.impl.combat.KillAura
                     && value.getName().equals("Swing Range") && valuesObject.has("Attack Range")) {
                     applyValue(module, value, valuesObject.get("Attack Range"));
                  }
               }

               if (!valuesObject.has("Addons")) {
                  migrateIslandAddons(module, valuesObject, "");
               }
               if (module instanceof wtf.moonlight.module.impl.player.ChestStealer stealer
                  && !valuesObject.has("Mode") && valuesObject.has("Silent") && valuesObject.get("Silent").isJsonPrimitive()) {
  // 旧配置的 Silent 开关 -> Mode
                  stealer.silent.set(valuesObject.get("Silent").getAsBoolean());
               }
               if (module instanceof wtf.moonlight.module.impl.combat.KillAura aura
                  && !valuesObject.has("Shield Policy") && valuesObject.has("Ignore Shield")) {
                  aura.shieldPolicy.setValue(valuesObject.get("Ignore Shield").getAsBoolean() ? "Attack" : "Axe Only");
               }
            }
         } else {
            module.setEnabled(false);
         }
      }

      migrateAutoPearl(object);
      migrateAntiFall(object);
      migrateInterfaceElements(object);
   }

  /** 把配置里的一个值写进 value；类型对不上（存档后改过类型）时保留默认。 */
   private static void applyValue(Module module, Value value, JsonElement theValue) {
      try {
         if (value instanceof RangeValue rangeValue) {
            if (theValue.isJsonObject()) {
               JsonObject rangeObject = theValue.getAsJsonObject();
               float rangeLow = rangeObject.has("Low") ? rangeObject.get("Low").getAsFloat() : rangeValue.getLow();
               float rangeHigh = rangeObject.has("High") ? rangeObject.get("High").getAsFloat() : rangeValue.getHigh();
               rangeValue.setRange(rangeLow, rangeHigh);
            } else {
               float rangeValueSingle = theValue.getAsNumber().floatValue();
               rangeValue.setRange(rangeValueSingle, rangeValueSingle);
            }
         }

         if (value instanceof SliderValue sliderValue) {
            sliderValue.setValue(theValue.getAsNumber().floatValue());
         }

         if (value instanceof BoolValue boolValue) {
            boolValue.set(theValue.getAsBoolean());
         }

         if (value instanceof ListValue list) {
            String mode = theValue.getAsString();
            if (module instanceof ProgressBarHud && value.getName().equals("Style") && mode.equals("Moonlight")) {
               mode = "EdMoonlight";
            }

            list.setValue(mode);
         }

         if (value instanceof MultiBoolValue multiBoolValue) {
            if (theValue.getAsString().isEmpty()) {
               multiBoolValue.getToggled().forEach(option -> option.set(false));
            }

            if (!theValue.getAsString().isEmpty()) {
               String[] strings = theValue.getAsString().split(", ");
               multiBoolValue.getToggled().forEach(option -> option.set(false));

               for (String string : strings) {
                  multiBoolValue.getValues()
                     .stream()
                     .filter(setting -> setting.getName().equalsIgnoreCase(string))
                     .forEach(boolValue -> boolValue.set(true));
               }
            }
         }

         if (value instanceof ColorValue colorValue) {
            JsonObject colorValues = theValue.getAsJsonObject();
            colorValue.setValue(ColorUtil.applyOpacity(new Color(colorValues.get("RGB").getAsInt()), colorValues.get("Alpha").getAsFloat()));
         }

         if (value instanceof StringValue textValue) {
            String text = theValue.getAsString();
  // 改名迁移：旧配置里保存的是旧默认名，换成新名；用户自定义的名字原样保留
            if (module instanceof Interface && value.getName().equals("Client Name") && text.equals("Moonlight")) {
               text = Client.INSTANCE.clientName;
            }

            textValue.setText(text);
         }

         if (value instanceof KeyValue keyValue && theValue.isJsonPrimitive()) {
  // 旧配置里按键存的是文本（"m3"、"v"、"NONE"），新格式直接存编码
            keyValue.set(theValue.getAsJsonPrimitive().isString()
               ? KeyUtil.parseText(theValue.getAsString())
               : theValue.getAsInt());
         }
      } catch (RuntimeException e) {
  // Value type changed since the config was saved (e.g. bool -> slider): keep the default
         Client.LOGGER.warn("Skipping config value {}.{}: {}", module.getName(), value.getName(), e.toString());
      }
   }

  /**
  * Interface 里的 HUD 元素已拆成 Display 下的独立模块。旧配置（Interface 里还有 "Elements"）且新模块还没有自己的配置时：
  * 模块开关 = 旧 Interface 开着且勾了该元素（Progress Bar 原来不受 Elements 控制，保持开启），设置按旧名搬过去。
  * 格式：{新模块名, 旧元素名（null = 不受 Elements 控制）, 新设置名, 旧设置名, ...}
  */
   private static final String[][] INTERFACE_SPLIT = {
      {"Island", "Island", "Style", "Island Style", "Bounce", "Island Bounce", "Offset", "Island Offset"},
      {"Key Bind", "Key Bind", "Mode", "Key Bind Mode"},
      {"PlayerList", "PlayerList", "Rows", "PlayerList Rows", "Sort", "PlayerList Sort", "Avatars", "PlayerList Avatars", "Animations", "PlayerList Animations"},
      {"Potion HUD", "Potion HUD", "Mode", "Potion Mode"},
      {"Armor HUD", "Armor HUD"},
      {"Notifications", "Notification", "Mode", "Notification Mode", "Max Notifications", "Max Notifications", "Typed Icon", "Typed Notification Icon", "Center", "Center Notification"},
      {
         "Progress Bar",
         null,
         "Style",
         "Progress Bar Style",
         "Width",
         "Progress Bar Width",
         "Value",
         "Progress Bar Value",
         "Background",
         "Progress Bar Background"
      }
   };

   private static void migrateInterfaceElements(JsonObject object) {
      if (!object.has("Interface") || !object.get("Interface").isJsonObject()) {
         return;
      }

      JsonObject ui = object.getAsJsonObject("Interface");
      JsonObject values = ui.has("Values") && ui.get("Values").isJsonObject() ? ui.getAsJsonObject("Values") : new JsonObject();
      if (!values.has("Elements")) {
         return;
      }

      boolean uiOn = !ui.has("State") || ui.get("State").getAsBoolean();
      java.util.Set<String> elements = new java.util.HashSet<>(java.util.Arrays.asList(values.get("Elements").getAsString().split(", ")));
      for (String[] spec : INTERFACE_SPLIT) {
         Module module = Client.INSTANCE.getModuleManager().getModule(spec[0]);
         if (module == null || object.has(spec[0])) {
            continue;
         }

         for (int i = 2; i + 1 < spec.length; i += 2) {
            Value value = module.getValue(spec[i]);
            if (value != null && values.has(spec[i + 1])) {
               applyValue(module, value, values.get(spec[i + 1]));
            }
         }

         migrateIslandAddons(module, values, "Island ");
         if (spec[1] != null) {
            module.setEnabled(uiOn && elements.contains(spec[1]));
         }
      }

      Client.LOGGER.info("Migrated Interface elements into separate Display modules.");
   }

   private static void migrateIslandAddons(Module module, JsonObject values, String keyPrefix) {
      if (!module.getName().equals("Island") || !(module.getValue("Addons") instanceof MultiBoolValue addons)) {
         return;
      }

      String[][] options = {{"Tab List", "Tab List", "Island Tab List"}, {"Tab Name Colors", "Tab Name Colors", "Tab Name Colors"}};
      for (String[] option : options) {
         String legacyName = keyPrefix.isEmpty() ? option[1] : option[2];
         if (values.has(legacyName)) {
            addons.set(option[0], values.get(legacyName).getAsBoolean());
         }
      }
   }

  /**
  * AutoPearl 已合并进 Clutch（Pearl 选项）。旧配置里只开了 AutoPearl 时：打开 Clutch 的 Pearl；
  * 若旧配置的 Clutch 本身是关的，则只启用珍珠自救（Block 关），保持与旧行为一致。
  */
   private static void migrateAutoPearl(JsonObject object) {
      if (!object.has("AutoPearl") || !object.get("AutoPearl").isJsonObject()) {
         return;
      }

      JsonObject legacy = object.get("AutoPearl").getAsJsonObject();
      if (!legacy.has("State") || !legacy.get("State").getAsBoolean()) {
         return;
      }

      Module clutch = Client.INSTANCE.getModuleManager().getModule("Clutch");
      if (clutch == null) {
         return;
      }

      if (clutch.getValue("Pearl") instanceof BoolValue pearl) {
         pearl.set(true);
      }

      if (!clutch.isEnabled()) {
         if (clutch.getValue("Block") instanceof BoolValue block) {
            block.set(false);
         }

         clutch.setEnabled(true);
      }

      Client.LOGGER.info("Migrated legacy AutoPearl config into Clutch (Pearl).");
   }

  /**
  * AntiFall 已合并进 NoFall。旧配置里开着 AntiFall 而 NoFall 是关的：把旧的模式、阈值搬过来并打开 NoFall；
  * 两个都开着就保留 NoFall 自己的设置。两个模块的阈值滑块现在共用一个 "Fall Distance"
  * （旧键 "Min Distance" 走 ModeNames 回退）。
  */
   private static void migrateAntiFall(JsonObject object) {
      if (!object.has("AntiFall") || !object.get("AntiFall").isJsonObject()) {
         return;
      }

      JsonObject legacy = object.getAsJsonObject("AntiFall");
      if (!legacy.has("State") || !legacy.get("State").getAsBoolean()) {
         return;
      }

      Module noFall = Client.INSTANCE.getModuleManager().getModule("NoFall");
      if (noFall == null) {
         return;
      }

  // 两个模块都开着：NoFall 自己的设置优先，保持原样
      if (noFall.isEnabled()) {
         Client.LOGGER.info("AntiFall is merged into NoFall; keeping the NoFall settings that were already active.");
         return;
      }

      if (legacy.has("Values") && legacy.get("Values").isJsonObject()) {
         JsonObject values = legacy.getAsJsonObject("Values");
         Value mode = noFall.getValue("Mode");
         if (mode != null && values.has("Mode") && values.get("Mode").isJsonPrimitive()) {
            applyValue(noFall, mode, values.get("Mode"));
         }

         Value distance = noFall.getValue("Fall Distance");
         if (distance != null && values.has("Fall Distance") && values.get("Fall Distance").isJsonPrimitive()) {
            applyValue(noFall, distance, values.get("Fall Distance"));
         }
      }

      noFall.setEnabled(true);
      Client.LOGGER.info("Migrated legacy AntiFall config into NoFall.");
   }

  /** 1.8 LWJGL2 键码 → GLFW 键码（1.8 配置和 @ModuleInfo 默认键）。 */
   public static int lwjgl2ToGlfw(int key) {
      return switch (key) {
         case 1 -> 256;
         case 2 -> 49;
         case 3 -> 50;
         case 4 -> 51;
         case 5 -> 52;
         case 6 -> 53;
         case 7 -> 54;
         case 8 -> 55;
         case 9 -> 56;
         case 10 -> 57;
         case 11 -> 48;
         case 12 -> 45;
         case 13 -> 61;
         case 14 -> 259;
         case 15 -> 258;
         case 16 -> 81;
         case 17 -> 87;
         case 18 -> 69;
         case 19 -> 82;
         case 20 -> 84;
         case 21 -> 89;
         case 22 -> 85;
         case 23 -> 73;
         case 24 -> 79;
         case 25 -> 80;
         case 26 -> 91;
         case 27 -> 93;
         case 28 -> 257;
         case 29 -> 341;
         case 30 -> 65;
         case 31 -> 83;
         case 32 -> 68;
         case 33 -> 70;
         case 34 -> 71;
         case 35 -> 72;
         case 36 -> 74;
         case 37 -> 75;
         case 38 -> 76;
         case 39 -> 59;
         case 40 -> 39;
         case 41 -> 96;
         case 42 -> 340;
         case 43 -> 92;
         case 44 -> 90;
         case 45 -> 88;
         case 46 -> 67;
         case 47 -> 86;
         case 48 -> 66;
         case 49 -> 78;
         case 50 -> 77;
         case 51 -> 44;
         case 52 -> 46;
         case 53 -> 47;
         case 54 -> 344;
         case 55 -> 332;
         case 56 -> 342;
         case 57 -> 32;
         case 58 -> 280;
         case 59 -> 290;
         case 60 -> 291;
         case 61 -> 292;
         case 62 -> 293;
         case 63 -> 294;
         case 64 -> 295;
         case 65 -> 296;
         case 66 -> 297;
         case 67 -> 298;
         case 68 -> 299;
         case 69 -> 282;
         case 70 -> 281;
         case 71 -> 327;
         case 72 -> 328;
         case 73 -> 329;
         case 74 -> 333;
         case 75 -> 324;
         case 76 -> 325;
         case 77 -> 326;
         case 78 -> 334;
         case 79 -> 321;
         case 80 -> 322;
         case 81 -> 323;
         case 82 -> 320;
         case 83 -> 330;
         case 87 -> 300;
         case 88 -> 301;
         case 100 -> 302;
         case 101 -> 303;
         case 102 -> 304;
         case 141 -> 336;
         case 156 -> 335;
         case 157 -> 345;
         case 181 -> 331;
         case 183 -> 283;
         case 184 -> 346;
         case 197 -> 284;
         case 199 -> 268;
         case 200 -> 265;
         case 201 -> 266;
         case 203 -> 263;
         case 205 -> 262;
         case 207 -> 269;
         case 208 -> 264;
         case 209 -> 267;
         case 210 -> 260;
         case 211 -> 261;
         case 219 -> 343;
         case 220 -> 347;
         case 221 -> 348;
         default -> 0;
      };
   }

   @Override
   public JsonObject saveConfig() {
      JsonObject object = new JsonObject();
      object.addProperty(KEYBIND_VERSION, GLFW_KEYBIND_VERSION);

      for (Module module : Client.INSTANCE.getModuleManager().getModules()) {
         JsonObject moduleObject = new JsonObject();
         moduleObject.addProperty("State", module.isEnabled());
         moduleObject.addProperty("Key", module.getKeyBind());
         moduleObject.addProperty("Hidden", module.isHidden());
         JsonObject valuesObject = new JsonObject();

         for (Value value : module.getValues()) {
            if (value instanceof RangeValue rangeValue) {
               JsonObject rangeValues = new JsonObject();
               rangeValues.addProperty("Low", rangeValue.getLow());
               rangeValues.addProperty("High", rangeValue.getHigh());
               valuesObject.add(value.getName(), rangeValues);
            }

            if (value instanceof SliderValue sliderValue) {
               valuesObject.addProperty(value.getName(), sliderValue.getValue());
            }

            if (value instanceof BoolValue boolValue) {
               valuesObject.addProperty(value.getName(), boolValue.get());
            }

            if (value instanceof ListValue mode) {
               valuesObject.addProperty(value.getName(), mode.getSavedValue());
            }

            if (value instanceof MultiBoolValue multiBoolValue) {
               valuesObject.addProperty(value.getName(), multiBoolValue.isEnabled());
            }

            if (value instanceof ColorValue colorValue) {
               JsonObject colorValues = new JsonObject();
               colorValues.addProperty("RGB", Color.HSBtoRGB(colorValue.getHue(), colorValue.getSaturation(), colorValue.getBrightness()));
               colorValues.addProperty("Alpha", colorValue.getAlpha());
               valuesObject.add(colorValue.getName(), colorValues);
            }

            if (value instanceof StringValue textValue) {
               valuesObject.addProperty(value.getName(), textValue.getText());
            }

            if (value instanceof KeyValue keyValue && keyValue.isOwned()) {
               valuesObject.addProperty(value.getName(), keyValue.get());
            }
         }

         moduleObject.add("Values", valuesObject);
         object.add(module.getName(), moduleObject);
      }

      return object;
   }

  /**
  * Scaffold 旧存档迁移。认得四种：Engine + Mode(风格)、Mode = "Edge Telly"、Mode = 引擎名 + Style、
  * 以及合并前各引擎自己的设置（Elowen / Brisk B4 / Polar / Retro 前缀键），换算成 Mode / Rotation Mode / Rotation Smoothing / Tower Mode。
  * Mode 已经是放置风格（Telly / Snap / Normal / Keep Y）的新存档不动。
  */
   static void migrateScaffold(JsonObject v) {
      migrateScaffoldEngines(v);
  // 2026-11-30 Rotation Mode 换成 old.jar 的整套转头 + On Tick + Brisk：
  // Strict (Brisk) / Simple 并进 Brisk 引擎（它自己的 Brisk Rotation Mode 有 Strict / Simple），
  // Quiet / Side 没有了，清掉让它回到默认 Normal；Rotation Smoothing 换成 old.jar 的 Custom Rotation Setting
  // 2026-12-01 Brisk 引擎整个换成 Swift 的 Scaffold（Rotation Mode = Swift），旧存档里的 Brisk 一并迁过去
  // 2026-12-01 Heypixel 恢复（连同 RotationTick / Snap / Heypixel UpTelly / Safe Mode 等设置），不再清掉
      String rot = str(v, "Rotation Mode", str(v, "Rotations", null));
      v.remove("Rotations");
      if ("Strict (Brisk)".equals(rot) || "Simple".equals(rot) || "Brisk".equals(rot)) {
         v.addProperty("Rotation Mode", "Swift");
      } else if ("Quiet".equals(rot) || "Side".equals(rot)) {
         v.remove("Rotation Mode");
      } else if (rot != null) {
         v.addProperty("Rotation Mode", rot);
      }
      for (String key : new String[]{"Rotation Smoothing", "Rotation Speed", "Quiet Rotation Speed", "Quiet Jitter"}) {
         v.remove(key);
      }
   }

   private static void migrateScaffoldEngines(JsonObject v) {
  // 2026-11-29 的一版把 Brisk 放在 Mode 里：改成 Rotation Mode = Swift（Brisk 引擎已被  替换）
      if ("Brisk".equals(str(v, "Mode", null))) {
         v.addProperty("Mode", "Normal");
         v.addProperty("Rotation Mode", "Swift");
         return;
      }
  // Rotation Mode = ACA 已删除：换成它原本借用转头的 Heypixel（Heypixel 斜搭时用的就是 ACA 那套背身转头）
      if ("ACA".equals(str(v, "Rotation Mode", null))) {
         v.addProperty("Rotation Mode", "Heypixel");
      }
      v.remove("ACA Legit Pace");
      v.remove("ACA UpTelly");
      v.remove("ACA Double Lane");
      String engine = null;
      String style = str(v, "Style", "Telly");
      if (v.has("Engine")) {
         engine = str(v, "Engine", "Edge");
         style = str(v, "Mode", style);
      } else {
         String mode = str(v, "Mode", null);
         if (mode == null) {
            return;
         }
         if (mode.startsWith("Edge ")) {
            engine = "Edge";
            style = mode.substring("Edge ".length());
         } else if (mode.equals("Edge") || mode.equals("Elowen") || mode.equals("Brisk B4") || mode.equals("Polar") || mode.equals("Retro")) {
            engine = mode;
         }
      }
      v.remove("Engine");
      v.remove("Style");
      if (engine == null) {
         return;
      }

      switch (engine) {
         case "Elowen" -> {
            String place = str(v, "Elowen Mode", "Normal");
            v.addProperty("Mode", place.equals("Telly Bridge") ? "Telly" : place);
            String rot = str(v, "Elowen Rotation Mode", "Linear");
            v.addProperty("Rotation Mode", rot.equals("Heypixel") || rot.equals("ACA") ? "Heypixel" : "Simple");
         }
         case "Brisk B4" -> {
  // Brisk B4 引擎 = Rotation Mode Swift（2026-12-01 起 Brisk 引擎换成  的 Scaffold）
            v.addProperty("Mode", "Normal");
            v.addProperty("Rotation Mode", "Swift");
         }
         case "Polar" -> {
            v.addProperty("Mode", "Normal");
            v.addProperty("Rotation Mode", "God Bridge");
         }
         case "Retro" -> {
            String sprint = str(v, "Retro Sprint", "None");
            boolean keepY = sprint.startsWith("Keep Y") || sprint.equals("BlocksMC") || sprint.equals("Hypixel");
            v.addProperty("Mode", keepY ? "Keep Y" : "Normal");
            String rot = str(v, "Retro Rotation Mode", str(v, "Retro Rotations", "Simple"));
            v.addProperty("Rotation Mode", rot.startsWith("Side") || rot.equals("Hypixel") ? "Side" : "Simple");
            String tower = str(v, "Retro Tower", "None");
            if (!tower.equals("None")) {
               v.addProperty("Tower Mode", tower);
            }
         }
         default -> v.addProperty("Mode", style);
      }
   }
}
