// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.hud;



import java.util.Collections;
import java.util.List;
import wtf.moonlight.module.values.Value;

/**
 * HUD 编辑器里的一个元素：自定义实例（可多份）或内置元素（Interface 元素、Widget、通知、ArrayList 等）。
 * 坐标都是 ScaledResolution 坐标，bounds 是缩放后的实际占用区域。
 */
public interface HudItem {
  /** 稳定的唯一 id（选中、保存用）。 */
   String id();

   String title();

  /** 列表里标题下方的小字（类型/说明）。 */
   default String subtitle() {
      return "";
   }

  /** 自定义实例：可删除、可添加多份。 */
   default boolean custom() {
      return false;
   }

  /** 能否拖动定位。 */
   default boolean movable() {
      return true;
   }

   boolean visible();

  /** 能否手动开关；自动出现的元素（如 Progress Bar）为 false。 */
   default boolean toggleable() {
      return true;
   }

   void setVisible(boolean visible);

  /** {x, y, w, h}；null 表示当前没有可编辑的区域。 */
   float[] bounds();

   default void moveTo(float x, float y) {
   }

  /** 没有内容时编辑器画一个带名字的占位框（例如没有通知时的通知区域）。 */
   default boolean placeholder() {
      return false;
   }

   default List<Value> settings() {
      return Collections.emptyList();
   }

   default void remove() {
   }
}
