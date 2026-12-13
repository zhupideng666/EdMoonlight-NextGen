// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.api.model;



public enum Quality {
   STANDARD(128000),
   HIGHER(192000),
   EXHIGH(320000),
   LOSSLESS(999000);

   public final int br;

   Quality(int br) {
      this.br = br;
   }

  /** 接口返回的 level 字段（standard/higher/exhigh/lossless/hires...）；认不出时按码率归档。 */
   public static Quality fromLevel(String level, int br) {
      return switch (level == null ? "" : level) {
         case "standard" -> STANDARD;
         case "higher" -> HIGHER;
         case "exhigh" -> EXHIGH;
         case "lossless", "hires", "jyeffect", "sky", "jymaster" -> LOSSLESS;
         default -> fromBr(br);
      };
   }

  /** 按实际码率归档：接口常给 320001 这类值，留出余量；明显高于 320k 才视为无损。 */
   public static Quality fromBr(int br) {
      if (br >= 400000) {
         return LOSSLESS;
      } else if (br >= 300000) {
         return EXHIGH;
      } else if (br >= 180000) {
         return HIGHER;
      }

      return STANDARD;
   }
}
