package com.gamma.spool.util;

import java.util.Collection;
import java.util.Comparator;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.SortedSet;
import java.util.function.Consumer;

import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.NextTickListEntry;

import org.jetbrains.annotations.Nullable;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectAVLTreeSet;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;

// This class aims to fix the absolute monstrosity that is the `pendingTickListEntriesHashSet` and
// `pendingTickListEntriesTreeSet`
// fields in the WorldServer class by combining them into one access class.

// Thanks Mojank for making my life a living hell.

// Like in vanilla, every block (position and type) can only be in here once.
// Everything locks on this list, since blocks are scheduled by all kinds of threads.

@SuppressWarnings("NullableProblems")
public class PendingTickList implements SortedSet<NextTickListEntry> {

    // The entries by time.
    private final ObjectAVLTreeSet<NextTickListEntry> set = new ObjectAVLTreeSet<>();

    // The same entries by chunk (Hodgepodge) and block. NextTickListEntry compares the block in equals and hashCode,
    // but the time and ID in compareTo, so only this one can tell if a block is already scheduled.
    private final Long2ObjectOpenHashMap<ObjectOpenHashSet<NextTickListEntry>> byChunk = new Long2ObjectOpenHashMap<>();

    @Nullable
    private ObjectOpenHashSet<NextTickListEntry> getChunk(NextTickListEntry entry) {
        return byChunk.get(ChunkCoordIntPair.chunkXZ2Int(entry.xCoord >> 4, entry.zCoord >> 4));
    }

    @Override
    public synchronized int size() {
        return set.size();
    }

    @Override
    public synchronized boolean isEmpty() {
        return set.isEmpty();
    }

    @Override
    public synchronized void forEach(Consumer<? super NextTickListEntry> action) {
        set.forEach(action);
    }

    @Override
    public synchronized boolean contains(Object o) {
        if (!(o instanceof NextTickListEntry entry)) return false;
        final ObjectOpenHashSet<NextTickListEntry> chunk = getChunk(entry);
        return chunk != null && chunk.contains(entry);
    }

    /** Goes over a copy, so other threads can keep changing the list. */
    @Override
    public Iterator<NextTickListEntry> iterator() {
        final NextTickListEntry[] entries = toArray(new NextTickListEntry[0]);
        return new Iterator<>() {

            private int next = 0;

            @Override
            public boolean hasNext() {
                return next < entries.length;
            }

            @Override
            public NextTickListEntry next() {
                if (next >= entries.length) throw new NoSuchElementException();
                return entries[next++];
            }

            @Override
            public void remove() {
                if (next == 0) throw new IllegalStateException();
                PendingTickList.this.remove(entries[next - 1]);
            }
        };
    }

    @Override
    public synchronized Object[] toArray() {
        return set.toArray();
    }

    @Override
    public synchronized <T> T[] toArray(T[] a) {
        return set.toArray(a);
    }

    /** @return false if this block is already scheduled, in which case it keeps its old time. */
    @Override
    public synchronized boolean add(NextTickListEntry entry) {
        final long key = ChunkCoordIntPair.chunkXZ2Int(entry.xCoord >> 4, entry.zCoord >> 4);
        if (!byChunk.computeIfAbsent(key, _ -> new ObjectOpenHashSet<>())
            .add(entry)) return false;
        return set.add(entry);
    }

    @Override
    public synchronized boolean remove(Object o) {
        if (!(o instanceof NextTickListEntry entry)) return false;
        final ObjectOpenHashSet<NextTickListEntry> chunk = getChunk(entry);
        // The one in here can have a different time.
        final NextTickListEntry present = chunk == null ? null : chunk.get(entry);
        if (present == null) return false;
        chunk.remove(present);
        if (chunk.isEmpty()) byChunk.remove(ChunkCoordIntPair.chunkXZ2Int(entry.xCoord >> 4, entry.zCoord >> 4));
        return set.remove(present);
    }

    /**
     * Maximums are exclusive.
     *
     * @return the entries in this area in no particular order, or null if there are none
     */
    @Nullable
    public synchronized ObjectArrayList<NextTickListEntry> getInArea(int minX, int minZ, int maxX, int maxZ,
        boolean remove) {
        ObjectArrayList<NextTickListEntry> result = null;
        for (int chunkX = minX >> 4; chunkX <= maxX - 1 >> 4; chunkX++) {
            for (int chunkZ = minZ >> 4; chunkZ <= maxZ - 1 >> 4; chunkZ++) {
                final long key = ChunkCoordIntPair.chunkXZ2Int(chunkX, chunkZ);
                final ObjectOpenHashSet<NextTickListEntry> chunk = byChunk.get(key);
                if (chunk == null) continue;

                final Iterator<NextTickListEntry> iterator = chunk.iterator();
                while (iterator.hasNext()) {
                    final NextTickListEntry entry = iterator.next();
                    if (entry.xCoord < minX || entry.xCoord >= maxX || entry.zCoord < minZ || entry.zCoord >= maxZ)
                        continue;
                    if (remove) {
                        iterator.remove();
                        set.remove(entry);
                    }
                    if (result == null) result = new ObjectArrayList<>();
                    result.add(entry);
                }
                if (chunk.isEmpty()) byChunk.remove(key);
            }
        }
        return result;
    }

    @Override
    public synchronized boolean containsAll(Collection<?> c) {
        for (Object o : c) if (!contains(o)) return false;
        return true;
    }

    @Override
    public synchronized boolean addAll(Collection<? extends NextTickListEntry> c) {
        boolean changed = false;
        for (NextTickListEntry entry : c) changed |= add(entry);
        return changed;
    }

    @Override
    public synchronized boolean retainAll(Collection<?> c) {
        boolean changed = false;
        for (NextTickListEntry entry : toArray(new NextTickListEntry[0]))
            if (!c.contains(entry)) changed |= remove(entry);
        return changed;
    }

    @Override
    public synchronized boolean removeAll(Collection<?> c) {
        boolean changed = false;
        for (Object o : c) changed |= remove(o);
        return changed;
    }

    @Override
    public synchronized void clear() {
        set.clear();
        byChunk.clear();
    }

    @Override
    public Comparator<? super NextTickListEntry> comparator() {
        throw new UnsupportedOperationException("comparator on PendingTickList");
    }

    @Override
    public SortedSet<NextTickListEntry> subSet(NextTickListEntry fromElement, NextTickListEntry toElement) {
        throw new UnsupportedOperationException("subSet on PendingTickList");
    }

    @Override
    public SortedSet<NextTickListEntry> headSet(NextTickListEntry toElement) {
        throw new UnsupportedOperationException("headSet on PendingTickList");
    }

    @Override
    public SortedSet<NextTickListEntry> tailSet(NextTickListEntry fromElement) {
        throw new UnsupportedOperationException("tailSet on PendingTickList");
    }

    @Override
    public synchronized NextTickListEntry first() {
        return set.first();
    }

    @Override
    public synchronized NextTickListEntry last() {
        return set.last();
    }
}
