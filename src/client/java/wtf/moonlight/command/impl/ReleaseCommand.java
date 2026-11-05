package wtf.moonlight.command.impl;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.minecraft.client.Minecraft;
import wtf.moonlight.Client;
import wtf.moonlight.command.Command;
import wtf.moonlight.config.impl.ModuleConfig;
import wtf.moonlight.util.DebugUtil;

public final class ReleaseCommand extends Command {
   private static final String ZIP_NAME = "EdMoonlight.zip";
   private static final String DATA_FOLDER = "EdMoonlight";
   private static final String SETTINGS_FILE = "release_settings.properties";
   private static final String KEY_INCLUDE_CURRENT_CONFIG = "includeCurrentConfig";

   private static Boolean includeCurrentConfig;

   @Override
   public String[] getAliases() {
      return new String[]{"release"};
   }

   @Override
   public List<String> getCompletions(String[] args) {
      if (args.length == 1) {
         return Collections.singletonList("settings");
      }

      if (args.length == 2 && args[0].equalsIgnoreCase("settings")) {
         return Collections.singletonList("saveconfig");
      }

      if (args.length == 3 && args[0].equalsIgnoreCase("settings") && args[1].equalsIgnoreCase("saveconfig")) {
         return Arrays.asList("on", "off");
      }

      return Collections.emptyList();
   }

   @Override
   public void execute(String[] arguments) {
      if (arguments.length >= 2 && arguments[1].equalsIgnoreCase("settings")) {
         this.handleSettings(arguments);
         return;
      }

      if (isIncludeCurrentConfig()) {
         String currentConfig = Client.INSTANCE.getConfigManager().getCurrentConfig();
         if (currentConfig != null && !currentConfig.isEmpty()) {
            if (Client.INSTANCE.getConfigManager().saveConfig(new ModuleConfig(currentConfig))) {
               DebugUtil.sendMessage("Saved current config '" + currentConfig + "' to the configs folder.");
            } else {
               DebugUtil.sendMessage("Failed to save current config '" + currentConfig + "'; packaging existing files on disk.");
            }
         } else {
            DebugUtil.sendMessage("No config is currently loaded; packaging existing files on disk.");
         }
      }

      DebugUtil.sendMessage("Building release zip, please wait...");
      Thread thread = new Thread(this::doRelease, "ReleaseCommand");
      thread.setDaemon(true);
      thread.start();
   }

   private void handleSettings(String[] arguments) {
      if (arguments.length >= 3 && arguments[2].equalsIgnoreCase("saveconfig")) {
         if (arguments.length >= 4) {
            String value = arguments[3].toLowerCase();
            if (value.equals("on")) {
               setIncludeCurrentConfig(true);
            } else if (value.equals("off")) {
               setIncludeCurrentConfig(false);
            } else {
               DebugUtil.sendMessage("Usage: release settings saveconfig <on/off>");
               return;
            }
         } else {
            setIncludeCurrentConfig(!isIncludeCurrentConfig());
         }

         DebugUtil.sendMessage(
            "saveconfig: auto-saving the current config before packaging is now "
               + (isIncludeCurrentConfig() ? "enabled" : "disabled")
               + " (current config: " + Client.INSTANCE.getConfigManager().getCurrentConfig() + ")"
         );
         return;
      }

      DebugUtil.sendMessage("Release settings:");
      DebugUtil.sendMessage("saveconfig = " + (isIncludeCurrentConfig() ? "on" : "off") + " (auto-save the current config into configs before packaging)");
   }

   private static boolean isIncludeCurrentConfig() {
      if (includeCurrentConfig == null) {
         includeCurrentConfig = loadSetting();
      }

      return includeCurrentConfig;
   }

   private static void setIncludeCurrentConfig(boolean value) {
      includeCurrentConfig = value;
      Properties props = new Properties();
      props.setProperty(KEY_INCLUDE_CURRENT_CONFIG, Boolean.toString(value));

      try (OutputStream out = new FileOutputStream(settingsFile())) {
         props.store(out, "release command settings");
      } catch (IOException e) {
         DebugUtil.sendMessage("Failed to save release settings: " + e.getMessage());
      }
   }

   private static boolean loadSetting() {
      File file = settingsFile();
      if (file.isFile()) {
         Properties props = new Properties();

         try (InputStream in = new FileInputStream(file)) {
            props.load(in);
            return Boolean.parseBoolean(props.getProperty(KEY_INCLUDE_CURRENT_CONFIG, "true"));
         } catch (IOException ignored) {
         }
      }

      return true;
   }

   private static File settingsFile() {
      return new File(Client.INSTANCE.getMainDir(), SETTINGS_FILE);
   }

   private void doRelease() {
      try {
         Minecraft mc = Minecraft.getInstance();
         File versionDir = this.findVersionDir(mc);
         if (versionDir == null) {
            this.sendAsync("Could not find the version folder containing the .jar/.json; packaging cancelled.");
            return;
         }

         List<File> files = this.findVersionFiles(versionDir, mc.getLaunchedVersion());
         if (files.isEmpty()) {
            this.sendAsync("No .jar/.json matching the version name found in " + versionDir.getAbsolutePath() + "; packaging cancelled.");
            return;
         }

         File dataDir = new File(versionDir, DATA_FOLDER);
         if (!dataDir.isDirectory()) {
            File fallback = new File(mc.gameDirectory, DATA_FOLDER);
            if (fallback.isDirectory()) {
               dataDir = fallback;
            } else {
               dataDir = null;
            }
         }

         File zipFile = new File(versionDir, ZIP_NAME);
         if (zipFile.exists() && !zipFile.delete()) {
            this.sendAsync("Cannot overwrite existing " + zipFile.getAbsolutePath() + "; packaging cancelled.");
            return;
         }

         try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(zipFile))) {
            for (File file : files) {
               this.addToZip(zos, file, file.getName());
            }

            if (dataDir != null) {
               this.addToZip(zos, dataDir, DATA_FOLDER);
            }
         }

         long size = zipFile.length();
         this.sendAsync(
            "Packaged: " + zipFile.getAbsolutePath() + " (" + String.format("%.1f", size / 1048576.0) + " MB)"
               + (dataDir == null ? ", note: EdMoonlight config folder not found." : "")
         );
         Runtime.getRuntime().exec(new String[]{"explorer.exe", "/select," + zipFile.getAbsolutePath()});
      } catch (Exception e) {
         this.sendAsync("Packaging failed: " + e);
      }
   }

   private File findVersionDir(Minecraft mc) {
      List<File> candidates = new ArrayList<>();
      candidates.add(mc.gameDirectory);
      candidates.add(new File(mc.gameDirectory, "versions/" + mc.getLaunchedVersion()));
      File parent = mc.gameDirectory.getParentFile();
      if (parent != null) {
         candidates.add(new File(parent, "versions/" + mc.getLaunchedVersion()));
      }

      candidates.add(new File(mc.gameDirectory, mc.getLaunchedVersion()));

      for (File candidate : candidates) {
         if (candidate != null && candidate.isDirectory() && this.hasJarAndJson(candidate)) {
            return candidate;
         }
      }

      return null;
   }

   private boolean hasJarAndJson(File dir) {
      boolean hasJar = false;
      boolean hasJson = false;
      File[] files = dir.listFiles();
      if (files == null) {
         return false;
      }

      for (File file : files) {
         String name = file.getName().toLowerCase();
         if (file.isFile() && name.endsWith(".jar")) {
            hasJar = true;
         }

         if (file.isFile() && name.endsWith(".json")) {
            hasJson = true;
         }
      }

      return hasJar && hasJson;
   }

   /**
    * Only the version's own jar/json (matching the folder or launched version name) are packaged;
    * unrelated files like usercache.json in the same folder are excluded.
    */
   private List<File> findVersionFiles(File versionDir, String version) {
      List<File> result = new ArrayList<>();
      File[] roots = versionDir.listFiles();
      if (roots == null) {
         return result;
      }

      List<String> names = new ArrayList<>();
      names.add(versionDir.getName().toLowerCase());
      if (version != null && !version.isEmpty()) {
         names.add(version.toLowerCase());
      }

      File jar = null;
      File json = null;

      for (File file : roots) {
         if (!file.isFile()) {
            continue;
         }

         String name = file.getName().toLowerCase();
         for (String base : names) {
            if (name.equals(base + ".jar")) {
               jar = file;
            } else if (name.equals(base + ".json")) {
               json = file;
            }
         }
      }

      if (jar == null) {
         jar = this.onlyFileWithSuffix(roots, ".jar");
      }

      if (json == null) {
         json = this.onlyFileWithSuffix(roots, ".json");
      }

      if (jar != null) {
         result.add(jar);
      }

      if (json != null) {
         result.add(json);
      }

      return result;
   }

   private File onlyFileWithSuffix(File[] files, String suffix) {
      File found = null;

      for (File file : files) {
         if (file.isFile() && file.getName().toLowerCase().endsWith(suffix)) {
            if (found != null) {
               return null;
            }

            found = file;
         }
      }

      return found;
   }

   private void addToZip(ZipOutputStream zos, File file, String entryName) throws IOException {
      if (file.isFile() && file.getName().equals(SETTINGS_FILE)) {
         return;
      }

      if (file.isDirectory()) {
         File[] children = file.listFiles();
         if (children == null || children.length == 0) {
            zos.putNextEntry(new ZipEntry(entryName + "/"));
            zos.closeEntry();
            return;
         }

         for (File child : children) {
            this.addToZip(zos, child, entryName + "/" + child.getName());
         }

         return;
      }

      zos.putNextEntry(new ZipEntry(entryName));
      try (FileInputStream in = new FileInputStream(file)) {
         byte[] buffer = new byte[65536];

         int read;
         while ((read = in.read(buffer)) != -1) {
            zos.write(buffer, 0, read);
         }
      }

      zos.closeEntry();
   }

   private void sendAsync(String message) {
      Minecraft.getInstance().execute(() -> DebugUtil.sendMessage(message));
   }

   @Override
   public String getUsage() {
      return "release [settings saveconfig on/off] (zip the version jar/json and the EdMoonlight folder)";
   }
}
