// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.auth;



import wtf.moonlight.music.core.auth.qr.QrCode;

/** 二维码像素（一模块一像素，带留白）；渲染层按整数倍放大、最近邻采样。 */
public record QrImage(int size, int[] argb) {
   private static final int DARK = 0xFF000000;
   private static final int LIGHT = 0xFFFFFFFF;

   public static QrImage encode(String text) {
      return of(QrCode.encodeText(text, QrCode.Ecc.MEDIUM), 2);
   }

   public static QrImage of(QrCode qr, int border) {
      int size = qr.size + border * 2;
      int[] pixels = new int[size * size];
      for (int y = 0; y < size; y++) {
         for (int x = 0; x < size; x++) {
  // getModule 越界返回 false，留白自然是白色
            pixels[y * size + x] = qr.getModule(x - border, y - border) ? DARK : LIGHT;
         }
      }

      return new QrImage(size, pixels);
   }
}
