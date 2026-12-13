package wtf.moonlight.module.values;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 模式（Mode）命名的唯一事实来源。
 *
 * <p>显示名语法：{@code <Family>[ <Variant>][ <Version>][ (<Edition>)]}
 * <ul>
 *   <li><b>Family</b>：服务端反作弊 / 打法家族名，固定拼写（NCP、Grim、Vulcan、CubeCraft、BlocksMC…）；</li>
 *   <li><b>Variant</b>：同一家族下的变体，Title Case 单词用单个空格分隔（{@code Ground}、{@code Jump Reset}）；</li>
 *   <li><b>Version</b>：只写点分数字，可带 {@code +} 或 {@code a-b} 范围（{@code 2.3.65}、{@code 1.9+}）；</li>
 *   <li><b>Edition</b>：同一套写法的收敛代号，放结尾括号里（{@code (Classic)}、{@code (Legacy)}、
 *       {@code (Retro)}、{@code (Modern)}、{@code (Alt)}、{@code (Edge)}、{@code (Prime)}、{@code (Swift)}、
 *       {@code (Quiet)}、{@code (Ink)}、{@code (Brisk)}）。只表达“这套行为属于哪一代写法”，不写来源。</li>
 * </ul>
 *
 * <p>命名规则：
 * <ol>
 *   <li>家族名在前、变体居中、代号在最后：{@code NCP New (Legacy)}，不写 {@code NewNCP (Legacy)}；</li>
 *   <li>不使用 camelCase、下划线或连字符连接单词（{@code Auto Freeze}、{@code No Ground}、{@code On Tick}）；</li>
 *   <li>选择器一律叫 {@code Mode}；次级选择器叫 {@code <Subject> Mode}（{@code Time Mode}、{@code Jump Mode}）。</li>
 * </ol>
 *
 * <p>{@link #canonical(String)} 把旧名字映射到规范名，旧配置和脚本里的旧字符串因此继续可用；
 * 新代码只写规范名。判断某个模式属于哪一代写法用 {@link #hasTag(String, String)}，
 * 不要在模块里自己拼 {@code endsWith("(…)"}。命名规范与迁移表见 {@code docs/MODE-NAMING.md}。
 */public final class ModeNames {
  /** 旧模式名 -> 规范名。只增不改，保证旧配置、旧脚本和旧测试继续工作。 */
   private static final Map<String, String> VALUE_ALIASES = new LinkedHashMap<>();

  /** 规范选择器名 -> 旧选择器名（配置键迁移用，旧键按顺序尝试）。 */
   private static final Map<String, List<String>> SELECTOR_ALIASES = new LinkedHashMap<>();

   /** 版本代号：显示名结尾括号里的收敛标签。判断某个模式属于哪一代写法一律走 {@link #hasTag}。 */
   public static final String TAG_CLASSIC = "Classic";
   public static final String TAG_LEGACY = "Legacy";
   public static final String TAG_RETRO = "Retro";
   public static final String TAG_MODERN = "Modern";
   public static final String TAG_ALT = "Alt";
   public static final String TAG_EDGE = "Edge";
   public static final String TAG_PRIME = "Prime";
   public static final String TAG_SWIFT = "Swift";
   public static final String TAG_QUIET = "Quiet";
   public static final String TAG_INK = "Ink";
   public static final String TAG_BRISK = "Brisk";

   private ModeNames() {
   }

   private static void alias(String canonical, String... legacy) {
      for (String old : legacy) {
         VALUE_ALIASES.put(old, canonical);
      }
   }

   private static void selector(String canonical, String... legacy) {
      SELECTOR_ALIASES.put(canonical, List.of(legacy));
   }

   static {
      alias("CubeCraft", "Cubecraft");
      alias("CubeCraft 2", "Cubecraft 2");
      alias("Heypixel", "heypixel");
      alias("Entity Collide", "EntityCollide");
      alias("Auto Freeze", "AutoFreeze");
      alias("Auto Speed", "AutoSpeed");
      alias("No Ground", "NoGround");
      alias("Hurt Time", "HurtTime");
      alias("Last Packet", "LastPacket");
      alias("On Tick", "OnTick");
      alias("On Tick Snap", "OnTickSnap");
      alias("Cancel C08", "CancelS08");
      alias("Send C07", "SendC07");
      alias("2D (Classic)", "TwoD (Classic)", "TwoD (Xylitol)", "2D (Xylitol)");
      alias("Snowflake", "SnowFlake");
      alias("Light Rainbow", "LightRainbow");
      alias("Move In", "MoveIn");
      alias("Scale In", "ScaleIn");
      alias("Slide Swing", "SlideSwing");
      alias("Small Push", "SmallPush");
      alias("Moon Push", "MoonPush");
      alias("Astolfo Spin", "AstolfoSpin");
      alias("Sigma 3", "Sigma3");
      alias("Sigma 4", "Sigma4");
      alias("Tap 1", "Tap1");
      alias("Tap 2", "Tap2");
      alias("Test 2", "Test2");
      alias("Quad Stapple", "QuadStapple");
      alias("Triangle Stapple", "TriangleStapple");
      alias("Triangle Stipple", "TriangleStipple");
      alias("BW 4v4", "Bw4v4");
      alias("BW 1v1", "Bw1v1");
      alias("BW 32", "Bw32");
      alias("BW 16", "Bw16");
      alias("Konchal Ebal", "KonchalEbal");
      alias("Cubical Pieces", "CubicalPieces");
      alias("Polar Under Block", "Polar Under-Block");
      alias("Telly Bridge", "TellyBridge");
      alias("Keep Y", "KeepY");
      alias("Keep Y A", "Keepy A");
      alias("Keep Y B", "Keepy B");
      alias("Inv Switch", "InvSwitch");
      alias("Do Not Hide", "DoNotHide");
      alias("Hide For Both", "HideForBoth");
      alias("Hide For Client", "HideForClient");
      alias("Hide For Server", "HideForServer");
      alias("BlocksMC 2", "BlocksMC2");
      alias("Semi Strafe", "SemiStrafe");
      alias("Mini Jump", "MiniJump");
      alias("On Ground", "OnGround");
      alias("2 Tick", "2 tick");
      alias("3 Tick", "3 tick");
      alias("4 Tick", "4 tick");
      alias("NCP Updated", "UpdatedNCP");
      alias("NCP New (Legacy)", "NewNCP (Legacy)", "NewNCP (NightX)", "NCP New (NightX)");
      alias("NCP New 1 (Legacy)", "NewNCP1 (Legacy)", "NewNCP1 (NightX)", "NCP New 1 (NightX)");
      alias("NCP New 2 (Legacy)", "NewNCP2 (Legacy)", "NewNCP2 (NightX)", "NCP New 2 (NightX)");
      alias("NCP Packet (Legacy)", "NCPPacket (Legacy)", "NCPPacket (NightX)", "NCP Packet (NightX)");
      alias("NCP Motion (Legacy)", "MotionNCP (Legacy)", "MotionNCP (NightX)", "NCP Motion (NightX)");
      alias("NCP Old (Legacy)", "OldNCP (Legacy)", "OldNCP (NightX)", "NCP Old (NightX)");
      alias("Grim Hop", "OldGrim", "Old Grim");
      alias("Grim 2.3.65", "Grim2365");
      alias("Vulcan Teleport 2.8.8", "Vulcan TP 2.8.8");
      alias("1.8 (Legacy)", "1_8", "1.8 (NightX)");
      alias("1.8 Loser", "1.8 (Loser)");
      alias("Exhibition", "Exhi");
      alias("Exhibition 2", "Exhi 2");
      alias("Exhibition 3", "Exhi 3");
      alias("Category", "Categor");
      alias("Open Inv", "OpenInv");
      selector("Time Mode", "Time-Mode");
      selector("Weather Mode", "Weather-Mode");
      selector("Cycle Speed", "Cycle-Speed");
      selector("Reverse Cycle", "Reverse-Cycle");
      selector("Static Time", "Static-Time");
      selector("Rain Strength", "Rain-Strength");
      selector("Get Name Mode", "GetName Mode");
      selector("Background Color Mode", "Background Color, Mode", "Back Ground C");
      selector("Background", "Back Ground");
      selector("Background Alpha", "Back Ground Alpha");
      selector("Font Mode", "Fonts Mode");
      selector("Style", "Styles");
      selector("Rotation Mode", "Rotations");
      selector("Rotation Smoothing", "Rotations Smooth");
      selector("APS Mode", "Aps Mode");
      selector("Randomize Rotation", "RandomizeRotation");
      selector("Auto Block", "AutoBlock");
      selector("Safe Walk", "SafeWalk");
      selector("Retro Rotation Mode", "Retro Rotations", "Cryptix Rotations");
      selector("Fall Distance", "Min Distance");
      alias(" (Legacy)", " (NightX)");
      alias("(Legacy)", "(NightX)");
      alias("(Classic)", "(Xylitol)");
      alias("AAC (Modern)", "AAC (Remix)");
      alias("ACA (Quiet)", "ACA (Zen)");
      alias("ACA Aim Step (Edge)", "ACA Aim Step (Southside)");
      alias("ACA Equal Rotation (Edge)", "ACA Equal Rotation (Southside)");
      alias("ACA Perfect Rotation (Edge)", "ACA Perfect Rotation (Southside)");
      alias("Ambience (Classic)", "Ambience (Xylitol)");
      alias("Astolfo (Classic)", "Astolfo (Xylitol)");
      alias("Blend (Classic)", "Blend (Xylitol)");
      alias("BlocksD (Retro)", "BlocksD (Cryptix)");
      alias("BlocksD (Retro) never left the ground", "BlocksD (Cryptix) never left the ground");
      alias("BlocksMC (Retro)", "BlocksMC (Cryptix)");
      alias("Blood (Classic)", "Blood (Xylitol)");
      alias("Bow NoSlow (Edge)", "Bow NoSlow (Southside)");
      alias("Box (Modern)", "Box (Remix)");
      alias("Box (Classic)", "Box (Xylitol)");
      alias("Cancel C0B (Retro)", "Cancel C0B (Cryptix)");
      alias("Cherry (Classic)", "Cherry (Xylitol)");
      alias("Circle (Modern)", "Circle (Remix)");
      alias("Clip (Retro)", "Clip (Cryptix)");
      alias("Colored (Classic)", "Colored (Xylitol)");
      alias("Custom (Classic)", "Custom (Xylitol)");
      alias("Debug (Classic)", "Debug (Xylitol)");
      alias("Delay Clicks (Edge)", "Delay Clicks (Southside)");
      alias("Exhibition (Classic)", "Exhibition (Xylitol)");
      alias("Exire (Classic)", "Exire (Xylitol)");
      alias("Fire Fly (Modern)", "Fire Fly (Remix)");
      alias("Flag (Modern)", "Flag (Remix)");
      alias("Flame (Classic)", "Flame (Xylitol)");
      alias("Fly BlocksMC (Retro) distance ", "Fly BlocksMC (Cryptix) distance ");
      alias("Fly Verus (Retro) drop ", "Fly Verus (Cryptix) drop ");
      alias("Grim (Edge)", "Grim (Southside)");
      alias("Grim BadPackets A (Alt)", "Grim BadPackets A (Nilore)");
      alias("Grim BadPackets B (Edge)", "Grim BadPackets B (Southside)");
      alias("Grim BadPackets D (Alt)", "Grim BadPackets D (Nilore)");
      alias("Grim BadPackets P (Edge)", "Grim BadPackets P (Southside)");
      alias("Grim BadPackets W (Edge)", "Grim BadPackets W (Southside)");
      alias("Grim BadPackets Y (Alt)", "Grim BadPackets Y (Nilore)");
      alias("Grim BadPackets Y (Edge)", "Grim BadPackets Y (Southside)");
      alias("Grim Checks (Alt)", "Grim Checks (Nilore)");
      alias("Grim Duplicate Look (Edge)", "Grim Duplicate Look (Southside)");
      alias("Grim Duplicate RotPlace (Alt)", "Grim Duplicate RotPlace (Nilore)");
      alias("Grim Resync (Edge)", "Grim Resync (Southside)");
      alias("Grim/ACA (Edge)", "Grim/ACA (Southside)");
      alias("Hurt Hop (Retro)", "Hurt Hop (Cryptix)");
      alias("Infinite (Edge)", "Infinite (Southside)");
      alias("Information (Classic)", "Information (Xylitol)");
      alias("Jesus BlocksMC (Retro) dist=", "Jesus BlocksMC (Cryptix) dist=");
      alias("Jigsaw (Legacy)", "Jigsaw (NightX)");
      alias("Jump Reset (Alt)", "Jump Reset (Nilore)");
      alias("Leaked (Legacy)", "Leaked (NightX)");
      alias("Lemon (Modern)", "Lemon (Remix)");
      alias("Lettuce (Classic)", "Lettuce (Xylitol)");
      alias("LightningBolt (Classic)", "LightningBolt (Xylitol)");
      alias("Line (Classic)", "Line (Xylitol)");
      alias("Love (Classic)", "Love (Xylitol)");
      alias("Matrix (Classic)", "Matrix (Xylitol)");
      alias("Moon (Classic)", "Moon (Xylitol)");
      alias("MotionNCP (Legacy)", "MotionNCP (NightX)");
      alias("NCP (Legacy)", "NCP (NightX)");
      alias("NCPPacket (Legacy)", "NCPPacket (NightX)");
      alias("Neon (Classic)", "Neon (Xylitol)");
      alias("NeverLose (Classic)", "NeverLose (Xylitol)");
      alias("NewNCP (Legacy)", "NewNCP (NightX)");
      alias("NewNCP1 (Legacy)", "NewNCP1 (NightX)");
      alias("NewNCP2 (Legacy)", "NewNCP2 (NightX)");
      alias("NoXZ (Alt)", "NoXZ (Nilore)");
      alias("Normal (Retro)", "Normal (Cryptix)");
      alias("Normal (Classic)", "Normal (Xylitol)");
      alias("Novoline (Classic)", "Novoline (Xylitol)");
      alias("Nurik Zapen (Modern)", "Nurik Zapen (Remix)");
      alias("Off (Classic)", "Off (Xylitol)");
      alias("OldNCP (Legacy)", "OldNCP (NightX)");
      alias("OneTap (Classic)", "OneTap (Xylitol)");
      alias("Only Remote Server (Alt)", "Only Remote Server (Nilore)");
      alias("Outline (Classic)", "Outline (Xylitol)");
      alias("Purple (Classic)", "Purple (Xylitol)");
      alias("Push (Legacy)", "Push (NightX)");
      alias("Rainbow (Classic)", "Rainbow (Xylitol)");
      alias("Brisk (Classic)", "Brisk (Xylitol)");
      alias("Prime (Classic)", "Rise (Xylitol)");
      alias("Select Max Velocity (Edge)", "Select Max Velocity (Southside)");
      alias("Shit (Classic)", "Shit (Xylitol)");
      alias("Sils (Classic)", "Sils (Xylitol)");
      alias("Smoke (Classic)", "Smoke (Xylitol)");
      alias("Smooth (Legacy)", "Smooth (NightX)");
      alias("Squid (Classic)", "Squid (Xylitol)");
      alias("Step BlocksMC (Retro) did not climb the wall", "Step BlocksMC (Cryptix) did not climb the wall");
      alias("Swang (Legacy)", "Swang (NightX)");
      alias("Swank (Legacy)", "Swank (NightX)");
      alias("Swing (Legacy)", "Swing (NightX)");
      alias("Swonk (Legacy)", "Swonk (NightX)");
      alias("ThunderHack (Classic)", "ThunderHack (Xylitol)");
      alias("TwoD (Classic)", "TwoD (Xylitol)");
      alias("Vulcan (Prime)", "Vulcan (Rise)");
      alias("WTFNovo (Classic)", "WTFNovo (Xylitol)");
      alias("Water (Classic)", "Water (Xylitol)");
      alias("Classic (Modern)", "Xylitol (Remix)");
   }

   /**
    * 模式名是否带某一代代号（{@code "Neon (Classic)"} 属于 Classic）。
    * 模块里判断实现分支统一用它，不要再自己拼字符串后缀。
    */
   public static boolean hasTag(String mode, String tag) {
      return mode != null && tag != null && mode.endsWith("(" + tag + ")");
   }

   /** 取模式名的代代号；没有括号标签时返回 null。 */
   public static String tagOf(String mode) {
      if (mode == null) {
         return null;
      }

      int open = mode.lastIndexOf('(');
      if (open < 0 || !mode.endsWith(")")) {
         return null;
      }

      String tag = mode.substring(open + 1, mode.length() - 1).trim();
      return tag.isEmpty() ? null : tag;
   }

   /**
  * 把任意来源（源码、配置、脚本）里的模式名转成规范名。
  * 未知名字去掉首尾空白、把连续空格压成一个，其余原样返回。
  */
   public static String canonical(String raw) {
      if (raw == null) {
         return null;
      }

      String trimmed = raw.trim();
      if (trimmed.indexOf("  ") >= 0) {
         trimmed = trimmed.replaceAll("\\s{2,}", " ");
      }
      if (trimmed.isEmpty()) {
         return trimmed;
      }

      String mapped = VALUE_ALIASES.get(trimmed);
      return mapped != null ? mapped : trimmed;
   }

  /** 批量规范化并去重，保留首次出现的顺序。 */
   public static String[] canonicalAll(String[] modes) {
      if (modes == null) {
         return new String[0];
      }

      Set<String> unique = new LinkedHashSet<>(modes.length);
      for (String mode : modes) {
         if (mode != null) {
            unique.add(canonical(mode));
         }
      }

      return unique.toArray(new String[0]);
   }

  /** 规范名是否与输入完全一致（命名检查用）。 */
   public static boolean isCanonical(String raw) {
      return raw != null && raw.equals(canonical(raw));
   }

  /** 某个选择器改名前的旧配置键，按优先级排列；没有旧键返回空表。 */
   public static List<String> legacySelectorKeys(String selector) {
      return SELECTOR_ALIASES.getOrDefault(selector, Collections.emptyList());
   }

  /** 所有旧模式名，命名检查脚本和文档生成用。 */
   public static Map<String, String> valueAliases() {
      return Collections.unmodifiableMap(VALUE_ALIASES);
   }
}
