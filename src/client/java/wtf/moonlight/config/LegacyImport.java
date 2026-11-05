package wtf.moonlight.config;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import wtf.moonlight.Client;

/**
 * One-time import of the 1.8 EdMoonlight data folder (configs, HUD layout, accounts, KillSay / Spammer / AutoPlay texts,
 * music login) into the NextGen data folder, so the client starts with the user's own setup instead of defaults.
 * 1.8 wrote text files in the platform charset (GBK on Chinese Windows); they are re-encoded as UTF-8. Keybinds are
 * converted on load (ModuleConfig: configs without "$keybindVersion" hold LWJGL 2 key codes).
 * Files that already exist in NextGen are kept as "*.pre-import". A marker file stops the import from running again.
 */
public final class LegacyImport {
   private static final String MARKER = ".imported-from-1.8";
   private static final String[] TEXT_DIRS = {"configs", "killsay", "spammer", "autoplay"};
   private static final String[] MUSIC_FILES = {"music/config.json", "music/device.json", "music/session.dat", "music/session.salt"};

   private LegacyImport() {
   }

   public static void run(File gameDir, File mainDir) {
      File marker = new File(mainDir, MARKER);
      if (marker.exists()) {
         return;
      }
      Path source = find(gameDir);
      try {
         Files.createDirectories(mainDir.toPath());
         if (source == null) {
            Client.LOGGER.info("[Import] no 1.8 EdMoonlight data folder found next to {}", gameDir.getAbsolutePath());
         } else {
            int count = copy(source, mainDir.toPath());
            Client.LOGGER.info("[Import] imported {} files from 1.8 EdMoonlight data folder {}", count, source);
         }
         Files.writeString(marker.toPath(), source == null ? "none\n" : source + "\n", StandardCharsets.UTF_8);
      } catch (IOException e) {
         Client.LOGGER.error("[Import] failed to import the 1.8 EdMoonlight data folder", e);
      }
   }

   /** The 1.8 version folder sits next to this one in the launcher (version isolation) or is the game dir itself. */
   private static @Nullable Path find(File gameDir) {
      Path game = gameDir.toPath().toAbsolutePath().normalize();
      List<Path> candidates = new ArrayList<>();
      candidates.add(game.resolve("EdMoonlight"));
      if (game.getParent() != null) {
         candidates.add(game.getParent().resolve("EdMoonlight").resolve("EdMoonlight"));
         candidates.add(game.getParent().resolve("versions").resolve("EdMoonlight").resolve("EdMoonlight"));
         if (game.getParent().getParent() != null) {
            candidates.add(game.getParent().getParent().resolve("versions").resolve("EdMoonlight").resolve("EdMoonlight"));
         }
      }
      for (Path p : candidates) {
         if (Files.isRegularFile(p.resolve("configs").resolve("default.json"))) {
            return p;
         }
      }
      return null;
   }

   private static int copy(Path from, Path to) throws IOException {
      int count = 0;
      for (String dir : TEXT_DIRS) {
         Path src = from.resolve(dir);
         if (!Files.isDirectory(src)) {
            continue;
         }
         try (Stream<Path> files = Files.list(src)) {
            for (Path file : (Iterable<Path>) files::iterator) {
               if (!Files.isRegularFile(file)) {
                  continue;
               }
               String name = file.getFileName().toString().toLowerCase();
               Path target = to.resolve(dir).resolve(file.getFileName().toString());
               if (name.endsWith(".json") || name.endsWith(".txt")) {
                  writeText(file, target);
               } else if (!name.endsWith(".png")) {
                  copyBinary(file, target);
               } else {
                  continue;
               }
               count++;
            }
         }
      }
      for (String rel : MUSIC_FILES) {
         Path src = from.resolve(rel);
         if (Files.isRegularFile(src)) {
            copyBinary(src, to.resolve(rel));
            count++;
         }
      }
      return count;
   }

   private static void writeText(Path src, Path target) throws IOException {
      byte[] bytes = Files.readAllBytes(src);
      String text = decode(bytes);
      backup(target);
      Files.createDirectories(target.getParent());
      Files.writeString(target, text, StandardCharsets.UTF_8);
   }

   private static void copyBinary(Path src, Path target) throws IOException {
      backup(target);
      Files.createDirectories(target.getParent());
      Files.copy(src, target, StandardCopyOption.REPLACE_EXISTING);
   }

   private static void backup(Path target) throws IOException {
      if (Files.exists(target)) {
         Files.move(target, target.resolveSibling(target.getFileName() + ".pre-import"), StandardCopyOption.REPLACE_EXISTING);
      }
   }

   /** UTF-8 when the bytes are valid UTF-8, otherwise GBK (the 1.8 client's platform charset). */
   private static String decode(byte[] bytes) {
      try {
         return StandardCharsets.UTF_8.newDecoder()
               .onMalformedInput(CodingErrorAction.REPORT)
               .onUnmappableCharacter(CodingErrorAction.REPORT)
               .decode(ByteBuffer.wrap(bytes)).toString();
      } catch (CharacterCodingException e) {
         return new String(bytes, Charset.forName("GBK"));
      }
   }
}
