package org.mtr.aurelia.signal;

import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.BlockState;
import org.mtr.mapping.holder.ClientWorld;
import org.mtr.mapping.holder.Direction;
import org.mtr.mod.block.BlockNode;

import javax.annotation.Nullable;
import java.lang.ref.WeakReference;

/**
 * Caches the closest rail {@link BlockNode} around each signal head so rendering and lookahead do not scan 891 block
 * positions every frame. Holds the world weakly so disconnects cannot retain a {@link ClientWorld}, verifies cached
 * nodes in O(1) on hit, and clears on world change, disconnect/reset, and infrastructure sync.
 */
public final class SignalNodeCache {

	private static final long CACHE_MILLIS = 1000;
	private static final int MAX_ENTRIES = 2048;

	private static WeakReference<Object> cachedWorld = new WeakReference<>(null);
	private static final Long2ObjectOpenHashMap<Entry> CACHE = new Long2ObjectOpenHashMap<>();

	private SignalNodeCache() {
	}

	private static final class Entry {
		final long time;
		final long posLong;
		final int facingOrdinal;
		@Nullable
		final BlockPos nodePos;

		Entry(long time, long posLong, int facingOrdinal, @Nullable BlockPos nodePos) {
			this.time = time;
			this.posLong = posLong;
			this.facingOrdinal = facingOrdinal;
			this.nodePos = nodePos;
		}
	}

	@Nullable
	public static BlockPos findNode(ClientWorld world, BlockPos pos, Direction facing) {
		final Object worldData = world.data;
		if (cachedWorld.get() != worldData) {
			CACHE.clear();
			cachedWorld = new WeakReference<>(worldData);
		}
		final long posLong = pos.asLong();
		final int facingOrdinal = facing.ordinal();
		final long key = posLong * 7 + facingOrdinal;
		final long now = System.currentTimeMillis();
		final Entry cached = CACHE.get(key);
		if (cached != null && now - cached.time < CACHE_MILLIS && cached.posLong == posLong && cached.facingOrdinal == facingOrdinal) {
			if (cached.nodePos == null || world.getBlockState(cached.nodePos).getBlock().data instanceof BlockNode) {
				return cached.nodePos;
			}
		}

		final BlockPos found = scanNode(world, pos, facing);
		if (CACHE.size() >= MAX_ENTRIES) {
			CACHE.clear();
		}
		CACHE.put(key, new Entry(now, posLong, facingOrdinal, found));
		return found;
	}

	public static void clear() {
		CACHE.clear();
		cachedWorld = new WeakReference<>(null);
	}

	public static int size() {
		return CACHE.size();
	}

	@Nullable
	private static BlockPos scanNode(ClientWorld world, BlockPos pos, Direction facing) {
		final Direction right = facing.rotateYClockwise();
		final int fx = facing.getOffsetX();
		final int fz = facing.getOffsetZ();
		final int rx = right.getOffsetX();
		final int rz = right.getOffsetZ();
		final int baseX = pos.getX();
		final int baseY = pos.getY();
		final int baseZ = pos.getZ();

		int closestDistance = Integer.MAX_VALUE;
		BlockPos closestPos = null;
		for (int z = -4; z <= 4; z++) {
			final int az = Math.abs(z);
			if (az >= closestDistance) {
				continue;
			}
			for (int x = -4; x <= 4; x++) {
				final int axz = az + Math.abs(x);
				if (axz >= closestDistance) {
					continue;
				}
				final int cx = baseX + rx * x + fx * z;
				final int cz = baseZ + rz * x + fz * z;
				for (int y = -5; y <= 5; y++) {
					final int distance = axz + Math.abs(y);
					if (distance >= closestDistance) {
						continue;
					}
					final BlockPos checkPos = new BlockPos(cx, baseY + y, cz);
					final BlockState checkState = world.getBlockState(checkPos);
					if (checkState.getBlock().data instanceof BlockNode) {
						closestDistance = distance;
						closestPos = checkPos;
					}
				}
			}
		}
		return closestPos;
	}
}
