package wtf.moonlight.auth.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.Point;
import java.awt.RadialGradientPaint;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.event.ActionEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.font.FontRenderContext;
import java.awt.font.TextAttribute;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.JTextComponent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import wtf.moonlight.auth.AuthResult;
import wtf.moonlight.auth.AuthService;
import wtf.moonlight.auth.AuthState;
import wtf.moonlight.auth.BrowserLogin;
import static wtf.moonlight.util.render.ColorUtil.interpolateColorC;
import static wtf.moonlight.util.render.ColorUtil.applyOpacity;

/**
 * 启动前的独立登录窗口（Swing）：在 Fabric preLaunch 里、游戏窗口创建之前弹出，登录或确认跳过之后才继续启动。
 *
 * <p>外观与官网登录页（login.edmoonlight.online）和网页授权页一致：左边是被太阳照亮、缓慢自转的月亮和标语，
 * 右边是暖黑底的表单，Inter 字体、奶白主按钮、圆角输入框；网页授权时是同一张"游戏 ↔ 账号"配对图和授权码格子。
 * 入场时月相从新月转到盈凸月，元素依次上浮淡入；登录成功后配对图变绿、月亮转向满月，窗口淡出后游戏继续启动。
 *
 * <p>不使用 Minecraft 类（此时游戏还没加载）。macOS（AWT 与 GLFW 抢主线程）、安卓启动器、无显示环境不弹窗，
 * 退回游戏内的 {@link LoginScreen}。{@code -Dedmoonlight.auth.window=off} 关闭，Linux 上需 {@code =on} 开启。
 */
public final class LoginWindow {
   private static final Logger LOGGER = LoggerFactory.getLogger("EdMoonlight/Auth");

  // 窗口尺寸（不含阴影边距）；左栏是月亮，右栏是表单
   private static final int W = 920;
   private static final int H = 660;
   private static final int LEFT = 440;
   private static final int SHADOW = 20;
   private static final float RADIUS = 14.0F;
  /** 右栏内容列（同官网 .form-wrap） */
   private static final float CX = LEFT + 60.0F;
   private static final float CW = 340.0F;
  /** 右侧浮起的玻璃卡片（表单都在卡片里） */
   private static final float CARD_X = LEFT + 20.0F;
  /** 卡片离窗口上/右/下边缘的距离 */
   private static final float GAP = 40.0F;
  /** 右栏内容整体下移，在卡片里垂直居中 */
   private static final float VY = 30.0F;

  // 官网 login.css 的配色
   private static final Color BG = new Color(0x0b0a09);
   private static final Color PANEL = new Color(0x0e0d0c);
   private static final Color FG = new Color(0xf2eee6);
   private static final Color TEXT = new Color(0xcfc9bd);
   private static final Color MUTE = new Color(0x9a9386);
   private static final Color RULE = new Color(242, 238, 230, 31);
   private static final Color FIELD = new Color(0x151311);
   private static final Color FIELD_FOCUS = new Color(0x181613);
   private static final Color DISC = new Color(0x161411);
   private static final Color ERR = new Color(0xf0a494);
   private static final Color OK = new Color(0xb9d79a);

   private static final String FORGOT_URL = "https://login.edmoonlight.online/?mode=forgot";
   private static final String SIGNUP_URL = "https://register.edmoonlight.online/?mode=signup";

   private enum View { FORM, BROWSER, CONFIRM_SKIP, SUCCESS }

   private LoginWindow() {
   }

  /**
  * 能不能弹独立窗口：默认只在 Windows（Linux 上 AWT 与 GLFW 共用 X11，需 {@code -Dedmoonlight.auth.window=on}）；
  * 不在 macOS、安卓启动器、无显示环境里。
  */
   public static boolean supported() {
      String opt = System.getProperty("edmoonlight.auth.window", "");
      if ("off".equalsIgnoreCase(opt)) {
         return false;
      }
      String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
      if (os.contains("mac")) {
         return false;
      }
      for (String env : new String[]{"FCL_NATIVEDIR", "POJAV_NATIVEDIR", "POJAV_RENDERER", "BOAT_NATIVEDIR", "ANDROID_ROOT"}) {
         if (System.getenv(env) != null) {
            return false;
         }
      }
      if (!os.contains("win") && !"on".equalsIgnoreCase(opt)) {
         return false;
      }
      try {
         return !GraphicsEnvironment.isHeadless();
      } catch (Throwable t) {
         return false;
      }
   }

  /**
  * 显示窗口并阻塞到用户登录成功或确认跳过。点 × 结束本次启动。
  *
  * @return false 表示窗口没能打开（调用方退回游戏内登录界面）
  */
   public static boolean showAndWait(AuthService auth, String version) {
      CountDownLatch done = new CountDownLatch(1);
      try {
         Type.load();
         Thread bake = new Thread(MoonMap::bake, "EdMoonlight-MoonBake");
         bake.setDaemon(true);
         bake.start();
         SwingUtilities.invokeAndWait(() -> new LoginPanel(auth, version, done));
      } catch (Throwable t) {
         LOGGER.warn("[Auth] Pre-launch login window unavailable: {}", t.toString());
         return false;
      }
      try {
         done.await();
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
      }
      return true;
   }

  // ================================================================ math

   private static float clamp(float v) {
      return v < 0.0F ? 0.0F : Math.min(v, 1.0F);
   }

  /** 近似官网的 cubic-bezier(.2,.8,.2,1)。 */
   private static float outQuart(float t) {
      t = clamp(t);
      float u = 1.0F - t;
      return 1.0F - u * u * u * u;
   }

   private static float outCubic(float t) {
      t = clamp(t);
      float u = 1.0F - t;
      return 1.0F - u * u * u;
   }

   private static float outBack(float t) {
      t = clamp(t);
      float c1 = 1.70158F;
      float u = t - 1.0F;
      return 1.0F + (c1 + 1.0F) * u * u * u + c1 * u * u;
   }

   private static float inOut(float t) {
      t = clamp(t);
      return t < 0.5F ? 4.0F * t * t * t : 1.0F - (float) Math.pow(-2.0F * t + 2.0F, 3) / 2.0F;
   }

   private static float approach(float cur, float target, float dt, float speed) {
      return cur + (target - cur) * (1.0F - (float) Math.exp(-dt * speed));
   }

  // ================================================================ type

  /** Inter 排西文，中文换成客户端自带的 MiSans（同客户端菜单的字体搭配）。 */
   private static final class Type {
      static final FontRenderContext FRC = new FontRenderContext(null, true, true);
      static final Font[] INTER = new Font[3];
      static Font cjk;
      static Font mono;
      static final Map<String, Font> CACHE = new HashMap<>();

      static void load() {
         String[] names = {"inter_regular", "inter_medium", "inter_semibold"};
         for (int i = 0; i < 3; i++) {
            Font f = create("/assets/moonlight/font/inter/" + names[i] + ".ttf");
            INTER[i] = f != null ? f : new Font(Font.SANS_SERIF, i == 2 ? Font.BOLD : Font.PLAIN, 12);
         }
         Font c = create("/assets/moonlight/font/classic/font.ttf");
         cjk = c != null ? c : new Font("Microsoft YaHei UI", Font.PLAIN, 12);
         Font m = new Font("Consolas", Font.BOLD, 12);
         mono = "Consolas".equalsIgnoreCase(m.getFamily()) ? m : new Font(Font.MONOSPACED, Font.BOLD, 12);
      }

      private static Font create(String path) {
         try (InputStream in = LoginWindow.class.getResourceAsStream(path)) {
            return in == null ? null : Font.createFont(Font.TRUETYPE_FONT, in);
         } catch (Exception e) {
            LOGGER.debug("[Auth] Font {} unavailable: {}", path, e.toString());
            return null;
         }
      }

      static Font font(boolean han, int weight, float size, float tracking) {
         String key = han + "/" + weight + "/" + size + "/" + tracking;
         return CACHE.computeIfAbsent(key, k -> {
            Map<TextAttribute, Object> attrs = new HashMap<>();
            attrs.put(TextAttribute.SIZE, size);
            if (tracking != 0.0F && !han) {
               attrs.put(TextAttribute.TRACKING, tracking);
            }
            Font f = (han ? cjk : INTER[weight]).deriveFont(attrs);
            return han && weight >= 2 ? f.deriveFont(Font.BOLD) : f;
         });
      }

      static boolean han(char c) {
         return c >= 0x2E80 || c >= 0x2018 && c <= 0x201F || c == 0x2026 || !INTER[0].canDisplay(c);
      }

      static float width(String s, int weight, float size, float tracking) {
         float w = 0.0F;
         int i = 0;
         while (i < s.length()) {
            boolean h = han(s.charAt(i));
            int j = i + 1;
            while (j < s.length() && han(s.charAt(j)) == h) {
               j++;
            }
            w += (float) font(h, weight, size, tracking).getStringBounds(s, i, j, FRC).getWidth();
            i = j;
         }
         return w;
      }

      static float draw(Graphics2D g, String s, float x, float baseline, int weight, float size, float tracking, Color c) {
         if (s == null || s.isEmpty()) {
            return 0.0F;
         }
         g.setColor(c);
         float x0 = x;
         int i = 0;
         while (i < s.length()) {
            boolean h = han(s.charAt(i));
            int j = i + 1;
            while (j < s.length() && han(s.charAt(j)) == h) {
               j++;
            }
            Font f = font(h, weight, size, tracking);
            g.setFont(f);
            String run = s.substring(i, j);
            g.drawString(run, x, baseline);
            x += (float) f.getStringBounds(run, FRC).getWidth();
            i = j;
         }
         return x - x0;
      }

      static float draw(Graphics2D g, String s, float x, float baseline, int weight, float size, Color c) {
         return draw(g, s, x, baseline, weight, size, 0.0F, c);
      }

      static void center(Graphics2D g, String s, float cx, float baseline, int weight, float size, Color c) {
         draw(g, s, cx - width(s, weight, size, 0.0F) / 2.0F, baseline, weight, size, 0.0F, c);
      }

      static String trim(String s, int weight, float size, float max) {
         if (width(s, weight, size, 0.0F) <= max) {
            return s;
         }
         while (s.length() > 1 && width(s + "…", weight, size, 0.0F) > max) {
            s = s.substring(0, s.length() - 1);
         }
         return s + "…";
      }
   }

  // ================================================================ moon

  /**
  * 官网 moon.js 的月面高度图（陨石坑 + 月海 + fbm），启动时在后台烘焙一次成经纬度贴图；
  * 每帧只做查表和光照，所以窗口里的月亮和官网同一张脸、同一种光。
  */
   private static final class MoonMap {
      static final int MW = 640;
      static final int MH = 320;
      static volatile boolean ready;
      static float[] albR;
      static float[] albG;
      static float[] albB;
      static float[] gradX;
      static float[] gradY;

      static void bake() {
         try {
            long t0 = System.nanoTime();
            float[] h = new float[MW * MH];
            float[] m = new float[MW * MH];
            float[] tone = new float[MW * MH];
            IntStream.range(0, MH).parallel().forEach(y -> {
               double lat = ((y + 0.5) / MH - 0.5) * Math.PI;
               for (int x = 0; x < MW; x++) {
                  double lon = ((x + 0.5) / MW - 0.5) * 2.0 * Math.PI;
                  double px = Math.cos(lat) * Math.sin(lon);
                  double py = Math.sin(lat);
                  double pz = Math.cos(lat) * Math.cos(lon);
                  double maria = smooth(0.44, 0.56, fbm(px * 1.3 + 3.1, py * 1.3 + 1.7, pz * 1.3 + 0.4));
                  double hh = craters(px, py, pz, maria) * 0.7 + fbm(px * 9, py * 9, pz * 9) * 0.3 + fbm(px * 30, py * 30, pz * 30) * 0.06;
                  int i = y * MW + x;
                  h[i] = (float) hh;
                  m[i] = (float) maria;
                  tone[i] = (float) fbm(px * 22, py * 22, pz * 22);
               }
            });
            float[] r = new float[MW * MH];
            float[] g = new float[MW * MH];
            float[] b = new float[MW * MH];
            float[] gx = new float[MW * MH];
            float[] gy = new float[MW * MH];
            for (int y = 0; y < MH; y++) {
               for (int x = 0; x < MW; x++) {
                  int i = y * MW + x;
                  gx[i] = h[y * MW + (x + 1) % MW] - h[y * MW + (x + MW - 1) % MW];
                  gy[i] = h[Math.min(MH - 1, y + 1) * MW + x] - h[Math.max(0, y - 1) * MW + x];
                  float k = m[i] * 0.85F;
                  float shade = 0.8F + 0.32F * tone[i];
                  r[i] = (0.82F + (0.36F - 0.82F) * k) * shade;
                  g[i] = (0.80F + (0.35F - 0.80F) * k) * shade;
                  b[i] = (0.76F + (0.34F - 0.76F) * k) * shade;
               }
            }
            albR = r;
            albG = g;
            albB = b;
            gradX = gx;
            gradY = gy;
            ready = true;
            LOGGER.debug("[Auth] Moon baked in {} ms", (System.nanoTime() - t0) / 1_000_000L);
         } catch (Throwable t) {
            LOGGER.warn("[Auth] Moon bake failed: {}", t.toString());
         }
      }

      private static double smooth(double a, double b, double x) {
         double t = Math.max(0.0, Math.min(1.0, (x - a) / (b - a)));
         return t * t * (3.0 - 2.0 * t);
      }

      private static double fract(double v) {
         return v - Math.floor(v);
      }

      private static double h0(double x, double y, double z) {
         return fract(Math.sin(x * 127.1 + y * 311.7 + z * 74.7) * 43758.5453);
      }

      private static double h1(double x, double y, double z) {
         return fract(Math.sin(x * 269.5 + y * 183.3 + z * 246.1) * 43758.5453);
      }

      private static double h2(double x, double y, double z) {
         return fract(Math.sin(x * 113.5 + y * 271.9 + z * 124.6) * 43758.5453);
      }

      private static double hsum(double x, double y, double z) {
         return h0(x, y, z) + h1(x, y, z) + h2(x, y, z);
      }

      private static double lerp(double a, double b, double t) {
         return a + (b - a) * t;
      }

      private static double vnoise(double x, double y, double z) {
         double ix = Math.floor(x);
         double iy = Math.floor(y);
         double iz = Math.floor(z);
         double fx = x - ix;
         double fy = y - iy;
         double fz = z - iz;
         fx = fx * fx * (3 - 2 * fx);
         fy = fy * fy * (3 - 2 * fy);
         fz = fz * fz * (3 - 2 * fz);
         double a = lerp(lerp(hsum(ix, iy, iz), hsum(ix + 1, iy, iz), fx), lerp(hsum(ix, iy + 1, iz), hsum(ix + 1, iy + 1, iz), fx), fy);
         double b = lerp(lerp(hsum(ix, iy, iz + 1), hsum(ix + 1, iy, iz + 1), fx), lerp(hsum(ix, iy + 1, iz + 1), hsum(ix + 1, iy + 1, iz + 1), fx), fy);
         return lerp(a, b, fz) / 3.0;
      }

      private static double fbm(double x, double y, double z) {
         double a = 0.5;
         double s = 0.0;
         for (int i = 0; i < 5; i++) {
            s += a * vnoise(x, y, z);
            x *= 2.03;
            y *= 2.03;
            z *= 2.03;
            a *= 0.5;
         }
         return s;
      }

      private static double craters(double px, double py, double pz, double m) {
         double h = 0.0;
         for (int k = 0; k < 4; k++) {
            double sc = 2.4 * Math.pow(2.15, k);
            double qx = px * sc + k * 7.31;
            double qy = py * sc + k * 7.31;
            double qz = pz * sc + k * 7.31;
            double ix = Math.floor(qx);
            double iy = Math.floor(qy);
            double iz = Math.floor(qz);
            double fx = qx - ix;
            double fy = qy - iy;
            double fz = qz - iz;
            double keep = (0.3 - 0.045 * k) * (1.0 - 0.7 * m * Math.min(k, 1));
            double layer = 0.0;
            for (int x = -1; x <= 1; x++) {
               for (int y = -1; y <= 1; y++) {
                  for (int z = -1; z <= 1; z++) {
                     double cx = ix + x;
                     double cy = iy + y;
                     double cz = iz + z;
                     if (h1(cx + 17.31, cy + 17.31, cz + 17.31) > keep) {
                        continue;
                     }
                     double rad = 0.16 + 0.3 * h0(cx + 17.31, cy + 17.31, cz + 17.31);
                     double dx = x + h0(cx, cy, cz) - fx;
                     double dy = y + h1(cx, cy, cz) - fy;
                     double dz = z + h2(cx, cy, cz) - fz;
                     double d = Math.sqrt(dx * dx + dy * dy + dz * dz) / rad;
                     if (d > 1.6) {
                        continue;
                     }
                     double bowl = (d * d - 1.0) * (1.0 - smooth(0.78, 1.0, d)) * 0.8;
                     double e = (d - 1.0) / 0.22;
                     double rim = 0.26 * Math.exp(-e * e);
                     layer += bowl + rim;
                  }
               }
            }
            h += layer / (1.0 + k * 1.15);
         }
         return h;
      }
   }

  // ================================================================ controls

   private static final int SUBMIT = 0;
   private static final int LIGHT = 1;
   private static final int OUTLINE = 2;
   private static final int LINK = 3;
   private static final int CONTROL = 4;
   private static final int REVEAL = 5;

   private static final class Button {
      final int kind;
      String text;
      String prefix = "";
      float x;
      float y;
      float w;
      float h;
      float size = 15.5F;
      int elem;
      boolean shifts;
      boolean enabled = true;
      boolean busy;
      Runnable action;
      float hover;
      float press;

      Button(int kind, String text, float x, float y, float w, float h, int elem, boolean shifts, Runnable action) {
         this.kind = kind;
         this.text = text;
         this.x = x;
         this.y = y;
         this.w = w;
         this.h = h;
         this.elem = elem;
         this.shifts = shifts;
         this.action = action;
      }
   }

   private static final class Field {
      final JTextComponent box;
      final String label;
      final float y;
      final int elem;
      float focus;
      float hover;
      float invalid;

      Field(JTextComponent box, String label, float y, int elem) {
         this.box = box;
         this.label = label;
         this.y = y;
         this.elem = elem;
      }
   }

  // ================================================================ window

   private static final class LoginPanel extends JPanel {
      private static final float TILT = 0.1F;

      private final AuthService auth;
      private final String version;
      private final CountDownLatch done;
      private final JFrame frame;
      private final boolean translucent;
      private final int pad;
      private final Consumer<AuthState> listener;
      private final long epoch = System.nanoTime();
      private final Timer timer;
      private float last;

  // 星空与月亮
      private final float[][] stars;
  /** 月亮周围的 3D 粒子环 */
      private final float[][] ring;
      private BufferedImage moonImg;
      private int moonPx = -1;
      private float[] mCov;
      private float[] mSinLat;
      private float[] mCosLat;
      private float[] mSinLon;
      private float[] mCosLon;
      private float[] mLon;
      private float[] mZ;
      private int[] mRow;
      private final int[] srgb = new int[1025];
      private float sunA = 2.5F;
      private float moonFade;
      private float mouseX;
      private float mouseY;

  // 视图
      private View view = View.FORM;
      private View prevView;
      private float viewAt;
      private boolean started;
      private boolean firstView = true;
      private List<Button> buttons = new ArrayList<>();
      private List<Button> prevButtons = new ArrayList<>();
      private final Button minimize = new Button(CONTROL, "min", W - 124, 52, 32, 30, 0, false, null);
      private final Button close = new Button(CONTROL, "close", W - 88, 52, 32, 30, 0, false, null);
      private Button pressed;
      private Point dragFrom;

  // 表单
      private Field email;
      private Field password;
      private boolean reveal;
      private String status = "";
      private String alertText = "";
      private boolean alertError;
      private float alertAnim;
      private float errorAt = -10.0F;
      private boolean busy;

  // 网页授权
      private BrowserLogin browser;
      private String code = "";
      private String url;
      private long deadline;
      private long browserStart;
      private float codeAt;
      private boolean browserFailed;

  // 成功
      private String name = "";
      private float successAt;
      private float closingAt = -1.0F;
      private boolean finished;

      LoginPanel(AuthService auth, String version, CountDownLatch done) {
         this.auth = auth;
         this.version = version;
         this.done = done;
         this.setOpaque(false);
         this.setLayout(null);
         this.setFocusable(true);
         for (int i = 0; i <= 1024; i++) {
            double c = i / 1024.0;
            double s = c <= 0.0031308 ? 12.92 * c : 1.055 * Math.pow(c, 1.0 / 2.4) - 0.055;
            this.srgb[i] = (int) Math.round(Math.max(0.0, Math.min(1.0, s)) * 255.0);
         }

         Random r = new Random(11L);
         this.stars = new float[420][];
         for (int i = 0; i < this.stars.length; i++) {
  // x, y ∈ [-1,1]，深度 z ∈ [0,1)，闪烁相位，大小
            this.stars[i] = new float[]{r.nextFloat() * 2 - 1, r.nextFloat() * 2 - 1, r.nextFloat(), r.nextFloat() * 6.28F,
               (float) Math.pow(r.nextFloat(), 3) * 1.6F + 0.5F};
         }
         this.ring = new float[760][];
         for (int i = 0; i < this.ring.length; i++) {
  // 角度，半径（月球半径为单位），厚度，大小，亮度，出现延迟
            float rad = r.nextFloat() < 0.14F ? 2.28F + r.nextFloat() * 0.1F : 1.42F + (float) Math.pow(r.nextFloat(), 1.5) * 0.64F;
            this.ring[i] = new float[]{r.nextFloat() * 6.2832F, rad, (float) r.nextGaussian() * 0.02F,
               0.7F + (float) Math.pow(r.nextFloat(), 3) * 1.9F, 0.35F + r.nextFloat() * 0.65F, r.nextFloat()};
         }

         this.email = new Field(this.createField(false), "Email", 266.0F, 4);
         this.password = new Field(this.createField(true), "Password", 342.0F, 5);
         this.add(this.email.box);
         this.add(this.password.box);

         this.frame = new JFrame("Sign in — EdMoonlight");
         this.frame.setUndecorated(true);
         GraphicsDevice gd = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
         this.translucent = gd.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT)
            && gd.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.TRANSLUCENT);
         this.pad = this.translucent ? SHADOW : 0;
         if (this.translucent) {
            this.frame.setBackground(new Color(0, 0, 0, 0));
            this.frame.setOpacity(0.0F);
         }
         this.frame.setContentPane(this);
         this.frame.setSize(W + this.pad * 2, H + this.pad * 2);
         if (!this.translucent) {
            this.frame.setShape(new RoundRectangle2D.Float(0, 0, W, H, RADIUS * 2, RADIUS * 2));
         }
         this.frame.setLocationRelativeTo(null);
  // centred on the whole screen the bottom can end up under the taskbar (768p at 125%, 1080p at 175%):
  // keep the window's top-left and as much of it as fits inside the usable area
         Rectangle usable = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
         int fx = Math.max(usable.x - this.pad, Math.min(this.frame.getX(), usable.x + usable.width - this.frame.getWidth() + this.pad));
         int fy = Math.max(usable.y - this.pad, Math.min(this.frame.getY(), usable.y + usable.height - this.frame.getHeight() + this.pad));
         this.frame.setLocation(fx, fy);
         this.frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
         this.frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
               LoginPanel.this.quit();
            }
         });
         try (InputStream in = LoginWindow.class.getResourceAsStream("/assets/moonlight/img/logo.png")) {
            if (in != null) {
               Image icon = ImageIO.read(in);
               this.frame.setIconImage(icon);
            }
         } catch (Exception ignored) {
  // no icon
         }

         MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
               LoginPanel.this.onPress(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
               LoginPanel.this.onRelease(e);
            }

            @Override
            public void mouseDragged(MouseEvent e) {
               if (LoginPanel.this.dragFrom != null) {
                  Point p = e.getLocationOnScreen();
                  LoginPanel.this.frame.setLocation(p.x - LoginPanel.this.dragFrom.x, p.y - LoginPanel.this.dragFrom.y);
               }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
               Button b = LoginPanel.this.hit(e.getX() - LoginPanel.this.pad, e.getY() - LoginPanel.this.pad);
               LoginPanel.this.setCursor(Cursor.getPredefinedCursor(b != null && b.enabled ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
            }
         };
         this.addMouseListener(mouse);
         this.addMouseMotionListener(mouse);
         this.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "esc");
         this.getActionMap().put("esc", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
               LoginPanel.this.onEscape();
            }
         });
  // Enter outside the text fields (browser / skip views): the view's main button
         this.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "enter");
         this.getActionMap().put("enter", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
               LoginPanel.this.onEnter();
            }
         });

         this.listener = s -> SwingUtilities.invokeLater(this::onAuthChanged);
         auth.addListener(this.listener);
         if (auth.notice() != null) {
            this.setStatus("Your session has expired. Please sign in again.", true);
            this.alertAnim = 1.0F;
         }
         this.setView(View.FORM);

         this.timer = new Timer(15, e -> this.tick());
         this.timer.start();
         this.frame.setVisible(true);
         this.frame.toFront();
         this.email.box.requestFocusInWindow();
         if (auth.state() == AuthState.SIGNED_IN) {
            this.onAuthChanged();
         }
         LOGGER.info("[Auth] Pre-launch login window shown");
      }

      private JTextComponent createField(boolean secret) {
         JTextComponent c = secret ? new JPasswordField() : new JTextField();
         c.setOpaque(false);
         c.setBorder(new EmptyBorder(0, 0, 0, 0));
         c.setFont(Type.font(false, 0, 15.5F, 0.0F));
         c.setForeground(FG);
         c.setCaretColor(FG);
         c.setSelectionColor(FG);
         c.setSelectedTextColor(BG);
         if (secret) {
            ((JPasswordField) c).setEchoChar('•');
         }
         c.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
               if (e.getKeyCode() == KeyEvent.VK_ENTER) {
                  if (secret) {
                     LoginPanel.this.doPassword();
                  } else {
                     LoginPanel.this.password.box.requestFocusInWindow();
                  }
               }
            }
         });
         c.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
               LoginPanel.this.clearInvalid(c);
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
               LoginPanel.this.clearInvalid(c);
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
            }
         });
         return c;
      }

      private void clearInvalid(JTextComponent c) {
         Field f = this.email != null && c == this.email.box ? this.email : this.password;
         if (f != null) {
            f.invalid = 0.0F;
         }
  // the old error no longer describes what is typed (also lets the form slide back up)
         if (!this.busy && this.alertError && !this.status.isEmpty()) {
            this.setStatus("", false);
         }
      }

      private float now() {
         return (System.nanoTime() - this.epoch) / 1.0E9F;
      }

  // ------------------------------------------------------------ views

      private void setView(View v) {
         this.prevView = this.started ? this.view : null;
         this.firstView = !this.started;
         this.started = true;
         this.prevButtons = this.buttons;
         this.view = v;
         this.viewAt = this.now();
         this.buttons = this.buildButtons(v);
         if (v == View.FORM) {
            (this.email.box.getText().isBlank() ? this.email.box : this.password.box).requestFocusInWindow();
         } else {
            this.requestFocusInWindow();
         }
      }

  /** 同一视图里刷新按钮（不重放入场动画）。 */
      private void rebuild() {
  // no typing into the form while the request is running (the in-game screen blocks it too)
         if (this.email != null) {
            this.email.box.setEditable(!this.busy);
            this.password.box.setEditable(!this.busy);
         }
         List<Button> next = this.buildButtons(this.view);
         for (int i = 0; i < next.size() && i < this.buttons.size(); i++) {
            next.get(i).hover = this.buttons.get(i).hover;
         }
         this.buttons = next;
      }

      private List<Button> buildButtons(View v) {
         List<Button> list = new ArrayList<>();
         switch (v) {
            case FORM -> {
               Button web = new Button(LIGHT, "Sign in with browser", CX, 160, CW, 46, 2, true, this::doBrowser);
               web.enabled = !this.busy;
               list.add(web);
               list.add(this.link("", "Forgot password?", CX + CW, 334, 2, 13.5F, 5, true, () -> openUri(FORGOT_URL)));
               list.add(new Button(REVEAL, this.reveal ? "Hide" : "Show", CX + CW - 58, 347, 52, 34, 5, true, this::toggleReveal));
               Button submit = new Button(SUBMIT, "Sign in", CX, 404, CW, 46, 6, true, this::doPassword);
               submit.busy = this.busy;
               submit.enabled = !this.busy;
               list.add(submit);
               list.add(this.link("New to EdMoonlight?", "Create an account", CX + CW / 2.0F, 482, 1, 14.5F, 7, true, () -> openUri(SIGNUP_URL)));
               list.add(this.link("Not now?", "Continue without signing in", CX + CW / 2.0F, H - GAP - 26 - VY, 1, 13.5F, 8, false, () -> this.setView(View.CONFIRM_SKIP)));
            }
            case BROWSER -> {
               Button main = this.browserFailed
                  ? new Button(SUBMIT, "Try again", CX, 402, CW, 46, 6, true, this::doBrowser)
                  : new Button(SUBMIT, "Reopen browser", CX, 402, CW, 46, 6, true, () -> {
                     if (this.url != null) {
                        openUri(this.url);
                     }
                  });
               main.enabled = this.browserFailed || this.url != null;
               list.add(main);
               list.add(this.link("", "Cancel and use a password instead", CX + CW / 2.0F, 480, 1, 14.5F, 7, true, this::cancelBrowser));
            }
            case CONFIRM_SKIP -> {
               list.add(new Button(SUBMIT, "Back to sign in", CX, 330, CW, 46, 7, false, () -> this.setView(View.FORM)));
               list.add(new Button(OUTLINE, "Skip sign-in", CX, 388, CW, 46, 8, false, () -> {
                  this.auth.continueAsGuest();
                  this.finish(0.0F);
               }));
            }
            case SUCCESS -> {
            }
         }
         return list;
      }

      private Button link(String prefix, String text, float anchor, float baseline, int align, float size, int elem, boolean shifts, Runnable action) {
         float pw = prefix.isEmpty() ? 0.0F : Type.width(prefix, 0, size, 0.0F) + 6.0F;
         float lw = Type.width(text, 1, size, 0.0F);
         float total = pw + lw;
         float x0 = align == 0 ? anchor : align == 1 ? anchor - total / 2.0F : anchor - total;
         Button b = new Button(LINK, text, x0 + pw, baseline - size - 2.0F, lw, size + 8.0F, elem, shifts, action);
         b.prefix = prefix;
         b.size = size;
         return b;
      }

      private void setStatus(String text, boolean error) {
         this.status = text == null ? "" : text;
         if (!this.status.isEmpty()) {
            this.alertText = this.status;
            this.alertError = error;
            if (error) {
               this.errorAt = this.now();
            }
         }
      }

      private void toggleReveal() {
         this.reveal = !this.reveal;
         ((JPasswordField) this.password.box).setEchoChar(this.reveal ? (char) 0 : '•');
         this.rebuild();
      }

  // ------------------------------------------------------------ actions

      private void doPassword() {
         if (this.busy || this.view != View.FORM) {
            return;
         }
         String mail = this.email.box.getText().trim();
         char[] pw = ((JPasswordField) this.password.box).getPassword();
         if (!mail.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
            this.setStatus("Enter a valid email address.", true);
            this.email.invalid = 1.0F;
            this.email.box.requestFocusInWindow();
            return;
         }
         if (pw.length == 0) {
            this.setStatus("Enter your password.", true);
            this.password.invalid = 1.0F;
            this.password.box.requestFocusInWindow();
            return;
         }
         this.busy = true;
         this.setStatus("", false);
         this.rebuild();
         this.auth.loginPassword(mail, pw).thenAccept(r -> SwingUtilities.invokeLater(() -> {
            this.busy = false;
            if (r.isOk()) {
               this.success();
               return;
            }
            this.setStatus(english(r), true);
            this.rebuild();
            if (r.kind() == AuthResult.Kind.INVALID_CREDENTIALS) {
  // only a wrong password needs retyping; network / rate-limit errors keep it
               ((JPasswordField) this.password.box).setText("");
               this.setStatus(english(r), true);
               this.password.invalid = 1.0F;
               this.password.box.requestFocusInWindow();
            }
         }));
      }

      private void doBrowser() {
         this.busy = true;
         this.browserFailed = false;
         this.code = "";
         this.url = null;
         this.deadline = 0L;
         this.setStatus("", false);
         if (this.view == View.BROWSER) {
            this.rebuild();
         } else {
            this.setView(View.BROWSER);
         }
         BrowserLogin b = this.auth.loginBrowser(LoginWindow::openUri, (c, u, d) -> SwingUtilities.invokeLater(() -> {
            this.code = c == null ? "" : c;
            this.url = u;
            this.deadline = d;
            this.browserStart = System.currentTimeMillis();
            this.codeAt = this.now();
            if (this.view == View.BROWSER) {
               this.rebuild();
            }
         }), Duration.ofSeconds(Long.getLong("edmoonlight.auth.browserTimeout", 180L)));
         this.browser = b;
         b.result().thenAccept(r -> SwingUtilities.invokeLater(() -> {
            if (b != this.browser) {
               return;
            }
            this.busy = false;
            if (r.isOk()) {
               this.success();
            } else if (r.kind() != AuthResult.Kind.CANCELLED && this.view == View.BROWSER) {
               this.browserFailed = true;
               this.setStatus(english(r), true);
               this.rebuild();
            }
         }));
      }

      private void cancelBrowser() {
         BrowserLogin b = this.browser;
         this.browser = null;
         if (b != null) {
            b.cancel();
         }
         this.busy = false;
         this.setStatus("", false);
         this.setView(View.FORM);
      }

      private void onEnter() {
         if (this.view == View.FORM || this.view == View.SUCCESS) {
            return; // the fields handle Enter themselves
         }
         for (Button b : this.buttons) {
            if (b.kind == SUBMIT && b.enabled && b.action != null) {
               b.action.run();
               return;
            }
         }
      }

      private void onEscape() {
         switch (this.view) {
            case BROWSER -> this.cancelBrowser();
            case CONFIRM_SKIP -> this.setView(View.FORM);
            default -> {
            }
         }
      }

      private void onAuthChanged() {
         if (this.finished) {
            return;
         }
         AuthState s = this.auth.state();
         if (s == AuthState.SIGNED_IN && this.view != View.SUCCESS) {
            this.success();
         } else if (s == AuthState.GUEST) {
            this.finish(0.0F);
         }
      }

      private void success() {
         if (this.view == View.SUCCESS) {
            return;
         }
         String n = this.auth.username();
         this.name = n == null ? "" : n;
         this.busy = false;
         this.setStatus("", false);
         this.successAt = this.now();
         this.setView(View.SUCCESS);
  // 刚弹出就成功时，让入场动画先放完
         float wait = Math.max(0.0F, 0.8F - this.successAt);
         this.finish(wait + 1.9F);
      }

      private void finish(float delay) {
         if (this.closingAt < 0.0F) {
            this.closingAt = this.now() + delay;
         }
      }

      private void quit() {
         LOGGER.info("[Auth] Login window closed by the user, launch cancelled");
         this.timer.stop();
         this.auth.cancelBrowserLogin();
         this.frame.dispose();
         Runtime.getRuntime().exit(0);
      }

      private void release() {
         if (this.finished) {
            return;
         }
         this.finished = true;
         this.timer.stop();
         this.auth.removeListener(this.listener);
         this.frame.setVisible(false);
         this.frame.dispose();
         LOGGER.info("[Auth] Pre-launch login window closed ({})", this.auth.state());
         this.done.countDown();
      }

  // ------------------------------------------------------------ input

      private float alertOffset() {
         return this.alertAnim * 54.0F;
      }

      private static boolean inside(Button b, float x, float y, float dy) {
         return x >= b.x && x <= b.x + b.w && y >= b.y + dy && y <= b.y + dy + b.h;
      }

      private Button hit(float x, float y) {
         if (inside(this.close, x, y, 0.0F)) {
            return this.close;
         }
         if (inside(this.minimize, x, y, 0.0F)) {
            return this.minimize;
         }
         if (this.closingAt >= 0.0F || this.now() - this.viewAt < 0.15F) {
            return null;
         }
         float off = this.alertOffset();
         for (Button b : this.buttons) {
            if (inside(b, x, y, (b.shifts ? off : 0.0F) + VY)) {
               return b;
            }
         }
         return null;
      }

      private void onPress(MouseEvent e) {
         Button b = this.hit(e.getX() - this.pad, e.getY() - this.pad);
         if (b != null && b.enabled) {
            this.pressed = b;
            return;
         }
         Point p = e.getLocationOnScreen();
         Point f = this.frame.getLocation();
         this.dragFrom = new Point(p.x - f.x, p.y - f.y);
         this.requestFocusInWindow();
      }

      private void onRelease(MouseEvent e) {
         this.dragFrom = null;
         Button b = this.pressed;
         this.pressed = null;
         if (b == null || b != this.hit(e.getX() - this.pad, e.getY() - this.pad)) {
            return;
         }
         if (b == this.close) {
            this.quit();
         } else if (b == this.minimize) {
            this.frame.setState(java.awt.Frame.ICONIFIED);
         } else if (b.enabled && b.action != null) {
            b.action.run();
         }
      }

  // ------------------------------------------------------------ tick

      private void tick() {
         float t = this.now();
         float dt = Math.min(0.1F, t - this.last);
         this.last = t;

         if (this.translucent) {
            float op = outCubic(t / 0.4F);
            if (this.closingAt >= 0.0F && t > this.closingAt) {
               op *= 1.0F - outCubic((t - this.closingAt) / 0.35F);
            }
            op = clamp(op);
            if (Math.abs(this.frame.getOpacity() - op) > 0.003F) {
               this.frame.setOpacity(op);
            }
         }
         if (this.closingAt >= 0.0F && t > this.closingAt + 0.37F) {
            this.release();
            return;
         }

         Point m = this.getMousePosition(true);
         float mx = m == null ? -1000.0F : m.x - this.pad;
         float my = m == null ? -1000.0F : m.y - this.pad;
         if (m != null) {
            this.mouseX = approach(this.mouseX, clamp(mx / W) * 2.0F - 1.0F, dt, 3.0F);
            this.mouseY = approach(this.mouseY, clamp(my / H) * 2.0F - 1.0F, dt, 3.0F);
         }
         Button over = this.hit(mx, my);
         for (Button b : this.buttons) {
            b.hover = approach(b.hover, b == over && b.enabled ? 1.0F : 0.0F, dt, 16.0F);
            b.press = approach(b.press, b == this.pressed ? 1.0F : 0.0F, dt, 24.0F);
         }
         for (Button b : new Button[]{this.minimize, this.close}) {
            b.hover = approach(b.hover, b == over ? 1.0F : 0.0F, dt, 16.0F);
         }
         float off = this.alertOffset();
         for (Field f : new Field[]{this.email, this.password}) {
            f.focus = approach(f.focus, f.box.hasFocus() ? 1.0F : 0.0F, dt, 14.0F);
            float fy = f.y + off + VY;
            boolean in = mx >= CX && mx <= CX + CW && my >= fy && my <= fy + 44.0F;
            f.hover = approach(f.hover, in ? 1.0F : 0.0F, dt, 14.0F);
         }
         boolean showAlert = !this.status.isEmpty() && (this.view == View.FORM || this.view == View.BROWSER);
         this.alertAnim = approach(this.alertAnim, showAlert ? 1.0F : 0.0F, dt, 13.0F);

  // 月相：入场从新月转到盈凸月，登录成功转向满月
         float target = this.view == View.SUCCESS ? 0.18F : 1.05F + 0.04F * (float) Math.sin(t * 0.12F);
         this.sunA = approach(this.sunA, target, dt, this.view == View.SUCCESS ? 2.2F : 1.1F);
         if (MoonMap.ready) {
            this.moonFade = approach(this.moonFade, 1.0F, dt, 3.0F);
         }

         this.layoutFields(t);
         this.repaint();
      }

      private float ap(int elem, float t) {
         float start = this.firstView ? 0.32F : 0.12F;
         return outQuart((t - this.viewAt - start - elem * 0.045F) / 0.5F);
      }

      private float shake(float t) {
         float e = t - this.errorAt;
         if (e < 0.0F || e > 0.6F) {
            return 0.0F;
         }
         return (float) (Math.sin(e * 46.0F) * 6.0F * Math.exp(-e * 7.0F));
      }

  /** 输入框（真正的 Swing 组件）跟着入场、退场、提示框和抖动动画走。 */
      private void layoutFields(float t) {
         float exit = 1.0F;
         boolean visible;
         if (this.view == View.FORM) {
            visible = true;
         } else {
            float p = (t - this.viewAt) / 0.16F;
            exit = 1.0F - outCubic(p);
            visible = this.prevView == View.FORM && p < 1.0F;
         }
         float off = this.alertOffset();
         float dx = this.view == View.FORM ? this.shake(t) : 0.0F;
         for (Field f : new Field[]{this.email, this.password}) {
            float a = this.view == View.FORM ? this.ap(f.elem, t) : exit;
            float dy = this.view == View.FORM ? (1.0F - a) * 8.0F : -(1.0F - exit) * 6.0F;
            boolean pw = f == this.password;
            Rectangle r = new Rectangle(this.pad + Math.round(CX + 42 + dx), this.pad + Math.round(f.y + off + dy + 1 + VY),
               Math.round(CW - 56 - (pw ? 56 : 0)), 42);
            if (!r.equals(f.box.getBounds())) {
               f.box.setBounds(r);
            }
            if (f.box.isVisible() != visible) {
               f.box.setVisible(visible);
            }
            int al = Math.round(255 * clamp(a));
            if (f.box.getForeground().getAlpha() != al) {
               f.box.setForeground(applyOpacity(FG, a));
               f.box.setCaretColor(applyOpacity(FG, a));
            }
         }
      }

  // ------------------------------------------------------------ paint

      @Override
      protected void paintComponent(Graphics graphics) {
         Graphics2D g = (Graphics2D) graphics.create();
         g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
         g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
         g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
         g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
         g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
         g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
         if (this.translucent) {
            g.setComposite(AlphaComposite.Clear);
            g.fillRect(0, 0, this.getWidth(), this.getHeight());
            g.setComposite(AlphaComposite.SrcOver);
            g.translate(this.pad, this.pad);
            for (int i = SHADOW; i > 0; i -= 2) {
               float k = 1.0F - i / (float) SHADOW;
               g.setColor(new Color(0, 0, 0, Math.round(k * k * 30)));
               g.fill(new RoundRectangle2D.Float(-i, -i + 6, W + i * 2, H + i * 2, RADIUS * 2 + i * 2, RADIUS * 2 + i * 2));
            }
         }
         float t = this.now();
         Shape old = g.getClip();
         g.clip(new RoundRectangle2D.Float(0, 0, W, H, RADIUS * 2, RADIUS * 2));
         this.paintVisual(g, t);

         this.paintCard(g, t);

         float since = t - this.viewAt;
         if (this.prevView != null && since < 0.16F) {
            float p = outCubic(since / 0.16F);
            this.paintView(g, t, this.prevView, this.prevButtons, 1.0F - p, -6.0F * p, true);
         }
         this.paintView(g, t, this.view, this.buttons, 1.0F, 0.0F, false);
         this.paintControls(g, t);
         g.setClip(old);
         g.setStroke(new BasicStroke(1.0F));
         g.setColor(new Color(242, 238, 230, 22));
         g.draw(new RoundRectangle2D.Float(0.5F, 0.5F, W - 1, H - 1, RADIUS * 2, RADIUS * 2));
         g.dispose();
      }

  // ---- left: the moon side (官网 .visual)

      private void paintVisual(Graphics2D g, float t) {
  // 整个窗口都是夜空：月光暖晕在左，右上一点冷色星云，卡片浮在上面
         g.setColor(BG);
         g.fillRect(0, 0, W, H);

         float intro = outCubic((t - 0.05F) / 0.9F);
         float travel = t * 0.012F + 0.42F * outCubic(t / 1.9F);
         float streak = 1.0F - outCubic(t / 1.3F);
         g.setStroke(new BasicStroke(1.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         for (float[] s : this.stars) {
            float z = s[2] - travel;
            z -= (float) Math.floor(z);
            float dz = 0.12F + z * 1.15F;
            float sx = W * 0.5F + (s[0] * W * 0.36F - this.mouseX * 16.0F) / dz;
            float sy = H * 0.5F + (s[1] * W * 0.36F - this.mouseY * 11.0F) / dz;
            if (sx < -10 || sx > W + 10 || sy < -10 || sy > H + 10) {
               continue;
            }
            float tw = 0.5F + 0.5F * (float) Math.sin(t * (0.5F + s[3] * 0.2F) + s[3]);
            float a = intro * (0.45F + 0.55F * tw) * clamp(z / 0.08F) * (0.3F + 0.7F * (1.0F - z));
            if (a <= 0.01F) {
               continue;
            }
            Color c = new Color(255, 242, 224, Math.round(255 * clamp(a)));
            float size = Math.min(3.2F, s[4] * 0.42F / dz);
            if (streak > 0.02F) {
  // 跃迁拖尾：连到稍远处的同一颗星
               float dz2 = 0.12F + Math.min(1.0F, z + 0.09F * streak) * 1.15F;
               float px = W * 0.5F + (s[0] * W * 0.36F - this.mouseX * 16.0F) / dz2;
               float py = H * 0.5F + (s[1] * W * 0.36F - this.mouseY * 11.0F) / dz2;
               g.setColor(c);
               g.setStroke(new BasicStroke(Math.max(0.8F, size * 0.8F), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
               g.draw(new Line2D.Float(px, py, sx, sy));
            } else {
               g.setColor(c);
               g.fill(new Ellipse2D.Float(sx - size / 2, sy - size / 2, size, size));
            }
         }

         float radius = 118.0F;
         float mcx = LEFT * 0.52F - this.mouseX * 7.0F;
         float mcy = 266.0F - this.mouseY * 5.0F + (1.0F - outCubic(t / 1.6F)) * 16.0F;
         if (this.moonFade > 0.01F) {
            float dr = radius * (0.8F + 0.2F * outCubic(t / 1.9F));
            float ring = this.moonFade * outCubic((t - 0.5F) / 1.2F);
            this.paintOrbit(g, mcx, mcy, dr, t, false, ring);
            double scale = g.getTransform().getScaleX();
            int px = Math.max(16, (int) Math.ceil(radius * 2 * scale));
            this.renderMoon(px, t * 0.03F + this.mouseX * 0.35F, this.sunA, this.moonFade);
            g.drawImage(this.moonImg, Math.round(mcx - dr), Math.round(mcy - dr), Math.round(dr * 2), Math.round(dr * 2), null);
            this.paintOrbit(g, mcx, mcy, dr, t, true, ring);
         }

         float a0 = outQuart((t - 0.2F) / 0.6F);
         float by = (1.0F - a0) * 8.0F;
         crescent(g, 43, 44 + by, 8.0F, applyOpacity(FG, a0));
         Type.draw(g, "EdMoonlight", 58, 50 + by, 2, 18.0F, -0.02F, applyOpacity(FG, a0));
         float a1 = outQuart((t - 0.45F) / 0.6F);
         float a2 = outQuart((t - 0.53F) / 0.6F);
         float a3 = outQuart((t - 0.61F) / 0.6F);
         Type.draw(g, "Play under", 34, H - 118 + (1.0F - a1) * 10.0F, 2, 40.0F, -0.045F, applyOpacity(FG, a1));
         Type.draw(g, "a different moon.", 34, H - 77 + (1.0F - a2) * 10.0F, 2, 40.0F, -0.045F, applyOpacity(MUTE, a2));
         Type.draw(g, "NextGen · Minecraft 26.2 · Fabric · " + this.version, 34, H - 40 + (1.0F - a3) * 8.0F, 1, 14.0F, applyOpacity(MUTE, a3));
      }

  /**
  * 月亮周围的 3D 粒子环：每颗粒子按开普勒速度公转（内圈快），透视投影；
  * 后半圈画在月亮之前被月亮挡住，前半圈画在之后；鼠标改变环的倾角；开场时粒子从月面向外散开。
  */
      private void paintOrbit(Graphics2D g, float cx, float cy, float r, float t, boolean front, float a) {
         if (a <= 0.01F) {
            return;
         }
         float tilt = 0.3F + this.mouseY * 0.12F;
         float roll = -0.22F + this.mouseX * 0.1F;
         float ct = (float) Math.cos(tilt);
         float st = (float) Math.sin(tilt);
         float cr = (float) Math.cos(roll);
         float sr = (float) Math.sin(roll);
         float cam = 7.0F;
         for (float[] p : this.ring) {
            float e = outCubic((t - 0.45F - p[5] * 0.7F) / 1.3F);
            if (e <= 0.001F) {
               continue;
            }
            float rad = 1.0F + (p[1] - 1.0F) * e;
            float th = p[0] + t * 0.2F / (float) Math.pow(p[1], 1.5);
            float lx = (float) Math.cos(th) * rad;
            float lz = (float) Math.sin(th) * rad;
            float y1 = p[2] * ct + lz * st;
            float z1 = -p[2] * st + lz * ct;
            if (z1 > 0.0F != front) {
               continue;
            }
            float k = cam / (cam - z1);
            float sx = cx + (lx * cr - y1 * sr) * r * k;
            float sy = cy + (lx * sr + y1 * cr) * r * k;
            float shade = 0.45F + 0.55F * clamp((z1 / rad + 1.0F) / 2.0F);
            float al = a * e * p[4] * shade;
            float size = p[3] * k;
            g.setColor(new Color(240, 232, 218, Math.round(235 * clamp(al))));
            g.fill(new Ellipse2D.Float(sx - size / 2, sy - size / 2, size, size));
         }
  // 一颗更亮、更远的小卫星
         float th = t * 0.34F + 1.1F;
         float rad = 1.0F + 1.62F * outCubic((t - 0.9F) / 1.4F);
         float lx = (float) Math.cos(th) * rad;
         float lz = (float) Math.sin(th) * rad;
         float y1 = lz * st;
         float z1 = lz * ct;
         if (z1 > 0.0F == front && t > 0.9F) {
            float k = cam / (cam - z1);
            float sx = cx + (lx * cr - y1 * sr) * r * k;
            float sy = cy + (lx * sr + y1 * cr) * r * k;
            float size = 5.0F * k;
            g.setColor(new Color(255, 248, 236, Math.round(255 * clamp(a * (0.6F + 0.4F * (z1 / rad + 1.0F) / 2.0F)))));
            g.fill(new Ellipse2D.Float(sx - size / 2, sy - size / 2, size, size));
         }
      }

  /** 右侧玻璃卡片：柔和投影、上亮下暗、顶部一抹高光、渐隐描边；入场时上浮淡入。 */
      private void paintCard(Graphics2D g0, float t) {
         float a = outQuart((t - 0.08F) / 0.7F);
         if (a <= 0.005F) {
            return;
         }
         Graphics2D g = (Graphics2D) g0.create();
         g.setComposite(AlphaComposite.SrcOver.derive(clamp(a)));
         g.translate(0.0F, (1.0F - a) * 14.0F);
         float x = CARD_X;
         float y = GAP;
         float w = W - CARD_X - GAP;
         float h = H - GAP * 2;
         float rr = 40.0F;
         for (int i = 16; i > 0; i -= 2) {
            float k = 1.0F - i / 16.0F;
            g.setColor(new Color(0, 0, 0, Math.round(k * k * 26)));
            g.fill(new RoundRectangle2D.Float(x - i, y - i + 8, w + i * 2, h + i * 2, rr + i * 2, rr + i * 2));
         }
         RoundRectangle2D card = new RoundRectangle2D.Float(x, y, w, h, rr, rr);
         g.setColor(new Color(0x131210));
         g.fill(card);
         g.setStroke(new BasicStroke(1.0F));
         g.setColor(new Color(242, 238, 230, 28));
         g.draw(new RoundRectangle2D.Float(x + 0.5F, y + 0.5F, w - 1, h - 1, rr, rr));
         g.dispose();
      }

      private void prepareMoon(int px) {
         this.moonPx = px;
         this.moonImg = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB);
         int n = px * px;
         this.mCov = new float[n];
         this.mSinLat = new float[n];
         this.mCosLat = new float[n];
         this.mSinLon = new float[n];
         this.mCosLon = new float[n];
         this.mLon = new float[n];
         this.mZ = new float[n];
         this.mRow = new int[n];
         double c = Math.cos(-TILT);
         double s = Math.sin(-TILT);
         float half = px / 2.0F;
         for (int j = 0; j < px; j++) {
            for (int i = 0; i < px; i++) {
               int k = j * px + i;
               double u = (i + 0.5) / px * 2.0 - 1.0;
               double v = (j + 0.5) / px * 2.0 - 1.0;
               double rr = u * u + v * v;
               float cov = clamp(half - (float) Math.sqrt(rr) * half + 0.5F);
               this.mCov[k] = cov;
               if (cov <= 0.0F) {
                  continue;
               }
               double wy = -v;
               double wz = Math.sqrt(Math.max(0.0, 1.0 - Math.min(rr, 1.0)));
               double qy = wy * c - wz * s;
               double qz = wy * s + wz * c;
               double lat = Math.asin(Math.max(-1.0, Math.min(1.0, qy)));
               double lon = Math.atan2(u, qz);
               this.mSinLat[k] = (float) qy;
               this.mCosLat[k] = (float) Math.cos(lat);
               this.mSinLon[k] = (float) Math.sin(lon);
               this.mCosLon[k] = (float) Math.cos(lon);
               this.mLon[k] = (float) lon;
               this.mZ[k] = (float) wz;
               this.mRow[k] = Math.max(0, Math.min(MoonMap.MH - 1, (int) ((lat / Math.PI + 0.5) * MoonMap.MH)));
            }
         }
      }

  /** 官网 moon.js 的月面着色：法线贴图光照 + 明暗交界 + 地球照 + 边缘菲涅尔，输出 sRGB。 */
      private void renderMoon(int px, float yaw, float sunAngle, float fade) {
         if (px != this.moonPx) {
            this.prepareMoon(px);
         }
         double sx = Math.sin(sunAngle);
         double sy = 0.16;
         double sz = Math.cos(sunAngle);
         double sl = Math.sqrt(sx * sx + sy * sy + sz * sz);
         sx /= sl;
         sy /= sl;
         sz /= sl;
         double ct = Math.cos(-TILT);
         double st = Math.sin(-TILT);
         double ry = sy * ct - sz * st;
         double rz = sy * st + sz * ct;
         double cyw = Math.cos(-yaw);
         double syw = Math.sin(-yaw);
         float ox = (float) (sx * cyw + rz * syw);
         float oy = (float) ry;
         float oz = (float) (-sx * syw + rz * cyw);

         float[] albR = MoonMap.albR;
         float[] albG = MoonMap.albG;
         float[] albB = MoonMap.albB;
         float[] gx = MoonMap.gradX;
         float[] gy = MoonMap.gradY;
         int[] out = ((DataBufferInt) this.moonImg.getRaster().getDataBuffer()).getData();
         float cy = (float) Math.cos(yaw);
         float sy2 = (float) Math.sin(yaw);
         float twoPi = (float) (Math.PI * 2.0);
         float bump = 3.75F;
         for (int k = 0; k < out.length; k++) {
            float cov = this.mCov[k];
            if (cov <= 0.0F) {
               out[k] = 0;
               continue;
            }
            float sinLon = this.mSinLon[k] * cy - this.mCosLon[k] * sy2;
            float cosLon = this.mCosLon[k] * cy + this.mSinLon[k] * sy2;
            float u = (this.mLon[k] - yaw) / twoPi + 0.5F;
            u -= (float) Math.floor(u);
            int col = Math.min(MoonMap.MW - 1, (int) (u * MoonMap.MW));
            int idx = this.mRow[k] * MoonMap.MW + col;

            float cosLat = this.mCosLat[k];
            float px0 = cosLat * sinLon;
            float py0 = this.mSinLat[k];
            float pz0 = cosLat * cosLon;
            float ex = cosLon;
            float ez = -sinLon;
            float nx0 = py0 * ez;
            float ny0 = pz0 * ex - px0 * ez;
            float nz0 = -py0 * ex;
            float cl = Math.max(cosLat, 0.15F);
            float hx = gx[idx] / cl * bump;
            float hy = gy[idx] * bump;
            float nx = px0 - (ex * hx + nx0 * hy);
            float ny = py0 - ny0 * hy;
            float nz = pz0 - (ez * hx + nz0 * hy);
            float inv = 1.0F / (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            nx *= inv;
            ny *= inv;
            nz *= inv;

            float gl = px0 * ox + py0 * oy + pz0 * oz;
            float nl = nx * ox + ny * oy + nz * oz;
            float term = clamp((gl + 0.06F) / 0.22F);
            term = term * term * (3.0F - 2.0F * term);
            float lit = Math.max(nl, 0.0F) * term;
            float ar = albR[idx];
            float ag = albG[idx];
            float ab = albB[idx];
            float es = clamp((gl + 0.2F) / 0.35F);
            es = (1.0F - es * es * (3.0F - 2.0F * es)) * 0.18F;
            float z = 1.0F - Math.max(this.mZ[k], 0.0F);
            float fres = z * z * z * z * 0.18F * Math.max(gl + 0.2F, 0.0F);
            float r = ar * lit * 1.3F + ar * 0.09F * es + 0.9F * fres;
            float g = ag * lit * 1.3F * 0.97F + ag * 0.085F * es + 0.86F * fres;
            float b = ab * lit * 1.3F * 0.92F + ab * 0.08F * es + 0.8F * fres;
            int a = Math.round(255.0F * cov * fade);
            out[k] = a << 24 | this.enc(r) << 16 | this.enc(g) << 8 | this.enc(b);
         }
      }

      private int enc(float c) {
         return this.srgb[(int) (clamp(c) * 1024.0F)];
      }

  // ---- right: views

      private void paintView(Graphics2D g0, float t, View v, List<Button> btns, float fade, float dy, boolean leaving) {
         if (fade <= 0.01F) {
            return;
         }
         Graphics2D g = (Graphics2D) g0.create();
         g.setComposite(AlphaComposite.SrcOver.derive(clamp(fade)));
         g.translate(v == View.FORM && !leaving ? this.shake(t) : 0.0F, dy + VY);
         float off = leaving ? 0.0F : this.alertOffset();
         switch (v) {
            case FORM -> {
               this.el(g, 0, t, leaving, 0.0F, e -> {
                  Type.draw(e, "EdMoonlight account", CX, 74, 1, 13.5F, MUTE);
                  Type.draw(e, "Welcome back", CX, 108, 2, 30.0F, FG);
               });
               this.el(g, 1, t, leaving, 0.0F, e -> Type.draw(e, "Sign in to use IRC and online configs.", CX, 138, 0, 14.5F, TEXT));
               this.paintAlert(g, 158.0F, leaving);
               this.el(g, 3, t, leaving, off, e -> {
                  e.setColor(RULE);
                  float w = Type.width("or", 0, 13.0F, 0.0F);
                  e.fill(new Rectangle2D.Float(CX, 228, CW / 2 - w / 2 - 14, 1));
                  e.fill(new Rectangle2D.Float(CX + CW / 2 + w / 2 + 14, 228, CW / 2 - w / 2 - 14, 1));
                  Type.center(e, "or", CX + CW / 2, 232.5F, 0, 13.0F, MUTE);
               });
               for (Field f : new Field[]{this.email, this.password}) {
                  this.el(g, f.elem, t, leaving, off, e -> this.paintField(e, f));
               }
            }
            case BROWSER -> {
               this.el(g, 0, t, leaving, 0.0F, e -> Type.draw(e, "Browser sign-in", CX, 74, 1, 13.5F, MUTE));
               this.el(g, 1, t, leaving, 0.0F, e -> Type.draw(e, "Authorize the game", CX, 106, 2, 30.0F, FG));
               this.el(g, 2, t, leaving, 0.0F, e -> Type.draw(e, "Check that the code matches, then click Authorize.", CX, 136, 0, 14.5F, TEXT));
               this.el(g, 3, t, leaving, 0.0F, e -> this.paintPair(e, t, 162.0F, this.browserFailed ? 2 : 0, 0.0F));
               this.el(g, 4, t, leaving, 0.0F, e -> this.paintCode(e, t, 280.0F, leaving));
               this.el(g, 5, t, leaving, 0.0F, this::paintCountdown);
               this.paintAlert(g, 354.0F, leaving); // below the code boxes (280 + 12 + 54), above the button at 402
            }
            case CONFIRM_SKIP -> {
               this.el(g, 0, t, leaving, 0.0F, e -> Type.draw(e, "Restricted mode", CX, 74, 1, 13.5F, MUTE));
               this.el(g, 1, t, leaving, 0.0F, e -> Type.draw(e, "Skip sign-in?", CX, 106, 2, 30.0F, FG));
               this.el(g, 2, t, leaving, 0.0F, e -> Type.draw(e, "Without an account, this session can't use:", CX, 136, 0, 14.5F, TEXT));
               String[] grants = {"IRC chat and online users", "Online configs (browse, download, publish)", "Titles and other account features"};
               for (int i = 0; i < grants.length; i++) {
                  String s = grants[i];
                  float y = 176 + i * 30;
                  this.el(g, 3 + i, t, leaving, 0.0F, e -> {
                     e.setStroke(new BasicStroke(1.7F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                     e.setColor(MUTE);
                     float ix = CX + 9;
                     float iy = y - 5;
                     e.draw(new Line2D.Float(ix - 4, iy - 4, ix + 4, iy + 4));
                     e.draw(new Line2D.Float(ix + 4, iy - 4, ix - 4, iy + 4));
                     Type.draw(e, s, CX + 28, y, 0, 14.5F, MUTE);
                  });
               }
               this.el(g, 6, t, leaving, 0.0F, e -> {
                  Type.draw(e, "You can sign in from the main menu at any time;", CX, 280, 0, 13.0F, MUTE);
                  Type.draw(e, "restrictions lift right away, no restart needed.", CX, 300, 0, 13.0F, MUTE);
               });
            }
            case SUCCESS -> {
               this.el(g, 0, t, leaving, 0.0F, e -> Type.draw(e, "Signed in", CX, 74, 1, 13.5F, OK));
               this.el(g, 1, t, leaving, 0.0F, e -> Type.draw(e, "Welcome back", CX, 106, 2, 30.0F, FG));
               String who = this.name.isEmpty() ? "Launching EdMoonlight." : "Launching EdMoonlight as " + this.name + ".";
               this.el(g, 2, t, leaving, 0.0F, e -> Type.draw(e, Type.trim(who, 0, 14.5F, CW), CX, 136, 0, 14.5F, TEXT));
               this.el(g, 3, t, leaving, 0.0F, e -> this.paintPair(e, t, 172.0F, 1, outCubic((t - this.successAt - 0.15F) / 0.6F)));
               this.el(g, 4, t, leaving, 0.0F, e -> {
                  float y = 282.0F;
                  e.setColor(new Color(242, 238, 230, 20));
                  e.fill(new RoundRectangle2D.Float(CX, y, CW, 2, 2, 2));
                  float p = ((t - this.successAt) % 1.4F) / 1.4F;
                  float seg = CW * 0.3F;
                  float x = CX - seg + (CW + seg) * inOut(p);
                  Shape c = e.getClip();
                  e.clip(new Rectangle2D.Float(CX, y - 1, CW, 4));
                  e.setPaint(new GradientPaint(x, 0, applyOpacity(FG, 0.0F), x + seg / 2, 0, FG, true));
                  e.fill(new Rectangle2D.Float(x, y, seg, 2));
                  e.setClip(c);
                  Type.draw(e, "Starting the game…", CX, y + 26, 0, 13.0F, MUTE);
               });
            }
         }
         for (Button b : btns) {
            float extra = b.shifts ? off : 0.0F;
            this.el(g, b.elem, t, leaving, extra, e -> this.paintButton(e, t, b));
         }
         g.dispose();
      }

  /** 官网 @keyframes in：每个元素依次从下方 8px 淡入。 */
      private void el(Graphics2D g, int elem, float t, boolean leaving, float extraDy, Consumer<Graphics2D> body) {
         float a = leaving ? 1.0F : this.ap(elem, t);
         if (a <= 0.005F) {
            return;
         }
         Graphics2D e = (Graphics2D) g.create();
         float base = e.getComposite() instanceof AlphaComposite ac ? ac.getAlpha() : 1.0F;
         e.setComposite(AlphaComposite.SrcOver.derive(clamp(base * a)));
         e.translate(0.0F, (1.0F - a) * 8.0F + extraDy);
         body.accept(e);
         e.dispose();
      }

      private void paintAlert(Graphics2D g0, float y, boolean leaving) {
         float a = leaving ? (this.status.isEmpty() ? 0.0F : 1.0F) : this.alertAnim;
         if (a <= 0.01F || this.alertText.isEmpty()) {
            return;
         }
         Graphics2D g = (Graphics2D) g0.create();
         float base = g.getComposite() instanceof AlphaComposite ac ? ac.getAlpha() : 1.0F;
         g.setComposite(AlphaComposite.SrcOver.derive(clamp(base * a)));
         g.translate(0.0F, -(1.0F - a) * 6.0F);
         Color c = this.alertError ? ERR : OK;
         RoundRectangle2D box = new RoundRectangle2D.Float(CX, y, CW, 42, 20, 20);
         g.setColor(applyOpacity(c, 0.08F));
         g.fill(box);
         g.setColor(applyOpacity(c, 0.3F));
         g.setStroke(new BasicStroke(1.0F));
         g.draw(box);
         Type.draw(g, Type.trim(this.alertText, 0, 14.0F, CW - 28), CX + 14, y + 26, 0, 14.0F, c);
         g.dispose();
      }

      private void paintField(Graphics2D g, Field f) {
         boolean pw = f == this.password;
         Type.draw(g, f.label, CX, f.y - 8, 1, 14.0F, TEXT);
         if (f.focus > 0.01F) {
            g.setStroke(new BasicStroke(4.0F));
            g.setColor(interpolateColorC(new Color(242, 238, 230, Math.round(26 * f.focus)), new Color(240, 164, 148, Math.round(40 * f.focus)), f.invalid));
            g.draw(new RoundRectangle2D.Float(CX - 1.5F, f.y - 1.5F, CW + 3, 47, 25, 25));
         }
         RoundRectangle2D box = new RoundRectangle2D.Float(CX, f.y, CW, 44, 22, 22);
         g.setColor(interpolateColorC(FIELD, FIELD_FOCUS, f.focus));
         g.fill(box);
         Color border = interpolateColorC(interpolateColorC(new Color(242, 238, 230, 36), new Color(242, 238, 230, 64), f.hover), new Color(242, 238, 230, 150), f.focus);
         border = interpolateColorC(border, new Color(240, 164, 148, 179), f.invalid);
         g.setColor(border);
         g.setStroke(new BasicStroke(1.0F));
         g.draw(new RoundRectangle2D.Float(CX + 0.5F, f.y + 0.5F, CW - 1, 43, 22, 22));

         Color ic = interpolateColorC(interpolateColorC(MUTE, TEXT, f.hover * 0.6F), FG, f.focus);
         g.setColor(interpolateColorC(ic, ERR, f.invalid));
         g.setStroke(new BasicStroke(1.5F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         float ix = CX + 22.0F;
         float iy = f.y + 22.0F;
         if (pw) {
            g.draw(new RoundRectangle2D.Float(ix - 6.5F, iy - 2.5F, 13, 10, 4, 4));
            g.draw(new Arc2D.Float(ix - 4, iy - 9, 8, 9, 0, 180, Arc2D.OPEN));
            g.draw(new Line2D.Float(ix - 4, iy - 4.5F, ix - 4, iy - 2.5F));
            g.draw(new Line2D.Float(ix + 4, iy - 4.5F, ix + 4, iy - 2.5F));
            g.fill(new Ellipse2D.Float(ix - 1.2F, iy + 1.3F, 2.4F, 2.4F));
         } else {
            g.draw(new RoundRectangle2D.Float(ix - 7.5F, iy - 5.5F, 15, 11, 4, 4));
            Path2D p = new Path2D.Float();
            p.moveTo(ix - 5.5F, iy - 3);
            p.lineTo(ix, iy + 1);
            p.lineTo(ix + 5.5F, iy - 3);
            g.draw(p);
         }
         if (f.box.getDocument().getLength() == 0) {
            Type.draw(g, pw ? "Your password" : "name@example.com", CX + 42, f.y + 27.5F, 0, 15.5F, applyOpacity(MUTE, 0.7F - 0.25F * f.focus));
         }
      }

      private void paintButton(Graphics2D g, float t, Button b) {
         float scale = 1.0F - 0.01F * b.press;
         float w = b.w * scale;
         float h = b.h * scale;
         float x = b.x + (b.w - w) / 2;
         float y = b.y + (b.h - h) / 2;
         RoundRectangle2D shape = new RoundRectangle2D.Float(x, y, w, h, 24, 24);
         switch (b.kind) {
            case SUBMIT -> {
               float en = b.enabled || b.busy ? 1.0F : 0.7F;
               g.setColor(applyOpacity(interpolateColorC(FG, Color.WHITE, b.hover), en));
               g.fill(shape);
               if (b.busy) {
                  float cx = x + w / 2;
                  float cy = y + h / 2;
                  g.setStroke(new BasicStroke(2.0F));
                  g.setColor(new Color(11, 10, 9, 64));
                  g.draw(new Ellipse2D.Float(cx - 9, cy - 9, 18, 18));
                  g.setStroke(new BasicStroke(2.0F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                  g.setColor(BG);
                  float rot = (t / 0.7F % 1.0F) * 360.0F;
                  g.draw(new Arc2D.Float(cx - 9, cy - 9, 18, 18, 90 - rot, -90, Arc2D.OPEN));
               } else {
                  float tw = Type.width(b.text, 1, 15.5F, 0.0F);
                  float tx = x + w / 2 - (tw + 20) / 2;
                  Color ink = applyOpacity(BG, en);
                  Type.draw(g, b.text, tx, y + h / 2 + 5.5F, 1, 15.5F, ink);
                  float ax = tx + tw + 10 + 3 * b.hover;
                  float ay = y + h / 2;
                  g.setColor(ink);
                  g.setStroke(new BasicStroke(1.8F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                  g.draw(new Line2D.Float(ax, ay, ax + 9, ay));
                  Path2D p = new Path2D.Float();
                  p.moveTo(ax + 5, ay - 4);
                  p.lineTo(ax + 9, ay);
                  p.lineTo(ax + 5, ay + 4);
                  g.draw(p);
               }
            }
            case LIGHT -> {
               float en = b.enabled ? 1.0F : 0.55F;
               g.setColor(new Color(242, 238, 230, Math.round((10 + 10 * b.hover) * en)));
               g.fill(shape);
               g.setStroke(new BasicStroke(1.0F));
               g.setColor(applyOpacity(interpolateColorC(new Color(242, 238, 230, 50), new Color(242, 238, 230, 110), b.hover), en));
               g.draw(new RoundRectangle2D.Float(x + 0.5F, y + 0.5F, w - 1, h - 1, 24, 24));
               float tw = Type.width(b.text, 1, 15.5F, 0.0F);
               float ix = x + w / 2 - (18 + 12 + tw) / 2;
               crescent(g, ix + 9, y + h / 2, 8.5F, applyOpacity(FG, en));
               Type.draw(g, b.text, ix + 30, y + h / 2 + 5.5F, 1, 15.5F, applyOpacity(FG, en));
            }
            case OUTLINE -> {
               g.setColor(new Color(242, 238, 230, Math.round(10 * b.hover)));
               g.fill(shape);
               g.setStroke(new BasicStroke(1.0F));
               g.setColor(interpolateColorC(RULE, new Color(242, 238, 230, 70), b.hover));
               g.draw(new RoundRectangle2D.Float(x + 0.5F, y + 0.5F, w - 1, h - 1, 24, 24));
               Type.center(g, b.text, x + w / 2, y + h / 2 + 5.5F, 1, 15.5F, FG);
            }
            case LINK -> {
               float baseline = b.y + b.size + 2.0F;
               if (!b.prefix.isEmpty()) {
                  float pw = Type.width(b.prefix, 0, b.size, 0.0F) + 6.0F;
                  Type.draw(g, b.prefix, b.x - pw, baseline, 0, b.size, TEXT);
               }
               Type.draw(g, b.text, b.x, baseline, 1, b.size, FG);
               g.setColor(interpolateColorC(new Color(242, 238, 230, 77), FG, b.hover));
               g.fill(new Rectangle2D.Float(b.x, baseline + 3, b.w, 1));
            }
            case REVEAL -> {
               if (b.hover > 0.01F) {
                  g.setColor(new Color(242, 238, 230, Math.round(15 * b.hover)));
                  g.fill(new RoundRectangle2D.Float(b.x, b.y, b.w, b.h, 16, 16));
               }
               Type.center(g, b.text, b.x + b.w / 2, b.y + b.h / 2 + 4.5F, 1, 13.0F, interpolateColorC(MUTE, FG, b.hover));
            }
            default -> {
            }
         }
      }

      private void paintControls(Graphics2D g, float t) {
         float a = outCubic((t - 0.2F) / 0.5F);
         for (Button b : new Button[]{this.minimize, this.close}) {
            if (b.hover > 0.01F) {
               g.setColor(b == this.close ? new Color(240, 164, 148, Math.round(40 * b.hover)) : new Color(242, 238, 230, Math.round(15 * b.hover)));
               g.fill(new RoundRectangle2D.Float(b.x, b.y, b.w, b.h, 16, 16));
            }
            g.setColor(applyOpacity(interpolateColorC(MUTE, b == this.close ? ERR : FG, b.hover), a));
            g.setStroke(new BasicStroke(1.4F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            float cx = b.x + b.w / 2;
            float cy = b.y + b.h / 2;
            if (b == this.close) {
               g.draw(new Line2D.Float(cx - 4.5F, cy - 4.5F, cx + 4.5F, cy + 4.5F));
               g.draw(new Line2D.Float(cx + 4.5F, cy - 4.5F, cx - 4.5F, cy + 4.5F));
            } else {
               g.draw(new Line2D.Float(cx - 5, cy, cx + 5, cy));
            }
         }
      }

  // ---- 官网授权页的配对图：游戏 —— 钥匙 —— 账号

      private void paintPair(Graphics2D g, float t, float y, int state, float doneP) {
         float node = 84.0F;
         float lx = CX + node / 2;
         float rx = CX + CW - node / 2;
         float cy = y + 28;
         g.setStroke(new BasicStroke(1.0F));

         RoundRectangle2D game = new RoundRectangle2D.Float(lx - 28, y, 56, 56, 32, 32);
         g.setColor(DISC);
         g.fill(game);
         g.setColor(RULE);
         g.draw(game);
         crescent(g, lx, cy, 12.5F, FG);
         Type.center(g, "EdMoonlight", lx, y + 78, 0, 12.5F, MUTE);

         Ellipse2D user = new Ellipse2D.Float(rx - 28, y, 56, 56);
         g.setColor(interpolateColorC(DISC, FG, state == 1 ? doneP : 0.0F));
         g.fill(user);
         g.setColor(RULE);
         g.draw(user);
         if (state == 1 && !this.name.isEmpty()) {
            String initial = this.name.substring(0, 1).toUpperCase(Locale.ROOT);
            Type.center(g, initial, rx, cy + 7.5F, 2, 21.0F, interpolateColorC(FG, BG, doneP));
            Type.center(g, Type.trim(this.name, 0, 12.5F, node), rx, y + 78, 0, 12.5F, MUTE);
         } else {
            g.setColor(MUTE);
            g.setStroke(new BasicStroke(1.7F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Ellipse2D.Float(rx - 5, cy - 10, 10, 10));
            g.draw(new Arc2D.Float(rx - 10, cy + 2, 20, 18, 0, 180, Arc2D.OPEN));
            Type.center(g, "You", rx, y + 78, 0, 12.5F, MUTE);
         }

         float x0 = CX + node + 6;
         float x1 = CX + CW - node - 6;
         float tw = x1 - x0;
         Shape clip = g.getClip();
         g.clip(new Rectangle2D.Float(x0, cy - 1, tw, 2));
         g.setColor(state == 2 ? new Color(240, 164, 148, 77) : new Color(242, 238, 230, 56));
         for (float x = x0; x < x1; x += 10) {
            g.fill(new Rectangle2D.Float(x, cy - 1, 4, 2));
         }
         if (state == 1) {
            g.setColor(applyOpacity(OK, doneP));
            g.fill(new Rectangle2D.Float(x0, cy - 1, tw * doneP, 2));
         } else if (state == 0) {
            float p = inOut((t % 1.8F) / 1.8F);
            float seg = tw * 0.3F;
            float sx = x0 - seg + (tw + seg) * p;
            g.setPaint(new GradientPaint(sx, 0, applyOpacity(FG, 0.0F), sx + seg / 2, 0, FG, true));
            g.fill(new Rectangle2D.Float(sx, cy - 1, seg, 2));
         }
         g.setClip(clip);

         float mx = (x0 + x1) / 2;
         Ellipse2D mid = new Ellipse2D.Float(mx - 17, cy - 17, 34, 34);
         float ok = state == 1 ? doneP : 0.0F;
         g.setColor(interpolateColorC(PANEL, OK, ok));
         g.fill(mid);
         g.setColor(state == 2 ? new Color(240, 164, 148, 115) : interpolateColorC(RULE, OK, ok));
         g.setStroke(new BasicStroke(1.0F));
         g.draw(mid);
         g.setStroke(new BasicStroke(1.7F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
         if (state == 2) {
            g.setColor(ERR);
            g.draw(new Line2D.Float(mx, cy - 5, mx, cy + 1));
            g.fill(new Ellipse2D.Float(mx - 1.1F, cy + 3.6F, 2.2F, 2.2F));
         } else {
            float keyA = 1.0F - clamp(ok * 2.0F);
            if (keyA > 0.01F) {
               Graphics2D k = (Graphics2D) g.create();
               k.translate(mx, cy);
               float s = 0.4F + 0.6F * keyA;
               k.scale(s, s);
               k.setColor(applyOpacity(TEXT, keyA));
               k.draw(new Ellipse2D.Float(0.5F, -6.5F, 7, 7));
               k.draw(new Line2D.Float(1.6F, -0.6F, -5.5F, 6.0F));
               k.draw(new Line2D.Float(-5.5F, 6.0F, -5.5F, 3.5F));
               k.draw(new Line2D.Float(-3.2F, 3.8F, -3.2F, 1.6F));
               k.dispose();
            }
            float check = outBack((ok - 0.3F) / 0.7F);
            if (check > 0.01F) {
               Graphics2D k = (Graphics2D) g.create();
               k.translate(mx, cy);
               k.scale(Math.max(0.4F, check), Math.max(0.4F, check));
               k.setColor(applyOpacity(BG, clamp(check)));
               k.setStroke(new BasicStroke(2.2F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
               Path2D p = new Path2D.Float();
               p.moveTo(-5, 0.5);
               p.lineTo(-1.8, 3.7);
               p.lineTo(5, -3.2);
               k.draw(p);
               k.dispose();
            }
         }
      }

  /** 授权码格子：每格依次上浮淡入；还没拿到码时格子呼吸。 */
      private void paintCode(Graphics2D g, float t, float labelY, boolean leaving) {
         Type.draw(g, "Code", CX, labelY, 1, 13.5F, TEXT);
         String shown = this.code.isEmpty() ? "XXXX-XXXX" : this.code.toUpperCase(Locale.ROOT);
         int cells = 0;
         int gaps = 0;
         for (char c : shown.toCharArray()) {
            if (c == '-') {
               gaps++;
            } else {
               cells++;
            }
         }
         int items = cells + gaps;
         float gapW = 10.0F;
         float cellW = (CW - (items - 1) * 6.0F - gaps * gapW) / Math.max(1, cells);
         float x = CX;
         float y = labelY + 12;
         int ci = 0;
         Font mono = Type.mono.deriveFont(23.0F);
         for (char c : shown.toCharArray()) {
            if (c == '-') {
               g.setColor(RULE);
               g.fill(new RoundRectangle2D.Float(x, y + 26, gapW, 2, 2, 2));
               x += gapW + 6.0F;
               continue;
            }
            float a;
            float dy;
            if (this.code.isEmpty()) {
               a = 0.75F + 0.25F * (float) Math.cos(t * Math.PI * 2 / 1.2F);
               dy = 0.0F;
            } else {
               a = leaving ? 1.0F : outQuart((t - this.codeAt - ci * 0.04F) / 0.45F);
               dy = (1.0F - a) * 6.0F;
            }
            RoundRectangle2D box = new RoundRectangle2D.Float(x, y + dy, cellW, 54, 20, 20);
            if (this.code.isEmpty()) {
               g.setColor(new Color(242, 238, 230, Math.round(13 * a)));
               g.fill(box);
            } else {
               g.setColor(applyOpacity(FIELD, a));
               g.fill(box);
               g.setColor(applyOpacity(RULE, a));
               g.setStroke(new BasicStroke(1.0F));
               g.draw(new RoundRectangle2D.Float(x + 0.5F, y + dy + 0.5F, cellW - 1, 53, 20, 20));
               g.setFont(mono);
               g.setColor(applyOpacity(FG, a));
               String s = String.valueOf(c);
               float sw = (float) mono.getStringBounds(s, Type.FRC).getWidth();
               g.drawString(s, x + cellW / 2 - sw / 2, y + dy + 35);
            }
            x += cellW + 6.0F;
            ci++;
         }
      }

      private void paintCountdown(Graphics2D g) {
         float y = 362.0F;
         if (this.browserFailed || !this.status.isEmpty()) {
            return;
         }
         if (this.deadline <= 0L) {
            Type.draw(g, "Requesting a code…", CX, y + 22, 0, 13.0F, MUTE);
            return;
         }
         long now = System.currentTimeMillis();
         float left = clamp((this.deadline - now) / (float) Math.max(1L, this.deadline - this.browserStart));
         g.setColor(new Color(242, 238, 230, 20));
         g.fill(new RoundRectangle2D.Float(CX, y, CW, 2, 2, 2));
         g.setColor(new Color(242, 238, 230, 150));
         g.fill(new RoundRectangle2D.Float(CX, y, CW * left, 2, 2, 2));
         long secs = Math.max(0L, this.deadline - now) / 1000L;
         Type.draw(g, String.format(Locale.ROOT, "Code expires in %d:%02d", secs / 60L, secs % 60L), CX, y + 22, 0, 13.0F, MUTE);
      }
   }

  /** 窗口是英文界面：AuthResult 的中文提示按错误类型换成官网同款英文。 */
   private static String english(AuthResult r) {
      return switch (r.kind()) {
         case INVALID_CREDENTIALS -> "Incorrect email or password.";
         case INVALID_TOKEN -> "This code has expired. Start the browser sign-in again.";
         case ACCOUNT_DISABLED -> "This account has been disabled.";
         case EMAIL_NOT_VERIFIED -> "Verify your email on the website first.";
         case RATE_LIMITED -> "Too many attempts. Wait a minute and try again.";
         case NETWORK -> "Can't reach the sign-in server. Check your connection.";
         case TIMEOUT -> "The browser sign-in timed out. Try again.";
         case SERVER -> "not_deployed".equals(r.code()) ? "Password sign-in isn't available yet. Use the browser instead."
            : "The sign-in server had a problem. Try again later.";
         default -> "Something went wrong. Try again.";
      };
   }

  /** 官网的月牙图标（favicon / 配对图的游戏节点）。 */
   private static void crescent(Graphics2D g, float cx, float cy, float r, Color c) {
      Area a = new Area(new Ellipse2D.Float(cx - r, cy - r, r * 2, r * 2));
      a.subtract(new Area(new Ellipse2D.Float(cx - r * 0.25F, cy - r * 1.25F, r * 1.75F, r * 1.75F)));
      g.setColor(c);
      g.fill(a);
   }

  // ================================================================ browser

   static void openUri(String url) {
      wtf.moonlight.auth.BrowserOpener.open(url);
   }
}
