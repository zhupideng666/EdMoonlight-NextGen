package wtf.moonlight.util;

import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.util.Collection;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public final class FilteredArrayList<T, F> implements Iterable<F> {
   private final Function<? super T, ? extends F> mapper;
   private final Supplier<Comparator<F>> comparator;
   private final Collection<T> list;
   private List<F> filtered;

   public FilteredArrayList(@NotNull Collection<T> list, @NotNull Function<? super T, ? extends F> mapper, @Nullable Supplier<Comparator<F>> comparator) {
      this.mapper = mapper;
      this.comparator = comparator;
      this.list = list;
      this.update();
   }

   public void update() {
      this.filtered = new ObjectArrayList<>(this.list.size());

      for (T t : this.list) {
         F f = (F)this.mapper.apply(t);
         if (f != null) {
            this.filtered.add(f);
         }
      }

      this.sortFiltered();
   }

   public void add(T t) {
      if (!this.list.contains(t)) {
         this.list.add(t);
         F f = (F)this.mapper.apply(t);
         if (f != null) {
            this.filtered.add(f);
            this.sortFiltered();
         }
      }
   }

   public boolean remove(T t) {
      if (this.list.remove(t)) {
         F f = (F)this.mapper.apply(t);
         if (f != null) {
            this.filtered.remove(f);
         }

         return true;
      } else {
         return false;
      }
   }

   public void clear() {
      this.list.clear();
      this.filtered.clear();
   }

   public F get(int index) {
      return this.filtered.get(index);
   }

   public int indexOf(@NotNull T t) {
      F f = (F)this.mapper.apply(t);
      return f != null ? this.filtered.indexOf(f) : -1;
   }

   @NotNull
   public Stream<F> stream() {
      return this.filtered.stream();
   }

   @NotNull
   public List<F> subList(int fromIndex, int toIndex) {
      return this.filtered.subList(fromIndex, toIndex);
   }

   public int size() {
      return this.filtered.size();
   }

   public boolean isEmpty() {
      return this.size() < 1;
   }

   @NotNull
   public List<F> getFiltered() {
      return this.filtered;
   }

   @NotNull
   public Collection<T> getUnfiltered() {
      return this.list;
   }

   @NotNull
   @Override
   public Iterator<F> iterator() {
      return this.filtered.iterator();
   }

   private void sortFiltered() {
      if (this.comparator != null) {
         this.filtered.sort(this.comparator.get());
      }
   }

   @NotNull
   private Set<F> mapCollection(@NotNull Collection<? extends T> c) {
      Set<F> result = new ObjectOpenHashSet<>(c.size());

      for (T t : c) {
         F f = (F)this.mapper.apply(t);
         if (f != null) {
            result.add(f);
         }
      }

      return result;
   }
}
