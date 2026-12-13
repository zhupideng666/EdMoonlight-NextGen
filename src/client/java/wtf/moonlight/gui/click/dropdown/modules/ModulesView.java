package wtf.moonlight.gui.click.dropdown.modules;

import wtf.moonlight.gui.click.dropdown.component.impl.LoadoutComponent;
import wtf.moonlight.module.Module;

/**
 * 模块页的两种布局共用的接口：三栏（{@link ModulesPage}）与浮动分类面板（floating 包）。
 * DropdownGUI 只依赖这一层，ClickGUI 的 Mode 设置决定实例化哪一个。
 */
public interface ModulesView {
   void draw(int mx, int my, boolean interactive, long now);

   void drawOverlay(int mx, int my);

   boolean popupContains(int mx, int my);

   boolean contains(int mx, int my);

   void mouseClicked(int mx, int my, int button);

   void mouseReleased(int mx, int my, int state);

   void scroll(int mx, int my, int direction);

   void testScrollToEnd();

   boolean testJumpToGroup(String title);

   LoadoutComponent loadout();

   boolean isBinding();

   boolean bindKey(int keyCode);

   boolean isTyping();

   boolean escape();

   void keyTyped(char typedChar, int keyCode);

   void blurInputs();

   void refresh();

   void reveal(Module module);

   int visibleCount();

   /** Fit Screen 用的最小虚拟宽度（含两侧边距）。 */
   float minWidth();

   /** Fit Screen 用的最小虚拟高度。 */
   float minHeight();

   /** 开场/关闭动画按多少列（或多少个面板）错开。 */
   int columnCount();
}
