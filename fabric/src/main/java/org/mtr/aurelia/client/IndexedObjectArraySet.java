package org.mtr.aurelia.client;

import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArraySet;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;

import java.util.Arrays;

/**
 * An {@link ObjectArraySet} that finds its elements through a hash set instead of comparing them one by one.
 * MTR 4.0.5 add-ons need the field type and the insertion order, so the elements stay in the inherited array.
 */
public final class IndexedObjectArraySet<K> extends ObjectArraySet<K> {

	private ObjectOpenHashSet<K> index = new ObjectOpenHashSet<>();

	/** The inherited iterator removes from the array only, which shows as a different size. */
	private ObjectOpenHashSet<K> index() {
		if (index.size() != size) {
			index.clear();
			for (int i = 0; i < size; i++) {
				@SuppressWarnings("unchecked")
				final K k = (K) a[i];
				index.add(k);
			}
		}
		return index;
	}

	@Override
	public boolean contains(Object k) {
		return index().contains(k);
	}

	@Override
	public boolean add(K k) {
		if (!index().add(k)) {
			return false;
		}
		if (size == a.length) {
			a = Arrays.copyOf(a, size == 0 ? 16 : size * 2);
		}
		a[size++] = k;
		return true;
	}

	@Override
	public boolean remove(Object k) {
		return index().contains(k) && super.remove(k) && index.remove(k);
	}

	@Override
	public void clear() {
		super.clear();
		index.clear();
	}

	@Override
	public IndexedObjectArraySet<K> clone() {
		final IndexedObjectArraySet<K> copy = (IndexedObjectArraySet<K>) super.clone();
		copy.index = index.clone();
		return copy;
	}
}
