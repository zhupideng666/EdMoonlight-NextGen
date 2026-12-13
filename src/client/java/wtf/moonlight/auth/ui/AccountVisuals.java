package wtf.moonlight.auth.ui;

import wtf.moonlight.util.render.MoonDraw;
import com.mojang.blaze3d.textures.FilterMode;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.moonlight.accessory.PixelImage;
import wtf.moonlight.accessory.StripTexture;
import wtf.moonlight.auth.AccountProfile;
import wtf.moonlight.gui.font.FontRenderer;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.main.MenuStyle;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw2D;

/**
 * Shared pieces of the account preview (main menu account chip, its hover card, the account screen): the website
 * profile picture in a circle, and the subscription ring around it.
 *
 * <p>Profile pictures come from the {@code avatar} URL the account API returns (a Google picture for Google sign-in,
 * empty otherwise). They are downloaded once per URL on a background thread (https only, at most 2 MB, 8 s), decoded
 * off-thread and uploaded on the first draw. Until then, and when there is no picture or it fails, the circle shows the
 * account's initial on an accent disc.
 */
public final class AccountVisuals {
   private static final Logger LOGGER = LoggerFactory.getLogger("EdMoonlight/Auth");
   private static final int MAX_BYTES = 2 * 1024 * 1024;
   private static final Map<String, Avatar> AVATARS = new ConcurrentHashMap<>();
   private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
      Thread t = new Thread(r, "EdMoonlight Avatar");
      t.setDaemon(true);
      return t;
   });
   private static HttpClient http;

   private AccountVisuals() {
   }

  /** One downloaded picture: {@code image} is set by the loader, {@code texture} created on the render thread. */
   private static final class Avatar {
      volatile PixelImage image;
      volatile boolean failed;
      StripTexture texture;
      long readyAt;
   }

  // ---------------------------------------------------------------- avatar

  /**
  * Round profile picture centred on (cx, cy). {@code name} gives the fallback initial. The picture fades in over
  * 250 ms once it has loaded, on top of the initial, so a slow download never pops.
  */
   public static void avatar(String url, String name, float cx, float cy, float r, float alpha) {
  // fallback disc: the night-sky ink, no tint (the menu has no fill anywhere else), the initial on top
      Draw2D.circle(cx, cy, r, argb(new Color(16, 20, 38), 0.85F * alpha));
      String initial = initial(name);
      float size = r * 1.05F;
      FontRenderer font = Fonts.interSemiBold.get(size);
      if (alpha >= 0.02F && !initial.isEmpty()) {
         font.drawString(initial, cx - font.getStringWidth(initial) / 2.0F, cy + MoonDraw.textOffset(size), argb(Color.WHITE, 0.92F * alpha));
      }

      Avatar a = url == null || url.isEmpty() ? null : request(url);
      if (a == null || a.failed || a.image == null) {
         return;
      }
      if (a.texture == null) {
         a.texture = StripTexture.still(a.image);
         a.readyAt = System.nanoTime();
      }
      Identifier id = a.texture.bind();
      if (id == null) {
         return;
      }
      float fade = Math.min(1.0F, (System.nanoTime() - a.readyAt) / 250_000_000.0F);
  // centred square crop of the picture
      float w = a.image.width;
      float h = a.image.height;
      float u0 = 0.0F;
      float v0 = 0.0F;
      float u1 = 1.0F;
      float v1 = 1.0F;
      if (w > h) {
         float cut = (1.0F - h / w) / 2.0F;
         u0 = cut;
         u1 = 1.0F - cut;
      } else if (h > w) {
         float cut = (1.0F - w / h) / 2.0F;
         v0 = cut;
         v1 = 1.0F - cut;
      }
      Draw2D.textureRound(RenderUtil.texture(id, FilterMode.LINEAR), cx - r, cy - r, r * 2.0F, r * 2.0F, u0, v0, u1, v1, r, argb(Color.WHITE, alpha * fade));
   }

   private static Avatar request(String url) {
      Avatar existing = AVATARS.get(url);
      if (existing != null) {
         return existing;
      }
      Avatar a = new Avatar();
      if (AVATARS.putIfAbsent(url, a) != null) {
         return AVATARS.get(url);
      }
      URI uri;
      try {
         uri = URI.create(url);
      } catch (IllegalArgumentException e) {
         a.failed = true;
         return a;
      }
      if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null) {
         a.failed = true;
         return a;
      }
      IO.execute(() -> {
         try {
            a.image = PixelImage.decode(download(uri));
         } catch (Exception e) {
            a.failed = true;
            LOGGER.info("[Auth] Avatar download failed: {}", e.toString());
         }
      });
      return a;
   }

   private static byte[] download(URI uri) throws IOException, InterruptedException {
      if (http == null) {
         http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).followRedirects(HttpClient.Redirect.NORMAL).build();
      }
      HttpRequest req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(8)).header("Accept", "image/png,image/jpeg,image/webp").GET().build();
      HttpResponse<InputStream> r = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
      try (InputStream in = r.body()) {
         if (r.statusCode() != 200) {
            throw new IOException("HTTP " + r.statusCode());
         }
         ByteArrayOutputStream out = new ByteArrayOutputStream();
         byte[] buf = new byte[16384];
         int n;
         while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
            if (out.size() > MAX_BYTES) {
               throw new IOException("avatar too large");
            }
         }
         return out.toByteArray();
      }
   }

   private static String initial(String name) {
      if (name == null || name.isBlank()) {
         return "?";
      }
      String s = name.strip();
      int cp = s.codePointAt(0);
      return new String(Character.toChars(cp)).toUpperCase(Locale.ROOT);
   }

  // ---------------------------------------------------------------- subscription ring

  /**
  * Subscription ring around an avatar of radius {@code r}: a faint full track and, clockwise from 12 o'clock, the
  * share of the paid period still left in the status colour (green, amber in the last 3 days, red once expired, grey
  * without a subscription). {@code grow} animates the arc in (0..1).
  */
   public static void ring(AccountProfile.Subscription sub, float cx, float cy, float r, float thickness, float alpha, float grow) {
      Instant now = Instant.now();
      float outer = r + thickness + 1.5F;
      Draw2D.arc(cx, cy, outer, thickness, 0.0F, 360.0F, argb(Color.WHITE, 0.08F * alpha));
      if (sub == null) {
         return;
      }
      float f = sub.remainingFraction(now) * Math.max(0.0F, Math.min(1.0F, grow));
      if (f <= 0.002F) {
         return;
      }
      Draw2D.arc(cx, cy, outer, thickness, 0.0F, 360.0F * f, argb(ringColor(sub, now), 0.9F * alpha));
   }

  /**
  * The ring's colour: the theme accent like every other element (the account screen's subscription line uses it
  * too), turning amber in the last three days and red once expired so the warning still reads. Plain grey when there
  * is no subscription.
  */
   public static Color ringColor(AccountProfile.Subscription sub, Instant now) {
      if (sub == null) {
         return new Color(150, 150, 160);
      }
      if (sub.expired()) {
         return new Color(235, 100, 100);
      }
      if (sub.active()) {
         long d = sub.daysLeft(now);
         return d >= 0L && d <= 3L ? new Color(240, 190, 80) : MenuStyle.accent();
      }
      return new Color(150, 150, 160);
   }

  // ---------------------------------------------------------------- helpers

   public static int argb(Color c, float alpha) {
      int a = (int)(c.getAlpha() * Math.max(0.0F, Math.min(1.0F, alpha)));
      return a << 24 | (c.getRGB() & 0xFFFFFF);
   }

}
