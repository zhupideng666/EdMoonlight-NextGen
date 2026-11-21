package wtf.moonlight.irc;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

/**
 * Puts the IRC prefix ([title] / [account] / [EdMoonlight user]) in front of an IRC user's name in server chat lines,
 * whatever format the server's chat plugin uses: vanilla "&lt;Steve&gt; hi", "[VIP] Steve: hi", "Steve » hi",
 * legacy "§6[VIP] §fSteve§7: hi" in one literal, names split into one component per letter (gradients), names
 * carrying their own hover/click events, nicknames (via {@code aliases}).
 *
 * <p>The line is flattened into (style, text) runs, the visible text (without § codes) is searched for a known name
 * as a whole word, and the prefix is spliced in before its first letter. Only the "head" of the line counts (up to the
 * first separator outside brackets, such as ": " '»' '>'), so a name mentioned in the message body is left alone. If the
 * prefix text is already right in front of the name (a server-side plugin or a second pass), nothing changes.
 * Lines without a match come back as the same object.
 */
public final class IrcChatTags {
   /** end of the sender part when outside brackets; ':' only when followed by a space ("12:30" is a time) */
   private static final String SEPARATORS = "»>›→⋙⇒➤";
   private static final String OPEN = "[(【{「『";
   private static final String CLOSE = "])】}」』";
   /** never look further into the line than this for the sender's name */
   private static final int MAX_HEAD = 64;

   private IrcChatTags() {
   }

   private record Run(Style style, String text) {
   }

   public static Component decorate(Component message, Map<String, IrcClient.User> byName, Map<String, IrcClient.User> aliases) {
      if (byName.isEmpty() && aliases.isEmpty()) {
         return message;
      }

      List<Run> runs = new ArrayList<>();
      message.visit((style, text) -> {
         if (!text.isEmpty()) {
            runs.add(new Run(style, text));
         }
         return Optional.empty();
      }, Style.EMPTY);

      // visible text and, for every visible char, where it sits in the runs
      StringBuilder visible = new StringBuilder();
      List<int[]> where = new ArrayList<>();
      for (int r = 0; r < runs.size(); r++) {
         String t = runs.get(r).text();
         for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == '§' && i + 1 < t.length()) {
               i++;
               continue;
            }
            visible.append(c);
            where.add(new int[]{r, i});
         }
      }
      String text = visible.toString();
      String lower = text.toLowerCase(Locale.ROOT);
      int head = Math.min(text.length(), MAX_HEAD);
      int depth = 0;
      for (int i = 0; i < head; i++) {
         char c = text.charAt(i);
         if (OPEN.indexOf(c) >= 0) {
            depth++;
         } else if (CLOSE.indexOf(c) >= 0) {
            depth = Math.max(0, depth - 1);
         } else if (depth == 0 && i > 0 && (SEPARATORS.indexOf(c) >= 0
            || (c == ':' || c == '：') && (i + 1 >= text.length() || Character.isWhitespace(text.charAt(i + 1))))) {
            head = i; // vanilla "<Steve>": the name ends right before '>'
            break;
         }
      }

      int bestAt = -1;
      int bestLen = 0;
      IrcClient.User best = null;
      for (Map<String, IrcClient.User> names : List.of(byName, aliases)) {
         for (Map.Entry<String, IrcClient.User> e : names.entrySet()) {
            String name = e.getKey();
            if (name.isEmpty()) {
               continue;
            }
            int from = 0;
            while (true) {
               int at = lower.indexOf(name, from);
               if (at < 0 || at >= head) {
                  break;
               }
               if (wordAt(lower, at, name.length()) && (bestAt < 0 || at < bestAt || at == bestAt && name.length() > bestLen)) {
                  bestAt = at;
                  bestLen = name.length();
                  best = e.getValue();
               }
               from = at + 1;
            }
         }
      }
      if (best == null) {
         return message;
      }

      String tagText = best.tagText();
      if (bestAt >= tagText.length() && text.regionMatches(true, bestAt - tagText.length(), tagText, 0, tagText.length())) {
         return message; // already prefixed
      }

      int[] pos = where.get(bestAt);
      MutableComponent out = Component.empty();
      for (int r = 0; r < runs.size(); r++) {
         Run run = runs.get(r);
         if (r != pos[0]) {
            out.append(Component.literal(run.text()).setStyle(run.style()));
            continue;
         }
         String left = run.text().substring(0, pos[1]);
         String right = run.text().substring(pos[1]);
         if (!left.isEmpty()) {
            out.append(Component.literal(left).setStyle(run.style()));
         }
         out.append(best.tag(true));
         // § codes are applied per string: carry the ones still active at the split into the name part
         out.append(Component.literal(activeCodes(left) + right).setStyle(run.style()));
      }
      return out;
   }

   private static boolean wordAt(String s, int at, int len) {
      return (at == 0 || !nameChar(s.charAt(at - 1))) && (at + len >= s.length() || !nameChar(s.charAt(at + len)));
   }

   private static boolean nameChar(char c) {
      return c < 128 && (Character.isLetterOrDigit(c) || c == '_');
   }

   /** The § codes in effect at the end of {@code s}: the last colour (or reset) and the format codes after it. */
   static String activeCodes(String s) {
      StringBuilder codes = new StringBuilder();
      for (int i = 0; i + 1 < s.length(); i++) {
         if (s.charAt(i) != '§') {
            continue;
         }
         char c = Character.toLowerCase(s.charAt(i + 1));
         if ("0123456789abcdefrx".indexOf(c) >= 0) {
            codes.setLength(0); // a colour or reset clears the formats before it
            if (c != 'r') {
               codes.append('§').append(c);
            }
         } else if ("klmno".indexOf(c) >= 0) {
            codes.append('§').append(c);
         }
         i++;
      }
      return codes.toString();
   }
}
