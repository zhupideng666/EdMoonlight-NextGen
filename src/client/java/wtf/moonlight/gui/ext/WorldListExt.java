package wtf.moonlight.gui.ext;

/** WorldSelectionList: vanilla extractWidgetRenderState's poll of the level summaries (the orbit page does not draw the list). */
public interface WorldListExt {
   void ed$poll();

   static WorldListExt of(net.minecraft.client.gui.screens.worldselection.WorldSelectionList list) {
      return (WorldListExt)list;
   }
}
