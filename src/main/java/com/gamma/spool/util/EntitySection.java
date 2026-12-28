package com.gamma.spool.util;

import java.util.AbstractList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.RandomAccess;

import net.minecraft.entity.Entity;

/**
 * The entities in one section of a chunk. Every lookup of nearby entities reads all of them, one by one, while they
 * rarely change. So this copies the array for every change, and reading doesn't need any lock.
 */
public final class EntitySection extends AbstractList<Entity> implements RandomAccess {

    private static final Entity[] EMPTY = new Entity[0];

    private volatile Entity[] entities = EMPTY;

    @Override
    public int size() {
        return entities.length;
    }

    @Override
    public Entity get(int index) {
        return entities[index];
    }

    @Override
    public Object[] toArray() {
        Entity[] current = entities;
        return Arrays.copyOf(current, current.length, Object[].class);
    }

    @Override
    public int indexOf(Object entity) {
        Entity[] current = entities;
        for (int i = 0; i < current.length; i++) if (current[i].equals(entity)) return i;
        return -1;
    }

    /** Goes through the entities which are in it now, no matter what other threads do. */
    @Override
    public Iterator<Entity> iterator() {
        Entity[] current = entities;
        return new Iterator<>() {

            private int next = 0;

            @Override
            public boolean hasNext() {
                return next < current.length;
            }

            @Override
            public Entity next() {
                if (next >= current.length) throw new NoSuchElementException();
                return current[next++];
            }

            @Override
            public void remove() {
                if (next == 0) throw new IllegalStateException();
                EntitySection.this.remove(current[next - 1]);
            }
        };
    }

    @Override
    public boolean add(Entity entity) {
        synchronized (this) {
            Entity[] old = entities;
            Entity[] updated = Arrays.copyOf(old, old.length + 1);
            updated[old.length] = entity;
            entities = updated;
        }
        return true;
    }

    @Override
    public void add(int index, Entity entity) {
        synchronized (this) {
            Entity[] old = entities;
            if (index < 0 || index > old.length) throw new IndexOutOfBoundsException("Index: " + index);
            Entity[] updated = Arrays.copyOf(old, old.length + 1);
            System.arraycopy(old, index, updated, index + 1, old.length - index);
            updated[index] = entity;
            entities = updated;
        }
    }

    @Override
    public Entity set(int index, Entity entity) {
        synchronized (this) {
            Entity[] updated = entities.clone();
            Entity previous = updated[index];
            updated[index] = entity;
            entities = updated;
            return previous;
        }
    }

    @Override
    public Entity remove(int index) {
        synchronized (this) {
            Entity[] old = entities;
            Entity removed = old[index];
            if (old.length == 1) {
                entities = EMPTY;
                return removed;
            }
            Entity[] updated = new Entity[old.length - 1];
            System.arraycopy(old, 0, updated, 0, index);
            System.arraycopy(old, index + 1, updated, index, updated.length - index);
            entities = updated;
            return removed;
        }
    }

    @Override
    public boolean remove(Object entity) {
        synchronized (this) {
            int index = indexOf(entity);
            if (index < 0) return false;
            remove(index);
            return true;
        }
    }

    @Override
    public void clear() {
        synchronized (this) {
            entities = EMPTY;
        }
    }
}
