package wtf.moonlight.ingameime.gui;

import ingameime.InputContext;
import wtf.moonlight.ingameime.Internal;

public class OverlayScreen extends Widget {
   public WidgetPreEdit PreEdit = new WidgetPreEdit();
   public WidgetCandidateList CandidateList = new WidgetCandidateList();
   public WidgetInputMode WInputMode = new WidgetInputMode();

   @Override
   public boolean isActive() {
      InputContext inputCtx = Internal.InputCtx;
      return inputCtx != null && inputCtx.getActivated();
   }

   @Override
   public void layout() {
   }

   @Override
   public void draw() {
      if (this.isActive()) {
         ImeStyle.beginFrame();
         this.PreEdit.draw();
         this.CandidateList.draw();
         this.WInputMode.draw();
      }
   }

   public void setCaretPos(int x, int y) {
      this.PreEdit.setPos(x, y);
      this.WInputMode.setPos(x, y);
   }
}
