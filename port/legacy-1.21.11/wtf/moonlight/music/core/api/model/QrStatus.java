// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.api.model;



public record QrStatus(int code, String message) {
   public static final int EXPIRED = 800;
   public static final int WAITING = 801;
   public static final int SCANNED = 802;
   public static final int CONFIRMED = 803;
}
