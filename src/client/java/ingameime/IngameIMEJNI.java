package ingameime;

public class IngameIMEJNI {
   public static final native void delete_PreEditCallbackImpl(long var0);

   public static final native void PreEditCallbackImpl_call(long var0, PreEditCallbackImpl var2, int var3, long var4, PreEditContext var6);

   public static final native long new_PreEditCallbackImpl();

   public static final native void PreEditCallbackImpl_director_connect(PreEditCallbackImpl var0, long var1, boolean var3, boolean var4);

   public static final native void PreEditCallbackImpl_change_ownership(PreEditCallbackImpl var0, long var1, boolean var3);

   public static final native void PreEditCallback_call(long var0, PreEditCallback var2, int var3, long var4, PreEditContext var6);

   public static final native long new_PreEditCallback(long var0, PreEditCallbackImpl var2);

   public static final native void delete_PreEditCallback(long var0);

   public static final native void delete_CommitCallbackImpl(long var0);

   public static final native void CommitCallbackImpl_call(long var0, CommitCallbackImpl var2, String var3);

   public static final native long new_CommitCallbackImpl();

   public static final native void CommitCallbackImpl_director_connect(CommitCallbackImpl var0, long var1, boolean var3, boolean var4);

   public static final native void CommitCallbackImpl_change_ownership(CommitCallbackImpl var0, long var1, boolean var3);

   public static final native void CommitCallback_call(long var0, CommitCallback var2, String var3);

   public static final native long new_CommitCallback(long var0, CommitCallbackImpl var2);

   public static final native void delete_CommitCallback(long var0);

   public static final native void delete_CandidateListCallbackImpl(long var0);

   public static final native void CandidateListCallbackImpl_call(long var0, CandidateListCallbackImpl var2, int var3, long var4, CandidateListContext var6);

   public static final native long new_CandidateListCallbackImpl();

   public static final native void CandidateListCallbackImpl_director_connect(CandidateListCallbackImpl var0, long var1, boolean var3, boolean var4);

   public static final native void CandidateListCallbackImpl_change_ownership(CandidateListCallbackImpl var0, long var1, boolean var3);

   public static final native void CandidateListCallback_call(long var0, CandidateListCallback var2, int var3, long var4, CandidateListContext var6);

   public static final native long new_CandidateListCallback(long var0, CandidateListCallbackImpl var2);

   public static final native void delete_CandidateListCallback(long var0);

   public static final native void delete_InputModeCallbackImpl(long var0);

   public static final native void InputModeCallbackImpl_call(long var0, InputModeCallbackImpl var2, int var3);

   public static final native long new_InputModeCallbackImpl();

   public static final native void InputModeCallbackImpl_director_connect(InputModeCallbackImpl var0, long var1, boolean var3, boolean var4);

   public static final native void InputModeCallbackImpl_change_ownership(InputModeCallbackImpl var0, long var1, boolean var3);

   public static final native void InputModeCallback_call(long var0, InputModeCallback var2, int var3);

   public static final native long new_InputModeCallback(long var0, InputModeCallbackImpl var2);

   public static final native void delete_InputModeCallback(long var0);

   public static final native void string_list_Iterator_set_unchecked(long var0, string_list.Iterator var2, String var3);

   public static final native long string_list_Iterator_next_unchecked(long var0, string_list.Iterator var2);

   public static final native long string_list_Iterator_previous_unchecked(long var0, string_list.Iterator var2);

   public static final native String string_list_Iterator_deref_unchecked(long var0, string_list.Iterator var2);

   public static final native long string_list_Iterator_advance_unchecked(long var0, string_list.Iterator var2, long var3);

   public static final native void delete_string_list_Iterator(long var0);

   public static final native long new_string_list__SWIG_0();

   public static final native long new_string_list__SWIG_1(long var0, string_list var2);

   public static final native boolean string_list_isEmpty(long var0, string_list var2);

   public static final native void string_list_clear(long var0, string_list var2);

   public static final native long string_list_remove(long var0, string_list var2, long var3, string_list.Iterator var5);

   public static final native void string_list_removeLast(long var0, string_list var2);

   public static final native void string_list_removeFirst(long var0, string_list var2);

   public static final native void string_list_addLast(long var0, string_list var2, String var3);

   public static final native void string_list_addFirst(long var0, string_list var2, String var3);

   public static final native long string_list_begin(long var0, string_list var2);

   public static final native long string_list_end(long var0, string_list var2);

   public static final native long string_list_insert(long var0, string_list var2, long var3, string_list.Iterator var5, String var6);

   public static final native long new_string_list__SWIG_2(int var0, String var1);

   public static final native int string_list_doSize(long var0, string_list var2);

   public static final native int string_list_doPreviousIndex(long var0, string_list var2, long var3, string_list.Iterator var5);

   public static final native int string_list_doNextIndex(long var0, string_list var2, long var3, string_list.Iterator var5);

   public static final native boolean string_list_doHasNext(long var0, string_list var2, long var3, string_list.Iterator var5);

   public static final native void delete_string_list(long var0);

   public static final native int CandidateListContext_selection_get(long var0, CandidateListContext var2);

   public static final native long CandidateListContext_candidates_get(long var0, CandidateListContext var2);

   public static final native void delete_CandidateListContext(long var0);

   public static final native void PreEditRect_x_set(long var0, PreEditRect var2, int var3);

   public static final native int PreEditRect_x_get(long var0, PreEditRect var2);

   public static final native void PreEditRect_y_set(long var0, PreEditRect var2, int var3);

   public static final native int PreEditRect_y_get(long var0, PreEditRect var2);

   public static final native void PreEditRect_width_set(long var0, PreEditRect var2, int var3);

   public static final native int PreEditRect_width_get(long var0, PreEditRect var2);

   public static final native void PreEditRect_height_set(long var0, PreEditRect var2, int var3);

   public static final native int PreEditRect_height_get(long var0, PreEditRect var2);

   public static final native long new_PreEditRect();

   public static final native void delete_PreEditRect(long var0);

   public static final native int PreEditContext_selStart_get(long var0, PreEditContext var2);

   public static final native int PreEditContext_selEnd_get(long var0, PreEditContext var2);

   public static final native String PreEditContext_content_get(long var0, PreEditContext var2);

   public static final native void delete_PreEditContext(long var0);

   public static final native String InputContext_Version_get();

   public static final native void delete_InputContext(long var0);

   public static final native int InputContext_getInputMode(long var0, InputContext var2);

   public static final native void InputContext_setPreEditRect(long var0, InputContext var2, long var3, PreEditRect var5);

   public static final native long InputContext_getPreEditRect(long var0, InputContext var2);

   public static final native void InputContext_setActivated(long var0, InputContext var2, boolean var3);

   public static final native boolean InputContext_getActivated(long var0, InputContext var2);

   public static final native long InputContext_setCallback__SWIG_0(long var0, InputContext var2, long var3, PreEditCallback var5);

   public static final native long InputContext_setCallback__SWIG_1(long var0, InputContext var2, long var3, CommitCallback var5);

   public static final native long InputContext_setCallback__SWIG_2(long var0, InputContext var2, long var3, CandidateListCallback var5);

   public static final native long InputContext_setCallback__SWIG_3(long var0, InputContext var2, long var3, InputModeCallback var5);

   public static final native long CreateInputContextWin32__SWIG_0(long var0, int var2, boolean var3);

   public static final native long CreateInputContextWin32__SWIG_1(long var0, int var2);

   public static void SwigDirector_PreEditCallbackImpl_call(PreEditCallbackImpl jself, int arg0, long arg1) {
      jself.call(CompositionState.swigToEnum(arg0), arg1 == 0L ? null : new PreEditContext(arg1, false));
   }

   public static void SwigDirector_CommitCallbackImpl_call(CommitCallbackImpl jself, String arg0) {
      jself.call(arg0);
   }

   public static void SwigDirector_CandidateListCallbackImpl_call(CandidateListCallbackImpl jself, int arg0, long arg1) {
      jself.call(CandidateListState.swigToEnum(arg0), arg1 == 0L ? null : new CandidateListContext(arg1, false));
   }

   public static void SwigDirector_InputModeCallbackImpl_call(InputModeCallbackImpl jself, int arg0) {
      jself.call(InputMode.swigToEnum(arg0));
   }

   private static final native void swig_module_init();

   static {
      swig_module_init();
   }
}
