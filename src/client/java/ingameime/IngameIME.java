package ingameime;

public class IngameIME {
   public static InputContext CreateInputContextWin32(long hWnd, API api, boolean uiLess) {
      long cPtr = IngameIMEJNI.CreateInputContextWin32__SWIG_0(hWnd, api.swigValue(), uiLess);
      return cPtr == 0L ? null : new InputContext(cPtr, true);
   }

   public static InputContext CreateInputContextWin32(long hWnd, API api) {
      long cPtr = IngameIMEJNI.CreateInputContextWin32__SWIG_1(hWnd, api.swigValue());
      return cPtr == 0L ? null : new InputContext(cPtr, true);
   }
}
