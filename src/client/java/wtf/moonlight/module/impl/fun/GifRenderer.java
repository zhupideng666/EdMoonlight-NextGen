package wtf.moonlight.module.impl.fun;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.ButtonValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.module.values.impl.StringValue;
import wtf.moonlight.util.render.AnimatedImageTexture;

/**
 * Modern (NTE) GifRenderer：屏幕上放一张会动的图（默认那只猪），打开聊天栏可拖动。
 * Custom 模式读本地 GIF / PNG / JPG（Choose File 选，或直接填路径）。画面由 GifWidget 负责。
 */
@ModuleInfo(
   name = "GifRenderer",
   category = Categor.Fun
)
public class GifRenderer extends Module {
   public static final String PIG_RESOURCE = "/assets/moonlight/texture/fun/pig.gif";
   public static final float PIG_ASPECT_RATIO = 0.9282178F;
   public final ListValue mode = new ListValue("Mode", new String[]{"PIG", "Custom"}, "PIG", this);
   public final StringValue localImage = new StringValue("Local Image", "", this, () -> this.mode.is("Custom"));
   private final ButtonValue choose = new ButtonValue("Choose File", this, () -> true, () -> "Browse...", this::chooseFile);
   public final SliderValue imageWidth = new SliderValue("Width", 160.0F, 32.0F, 512.0F, 1.0F, this);
   public final AnimatedImageTexture image = new AnimatedImageTexture();

   @Override
   public void onEnable() {
      this.ensureImageLoaded();
   }

   @Override
   public void onDisable() {
      this.image.close();
   }

   public void ensureImageLoaded() {
      if (this.mode.is("PIG")) {
         this.image.loadResource(GifRenderer.class, PIG_RESOURCE);
         return;
      }

      String selected = this.localImage.getValue();
      if (selected == null || selected.isBlank()) {
         if (this.image.getSourceKey() != null) {
            this.image.close();
         }

         return;
      }

      try {
         this.image.loadFile(Path.of(selected.trim().replace("\"", "")));
      } catch (InvalidPathException e) {
         if (this.image.getSourceKey() != null) {
            this.image.close();
         }
      }
   }

  /** 系统文件选择框（tinyfd 会阻塞，放后台线程），选中后切到 Custom。 */
   private void chooseFile() {
      Thread t = new Thread(() -> {
         try (org.lwjgl.system.MemoryStack stack = org.lwjgl.system.MemoryStack.stackPush()) {
            org.lwjgl.PointerBuffer filters = stack.mallocPointer(4);
            filters.put(stack.UTF8("*.gif")).put(stack.UTF8("*.png")).put(stack.UTF8("*.jpg")).put(stack.UTF8("*.jpeg")).flip();
            String path = org.lwjgl.util.tinyfd.TinyFileDialogs.tinyfd_openFileDialog("GifRenderer", "", filters, "Images", false);
            if (path != null && !path.isBlank()) {
               mc.execute(() -> {
                  this.localImage.setText(path);
                  this.mode.setValue("Custom");
               });
            }
         } catch (Throwable e) {
            e.printStackTrace();
         }
      }, "EdMoonlight GifRenderer file dialog");
      t.setDaemon(true);
      t.start();
   }
}
