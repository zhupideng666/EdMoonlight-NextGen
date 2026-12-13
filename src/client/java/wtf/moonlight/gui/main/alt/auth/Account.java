// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main.alt.auth;



public class Account {
   private String refreshToken;
   private String accessToken;
   private String username;
   private long timestamp;
   private String uuid;
  /**  AltManager: favourites are listed with a star and can be filtered. */
   private boolean favorite;
  /** "Microsoft", "Session" or "Cracked"; null in old configs, then derived from the tokens. */
   private String type;

   public Account(String refreshToken, String accessToken, String username, long timestamp, String uuid) {
      this.accessToken = accessToken;
      this.refreshToken = refreshToken;
      this.username = username;
      this.timestamp = timestamp;
      this.uuid = uuid;
   }

   public boolean isFavorite() {
      return this.favorite;
   }

   public void setFavorite(boolean favorite) {
      this.favorite = favorite;
   }

   public String getType() {
      if (this.type != null && !this.type.isEmpty()) {
         return this.type;
      }
      if (this.refreshToken != null && !this.refreshToken.isEmpty()) {
         return "Microsoft";
      }
      return this.accessToken != null && !this.accessToken.isEmpty() && !"0".equals(this.accessToken) ? "Session" : "Cracked";
   }

   public void setType(String type) {
      this.type = type;
   }

   public boolean isPremium() {
      return !"Cracked".equals(this.getType());
   }

   public String getUUID() {
      return this.uuid;
   }

   public void setUUID(String uuid) {
      this.uuid = uuid;
   }

   public String getRefreshToken() {
      return this.refreshToken;
   }

   public String getAccessToken() {
      return this.accessToken;
   }

   public String getUsername() {
      return this.username;
   }

   public long getTimestamp() {
      return this.timestamp;
   }

   public void setRefreshToken(String refreshToken) {
      this.refreshToken = refreshToken;
   }

   public void setAccessToken(String accessToken) {
      this.accessToken = accessToken;
   }

   public void setUsername(String username) {
      this.username = username;
   }

   public void setTimestamp(long timestamp) {
      this.timestamp = timestamp;
   }
}
