package com.gamma.spool.util.distancemk2;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.jetbrains.annotations.Nullable;

import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.LongArrayList;

/**
 * Connections of mods between places which aren't next to each other, for example the networks of AE2. Both ends use
 * the
 * same data without any locks, so they must never be ticked at the same time: linked chunks share a region, and linked
 * dimensions take turns.
 * <p>
 * Links can be added and removed by any thread at any time, but what the dimensions follow only changes in
 * {@link #update}, between two ticks. So a link which is removed while the dimensions are ticking still counts until
 * they are done, and everything which happens while it is being taken apart is safe as well. New links have to be made
 * while nothing is ticking, see {@link #isTicking}.
 */
public final class WorldLinks {

    /**
     * One connection between two chunks. If its owner is never told that the connection is gone, for example because
     * its
     * dimension was unloaded, then the link disappears together with the owner.
     */
    public static final class Link extends WeakReference<Object> {

        private final int dimensionA, dimensionB;
        private final long chunkA, chunkB;

        private Link(Object owner, int dimensionA, long chunkA, int dimensionB, long chunkB) {
            super(owner, ABANDONED);
            this.dimensionA = dimensionA;
            this.chunkA = chunkA;
            this.dimensionB = dimensionB;
            this.chunkB = chunkB;
        }
    }

    /** Finds links which can change every tick. Called on the server thread, while nothing is ticking. */
    public interface Source {

        void collect(Collection<Link> links);
    }

    /** What the dimensions follow during a tick, this never changes. */
    private static final class State {

        /** Dimension to pairs of chunks which have to share a region. */
        private final Int2ObjectMap<LongArrayList> chunks = new Int2ObjectOpenHashMap<>();
        /** Dimension to its group, only has dimensions which are linked to another one. */
        private final Int2IntMap groups = new Int2IntOpenHashMap();
    }

    private static final State EMPTY = new State();

    private static final ReferenceQueue<Object> ABANDONED = new ReferenceQueue<>();
    private static final Set<Link> links = ConcurrentHashMap.newKeySet();
    private static volatile boolean changed = false;

    private static volatile Source source = null;
    // Only used by the server thread.
    private static List<Link> temporary = new ArrayList<>();
    private static boolean hadTemporary = false;

    private static volatile State state = EMPTY;
    private static volatile boolean ticking = false;

    private WorldLinks() {}

    /** @return the link, or null if these are so close to each other that they always share a region anyway */
    @Nullable
    public static Link create(Object owner, int dimensionA, int xA, int zA, int dimensionB, int xB, int zB) {
        if (dimensionA == dimensionB && Math.abs(xA - xB) <= RegionMap.MERGE_RADIUS
            && Math.abs(zA - zB) <= RegionMap.MERGE_RADIUS) return null;
        return new Link(owner, dimensionA, RegionMap.key(xA, zA), dimensionB, RegionMap.key(xB, zB));
    }

    public static void add(Link link) {
        links.add(link);
        changed = true;
    }

    public static void remove(Link link) {
        if (links.remove(link)) changed = true;
    }

    public static void setSource(Source newSource) {
        source = newSource;
    }

    /**
     * @return true if dimensions or regions could be ticking in parallel right now. New links must not be made then, as
     *         the other end could be ticking.
     */
    public static boolean isTicking() {
        return ticking;
    }

    public static void setTicking(boolean isTicking) {
        ticking = isTicking;
    }

    /** Must be called on the server thread before the dimensions start to tick. */
    public static void update() {
        Link abandoned;
        while ((abandoned = (Link) ABANDONED.poll()) != null) remove(abandoned);

        if (source != null) source.collect(temporary);
        boolean hasTemporary = !temporary.isEmpty();
        if (!changed && !hasTemporary && !hadTemporary) return;
        hadTemporary = hasTemporary;
        changed = false; // Before looking at them, so that none is missed.

        temporary.addAll(links);
        state = temporary.isEmpty() ? EMPTY : build(temporary);
        temporary.clear();
    }

    /** Must be called once the server is stopped, the next one in singleplayer has other worlds. */
    public static void clear() {
        links.clear();
        state = EMPTY;
        ticking = false;
        hadTemporary = false;
    }

    private static State build(List<Link> all) {
        State built = new State();
        Int2IntOpenHashMap parent = new Int2IntOpenHashMap();
        IntArrayList dimensions = new IntArrayList();
        for (Link link : all) {
            if (link.dimensionA == link.dimensionB) {
                addPair(built, link.dimensionA, link.chunkA, link.chunkB);
                continue;
            }
            if (!dimensions.contains(link.dimensionA)) dimensions.add(link.dimensionA);
            if (!dimensions.contains(link.dimensionB)) dimensions.add(link.dimensionB);
            join(parent, link.dimensionA, link.dimensionB);
        }
        for (int i = 0; i < dimensions.size(); i++) {
            int dimension = dimensions.getInt(i);
            built.groups.put(dimension, find(parent, dimension));
        }

        // Two places in a dimension can also be connected through other dimensions. Nobody knows here what is connected
        // inside of those, so this expects that everything is.
        for (int i = 0; i < dimensions.size(); i++) {
            int dimension = dimensions.getInt(i);
            parent.clear();
            for (Link link : all) {
                if (link.dimensionA != dimension && link.dimensionB != dimension)
                    join(parent, link.dimensionA, link.dimensionB);
            }
            Int2ObjectOpenHashMap<Long> first = new Int2ObjectOpenHashMap<>();
            for (Link link : all) {
                if (link.dimensionA == link.dimensionB) continue;
                boolean isA = link.dimensionA == dimension;
                if (!isA && link.dimensionB != dimension) continue;
                long chunk = isA ? link.chunkA : link.chunkB;
                int other = find(parent, isA ? link.dimensionB : link.dimensionA);
                Long known = first.get(other);
                if (known == null) first.put(other, (Long) chunk);
                else if (known != chunk) addPair(built, dimension, known, chunk);
            }
        }
        return built;
    }

    private static void addPair(State built, int dimension, long a, long b) {
        LongArrayList pairs = built.chunks.get(dimension);
        if (pairs == null) built.chunks.put(dimension, pairs = new LongArrayList());
        pairs.add(a);
        pairs.add(b);
    }

    private static int find(Int2IntOpenHashMap parent, int dimension) {
        while (parent.containsKey(dimension)) dimension = parent.get(dimension);
        return dimension;
    }

    private static void join(Int2IntOpenHashMap parent, int a, int b) {
        a = find(parent, a);
        b = find(parent, b);
        if (a != b) parent.put(a, b);
    }

    /** @return whether any dimensions have to take turns this tick */
    public static boolean hasGroups() {
        return !state.groups.isEmpty();
    }

    /** @return a number which is the same for all dimensions which must not tick at the same time */
    public static int groupOf(int dimension) {
        Int2IntMap groups = state.groups;
        return groups.containsKey(dimension) ? groups.get(dimension) : dimension;
    }

    /** @return whether any chunks in this dimension have to share a region this tick */
    static boolean hasLinkedChunks(int dimension) {
        return state.chunks.containsKey(dimension);
    }

    /** Must only be called while nothing in this dimension is ticking. */
    static void apply(int dimension, RegionMap regions) {
        LongArrayList pairs = state.chunks.get(dimension);
        if (pairs == null || regions.regionCount() < 2) return;
        for (int i = 0; i < pairs.size(); i += 2) regions.linkChunks(pairs.getLong(i), pairs.getLong(i + 1));
    }

    static int count() {
        return links.size();
    }
}
