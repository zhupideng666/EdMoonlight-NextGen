// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.api.model;



public record Account(long uid, String nickname, String avatarUrl, int vipType) {
   public static final Account ANONYMOUS = new Account(0L, "", "", 0);

   public boolean anonymous() {
      return this.uid == 0L;
   }
}
