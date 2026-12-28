package com.gamma.spool.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

import net.minecraft.tileentity.TileEntity;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A synchronized list (on itself), where {@link #isEmpty} and {@link #find} don't need the lock. The world checks this
 * list on every tile entity lookup. It's nearly always empty, but some tile entities add themselves again every tick,
 * and going through all of them for every lookup would make all distance threads wait for each other.
 * <p>
 * Tile entities are found by the position they had when they were added. {@link #onMoved} has to be called if that
 * changes, which is the case for every new one: the world adds them before their chunk gives them their position.
 */
public class AddedTileEntityList extends ArrayList<TileEntity> {

    private static final int MIN_BUCKETS = 64;
    private static final int MAX_KEPT_BUCKETS = 4096;

    /** Never changes, apart from what comes after it. Those are in the same order as in the list. */
    private static final class Node {

        private final int x, y, z;
        private final TileEntity tile;
        private volatile Node next;

        private Node(TileEntity tile) {
            this.x = tile.xCoord;
            this.y = tile.yCoord;
            this.z = tile.zCoord;
            this.tile = tile;
        }

        private boolean isAt(int x, int y, int z) {
            return this.x == x && this.y == y && this.z == z;
        }
    }

    private volatile boolean empty = true;

    /** Read without the lock, only changed with it. The length is always a power of two. */
    private volatile AtomicReferenceArray<Node> buckets = new AtomicReferenceArray<>(MIN_BUCKETS);
    /** Only used with the lock. */
    private final Map<TileEntity, Node> nodes = new IdentityHashMap<>();

    /** @return the first valid tile entity at this position, or null. Doesn't need the lock. */
    @Nullable
    public TileEntity find(int x, int y, int z) {
        if (empty) return null;
        AtomicReferenceArray<Node> buckets = this.buckets;
        for (Node node = buckets.get(bucket(buckets, x, y, z)); node != null; node = node.next)
            if (node.isAt(x, y, z) && !node.tile.isInvalid()) return node.tile;
        return null;
    }

    /** Invalidates and removes everything at this position. */
    public void invalidateAt(int x, int y, int z) {
        if (empty) return;
        TileEntity tile;
        while ((tile = findAny(x, y, z)) != null) {
            tile.invalidate(); // Without the lock, this can be the code of any mod.
            removeSame(tile);
        }
    }

    /** Has to be called after the position of any tile entity was changed, whether it's in this list or not. */
    public void onMoved(TileEntity tile) {
        if (empty) return;
        synchronized (this) {
            Node node = nodes.get(tile);
            if (node == null || node.isAt(tile.xCoord, tile.yCoord, tile.zCoord)) return;
            // In this order, so that it can be found at all times.
            link(tile);
            unlink(node);
        }
    }

    @Nullable
    private TileEntity findAny(int x, int y, int z) {
        AtomicReferenceArray<Node> buckets = this.buckets;
        for (Node node = buckets.get(bucket(buckets, x, y, z)); node != null; node = node.next)
            if (node.isAt(x, y, z)) return node.tile;
        return null;
    }

    /** @param index where it should be, unless the list was changed in the meantime */
    private synchronized void removeOne(TileEntity tile, int index) {
        if (index >= super.size() || super.get(index) != tile) {
            index = 0;
            while (index < super.size() && super.get(index) != tile) index++;
            if (index == super.size()) return;
        }
        remove(index);
    }

    private synchronized void removeSame(TileEntity tile) {
        for (int i = super.size() - 1; i >= 0; i--) if (super.get(i) == tile) super.remove(i);
        Node node = nodes.remove(tile);
        if (node != null) unlink(node);
        empty = super.isEmpty();
    }

    private static int bucket(AtomicReferenceArray<Node> buckets, int x, int y, int z) {
        int hash = (x * 31 + z) * 31 + y;
        hash *= 0x9E3779B9;
        return (hash ^ hash >>> 16) & buckets.length() - 1;
    }

    private void link(TileEntity tile) {
        AtomicReferenceArray<Node> buckets = this.buckets;
        Node added = new Node(tile);
        nodes.put(tile, added);
        append(buckets, added);
        if (nodes.size() > buckets.length()) rebuild();
    }

    private static void append(AtomicReferenceArray<Node> buckets, Node added) {
        int bucket = bucket(buckets, added.x, added.y, added.z);
        Node last = buckets.get(bucket);
        if (last == null) {
            buckets.set(bucket, added);
            return;
        }
        while (last.next != null) last = last.next;
        last.next = added;
    }

    private void unlink(Node node) {
        AtomicReferenceArray<Node> buckets = this.buckets;
        int bucket = bucket(buckets, node.x, node.y, node.z);
        Node previous = buckets.get(bucket);
        if (previous == node) {
            buckets.set(bucket, node.next);
            return;
        }
        while (previous != null && previous.next != node) previous = previous.next;
        if (previous != null) previous.next = node.next;
    }

    /** For all changes which are too rare to be worth their own code. */
    private void rebuild() {
        int size = super.size();
        int length = MIN_BUCKETS;
        while (length < size * 2) length *= 2;
        AtomicReferenceArray<Node> buckets = new AtomicReferenceArray<>(length);
        nodes.clear();
        for (int i = 0; i < size; i++) {
            TileEntity tile = super.get(i);
            if (tile == null || nodes.containsKey(tile)) continue;
            Node node = new Node(tile);
            nodes.put(tile, node);
            append(buckets, node);
        }
        this.buckets = buckets;
        empty = size == 0;
    }

    @Override
    public boolean isEmpty() {
        return empty;
    }

    @SuppressWarnings("EmptyMethod") // synchronized
    @Override
    public synchronized int size() {
        return super.size();
    }

    @Override
    public synchronized TileEntity get(int index) {
        return super.get(index);
    }

    @Override
    public synchronized boolean contains(Object o) {
        return super.contains(o);
    }

    @Override
    public synchronized boolean add(TileEntity tile) {
        super.add(tile);
        if (tile != null && !nodes.containsKey(tile)) link(tile);
        empty = false;
        return true;
    }

    @Override
    public synchronized void add(int index, TileEntity tile) {
        super.add(index, tile);
        rebuild();
    }

    @Override
    public synchronized TileEntity set(int index, TileEntity tile) {
        TileEntity old = super.set(index, tile);
        rebuild();
        return old;
    }

    @Override
    public synchronized boolean addAll(Collection<? extends TileEntity> c) {
        boolean changed = super.addAll(c);
        if (changed) rebuild();
        return changed;
    }

    @Override
    public synchronized boolean addAll(int index, Collection<? extends TileEntity> c) {
        boolean changed = super.addAll(index, c);
        if (changed) rebuild();
        return changed;
    }

    @Override
    public synchronized TileEntity remove(int index) {
        TileEntity tile = super.remove(index);
        rebuild();
        return tile;
    }

    @Override
    public synchronized boolean remove(Object o) {
        boolean changed = super.remove(o);
        if (changed) rebuild();
        return changed;
    }

    @Override
    public synchronized boolean removeAll(Collection<?> c) {
        boolean changed = super.removeAll(c);
        if (changed) rebuild();
        return changed;
    }

    @Override
    public synchronized boolean retainAll(Collection<?> c) {
        boolean changed = super.retainAll(c);
        if (changed) rebuild();
        return changed;
    }

    @Override
    public synchronized boolean removeIf(Predicate<? super TileEntity> filter) {
        boolean changed = super.removeIf(filter);
        if (changed) rebuild();
        return changed;
    }

    @Override
    protected synchronized void removeRange(int fromIndex, int toIndex) {
        super.removeRange(fromIndex, toIndex);
        rebuild();
    }

    @Override
    public synchronized void replaceAll(UnaryOperator<TileEntity> operator) {
        super.replaceAll(operator);
        rebuild();
    }

    @Override
    public synchronized void sort(Comparator<? super TileEntity> c) {
        super.sort(c);
        rebuild();
    }

    @Override
    public synchronized void clear() {
        super.clear();
        empty = true;
        if (nodes.isEmpty()) return;
        nodes.clear();
        int length = buckets.length();
        buckets = new AtomicReferenceArray<>(length <= MAX_KEPT_BUCKETS ? length : MIN_BUCKETS);
    }

    /** Goes over a copy, so other threads can add something in the meantime. */
    @NotNull
    @Override
    public Iterator<TileEntity> iterator() {
        if (empty) return Collections.emptyIterator();
        TileEntity[] tiles = toArray(new TileEntity[0]);
        return new Iterator<>() {

            private int next = 0;
            private int removed = 0;
            private boolean removable = false;

            @Override
            public boolean hasNext() {
                return next < tiles.length;
            }

            @Override
            public TileEntity next() {
                if (next >= tiles.length) throw new java.util.NoSuchElementException();
                removable = true;
                return tiles[next++];
            }

            @Override
            public void remove() {
                if (!removable) throw new IllegalStateException();
                removable = false;
                removeOne(tiles[next - 1], next - 1 - removed++);
            }
        };
    }

    @SuppressWarnings("EmptyMethod") // synchronized
    @NotNull
    @Override
    public synchronized Object[] toArray() {
        return super.toArray();
    }

    @Override
    public synchronized <T> T[] toArray(T[] a) {
        return super.toArray(a);
    }
}
