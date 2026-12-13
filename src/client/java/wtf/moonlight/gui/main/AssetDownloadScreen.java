package wtf.moonlight.gui.main;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.util.net.AssetDownloads;
import wtf.moonlight.util.render.legacy.LegacyButton;
import wtf.moonlight.util.render.legacy.LegacyScreen;

/**
 * 首次启动的资源下载（思源黑体、FFmpeg 本地库）：启动画面之后、主菜单之前。
 * 和进入世界的加载界面是同一套画法（{@link JoinView}）：月亮在左，旁边轨道上一颗点 + 当前步骤，
 * 轨道细线随总进度填亮；月亮跟着进度从月牙盈到满月。全部下完后月亮飞回主菜单，菜单项照常扫开。
 * 右下角"跳过"：剩下的在后台接着下（字体下好后自动换上）。下载失败时显示原因和"重试 / 继续"。
 */
public class AssetDownloadScreen extends LegacyScreen {
  /** 进度满了以后停一下再进主菜单，让轨道和月亮走完 */
   private static final long FINISH_HOLD_MS = 500L;
   private MenuStyle.OrbitAction skip;
   private MenuStyle.OrbitAction retry;
   private MenuStyle.OrbitAction cont;
   private long finishedAt;
   private boolean errorShown;
   private float phase = MainMenu.REST_PHASE;
   private long lastFrame;

   public AssetDownloadScreen() {
      JoinView.begin("Downloading resources", subtitle(AssetDownloads.items()));
      JoinView.status("Preparing", "", -1);
   }

   @Override
   public void initGui() {
      this.skip = new MenuStyle.OrbitAction(0, "Skip");
      this.retry = new MenuStyle.OrbitAction(1, "Retry");
      this.retry.primary = true;
      this.cont = new MenuStyle.OrbitAction(2, "Continue");
      this.buttonList.add(this.skip);
      this.buttonList.add(this.retry);
      this.buttonList.add(this.cont);
      this.layout();
   }

   private void layout() {
      float y = this.height - 24.0F;
      float rx = this.width - 16.0F;
      for (MenuStyle.OrbitAction b : new MenuStyle.OrbitAction[]{this.skip, this.cont, this.retry}) {
         b.setWidth(b.naturalWidth(15.0F));
         b.setHeight(18.0F);
         b.yPosition = y;
         if (b == this.skip) {
            b.xPosition = rx - b.getButtonWidth();
         }
      }

  // 出错时"继续"在最右，"重试"在它左边
      this.cont.xPosition = rx - this.cont.getButtonWidth();
      this.retry.xPosition = this.cont.xPosition - 18.0F - this.retry.getButtonWidth();
   }

   @Override
   public void drawScreen(int mouseX, int mouseY, float partialTicks) {
      long nowNs = System.nanoTime();
      float dt = this.lastFrame == 0L ? 0.016F : Math.min(0.1F, (nowNs - this.lastFrame) / 1.0E9F);
      this.lastFrame = nowNs;
      List<AssetDownloads.Item> items = AssetDownloads.items();
      boolean failed = false;
      float progress = 0.0F;
      if (items == null) {
         JoinView.status("Checking resources", "", -1);
      } else if (items.isEmpty()) {
         progress = 1.0F;
      } else {
         long done = 0L;
         long total = 0L;
         AssetDownloads.Item current = null;
         List<String> failures = new ArrayList<>();
         for (AssetDownloads.Item item : items) {
            done += item.doneBytes();
            total += item.totalBytes();
            if (item.failed()) {
               failures.add(item.label);
            } else if (current == null && !item.done()) {
               current = item;
            }
         }

         progress = total <= 0L ? 0.0F : Math.min(1.0F, done / (float)total);
         if (items.size() > 1 && total > 0L) {
  // 各文件的分界，画成轨道上的刻度
            float[] seg = new float[items.size() - 1];
            long acc = 0L;
            for (int i = 0; i < seg.length; i++) {
               acc += items.get(i).totalBytes();
               seg[i] = acc / (float)total;
            }

            JoinView.segments = seg;
         }
         if (current != null) {
            JoinView.status(
               "fonts".equals(current.group) ? "Downloading fonts" : "Downloading music decoder",
               current.label + "  ·  " + mb(current.doneBytes()) + " / " + mb(current.totalBytes()) + " MB" + speed(current.speed()),
               Math.round(progress * 100.0F)
            );
            this.errorShown = false;
         } else if (!failures.isEmpty()) {
            failed = true;
            if (!this.errorShown) {
               List<String> lines = new ArrayList<>();
               lines.add("Check your connection and retry.");
               lines.add("Or continue with device fonts for now; missing files download again when needed.");
               JoinView.error("Download failed", String.join(", ", failures), lines);
               this.errorShown = true;
            }
         } else {
            JoinView.status("Done", "", 100);
         }
      }

      boolean finished = items != null && !failed && AssetDownloads.allDone(items);
      if (finished && this.finishedAt == 0L) {
         this.finishedAt = System.currentTimeMillis();
      }

  // 月亮跟着进度从月牙盈到满月（主菜单回来时再从满月转回静止相位）
      float targetPhase = MainMenu.REST_PHASE * (1.0F - progress);
      this.phase += (targetPhase - this.phase) * (1.0F - (float)Math.exp(-4.0F * dt));
      MenuSky.setSun(MainMenu.REST_DIR, this.phase);
      JoinView.draw(this.width, this.height);
      MainMenu.drawFooter(this.width, this.height, false);
      this.skip.visible = !failed && !finished;
      this.retry.visible = failed;
      this.cont.visible = failed;
      super.drawScreen(mouseX, mouseY, partialTicks);
      if (this.finishedAt != 0L && System.currentTimeMillis() - this.finishedAt >= FINISH_HOLD_MS) {
         this.toMainMenu();
      }
   }

   private void toMainMenu() {
      AssetDownloads.dismiss();
      MenuSky.setSun(MainMenu.REST_DIR, MainMenu.REST_PHASE);
  // 下载完成后同样经过启动登录：未登录时先到登录界面
      wtf.moonlight.auth.AuthState auth = wtf.moonlight.auth.AuthService.get().state();
      boolean needLogin = auth == wtf.moonlight.auth.AuthState.UNKNOWN || auth == wtf.moonlight.auth.AuthState.SIGNED_OUT;
      this.mc.gui.setScreen(needLogin ? new wtf.moonlight.auth.ui.LoginScreen(null, true) : new MainMenu());
   }

   @Override
   protected void actionPerformed(LegacyButton button) {
      if (!button.visible) {
         return;
      }

      switch (button.id) {
         case 1 -> {
            AssetDownloads.retryFailed();
            JoinView.begin("Downloading resources", subtitle(AssetDownloads.items()));
                  this.errorShown = false;
         }
         case 0, 2 -> this.toMainMenu();
         default -> {
         }
      }
   }

   @Override
   protected void keyTyped(char typedChar, int keyCode) {
  // Esc 不关掉（会回到这里）；回车 = 跳过 / 继续
      if (keyCode == Keyboard.KEY_RETURN) {
         this.toMainMenu();
      }
   }

   @Override
   public boolean doesGuiPauseGame() {
      return false;
   }

  /** 左上角副标题：只写总大小。轨道上端会伸到这一行的右边，长了会压字。 */
   private static String subtitle(List<AssetDownloads.Item> items) {
      if (items == null || items.isEmpty()) {
         return "";
      }

      long total = 0L;
      for (AssetDownloads.Item item : items) {
         total += item.totalBytes();
      }

      return mb(total) + " MB";
   }

   private static String mb(long bytes) {
      return String.format(Locale.ROOT, "%.1f", bytes / 1048576.0);
   }

   private static String speed(long bps) {
      if (bps <= 0L) {
         return "";
      }

      return bps >= 1048576L ? String.format(Locale.ROOT, "  ·  %.1f MB/s", bps / 1048576.0) : "  ·  " + bps / 1024L + " KB/s";
   }
}
