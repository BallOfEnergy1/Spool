package com.gamma.spool.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.ListIterator;
import java.util.Spliterator;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * An {@link ArrayList} where every thread sees its own contents. This is meant for scratch lists kept in a field, which
 * are cleared and refilled for each use; it has to be an {@link ArrayList} as that's the type of the field.
 */
public class ThreadLocalList<T> extends ArrayList<T> {

    private final transient ThreadLocal<ArrayList<T>> lists = ThreadLocal.withInitial(ArrayList::new);

    public ThreadLocalList() {
        super(0);
    }

    @Override
    public int size() {
        return lists.get()
            .size();
    }

    @Override
    public boolean isEmpty() {
        return lists.get()
            .isEmpty();
    }

    @Override
    public T get(int index) {
        return lists.get()
            .get(index);
    }

    @Override
    public T set(int index, T element) {
        return lists.get()
            .set(index, element);
    }

    @Override
    public boolean add(T element) {
        return lists.get()
            .add(element);
    }

    @Override
    public void add(int index, T element) {
        lists.get()
            .add(index, element);
    }

    @Override
    public boolean addAll(Collection<? extends T> c) {
        return lists.get()
            .addAll(c);
    }

    @Override
    public boolean addAll(int index, Collection<? extends T> c) {
        return lists.get()
            .addAll(index, c);
    }

    @Override
    public T remove(int index) {
        return lists.get()
            .remove(index);
    }

    @Override
    public boolean remove(Object o) {
        return lists.get()
            .remove(o);
    }

    @Override
    public boolean removeAll(Collection<?> c) {
        return lists.get()
            .removeAll(c);
    }

    @Override
    public boolean retainAll(Collection<?> c) {
        return lists.get()
            .retainAll(c);
    }

    @Override
    public boolean removeIf(Predicate<? super T> filter) {
        return lists.get()
            .removeIf(filter);
    }

    @Override
    public void replaceAll(UnaryOperator<T> operator) {
        lists.get()
            .replaceAll(operator);
    }

    @Override
    public void sort(Comparator<? super T> c) {
        lists.get()
            .sort(c);
    }

    @Override
    public void clear() {
        lists.get()
            .clear();
    }

    @Override
    public boolean contains(Object o) {
        return lists.get()
            .contains(o);
    }

    @Override
    public boolean containsAll(Collection<?> c) {
        return lists.get()
            .containsAll(c);
    }

    @Override
    public int indexOf(Object o) {
        return lists.get()
            .indexOf(o);
    }

    @Override
    public int lastIndexOf(Object o) {
        return lists.get()
            .lastIndexOf(o);
    }

    @Override
    public Iterator<T> iterator() {
        return lists.get()
            .iterator();
    }

    @Override
    public ListIterator<T> listIterator() {
        return lists.get()
            .listIterator();
    }

    @Override
    public ListIterator<T> listIterator(int index) {
        return lists.get()
            .listIterator(index);
    }

    @Override
    public List<T> subList(int fromIndex, int toIndex) {
        return lists.get()
            .subList(fromIndex, toIndex);
    }

    @Override
    public void forEach(Consumer<? super T> action) {
        lists.get()
            .forEach(action);
    }

    @Override
    public Spliterator<T> spliterator() {
        return lists.get()
            .spliterator();
    }

    @Override
    public Object[] toArray() {
        return lists.get()
            .toArray();
    }

    @Override
    public <A> A[] toArray(A[] a) {
        return lists.get()
            .toArray(a);
    }

    @Override
    public void ensureCapacity(int minCapacity) {
        lists.get()
            .ensureCapacity(minCapacity);
    }

    @Override
    public void trimToSize() {
        lists.get()
            .trimToSize();
    }

    @Override
    public Object clone() {
        return lists.get()
            .clone();
    }

    @Override
    public boolean equals(Object o) {
        return o == this || lists.get()
            .equals(o);
    }

    @Override
    public int hashCode() {
        return lists.get()
            .hashCode();
    }

    @Override
    public String toString() {
        return lists.get()
            .toString();
    }
}
