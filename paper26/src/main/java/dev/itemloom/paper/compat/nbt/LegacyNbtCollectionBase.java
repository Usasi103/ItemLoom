package dev.itemloom.paper.compat.nbt;

import java.util.*;
import net.minecraft.nbt.*;

/** List-backed base for {@link LegacyNbt.CollectionValue}. */
abstract class LegacyNbtCollectionBase<E> extends LegacyNbt implements List<E> {
    LegacyNbtCollectionBase(int type, Tag scalar) {
        super(type, scalar);
    }

    public abstract E get(int index);

    public abstract int size();

    public abstract E set(int index, E value);

    public abstract void add(int index, E value);

    public abstract E remove(int index);

    private List<E> view() {
        return new AbstractList<>() {
            @Override
            public E get(int index) {
                return LegacyNbtCollectionBase.this.get(index);
            }

            @Override
            public int size() {
                return LegacyNbtCollectionBase.this.size();
            }

            @Override
            public E set(int index, E value) {
                return LegacyNbtCollectionBase.this.set(index, value);
            }

            @Override
            public void add(int index, E value) {
                LegacyNbtCollectionBase.this.add(index, value);
            }

            @Override
            public boolean addAll(Collection<? extends E> values) {
                return LegacyNbtCollectionBase.this.addAll(values);
            }

            @Override
            public boolean addAll(int index, Collection<? extends E> values) {
                return LegacyNbtCollectionBase.this.addAll(index, values);
            }

            @Override
            public E remove(int index) {
                return LegacyNbtCollectionBase.this.remove(index);
            }
        };
    }

    @Override
    public boolean add(E value) {
        add(size(), value);
        return true;
    }

    @Override
    public boolean isEmpty() {
        return size() == 0;
    }

    @Override
    public boolean contains(Object value) {
        return indexOf(value) >= 0;
    }

    @Override
    public Iterator<E> iterator() {
        return view().iterator();
    }

    @Override
    public ListIterator<E> listIterator() {
        return listIterator(0);
    }

    @Override
    public ListIterator<E> listIterator(int index) {
        return view().listIterator(index);
    }

    @Override
    public List<E> subList(int start, int end) {
        return view().subList(start, end);
    }

    @Override
    public Object[] toArray() {
        return view().toArray();
    }

    @Override
    public <T> T[] toArray(T[] target) {
        return view().toArray(target);
    }

    @Override
    public boolean remove(Object value) {
        int index = indexOf(value);
        if (index < 0) return false;
        remove(index);
        return true;
    }

    @Override
    public boolean containsAll(Collection<?> values) {
        return view().containsAll(values);
    }

    @Override
    public boolean addAll(Collection<? extends E> values) {
        return addAll(size(), values);
    }

    @Override
    public boolean addAll(int index, Collection<? extends E> values) {
        Objects.checkIndex(index, size() + 1);
        boolean changed = false;
        for (E value : values) {
            add(index++, value);
            changed = true;
        }
        return changed;
    }

    @Override
    public boolean removeAll(Collection<?> values) {
        return view().removeAll(values);
    }

    @Override
    public boolean retainAll(Collection<?> values) {
        return view().retainAll(values);
    }

    @Override
    public void clear() {
        view().clear();
    }

    @Override
    public int indexOf(Object value) {
        return view().indexOf(value);
    }

    @Override
    public int lastIndexOf(Object value) {
        return view().lastIndexOf(value);
    }
}
