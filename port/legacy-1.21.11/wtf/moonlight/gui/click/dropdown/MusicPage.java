// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import wtf.moonlight.util.render.legacy.Gui;
import wtf.moonlight.util.render.legacy.GlStateManager;
// EdMoonlight-PORT: 1.8 import net.minecraft.util.ChatAllowedCharacters
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.music.core.MusicCore;
import wtf.moonlight.music.core.api.ApiException;
import wtf.moonlight.music.core.api.model.Playlist;
import wtf.moonlight.music.core.api.model.Quality;
import wtf.moonlight.music.core.api.model.Song;
import wtf.moonlight.music.core.api.model.StreamUrl;
import wtf.moonlight.music.core.auth.LoginManager;
import wtf.moonlight.music.core.auth.QrImage;
import wtf.moonlight.music.core.cache.ImageCache;
import wtf.moonlight.music.core.player.PlaybackState;
import wtf.moonlight.music.core.player.PlayerController;
import wtf.moonlight.gui.click.dropdown.modules.ModulesPage;
import wtf.moonlight.gui.click.dropdown.modules.Unfold;
import wtf.moonlight.gui.click.dropdown.modules.Widgets;
import wtf.moonlight.music.render.TextureBridge;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;

/**
 * ClickGUI 的 Music 页，与 Modules 页同一套三栏几何（{@link ModulesPage#columns}）、同一套开场 / 切页动画（按列错开升起），
 * 列表切换用同一个 {@link Unfold}（从被点的那一行展开）：
 * 左栏 = 账号 + 曲库导航（对应分类栏），中栏 = 歌曲 / 歌单列表（对应模块列表），右栏 = 正在播放卡片（对应设置栏）。
 * 网络请求都是异步的：页面只记 loading/error 状态，回调里替换列表，不阻塞渲染。
 */
final class MusicPage {
   // 与 NavColumn / ModuleList 相同的度量
   private static final float BRAND_H = 40.0F;
   private static final float NAV_H = 22.0F;
   private static final float NAV_GAP = 2.0F;
   private static final float HEADER_H = 30.0F;
   private static final float ROW_H = 20.0F;
   private static final float ROW_GAP = 2.0F;
   private static final float INSET = 6.0F;
   private static final float PAD = 11.0F;
   private static final float SEARCH_H = DropdownStyle.SEARCH_H;
   private static final float COVER = 14.0F;
   private static final float QR_SIDE = 76.0F;
   private static final Color GREEN = new Color(52, 199, 89);
   private static final Color RED = new Color(255, 69, 58);

   private enum Section {
      SEARCH("搜索"),
      DAILY("每日推荐"),
      LIKED("我喜欢的音乐"),
      TOPLIST("排行榜"),
      MY_PLAYLISTS("我的歌单"),
      PLAYLIST("");

      final String title;

      Section(String title) {
         this.title = title;
      }

      boolean needsLogin() {
         return this == DAILY || this == LIKED || this == MY_PLAYLISTS;
      }
   }

   private static final Section[] NAV = {Section.SEARCH, Section.DAILY, Section.LIKED, Section.TOPLIST, Section.MY_PLAYLISTS};

   // ---- 布局（每帧 layout 时更新）：{x, y, w, h}
   private final float[] navRect = new float[4];
   private final float[] listRect = new float[4];
   private final float[] paneRect = new float[4];
   /** 列表切换：从被点的导航项 / 歌单行展开（与模块列表同款）。 */
   private final Unfold unfold = new Unfold();
   /** 切歌：右栏从封面（或被点的上一首 / 下一首按钮）展开，与中栏切换分类同款。 */
   private final Unfold paneUnfold = new Unfold();
   private long paneSerial = -1L;
   private float paneAnchor = Float.NaN;
   private long paneAnchorAt;
   private boolean paneBlockOpen;
   /** 播放 / 暂停图标的切换进度：0 = 播放图标，1 = 暂停图标。 */
   private float playMorph = -1.0F;
   private float navHighlightY = Float.NaN;
   private float listTop;
   private float listViewH;

   // ---- 状态
   private Section section = Section.SEARCH;
   private Section backTo;
   private String playlistTitle = "";
   private List<Song> songs = Collections.emptyList();
   private List<Playlist> playlists = Collections.emptyList();
   private boolean loading;
   private String error;
   /** 每次发请求 +1，回调对不上就丢弃（切页后旧请求晚到）。 */
   private int request;
   private String query = "";
   private boolean typing;
   private float scroll;
   private float scrollTarget;
   private boolean showQr;
   private QrImage uploadedQr;
   private int qrTexture = -1;
   private boolean draggingProgress;
   private boolean draggingVolume;
   private float dragProgress;
   private LoginManager.State lastLogin;

   // ---- 命中区（每帧绘制时记录）
   private final List<float[]> navRects = new ArrayList<>();
   private final List<float[]> rowRects = new ArrayList<>();
   private float[] accountRect;
   private float[] logoutRect;
   private float[] searchRect;
   private float[] backRect;
   private float[] playAllRect;
   private float[] prevRect;
   private float[] playRect;
   private float[] nextRect;
   private float[] modeRect;
   private float[] qualityRect;
   private float[] progressRect;
   private float[] volumeRect;

   void layout(float screenW, float top, float bottom) {
      ModulesPage.columns(screenW, top, bottom, this.navRect, this.listRect, this.paneRect);
   }

   boolean contains(int mx, int my) {
      return inside(this.navRect, mx, my) || inside(this.listRect, mx, my) || inside(this.paneRect, mx, my);
   }

   boolean isTyping() {
      return this.typing;
   }

   void blur() {
      this.typing = false;
      this.draggingProgress = false;
      this.draggingVolume = false;
   }

   /** Esc：先退出输入 / 收起二维码 / 从歌单返回，返回是否消费。 */
   boolean escape() {
      if (this.typing) {
         this.typing = false;
         return true;
      }

      if (this.showQr) {
         this.closeQr();
         return true;
      }

      if (this.section == Section.PLAYLIST && this.backTo != null) {
         this.open(this.backTo);
         return true;
      }

      return false;
   }

   // ================================================================ 绘制

   void draw(DropdownGUI gui, int mx, int my, boolean interactive, long now) {
      MusicCore core = MusicCore.get();
      this.navRects.clear();
      this.rowRects.clear();
      if (core != null) {
         this.watchLogin(core);
      }

      this.scroll = Widgets.approach(this.scroll, this.scrollTarget, 18.0F, 0.05F);
      float[][] rects = {this.navRect, this.listRect, this.paneRect};
      for (int i = 0; i < 3; i++) {
         float[] r = rects[i];
         float[] motion = gui.columnMotion(i, now);
         float[] tab = gui.musicTabMotion(r[0] + r[2] / 2.0F, now);
         float a = motion[0] * tab[0];
         if (a <= 0.01F) {
            continue;
         }

         DropdownStyle.setAlpha(a);
         gui.setDrawOffsetY(motion[1] + tab[1]);
         GlStateManager.pushMatrix();
         GlStateManager.translate(0.0F, gui.getDrawOffsetY(), 0.0F);
         DropdownStyle.round(r[0], r[1], r[2], r[3], DropdownStyle.RADIUS + 2.0F, DropdownStyle.panel());
         boolean hover = interactive && inside(r, mx, my);
         if (hover) {
            DropdownStyle.setHoverClip(r[0], r[1], r[2], r[3]);
         }

         if (core == null) {
            if (i == 1) {
               this.drawMessage(r, r[1] + HEADER_H, "音乐模块未初始化（查看日志 MoonlightMusic）", false);
            }
         } else {
            switch (i) {
               case 0 -> this.drawNav(core, r, mx, my, hover);
               case 1 -> this.drawList(core, gui, r, mx, my, hover);
               default -> this.drawPane(core, gui, r, mx, my, hover);
            }
         }

         DropdownStyle.clearHoverClip();
         GlStateManager.popMatrix();
      }

      gui.setDrawOffsetY(0.0F);
   }

   /** 登录状态变化：登录成功收起二维码并刷新需要登录的页面；退出登录时清掉这些页面的内容。 */
   private void watchLogin(MusicCore core) {
      LoginManager.State state = core.login().state();
      if (state == this.lastLogin) {
         return;
      }

      LoginManager.State before = this.lastLogin;
      this.lastLogin = state;
      if (state == LoginManager.State.LOGGED_IN) {
         this.showQr = false;
         if (before != null && this.section.needsLogin()) {
            this.open(this.section);
         }
      } else if (state == LoginManager.State.LOGGED_OUT && this.section.needsLogin()) {
         this.songs = Collections.emptyList();
         this.playlists = Collections.emptyList();
      }
   }

   // ---------------------------------------------------------------- 左栏：账号 + 导航

   private void drawNav(MusicCore core, float[] r, int mx, int my, boolean hover) {
      float itemsTop = this.drawAccount(core, r, mx, my, hover);
      float x = r[0] + INSET;
      float w = r[2] - INSET * 2.0F;
      int index = -1;
      for (int i = 0; i < NAV.length; i++) {
         if (this.section == NAV[i] || this.section == Section.PLAYLIST && this.backTo == NAV[i]) {
            index = i;
         }
      }

      // 选中块：主题色浅底 + 左侧短亮条，在项之间滑动（与分类栏同款）
      if (index >= 0) {
         float targetY = itemsTop + index * (NAV_H + NAV_GAP);
         this.navHighlightY = Float.isNaN(this.navHighlightY) ? targetY : Widgets.approach(this.navHighlightY, targetY, 18.0F, 0.05F);
         DropdownStyle.round(x, this.navHighlightY, w, NAV_H, 5.0F, Widgets.accent(34));
         DropdownStyle.round(x + 1.5F, this.navHighlightY + NAV_H * 0.28F, 2.0F, NAV_H * 0.44F, 1.0F, DropdownStyle.accent());
      }

      DropdownFont font = DropdownStyle.module();
      boolean loggedIn = core.login().isLoggedIn();
      for (int i = 0; i < NAV.length; i++) {
         Section s = NAV[i];
         float y = itemsTop + i * (NAV_H + NAV_GAP);
         boolean over = hover && DropdownStyle.hovered(x, y, w, NAV_H, mx, my);
         if (over && i != index) {
            DropdownStyle.round(x, y, w, NAV_H, 5.0F, DropdownStyle.white(10));
         }

         Color c = i == index ? DropdownStyle.TEXT : s.needsLogin() && !loggedIn ? DropdownStyle.TEXT_FAINT
            : DropdownStyle.lerp(DropdownStyle.TEXT_DIM, DropdownStyle.TEXT, over ? 0.6F : 0.0F);
         font.drawString(DropdownStyle.trim(font, s.title, w - 14.0F), x + 10.0F, DropdownStyle.textY(font, y + NAV_H / 2.0F), c.getRGB());
         this.navRects.add(new float[]{s.ordinal(), x, y, w, NAV_H});
      }
   }

   /**
    * 顶部账号区（占分类栏的品牌区位置）：已登录 = 头像 + 昵称 + 会员；未登录 = 「扫码登录」；扫码中 = 二维码。
    * 返回导航项的起始 y。
    */
   private float drawAccount(MusicCore core, float[] r, int mx, int my, boolean hover) {
      LoginManager login = core.login();
      DropdownFont header = DropdownStyle.header();
      DropdownFont small = DropdownStyle.small();
      this.accountRect = null;
      this.logoutRect = null;
      float cx = r[0] + 11.0F;
      float cy = r[1] + BRAND_H / 2.0F;
      if (this.showQr && !login.isLoggedIn()) {
         return this.drawQr(login, r);
      }

      if (login.isLoggedIn()) {
         float av = 18.0F;
         drawCover(core, login.account().avatarUrl(), cx, cy - av / 2.0F, av, av / 2.0F);
         float tx = cx + av + 7.0F;
         float tw = r[0] + r[2] - 10.0F - tx;
         header.drawString(DropdownStyle.trim(header, login.account().nickname(), tw), tx, DropdownStyle.textY(header, cy - 5.0F), DropdownStyle.TEXT.getRGB());
         String tag = login.account().vipType() > 0 ? "黑胶会员" : "普通账号";
         small.drawString(tag, tx, DropdownStyle.textY(small, cy + 6.5F), DropdownStyle.TEXT_FAINT.getRGB());
         // 右下角「退出」：悬停才显示，不抢视线
         float right = r[0] + r[2] - 9.0F;
         float cw = DropdownStyle.chipWidth("退出");
         float[] rect = {right - cw, cy + 6.5F - DropdownStyle.CHIP_H / 2.0F, cw, DropdownStyle.CHIP_H};
         boolean overCard = hover && DropdownStyle.hovered(r[0], r[1], r[2], BRAND_H, mx, my);
         if (overCard) {
            DropdownStyle.drawChip(right, cy + 6.5F, "退出", false, true, inside(rect, mx, my));
            this.logoutRect = rect;
         }

         return r[1] + BRAND_H;
      }

      header.drawString("未登录", cx, DropdownStyle.textY(header, cy - 5.0F), DropdownStyle.TEXT.getRGB());
      String hint = login.error() != null ? login.error() : login.state() == LoginManager.State.EXPIRED ? "登录已过期" : "可播放免费歌曲";
      Color hintColor = login.error() != null ? new Color(255, 120, 110) : DropdownStyle.TEXT_FAINT;
      small.drawString(DropdownStyle.trim(small, hint, r[2] - 22.0F - DropdownStyle.chipWidth("登录") - 4.0F), cx, DropdownStyle.textY(small, cy + 6.5F), hintColor.getRGB());
      float right = r[0] + r[2] - 9.0F;
      float cw = DropdownStyle.chipWidth("登录");
      float[] rect = {right - cw, cy - 5.0F - DropdownStyle.CHIP_H / 2.0F, cw, DropdownStyle.CHIP_H};
      boolean over = hover && inside(rect, mx, my);
      // 主题色胶囊：和 Config 页的 Load 按钮同一种主操作样式
      Color accent = DropdownStyle.accent();
      DropdownStyle.round(rect[0], rect[1], cw, DropdownStyle.CHIP_H, DropdownStyle.CHIP_H / 2.0F, over ? DropdownStyle.lerp(accent, Color.WHITE, 0.12F) : accent);
      small.drawString("登录", rect[0] + (cw - small.getStringWidth("登录")) / 2.0F, DropdownStyle.textY(small, cy - 5.0F), DropdownStyle.onAccent().getRGB());
      this.accountRect = rect;
      return r[1] + BRAND_H;
   }

   /** 二维码占据账号区并把导航往下推；返回导航项的起始 y。 */
   private float drawQr(LoginManager login, float[] r) {
      DropdownFont small = DropdownStyle.small();
      float side = Math.min(QR_SIDE, r[2] - 22.0F);
      float qx = r[0] + (r[2] - side) / 2.0F;
      float qy = r[1] + 11.0F;
      DropdownStyle.round(qx, qy, side, side, 5.0F, Color.WHITE);
      QrImage qr = login.qr();
      if (qr != null && qr != this.uploadedQr) {
         this.qrTexture = TextureBridge.INSTANCE.put("music:qr", new ImageCache.Pixels(qr.size(), qr.size(), qr.argb()), false);
         this.uploadedQr = qr;
      }

      if (qr != null && this.qrTexture >= 0 && DropdownStyle.alpha() > 0.05F) {
         float inner = side - 6.0F;
         GlStateManager.enableTexture2D();
         GlStateManager.enableBlend();
         GlStateManager.color(1.0F, 1.0F, 1.0F, DropdownStyle.alpha());
         GlStateManager.bindTexture(this.qrTexture);
         Gui.drawModalRectWithCustomSizedTexture(qx + 3.0F, qy + 3.0F, 0.0F, 0.0F, inner, inner, inner, inner);
         GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
      } else {
         String wait = login.state() == LoginManager.State.LOGGED_OUT ? "点击重试" : "获取中…";
         small.drawString(wait, qx + (side - small.getStringWidth(wait)) / 2.0F, DropdownStyle.textY(small, qy + side / 2.0F), new Color(0, 0, 0, 150).getRGB());
      }

      String status = switch (login.state()) {
         case QR_WAITING -> "网易云 App 扫码";
         case QR_SCANNED -> "请在手机上确认";
         default -> login.error() != null ? login.error() : "点击二维码重试";
      };
      float ty = qy + side + 9.0F;
      Color c = login.state() == LoginManager.State.QR_SCANNED ? GREEN : login.error() != null ? new Color(255, 120, 110) : DropdownStyle.TEXT_DIM;
      String shown = DropdownStyle.trim(small, status, r[2] - 16.0F);
      small.drawString(shown, r[0] + (r[2] - small.getStringWidth(shown)) / 2.0F, DropdownStyle.textY(small, ty), c.getRGB());
      // 二维码区域整块可点：失败后点击重新获取
      this.accountRect = new float[]{qx, qy, side, side};
      return ty + 11.0F;
   }

   // ---------------------------------------------------------------- 中栏：列表

   private void drawList(MusicCore core, DropdownGUI gui, float[] r, int mx, int my, boolean hoverColumn) {
      DropdownFont header = DropdownStyle.header();
      DropdownFont small = DropdownStyle.small();
      float x = r[0] + INSET;
      float w = r[2] - INSET * 2.0F;
      float cy = r[1] + HEADER_H / 2.0F + 1.0F;
      this.backRect = null;
      this.playAllRect = null;
      this.searchRect = null;
      float top;
      if (this.section == Section.SEARCH) {
         // 搜索框占标题行
         float sy = r[1] + (HEADER_H - SEARCH_H) / 2.0F + 1.0F;
         this.drawSearchBox(x + 2.0F, sy, w - 4.0F, mx, my, hoverColumn);
         top = r[1] + HEADER_H;
      } else {
         float tx = r[0] + PAD;
         if (this.section == Section.PLAYLIST) {
            float bx = r[0] + 9.0F;
            boolean over = hoverColumn && DropdownStyle.hovered(bx - 3.0F, cy - 7.0F, 14.0F, 14.0F, mx, my);
            // 返回箭头：› 绕中心转 180° 成 ‹
            GlStateManager.pushMatrix();
            GlStateManager.translate(bx + 3.0F, cy, 0.0F);
            GlStateManager.rotate(180.0F, 0.0F, 0.0F, 1.0F);
            GlStateManager.translate(-(bx + 3.0F), -cy, 0.0F);
            DropdownStyle.drawChevron(bx + 3.0F, cy, 7.0F, 0.0F, over ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM);
            GlStateManager.popMatrix();
            this.backRect = new float[]{bx - 3.0F, cy - 7.0F, 14.0F, 14.0F};
            tx = bx + 12.0F;
         }

         String title = this.section == Section.PLAYLIST ? this.playlistTitle : this.section.title;
         float right = r[0] + r[2] - PAD;
         String info = null;
         if (!this.loading && this.error == null) {
            int n = this.showingPlaylists() ? this.playlists.size() : this.songs.size();
            info = n == 0 ? null : n + (this.showingPlaylists() ? " 个" : " 首");
         }

         // 「播放全部」：标题行右侧小胶囊（歌曲列表才有）
         if (!this.showingPlaylists() && !this.songs.isEmpty() && !this.loading) {
            String label = "播放全部";
            float cw = DropdownStyle.chipWidth(label);
            float[] rect = {right - cw, cy - DropdownStyle.CHIP_H / 2.0F, cw, DropdownStyle.CHIP_H};
            DropdownStyle.drawChip(right, cy, label, false, false, hoverColumn && inside(rect, mx, my));
            this.playAllRect = rect;
            right -= cw + 6.0F;
         }

         float infoW = info == null ? 0.0F : small.getStringWidth(info) + 6.0F;
         header.drawString(DropdownStyle.trim(header, title, right - tx - infoW), tx, DropdownStyle.textY(header, cy), DropdownStyle.TEXT.getRGB());
         if (info != null) {
            small.drawString(info, right - small.getStringWidth(info), DropdownStyle.textY(small, cy), DropdownStyle.TEXT_FAINT.getRGB());
         }

         top = r[1] + HEADER_H;
      }

      this.listTop = top;
      this.listViewH = r[3] - HEADER_H - 4.0F;
      String message = this.message(core);
      if (message != null) {
         this.drawMessage(r, top, message, this.error != null);
         return;
      }

      int count = this.showingPlaylists() ? this.playlists.size() : this.songs.size();
      float contentH = count * (ROW_H + ROW_GAP) + 4.0F;
      float maxScroll = Math.max(0.0F, contentH - this.listViewH);
      this.scrollTarget = Math.max(0.0F, Math.min(maxScroll, this.scrollTarget));
      this.scroll = Math.max(0.0F, Math.min(maxScroll, this.scroll));
      boolean hover = hoverColumn && !this.unfold.settling();
      if (hover) {
         DropdownStyle.setHoverClip(r[0], top, r[2], this.listViewH);
      } else {
         DropdownStyle.clearHoverClip();
      }

      gui.scissor(r[0], r[1], r[2], r[3]);
      this.unfold.drawGlow(r[0], r[2], r[1], r[3]);
      RenderUtil.stopGlScissor();
      gui.scissor(r[0], top, r[2], this.listViewH);
      float baseAlpha = DropdownStyle.alpha();
      try {
         PlaybackState playing = core.player().snapshot();
         int first = Math.max(0, (int)(this.scroll / (ROW_H + ROW_GAP)) - 1);
         for (int i = first; i < count; i++) {
            float y0 = top + i * (ROW_H + ROW_GAP) - this.scroll;
            if (y0 > top + this.listViewH + 80.0F) {
               break;
            }

            float[] mo = this.unfold.motion(y0 + ROW_H / 2.0F);
            float y = y0 + mo[0];
            if (mo[1] <= 0.01F || y + ROW_H < top || y > top + this.listViewH) {
               continue;
            }

            DropdownStyle.setAlpha(baseAlpha * mo[1]);
            if (this.showingPlaylists()) {
               this.drawPlaylistRow(core, this.playlists.get(i), x, y, w, mx, my, hover);
            } else {
               this.drawSongRow(core, this.songs.get(i), i, playing, x, y, w, mx, my, hover);
            }

            this.rowRects.add(new float[]{i, x, y, w, ROW_H});
         }
      } finally {
         DropdownStyle.setAlpha(baseAlpha);
         RenderUtil.stopGlScissor();
      }

      if (maxScroll > 0.5F) {
         float trackTop = top + 3.0F;
         float trackH = this.listViewH - 6.0F;
         float thumbH = Math.max(16.0F, trackH * (this.listViewH / contentH));
         float thumbY = trackTop + (trackH - thumbH) * Math.max(0.0F, Math.min(1.0F, this.scroll / maxScroll));
         DropdownStyle.round(r[0] + r[2] - 3.5F, thumbY, 1.5F, thumbH, 0.75F, DropdownStyle.white(45));
      }
   }

   private void drawMessage(float[] r, float top, String message, boolean error) {
      DropdownFont label = DropdownStyle.label();
      Color c = error ? new Color(255, 120, 110) : DropdownStyle.TEXT_FAINT;
      float lineY = top + Math.min(50.0F, (r[1] + r[3] - top) / 2.0F);
      for (String line : wrap(label, message, r[2] - 24.0F)) {
         label.drawString(line, r[0] + (r[2] - label.getStringWidth(line)) / 2.0F, DropdownStyle.textY(label, lineY), c.getRGB());
         lineY += 13.0F;
      }
   }

   private boolean showingPlaylists() {
      return this.section == Section.TOPLIST || this.section == Section.MY_PLAYLISTS;
   }

   /** 列表为空时显示的提示（加载中 / 错误 / 需要登录 / 无结果）；有内容时返回 null。 */
   private String message(MusicCore core) {
      if (this.section.needsLogin() && !core.login().isLoggedIn()) {
         return "登录后才能查看" + this.section.title + "，点左上角「扫码登录」";
      }

      if (this.loading) {
         return "加载中…";
      }

      if (this.error != null) {
         return this.error;
      }

      boolean empty = this.showingPlaylists() ? this.playlists.isEmpty() : this.songs.isEmpty();
      if (!empty) {
         return null;
      }

      if (this.section == Section.SEARCH) {
         return this.query.trim().isEmpty() ? "输入歌名、歌手或专辑，回车搜索" : "没有找到结果";
      }

      return "这里还没有内容";
   }

   private void drawSearchBox(float x, float y, float w, int mx, int my, boolean interactive) {
      boolean hover = interactive && DropdownStyle.hovered(x, y, w, SEARCH_H, mx, my);
      DropdownStyle.round(x, y, w, SEARCH_H, SEARCH_H / 2.0F, DropdownStyle.white(this.typing ? 30 : hover ? 22 : 14));
      boolean active = this.typing || !this.query.isEmpty();
      DropdownStyle.drawMagnifier(x + 11.0F, y + SEARCH_H / 2.0F, 7.0F, active ? DropdownStyle.TEXT : DropdownStyle.TEXT_FAINT);
      DropdownFont label = DropdownStyle.label();
      float textX = x + 21.0F;
      float textY = DropdownStyle.textY(label, y + SEARCH_H / 2.0F);
      if (this.query.isEmpty() && !this.typing) {
         label.drawString("搜索歌曲", textX, textY, DropdownStyle.TEXT_FAINT.getRGB());
      } else {
         String shown = this.query;
         while (!shown.isEmpty() && label.getStringWidth(shown) > w - 32.0F) {
            shown = shown.substring(1);
         }

         label.drawString(shown, textX, textY, DropdownStyle.TEXT.getRGB());
         float caretX = textX + (shown.isEmpty() ? 0.0F : label.getStringWidth(shown));
         if (this.typing) {
            wtf.moonlight.ingameime.TextInputs.report(this, caretX, y + 4.0F);
            if (System.currentTimeMillis() / 530L % 2L == 0L) {
               DropdownStyle.rect(caretX + 0.5F, y + 4.0F, 0.75F, SEARCH_H - 8.0F, DropdownStyle.TEXT.getRGB());
               GlStateManager.resetColor();
            }
         }
      }

      this.searchRect = new float[]{x, y, w, SEARCH_H};
   }

   private void drawSongRow(MusicCore core, Song song, int index, PlaybackState playing, float x, float y, float w, int mx, int my, boolean hover) {
      boolean over = hover && DropdownStyle.hovered(x, y, w, ROW_H, mx, my);
      boolean current = playing.hasTrack() && playing.song().id() == song.id();
      if (current) {
         DropdownStyle.drawSelection(x, y, w, ROW_H, 1.0F);
      } else if (over) {
         DropdownStyle.round(x, y, w, ROW_H, 5.0F, DropdownStyle.white(9));
      }

      DropdownFont small = DropdownStyle.small();
      DropdownFont font = DropdownStyle.module();
      float cy = y + ROW_H / 2.0F;
      float coverX = x + 7.0F;
      drawCover(core, song.album().picUrl(), coverX, cy - COVER / 2.0F, COVER, 3.0F);
      float tx = coverX + COVER + 6.0F;
      float right = x + w - 7.0F;
      String duration = clock(song.durationMs());
      small.drawString(duration, right - small.getStringWidth(duration), DropdownStyle.textY(small, cy), DropdownStyle.TEXT_FAINT.getRGB());
      right -= small.getStringWidth("00:00") + 5.0F;
      String tag = feeTag(song.fee());
      if (!tag.isEmpty()) {
         right -= DropdownStyle.drawChip(right, cy, tag, false, false, false) + 5.0F;
      }

      Color dim = DropdownStyle.lerp(DropdownStyle.TEXT_DIM, DropdownStyle.TEXT, over ? 0.5F : 0.0F);
      Color text = current ? DropdownStyle.TEXT : dim;
      float avail = right - tx - 2.0F;
      String name = DropdownStyle.trim(font, song.name(), avail);
      font.drawString(name, tx, DropdownStyle.textY(font, cy), text.getRGB());
      float nameW = font.getStringWidth(name);
      if (nameW + 16.0F < avail) {
         String artist = DropdownStyle.trim(small, song.artistText(), avail - nameW - 6.0F);
         small.drawString(artist, tx + nameW + 6.0F, DropdownStyle.textY(small, cy), DropdownStyle.TEXT_FAINT.getRGB());
      }
   }

   private void drawPlaylistRow(MusicCore core, Playlist p, float x, float y, float w, int mx, int my, boolean hover) {
      boolean over = hover && DropdownStyle.hovered(x, y, w, ROW_H, mx, my);
      if (over) {
         DropdownStyle.round(x, y, w, ROW_H, 5.0F, DropdownStyle.white(9));
      }

      float cy = y + ROW_H / 2.0F;
      drawCover(core, p.coverUrl(), x + 7.0F, cy - COVER / 2.0F, COVER, 3.0F);
      DropdownFont font = DropdownStyle.module();
      DropdownFont small = DropdownStyle.small();
      float right = x + w - 7.0F;
      DropdownStyle.drawChevron(right - 2.0F, cy, 6.0F, 0.0F, over ? DropdownStyle.TEXT_DIM : DropdownStyle.TEXT_FAINT);
      right -= 9.0F;
      String count = String.valueOf(p.trackCount());
      small.drawString(count, right - small.getStringWidth(count), DropdownStyle.textY(small, cy), DropdownStyle.TEXT_FAINT.getRGB());
      right -= small.getStringWidth(count) + 5.0F;
      float tx = x + 7.0F + COVER + 6.0F;
      Color text = DropdownStyle.lerp(DropdownStyle.TEXT_DIM, DropdownStyle.TEXT, over ? 0.5F : 0.0F);
      font.drawString(DropdownStyle.trim(font, p.name(), right - tx - 2.0F), tx, DropdownStyle.textY(font, cy), text.getRGB());
   }

   // ---------------------------------------------------------------- 右栏：正在播放

   private void drawPane(MusicCore core, DropdownGUI gui, float[] r, int mx, int my, boolean hover) {
      PlaybackState s = core.player().snapshot();
      DropdownFont header = DropdownStyle.header();
      DropdownFont module = DropdownStyle.module();
      DropdownFont small = DropdownStyle.small();
      float cy = r[1] + HEADER_H / 2.0F + 1.0F;
      header.drawString("正在播放", r[0] + PAD, DropdownStyle.textY(header, cy), DropdownStyle.TEXT.getRGB());
      if (s.hasTrack() && s.queueSize() > 0) {
         String info = (s.queueIndex() + 1) + " / " + s.queueSize();
         small.drawString(info, r[0] + r[2] - PAD - small.getStringWidth(info), DropdownStyle.textY(small, cy), DropdownStyle.TEXT_FAINT.getRGB());
      }

      float innerX = r[0] + PAD;
      float innerW = r[2] - PAD * 2.0F;
      // 控制区固定贴底，封面占据剩下的高度（正方形，不超过栏宽）
      float controlsH = 104.0F;
      float coverTop = r[1] + HEADER_H;
      float coverSide = Math.max(0.0F, Math.min(innerW, r[1] + r[3] - PAD - controlsH - coverTop));
      float coverX = r[0] + (r[2] - coverSide) / 2.0F;
      // 换歌：从被点的按钮（或封面中心）展开；第一次画只记下当前歌，不播动画
      if (s.trackSerial() != this.paneSerial) {
         if (this.paneSerial >= 0L) {
            boolean clicked = !Float.isNaN(this.paneAnchor) && System.currentTimeMillis() - this.paneAnchorAt < 3000L;
            this.paneUnfold.start(clicked ? this.paneAnchor : coverTop + coverSide / 2.0F);
         }

         this.paneSerial = s.trackSerial();
         this.paneAnchor = Float.NaN;
      }

      hover = hover && !this.paneUnfold.settling();
      gui.scissor(r[0], r[1], r[2], r[3]);
      this.paneUnfold.drawGlow(r[0], r[2], r[1], r[3]);
      RenderUtil.stopGlScissor();
      float baseAlpha = DropdownStyle.alpha();
      float baseOffset = gui.getDrawOffsetY();
      this.paneBlock(gui, coverTop + coverSide / 2.0F, baseAlpha, baseOffset);
      if (coverSide >= 24.0F) {
         drawCover(core, s.hasTrack() ? s.song().album().picUrl() : "", coverX, coverTop, coverSide, 8.0F);
         if (!s.hasTrack()) {
            MediaIcon.draw(MediaIcon.Kind.PLAY, coverX + coverSide / 2.0F, coverTop + coverSide / 2.0F, Math.min(18.0F, coverSide * 0.18F), DropdownStyle.white(40));
         }
      }

      float y = coverTop + coverSide + 12.0F;
      this.paneBlock(gui, y + 6.0F, baseAlpha, baseOffset);
      if (s.hasTrack()) {
         module.drawString(DropdownStyle.trim(module, s.song().name(), innerW), innerX, DropdownStyle.textY(module, y), DropdownStyle.TEXT.getRGB());
         String sub = s.error() != null ? s.error() : s.status() == PlaybackState.Status.LOADING ? "加载中…" : s.song().artistText();
         Color subColor = s.error() != null ? new Color(255, 120, 110) : DropdownStyle.TEXT_DIM;
         small.drawString(DropdownStyle.trim(small, sub, innerW), innerX, DropdownStyle.textY(small, y + 12.0F), subColor.getRGB());
      } else {
         module.drawString("没有在播放", innerX, DropdownStyle.textY(module, y), DropdownStyle.TEXT_DIM.getRGB());
         small.drawString("在中间选一首歌", innerX, DropdownStyle.textY(small, y + 12.0F), DropdownStyle.TEXT_FAINT.getRGB());
      }

      // 进度
      float progY = y + 28.0F;
      this.paneBlock(gui, progY + 4.0F, baseAlpha, baseOffset);
      this.progressRect = new float[]{innerX, progY - 5.0F, innerW, 10.0F};
      boolean progHover = hover && s.hasTrack() && inside(this.progressRect, mx, my);
      if (this.draggingProgress) {
         this.dragProgress = Math.max(0.0F, Math.min(1.0F, (mx - innerX) / innerW));
      }

      float p = this.draggingProgress ? this.dragProgress : s.progress();
      float th = progHover || this.draggingProgress ? 3.0F : 2.0F;
      DropdownStyle.round(innerX, progY - th / 2.0F, innerW, th, th / 2.0F, DropdownStyle.white(36));
      if (p * innerW >= th) {
         DropdownStyle.round(innerX, progY - th / 2.0F, p * innerW, th, th / 2.0F, DropdownStyle.accent());
      }

      if (progHover || this.draggingProgress) {
         DropdownStyle.round(innerX + p * innerW - 3.5F, progY - 3.5F, 7.0F, 7.0F, 3.5F, Color.WHITE);
      }

      long posMs = this.draggingProgress ? (long)(this.dragProgress * s.durationMs()) : s.positionMs();
      String pos = clock(posMs);
      String remain = "-" + clock(Math.max(0L, s.durationMs() - posMs));
      small.drawString(pos, innerX, DropdownStyle.textY(small, progY + 9.0F), DropdownStyle.TEXT_FAINT.getRGB());
      small.drawString(remain, innerX + innerW - small.getStringWidth(remain), DropdownStyle.textY(small, progY + 9.0F), DropdownStyle.TEXT_FAINT.getRGB());

      // 控制：上一首 / 播放 / 下一首
      float ctrlY = progY + 27.0F;
      this.paneBlock(gui, ctrlY, baseAlpha, baseOffset);
      float centerX = r[0] + r[2] / 2.0F;
      float big = 20.0F;
      float side = 16.0F;
      this.playRect = new float[]{centerX - big / 2.0F, ctrlY - big / 2.0F, big, big};
      this.prevRect = new float[]{centerX - big / 2.0F - 12.0F - side, ctrlY - side / 2.0F, side, side};
      this.nextRect = new float[]{centerX + big / 2.0F + 12.0F, ctrlY - side / 2.0F, side, side};
      boolean prevHover = hover && inside(this.prevRect, mx, my);
      boolean playHover = hover && inside(this.playRect, mx, my);
      boolean nextHover = hover && inside(this.nextRect, mx, my);
      Color accent = DropdownStyle.accent();
      DropdownStyle.round(this.playRect[0], this.playRect[1], big, big, big / 2.0F, playHover ? DropdownStyle.lerp(accent, Color.WHITE, 0.15F) : accent);
      boolean playing = s.status() == PlaybackState.Status.PLAYING;
      this.drawPlayIcon(playing, centerX, ctrlY);
      if (prevHover) {
         DropdownStyle.round(this.prevRect[0], this.prevRect[1], side, side, side / 2.0F, DropdownStyle.white(16));
      }

      if (nextHover) {
         DropdownStyle.round(this.nextRect[0], this.nextRect[1], side, side, side / 2.0F, DropdownStyle.white(16));
      }

      MediaIcon.draw(MediaIcon.Kind.PREV, this.prevRect[0] + side / 2.0F, ctrlY, 6.5F, prevHover ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM);
      MediaIcon.draw(MediaIcon.Kind.NEXT, this.nextRect[0] + side / 2.0F, ctrlY, 6.5F, nextHover ? DropdownStyle.TEXT : DropdownStyle.TEXT_DIM);

      // 底行：模式 / 音质胶囊 + 音量
      float rowY = ctrlY + 24.0F;
      this.paneBlock(gui, rowY, baseAlpha, baseOffset);
      float left = innerX;
      String mode = modeName(core.player().mode());
      float mw = DropdownStyle.chipWidth(mode);
      this.modeRect = new float[]{left, rowY - DropdownStyle.CHIP_H / 2.0F, mw, DropdownStyle.CHIP_H};
      DropdownStyle.drawChip(left + mw, rowY, mode, false, false, hover && inside(this.modeRect, mx, my));
      left += mw + 4.0F;
      String quality = qualityLabel(s, core.player().wantedQuality());
      float qw = DropdownStyle.chipWidth(quality);
      this.qualityRect = new float[]{left, rowY - DropdownStyle.CHIP_H / 2.0F, qw, DropdownStyle.CHIP_H};
      DropdownStyle.drawChip(left + qw, rowY, quality, false, false, hover && inside(this.qualityRect, mx, my));
      left += qw + 8.0F;
      float volX = left;
      float volW = innerX + innerW - volX;
      this.volumeRect = null;
      if (volW >= 24.0F) {
         this.volumeRect = new float[]{volX, rowY - 5.0F, volW, 10.0F};
         boolean volHover = hover && inside(this.volumeRect, mx, my);
         if (this.draggingVolume) {
            core.player().setVolume(Math.max(0.0F, Math.min(1.0F, (mx - volX) / volW)));
         }

         float v = core.player().volume();
         float vh = volHover || this.draggingVolume ? 3.0F : 2.0F;
         DropdownStyle.round(volX, rowY - vh / 2.0F, volW, vh, vh / 2.0F, DropdownStyle.white(36));
         if (v * volW >= vh) {
            DropdownStyle.round(volX, rowY - vh / 2.0F, v * volW, vh, vh / 2.0F, DropdownStyle.TEXT_DIM);
         }

         if (volHover || this.draggingVolume) {
            String vt = String.valueOf(Math.round(v * 100.0F));
            small.drawString(vt, volX + volW - small.getStringWidth(vt), DropdownStyle.textY(small, rowY - 8.0F), DropdownStyle.TEXT_DIM.getRGB());
         }
      }

      GlStateManager.popMatrix();
      this.paneBlockOpen = false;
      DropdownStyle.setAlpha(baseAlpha);
      gui.setDrawOffsetY(baseOffset);
   }

   /**
    * 右栏的一块（封面 / 歌名 / 进度 / 控制 / 底行）开始绘制：结束上一块的位移，按切歌展开动画设好这一块的位移与透明度。
    * 最后一块由 drawPane 结尾弹出。
    */
   private void paneBlock(DropdownGUI gui, float centerY, float baseAlpha, float baseOffset) {
      if (this.paneBlockOpen) {
         GlStateManager.popMatrix();
      }

      float[] mo = this.paneUnfold.motion(centerY);
      DropdownStyle.setAlpha(baseAlpha * mo[1]);
      gui.setDrawOffsetY(baseOffset + mo[0]);
      GlStateManager.pushMatrix();
      GlStateManager.translate(0.0F, mo[0], 0.0F);
      this.paneBlockOpen = true;
   }

   /** 播放 ↔ 暂停：旧图标缩小、转开并淡出，新图标从小放大、转回原位淡入。 */
   private void drawPlayIcon(boolean playing, float cx, float cy) {
      float target = playing ? 1.0F : 0.0F;
      this.playMorph = this.playMorph < 0.0F ? target : Widgets.approach(this.playMorph, target, 16.0F, 0.002F);
      float m = this.playMorph;
      float base = DropdownStyle.alpha();
      Color on = DropdownStyle.onAccent();
      drawMorphIcon(MediaIcon.Kind.PLAY, cx, cy, 1.0F - m, -1.0F, on, base);
      drawMorphIcon(MediaIcon.Kind.PAUSE, cx, cy, m, 1.0F, on, base);
      DropdownStyle.setAlpha(base);
   }

   /** v：这个图标的可见度 0..1；dir：转开的方向。 */
   private static void drawMorphIcon(MediaIcon.Kind kind, float cx, float cy, float v, float dir, Color color, float base) {
      if (v <= 0.01F) {
         return;
      }

      float e = Widgets.smooth(v);
      DropdownStyle.setAlpha(base * e);
      GlStateManager.pushMatrix();
      GlStateManager.translate(cx, cy, 0.0F);
      GlStateManager.rotate(dir * 90.0F * (1.0F - e), 0.0F, 0.0F, 1.0F);
      GlStateManager.translate(-cx, -cy, 0.0F);
      MediaIcon.draw(kind, cx, cy, 7.5F, color, 0.55F + 0.45F * e);
      GlStateManager.popMatrix();
   }

   /** 音质胶囊：正在播放时显示实际音质（被降级会看到差异），外链加标记；没在播放显示首选音质。 */
   private static String qualityLabel(PlaybackState s, Quality wanted) {
      if (s.hasTrack() && s.quality() != null) {
         String q = qualityName(s.quality());
         return s.source() == StreamUrl.Source.OUTER ? q + " · 外链" : q;
      }

      return "首选 " + qualityName(wanted);
   }

   // ================================================================ 交互

   void mouseClicked(int mx, int my, int button) {
      MusicCore core = MusicCore.get();
      if (core == null) {
         return;
      }

      boolean wasTyping = this.typing;
      this.typing = false;
      if (button != 0) {
         return;
      }

      PlayerController player = core.player();
      if (inside(this.searchRect, mx, my)) {
         this.typing = true;
         return;
      }

      if (inside(this.logoutRect, mx, my)) {
         core.login().logout();
         return;
      }

      if (inside(this.accountRect, mx, my)) {
         this.showQr = true;
         LoginManager.State st = core.login().state();
         if (st != LoginManager.State.QR_WAITING && st != LoginManager.State.QR_SCANNED) {
            core.login().startQrLogin();
         }

         return;
      }

      for (float[] r : this.navRects) {
         if (inside(new float[]{r[1], r[2], r[3], r[4]}, mx, my)) {
            Section s = Section.values()[(int)r[0]];
            this.unfold.start(r[2] + r[4] / 2.0F);
            this.open(s);
            if (s == Section.SEARCH) {
               this.typing = true;
            }

            return;
         }
      }

      if (inside(this.backRect, mx, my) && this.backTo != null) {
         this.unfold.start(this.listTop);
         this.open(this.backTo);
         return;
      }

      if (inside(this.playAllRect, mx, my)) {
         player.playQueue(this.songs, 0);
         return;
      }

      if (inside(this.playRect, mx, my)) {
         if (player.snapshot().hasTrack()) {
            player.toggle();
         } else if (!this.songs.isEmpty()) {
            player.playQueue(this.songs, 0);
         }

         return;
      }

      if (inside(this.prevRect, mx, my)) {
         this.paneAnchor = this.prevRect[1] + this.prevRect[3] / 2.0F;
         this.paneAnchorAt = System.currentTimeMillis();
         player.prev();
         return;
      }

      if (inside(this.nextRect, mx, my)) {
         this.paneAnchor = this.nextRect[1] + this.nextRect[3] / 2.0F;
         this.paneAnchorAt = System.currentTimeMillis();
         player.next();
         return;
      }

      if (inside(this.modeRect, mx, my)) {
         PlayerController.Mode[] modes = PlayerController.Mode.values();
         PlayerController.Mode next = modes[(player.mode().ordinal() + 1) % modes.length];
         player.setMode(next);
         core.config().mode = next;
         core.config().save();
         return;
      }

      if (inside(this.qualityRect, mx, my)) {
         Quality[] qs = Quality.values();
         Quality next = qs[(player.wantedQuality().ordinal() + 1) % qs.length];
         player.setQuality(next);
         core.config().defaultQuality = next;
         core.config().save();
         return;
      }

      if (inside(this.progressRect, mx, my) && player.snapshot().hasTrack()) {
         this.draggingProgress = true;
         this.dragProgress = Math.max(0.0F, Math.min(1.0F, (mx - this.progressRect[0]) / this.progressRect[2]));
         return;
      }

      if (inside(this.volumeRect, mx, my)) {
         this.draggingVolume = true;
         player.setVolume(Math.max(0.0F, Math.min(1.0F, (mx - this.volumeRect[0]) / this.volumeRect[2])));
         return;
      }

      for (float[] r : this.rowRects) {
         if (inside(new float[]{r[1], r[2], r[3], r[4]}, mx, my) && my >= this.listTop && my <= this.listTop + this.listViewH) {
            int i = (int)r[0];
            if (this.showingPlaylists()) {
               if (i < this.playlists.size()) {
                  this.unfold.start(r[2] + r[4] / 2.0F);
                  this.openPlaylist(this.playlists.get(i));
               }
            } else if (i < this.songs.size()) {
               player.playQueue(this.songs, i);
            }

            return;
         }
      }

      if (wasTyping && this.section == Section.SEARCH) {
         this.typing = false;
      }
   }

   void mouseReleased() {
      MusicCore core = MusicCore.get();
      if (this.draggingProgress && core != null) {
         PlaybackState s = core.player().snapshot();
         core.player().seek((long)(this.dragProgress * s.durationMs()));
      }

      if (this.draggingVolume && core != null) {
         core.config().volume = core.player().volume();
         core.config().save();
      }

      this.draggingProgress = false;
      this.draggingVolume = false;
   }

   /** 只有中栏滚动。 */
   void scroll(int mx, int my, int direction) {
      if (inside(this.listRect, mx, my)) {
         this.scrollTarget -= direction * (ROW_H + ROW_GAP) * 3.0F;
      }
   }

   /** 返回是否消费了按键。 */
   boolean keyTyped(char c, int keyCode) {
      MusicCore core = MusicCore.get();
      if (this.typing) {
         if (keyCode == Keyboard.KEY_BACK) {
            if (!this.query.isEmpty()) {
               this.query = Minecraft.getInstance().hasControlDown() ? "" : this.query.substring(0, this.query.length() - 1);
            }
         } else if (keyCode == Keyboard.KEY_RETURN) {
            this.typing = false;
            this.search();
         } else if (net.minecraft.util.StringUtil.isAllowedChatCharacter(c) && this.query.length() < 48) {
            this.query = this.query + c;
         }

         return true;
      }

      if (core == null) {
         return false;
      }

      if (this.section == Section.SEARCH && net.minecraft.util.StringUtil.isAllowedChatCharacter(c) && c != ' ') {
         // 搜索页直接打字就开始输入
         this.typing = true;
         this.query = this.query + c;
         return true;
      }

      return false;
   }

   // ================================================================ 数据

   private void open(Section s) {
      this.section = s;
      if (s != Section.PLAYLIST) {
         this.backTo = null;
      }

      this.scroll = 0.0F;
      this.scrollTarget = 0.0F;
      this.error = null;
      MusicCore core = MusicCore.get();
      if (core == null) {
         return;
      }

      switch (s) {
         case SEARCH -> {
            this.songs = Collections.emptyList();
            this.loading = false;
            this.request++;
            if (!this.query.trim().isEmpty()) {
               this.search();
            }
         }
         case DAILY -> this.loadSongs(core.login().isLoggedIn() ? core.api().dailySongs() : null);
         case LIKED -> this.loadLiked(core);
         case TOPLIST -> this.loadPlaylists(core.api().topLists());
         case MY_PLAYLISTS -> this.loadPlaylists(core.login().isLoggedIn() ? core.api().userPlaylists(core.login().account().uid()) : null);
         default -> {
         }
      }
   }

   private void search() {
      MusicCore core = MusicCore.get();
      String keyword = this.query.trim();
      if (core == null || keyword.isEmpty()) {
         return;
      }

      this.section = Section.SEARCH;
      int req = this.begin();
      core.api().search(keyword, 0, 50).whenComplete((result, ex) -> onMain(() -> {
         if (req != this.request) {
            return;
         }

         this.loading = false;
         if (ex != null) {
            String detail = core.api().lastSearchError();
            this.error = "搜索失败：" + (detail != null ? detail : ApiException.unwrap(ex).getMessage());
         } else {
            this.songs = result.songs();
            this.unfold.start(this.listTop);
         }
      }));
   }

   /** 「我喜欢的音乐」就是用户歌单里的第一个（由本人创建、名字以"喜欢的音乐"结尾）。 */
   private void loadLiked(MusicCore core) {
      if (!core.login().isLoggedIn()) {
         this.songs = Collections.emptyList();
         return;
      }

      long uid = core.login().account().uid();
      this.loadSongs(core.api().userPlaylists(uid).thenCompose(lists -> {
         for (Playlist p : lists) {
            if (p.creatorId() == uid) {
               return core.api().playlistDetail(p.id()).thenApply(Playlist::tracks);
            }
         }

         return CompletableFuture.completedFuture(List.<Song>of());
      }));
   }

   private void openPlaylist(Playlist p) {
      MusicCore core = MusicCore.get();
      if (core == null) {
         return;
      }

      if (this.section != Section.PLAYLIST) {
         this.backTo = this.section;
      }

      this.section = Section.PLAYLIST;
      this.playlistTitle = p.name();
      this.scroll = 0.0F;
      this.scrollTarget = 0.0F;
      this.loadSongs(core.api().playlistDetail(p.id()).thenApply(Playlist::tracks));
   }

   private int begin() {
      this.loading = true;
      this.error = null;
      this.songs = Collections.emptyList();
      this.playlists = Collections.emptyList();
      return ++this.request;
   }

   private void loadSongs(CompletableFuture<List<Song>> future) {
      int req = this.begin();
      if (future == null) {
         this.loading = false;
         return;
      }

      future.whenComplete((list, ex) -> onMain(() -> {
         if (req != this.request) {
            return;
         }

         this.loading = false;
         if (ex != null) {
            this.error = "加载失败：" + ApiException.unwrap(ex).getMessage();
         } else {
            this.songs = list;
            this.unfold.start(this.listTop);
         }
      }));
   }

   private void loadPlaylists(CompletableFuture<List<Playlist>> future) {
      int req = this.begin();
      if (future == null) {
         this.loading = false;
         return;
      }

      future.whenComplete((list, ex) -> onMain(() -> {
         if (req != this.request) {
            return;
         }

         this.loading = false;
         if (ex != null) {
            this.error = "加载失败：" + ApiException.unwrap(ex).getMessage();
         } else {
            this.playlists = list;
            this.unfold.start(this.listTop);
         }
      }));
   }

   /** 从外部（.music login）打开时直接显示二维码。 */
   void startLogin() {
      MusicCore core = MusicCore.get();
      if (core == null || core.login().isLoggedIn()) {
         return;
      }

      this.showQr = true;
      LoginManager.State st = core.login().state();
      if (st != LoginManager.State.QR_WAITING && st != LoginManager.State.QR_SCANNED) {
         core.login().startQrLogin();
      }
   }

   private void closeQr() {
      this.showQr = false;
      MusicCore core = MusicCore.get();
      if (core != null && !core.login().isLoggedIn()) {
         core.login().cancel();
      }
   }

   // ================================================================ 小工具

   private boolean chipHover(float rightX, float cy, String text, int mx, int my) {
      float cw = DropdownStyle.chipWidth(text);
      return DropdownStyle.hovered(rightX - cw, cy - DropdownStyle.CHIP_H / 2.0F, cw, DropdownStyle.CHIP_H, mx, my);
   }

   private static void drawCover(MusicCore core, String url, float x, float y, float size, float radius) {
      int px = size > 24.0F ? 128 : 64;
      int texture = url == null || url.isEmpty() ? -1 : TextureBridge.INSTANCE.get("cover:" + url + "#" + px, () -> core.images().get(url, px), true);
      if (texture < 0 || DropdownStyle.alpha() <= 0.02F) {
         DropdownStyle.round(x, y, size, size, radius, DropdownStyle.white(18));
         return;
      }

      GlStateManager.enableTexture2D();
      GlStateManager.bindTexture(texture);
      RoundedUtil.drawRoundTextured(x, y, size, size, radius, DropdownStyle.alpha());
   }

   private static List<String> wrap(DropdownFont font, String text, float maxW) {
      List<String> lines = new ArrayList<>();
      StringBuilder line = new StringBuilder();
      for (int i = 0; i < text.length(); i++) {
         char ch = text.charAt(i);
         if (line.length() > 0 && font.getStringWidth(line.toString() + ch) > maxW) {
            lines.add(line.toString());
            line.setLength(0);
            if (lines.size() == 3) {
               break;
            }
         }

         line.append(ch);
      }

      if (line.length() > 0 && lines.size() < 3) {
         lines.add(line.toString());
      }

      return lines;
   }

   private static boolean inside(float[] r, int mx, int my) {
      return r != null && mx >= r[0] && mx <= r[0] + r[2] && my >= r[1] && my <= r[1] + r[3];
   }

   private static String clock(long ms) {
      long s = Math.max(0L, ms) / 1000L;
      return s / 60L + ":" + String.format("%02d", s % 60L);
   }

   private static String feeTag(int fee) {
      return switch (fee) {
         case 1 -> "VIP";
         case 4 -> "付费";
         default -> "";
      };
   }

   private static String modeName(PlayerController.Mode mode) {
      return switch (mode) {
         case SEQUENTIAL -> "顺序";
         case REPEAT_ONE -> "单曲循环";
         case SHUFFLE -> "随机";
      };
   }

   private static String qualityName(Quality q) {
      return switch (q) {
         case STANDARD -> "标准";
         case HIGHER -> "较高";
         case EXHIGH -> "极高";
         case LOSSLESS -> "无损";
      };
   }

   private static void onMain(Runnable task) {
      Minecraft.getInstance().execute(task);
   }
}
