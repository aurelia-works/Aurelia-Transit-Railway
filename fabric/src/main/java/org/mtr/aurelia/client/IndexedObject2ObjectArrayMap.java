package org.mtr.aurelia.client;

import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectArrayMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectSet;

import java.util.Arrays;

/**
 * Drop-in {@link Object2ObjectArrayMap} subclass with an O(1) hash index over its backing arrays.
 * Preserves the exact {@code Object2ObjectArrayMap} field type required by MTR 4.0.5 add-ons while eliminating the
 * O(N²) linear scans in {@code MinecraftClientData.sync()} when thousands of rails are loaded.
 */
public final class IndexedObject2ObjectArrayMap<K, V> extends Object2ObjectArrayMap<K, V> {

	private Object2IntOpenHashMap<K> index;

	public IndexedObject2ObjectArrayMap() {
		super();
		this.index = new Object2IntOpenHashMap<>();
		this.index.defaultReturnValue(-1);
	}

	private void ensureIndex() {
		if (index.size() != size) {
			rebuildIndex();
		}
	}

	private void rebuildIndex() {
		index.clear();
		for (int i = 0; i < size; i++) {
			@SuppressWarnings("unchecked")
			final K k = (K) key[i];
			index.put(k, i);
		}
	}

	@Override
	@SuppressWarnings("unchecked")
	public V get(Object k) {
		ensureIndex();
		final int pos = index.getInt(k);
		return pos < 0 ? defaultReturnValue() : (V) value[pos];
	}

	@Override
	public boolean containsKey(Object k) {
		ensureIndex();
		return index.containsKey(k);
	}

	@Override
	@SuppressWarnings("unchecked")
	public V put(K k, V v) {
		ensureIndex();
		final int pos = index.getInt(k);
		if (pos >= 0) {
			final V old = (V) value[pos];
			value[pos] = v;
			return old;
		}
		if (size == key.length) {
			final int newCapacity = size == 0 ? 16 : size * 2;
			key = Arrays.copyOf(key, newCapacity);
			value = Arrays.copyOf(value, newCapacity);
		}
		key[size] = k;
		value[size] = v;
		index.put(k, size);
		size++;
		return defaultReturnValue();
	}

	@Override
	@SuppressWarnings("unchecked")
	public V remove(Object k) {
		ensureIndex();
		final int pos = index.removeInt(k);
		if (pos < 0) {
			return defaultReturnValue();
		}
		final V old = (V) value[pos];
		final int tail = size - pos - 1;
		if (tail > 0) {
			System.arraycopy(key, pos + 1, key, pos, tail);
			System.arraycopy(value, pos + 1, value, pos, tail);
			for (int i = pos; i < pos + tail; i++) {
				index.put((K) key[i], i);
			}
		}
		size--;
		key[size] = null;
		value[size] = null;
		return old;
	}

	/** Removes every entry whose key is not in {@code keys} in one pass. The others keep their order. */
	public void retainKeys(ObjectSet<K> keys) {
		int kept = 0;
		for (int i = 0; i < size; i++) {
			if (keys.contains(key[i])) {
				key[kept] = key[i];
				value[kept++] = value[i];
			}
		}
		if (kept < size) {
			Arrays.fill(key, kept, size, null);
			Arrays.fill(value, kept, size, null);
			size = kept;
			rebuildIndex();
		}
	}

	@Override
	public void clear() {
		super.clear();
		index.clear();
	}

	@Override
	public IndexedObject2ObjectArrayMap<K, V> clone() {
		final IndexedObject2ObjectArrayMap<K, V> copy = (IndexedObject2ObjectArrayMap<K, V>) super.clone();
		copy.index = this.index.clone();
		return copy;
	}
}
