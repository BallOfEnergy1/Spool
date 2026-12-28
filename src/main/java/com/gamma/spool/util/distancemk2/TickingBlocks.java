package com.gamma.spool.util.distancemk2;

import java.util.AbstractList;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicIntegerArray;

import net.minecraft.world.NextTickListEntry;

import it.unimi.dsi.fastutil.Hash;
import it.unimi.dsi.fastutil.objects.Object2IntOpenCustomHashMap;

/**
 * The block updates of the current tick which haven't run yet. Nothing can be added to it, which allows any number of
 * threads to look up and remove entries without a lock.
 */
public final class TickingBlocks extends AbstractList<NextTickListEntry> {

    /** Same as {@link NextTickListEntry#equals}, but its own hash is the same for every 16th block on the X axis. */
    private static final Hash.Strategy<NextTickListEntry> BY_POSITION = new Hash.Strategy<>() {

        @Override
        public int hashCode(NextTickListEntry entry) {
            return (entry.xCoord * 31 + entry.zCoord) * 257 + entry.yCoord;
        }

        @Override
        public boolean equals(NextTickListEntry a, NextTickListEntry b) {
            return Objects.equals(a, b);
        }
    };

    private final NextTickListEntry[] entries;
    /** The first index of every position. Never changes after the constructor, like {@link #nextEqual}. */
    private final Object2IntOpenCustomHashMap<NextTickListEntry> indices;
    /** The same block can be in here more than once, this has the index of the next one or -1. */
    private final int[] nextEqual;
    /** 1 for every entry which has been removed. */
    private final AtomicIntegerArray removed;

    public TickingBlocks(List<NextTickListEntry> list) {
        entries = list.toArray(new NextTickListEntry[0]);
        indices = new Object2IntOpenCustomHashMap<>(entries.length, BY_POSITION);
        indices.defaultReturnValue(-1);
        nextEqual = new int[entries.length];
        for (int i = entries.length - 1; i >= 0; i--) nextEqual[i] = indices.put(entries[i], i);
        removed = new AtomicIntegerArray(entries.length);
    }

    @Override
    public boolean contains(Object o) {
        if (!(o instanceof NextTickListEntry entry)) return false;
        for (int i = indices.getInt(entry); i != -1; i = nextEqual[i]) if (removed.get(i) == 0) return true;
        return false;
    }

    @Override
    public boolean remove(Object o) {
        if (!(o instanceof NextTickListEntry entry)) return false;
        for (int i = indices.getInt(entry); i != -1; i = nextEqual[i]) if (removed.compareAndSet(i, 0, 1)) return true;
        return false;
    }

    @Override
    public void clear() {
        for (int i = 0; i < entries.length; i++) removed.set(i, 1);
    }

    @Override
    public int size() {
        int size = 0;
        for (int i = 0; i < entries.length; i++) if (removed.get(i) == 0) size++;
        return size;
    }

    @Override
    public NextTickListEntry get(int index) {
        for (int i = 0; i < entries.length; i++) if (removed.get(i) == 0 && index-- == 0) return entries[i];
        throw new IndexOutOfBoundsException();
    }

    @Override
    public Iterator<NextTickListEntry> iterator() {
        return new Iterator<>() {

            private int next = skipRemoved(0);
            private int last = -1;

            @Override
            public boolean hasNext() {
                return next < entries.length;
            }

            @Override
            public NextTickListEntry next() {
                if (next >= entries.length) throw new NoSuchElementException();
                last = next;
                next = skipRemoved(next + 1);
                return entries[last];
            }

            @Override
            public void remove() {
                if (last == -1) throw new IllegalStateException();
                removed.set(last, 1);
                last = -1;
            }
        };
    }

    private int skipRemoved(int index) {
        while (index < entries.length && removed.get(index) != 0) index++;
        return index;
    }
}
