package com.gamma.spool.util.concurrent;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Replaces a {@link LinkedHashMap} of another mod which many threads use at once, and which keeps the order in which
 * things were added. Looking something up needs no lock.
 * <p>
 * Going through the map is only possible while no other thread changes it, and it can't be changed through its views.
 */
public class OrderedConcurrentMap<K, V> extends ConcurrentHashMapAdapter<K, V> {

    private final Map<K, V> ordered = new LinkedHashMap<>();

    @Override
    public V put(K key, V value) {
        synchronized (ordered) {
            ordered.put(key, value);
            return map.put(key, value);
        }
    }

    @Override
    public V putIfAbsent(K key, V value) {
        synchronized (ordered) {
            V old = map.get(key);
            return old != null ? old : put(key, value);
        }
    }

    @Override
    public V remove(Object key) {
        if (key == null) return null;
        synchronized (ordered) {
            ordered.remove(key);
            return map.remove(key);
        }
    }

    @Override
    public boolean remove(Object key, Object value) {
        synchronized (ordered) {
            if (key == null || value == null || !value.equals(map.get(key))) return false;
            remove(key);
            return true;
        }
    }

    @Override
    public V replace(K key, V value) {
        synchronized (ordered) {
            return containsKey(key) ? put(key, value) : null;
        }
    }

    @Override
    public boolean replace(K key, V oldValue, V newValue) {
        synchronized (ordered) {
            if (oldValue == null || !oldValue.equals(get(key))) return false;
            put(key, newValue);
            return true;
        }
    }

    @Override
    public void replaceAll(BiFunction<? super K, ? super V, ? extends V> function) {
        synchronized (ordered) {
            ordered.replaceAll(function);
            map.putAll(ordered);
        }
    }

    @Override
    public V computeIfAbsent(K key, Function<? super K, ? extends V> function) {
        V value = map.get(key);
        if (value != null) return value;
        return compute(key, (k, old) -> old != null ? old : function.apply(k));
    }

    @Override
    public V computeIfPresent(K key, BiFunction<? super K, ? super V, ? extends V> function) {
        return compute(key, (k, old) -> old == null ? null : function.apply(k, old));
    }

    @Override
    public V compute(K key, BiFunction<? super K, ? super V, ? extends V> function) {
        synchronized (ordered) {
            V value = function.apply(key, map.get(key));
            if (value == null) remove(key);
            else put(key, value);
            return value;
        }
    }

    @Override
    public V merge(K key, V value, BiFunction<? super V, ? super V, ? extends V> function) {
        return compute(key, (k, old) -> old == null ? value : function.apply(old, value));
    }

    @Override
    public void clear() {
        synchronized (ordered) {
            ordered.clear();
            map.clear();
        }
    }

    @Override
    public void forEach(BiConsumer<? super K, ? super V> action) {
        ordered.forEach(action);
    }

    @Override
    public Set<K> keySet() {
        return Collections.unmodifiableMap(ordered)
            .keySet();
    }

    @Override
    public Collection<V> values() {
        return Collections.unmodifiableMap(ordered)
            .values();
    }

    @Override
    public Set<Map.Entry<K, V>> entrySet() {
        return Collections.unmodifiableMap(ordered)
            .entrySet();
    }

    @Override
    public Object clone() {
        return new LinkedHashMap<>(ordered);
    }
}
