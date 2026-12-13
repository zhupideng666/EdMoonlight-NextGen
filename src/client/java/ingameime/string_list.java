package ingameime;

import java.util.AbstractSequentialList;
import java.util.Collection;
import java.util.ListIterator;
import java.util.NoSuchElementException;

public class string_list extends AbstractSequentialList<String> {
   private transient long swigCPtr;
   protected transient boolean swigCMemOwn;

   protected string_list(long cPtr, boolean cMemoryOwn) {
      this.swigCMemOwn = cMemoryOwn;
      this.swigCPtr = cPtr;
   }

   protected static long getCPtr(string_list obj) {
      return obj == null ? 0L : obj.swigCPtr;
   }

   protected static long swigRelease(string_list obj) {
      long ptr = 0L;
      if (obj != null) {
         if (!obj.swigCMemOwn) {
            throw new RuntimeException("Cannot release ownership as memory is not owned");
         }

         ptr = obj.swigCPtr;
         obj.swigCMemOwn = false;
         obj.delete();
      }

      return ptr;
   }

   @Override
   protected void finalize() {
      this.delete();
   }

   public synchronized void delete() {
      if (this.swigCPtr != 0L) {
         if (this.swigCMemOwn) {
            this.swigCMemOwn = false;
            IngameIMEJNI.delete_string_list(this.swigCPtr);
         }

         this.swigCPtr = 0L;
      }
   }

   public string_list(Collection c) {
      this();
      ListIterator<String> it = this.listIterator(0);

      for (Object o : c) {
         it.add((String)o);
      }
   }

   @Override
   public int size() {
      return this.doSize();
   }

   public boolean add(String value) {
      this.addLast(value);
      return true;
   }

   @Override
   public ListIterator<String> listIterator(int index) {
      return (new ListIterator<String>() {
         private string_list.Iterator pos;
         private string_list.Iterator last;

         private ListIterator<String> init(int index) {
            if (index >= 0 && index <= string_list.this.size()) {
               this.pos = string_list.this.begin();
               this.pos = this.pos.advance_unchecked(index);
               return this;
            } else {
               throw new IndexOutOfBoundsException("Index: " + index);
            }
         }

         public void add(String v) {
            this.last = string_list.this.insert(this.pos, v);
         }

         public void set(String v) {
            if (null == this.last) {
               throw new IllegalStateException();
            } else {
               this.last.set_unchecked(v);
            }
         }

         @Override
         public void remove() {
            if (null == this.last) {
               throw new IllegalStateException();
            } else {
               string_list.this.remove(this.last);
               this.last = null;
            }
         }

         @Override
         public int previousIndex() {
            return string_list.this.doPreviousIndex(this.pos);
         }

         @Override
         public int nextIndex() {
            return string_list.this.doNextIndex(this.pos);
         }

         public String previous() {
            if (this.previousIndex() < 0) {
               throw new NoSuchElementException();
            } else {
               this.last = this.pos;
               this.pos = this.pos.previous_unchecked();
               return this.last.deref_unchecked();
            }
         }

         public String next() {
            if (!this.hasNext()) {
               throw new NoSuchElementException();
            } else {
               this.last = this.pos;
               this.pos = this.pos.next_unchecked();
               return this.last.deref_unchecked();
            }
         }

         @Override
         public boolean hasPrevious() {
            return this.previousIndex() != -1;
         }

         @Override
         public boolean hasNext() {
            return string_list.this.doHasNext(this.pos);
         }
      }).init(index);
   }

   public string_list() {
      this(IngameIMEJNI.new_string_list__SWIG_0(), true);
   }

   public string_list(string_list other) {
      this(IngameIMEJNI.new_string_list__SWIG_1(getCPtr(other), other), true);
   }

   @Override
   public boolean isEmpty() {
      return IngameIMEJNI.string_list_isEmpty(this.swigCPtr, this);
   }

   @Override
   public void clear() {
      IngameIMEJNI.string_list_clear(this.swigCPtr, this);
   }

   public string_list.Iterator remove(string_list.Iterator pos) {
      return new string_list.Iterator(IngameIMEJNI.string_list_remove(this.swigCPtr, this, string_list.Iterator.getCPtr(pos), pos), true);
   }

  // Java 21 的 SequencedCollection 要求 removeLast/removeFirst 返回元素（SWIG 生成时是 void）
   @Override
   public String removeLast() {
      String last = this.getLast();
      IngameIMEJNI.string_list_removeLast(this.swigCPtr, this);
      return last;
   }

   @Override
   public String removeFirst() {
      String first = this.getFirst();
      IngameIMEJNI.string_list_removeFirst(this.swigCPtr, this);
      return first;
   }

   public void addLast(String value) {
      IngameIMEJNI.string_list_addLast(this.swigCPtr, this, value);
   }

   public void addFirst(String value) {
      IngameIMEJNI.string_list_addFirst(this.swigCPtr, this, value);
   }

   private string_list.Iterator begin() {
      return new string_list.Iterator(IngameIMEJNI.string_list_begin(this.swigCPtr, this), true);
   }

   public string_list.Iterator end() {
      return new string_list.Iterator(IngameIMEJNI.string_list_end(this.swigCPtr, this), true);
   }

   private string_list.Iterator insert(string_list.Iterator pos, String value) {
      return new string_list.Iterator(IngameIMEJNI.string_list_insert(this.swigCPtr, this, string_list.Iterator.getCPtr(pos), pos, value), true);
   }

   public string_list(int count, String value) {
      this(IngameIMEJNI.new_string_list__SWIG_2(count, value), true);
   }

   private int doSize() {
      return IngameIMEJNI.string_list_doSize(this.swigCPtr, this);
   }

   private int doPreviousIndex(string_list.Iterator pos) {
      return IngameIMEJNI.string_list_doPreviousIndex(this.swigCPtr, this, string_list.Iterator.getCPtr(pos), pos);
   }

   private int doNextIndex(string_list.Iterator pos) {
      return IngameIMEJNI.string_list_doNextIndex(this.swigCPtr, this, string_list.Iterator.getCPtr(pos), pos);
   }

   private boolean doHasNext(string_list.Iterator pos) {
      return IngameIMEJNI.string_list_doHasNext(this.swigCPtr, this, string_list.Iterator.getCPtr(pos), pos);
   }

   public static class Iterator {
      private transient long swigCPtr;
      protected transient boolean swigCMemOwn;

      protected Iterator(long cPtr, boolean cMemoryOwn) {
         this.swigCMemOwn = cMemoryOwn;
         this.swigCPtr = cPtr;
      }

      protected static long getCPtr(string_list.Iterator obj) {
         return obj == null ? 0L : obj.swigCPtr;
      }

      protected static long swigRelease(string_list.Iterator obj) {
         long ptr = 0L;
         if (obj != null) {
            if (!obj.swigCMemOwn) {
               throw new RuntimeException("Cannot release ownership as memory is not owned");
            }

            ptr = obj.swigCPtr;
            obj.swigCMemOwn = false;
            obj.delete();
         }

         return ptr;
      }

      @Override
      protected void finalize() {
         this.delete();
      }

      public synchronized void delete() {
         if (this.swigCPtr != 0L) {
            if (this.swigCMemOwn) {
               this.swigCMemOwn = false;
               IngameIMEJNI.delete_string_list_Iterator(this.swigCPtr);
            }

            this.swigCPtr = 0L;
         }
      }

      public void set_unchecked(String v) {
         IngameIMEJNI.string_list_Iterator_set_unchecked(this.swigCPtr, this, v);
      }

      public string_list.Iterator next_unchecked() {
         return new string_list.Iterator(IngameIMEJNI.string_list_Iterator_next_unchecked(this.swigCPtr, this), true);
      }

      public string_list.Iterator previous_unchecked() {
         return new string_list.Iterator(IngameIMEJNI.string_list_Iterator_previous_unchecked(this.swigCPtr, this), true);
      }

      public String deref_unchecked() {
         return IngameIMEJNI.string_list_Iterator_deref_unchecked(this.swigCPtr, this);
      }

      public string_list.Iterator advance_unchecked(long index) {
         return new string_list.Iterator(IngameIMEJNI.string_list_Iterator_advance_unchecked(this.swigCPtr, this, index), true);
      }
   }
}
