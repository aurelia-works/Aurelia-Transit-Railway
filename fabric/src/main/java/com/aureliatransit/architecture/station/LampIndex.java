package com.aureliatransit.architecture.station;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import java.util.ArrayList;
import java.util.List;

/**
 * The lamps of one room, filed by {@value #SIZE}-block cubes, so asking whether a cell has a lamp near it looks at the few
 * lamps around it. Asking every lamp of the room took most of a big station's planning time: a hall has hundreds of
 * thousands of cells and thousands of lamps.
 */
final class LampIndex {

	private static final int SIZE = 12;

	private final Long2ObjectOpenHashMap<List<int[]>> cubes = new Long2ObjectOpenHashMap<>();

	/** Files a lamp at {@code (i, y, k)}. */
	void add(int i, int y, int k) {
		cubes.computeIfAbsent(key(Math.floorDiv(i, SIZE), Math.floorDiv(y, SIZE), Math.floorDiv(k, SIZE)), cube -> new ArrayList<>()).add(new int[]{i, y, k});
	}

	/** True when a lamp stands within {@code steps} of the cell, counted along the three axes. */
	boolean within(int i, int y, int k, int steps) {
		for (int a = Math.floorDiv(i - steps, SIZE); a <= Math.floorDiv(i + steps, SIZE); a++) {
			for (int b = Math.floorDiv(y - steps, SIZE); b <= Math.floorDiv(y + steps, SIZE); b++) {
				for (int c = Math.floorDiv(k - steps, SIZE); c <= Math.floorDiv(k + steps, SIZE); c++) {
					final List<int[]> cube = cubes.get(key(a, b, c));
					if (cube == null) {
						continue;
					}
					for (final int[] lamp : cube) {
						if (Math.abs(lamp[0] - i) + Math.abs(lamp[1] - y) + Math.abs(lamp[2] - k) <= steps) {
							return true;
						}
					}
				}
			}
		}
		return false;
	}

	/** 21 bits an axis: far more cubes than a world is wide. */
	private static long key(int a, int b, int c) {
		return (a & 0x1FFFFFL) << 42 | (b & 0x1FFFFFL) << 21 | c & 0x1FFFFFL;
	}
}
