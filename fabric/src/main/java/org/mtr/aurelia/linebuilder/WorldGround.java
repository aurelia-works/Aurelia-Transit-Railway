package org.mtr.aurelia.linebuilder;

import net.minecraft.block.BlockState;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;

import javax.annotation.Nullable;

/** The land of a world. Each column is read once, so one of these lasts for one plan. */
final class WorldGround implements Ground {

	private static final long WET = 1L << 32;
	private static final long BUILT = 1L << 33;
	private static final long NONE = Long.MIN_VALUE;

	private final ServerWorld world;
	private final boolean load;
	private final Long2LongOpenHashMap columns = new Long2LongOpenHashMap();
	private final SiteGuard.Seen seen = new SiteGuard.Seen();
	@Nullable
	private SiteGuard.Blocker firstBlocker;
	private boolean missing;

	/** @param load whether chunks that are not loaded are loaded; a preview leaves them alone */
	WorldGround(ServerWorld world, boolean load) {
		this.world = world;
		this.load = load;
	}

	/** Whether land was asked for that is not loaded. */
	boolean missing() {
		return missing;
	}

	@Nullable
	SiteGuard.Blocker blocker() {
		return firstBlocker;
	}

	@Override
	public int top(int x, int z) {
		final long column = column(x, z);
		return column == NONE ? UNKNOWN : (int) column;
	}

	@Override
	public boolean wet(int x, int z) {
		final long column = column(x, z);
		return column != NONE && (column & WET) != 0;
	}

	@Override
	public boolean built(int x, int z) {
		final long column = column(x, z);
		return column != NONE && (column & BUILT) != 0;
	}

	private long column(int x, int z) {
		final long key = (long) x << 32 | z & 0xFFFFFFFFL;
		if (!columns.containsKey(key)) {
			columns.put(key, read(x, z));
		}
		return columns.get(key);
	}

	private long read(int x, int z) {
		if (!load && !world.isChunkLoaded(x >> 4, z >> 4)) {
			missing = true;
			return NONE;
		}
		final BlockPos.Mutable pos = new BlockPos.Mutable(x, 0, z);
		boolean wet = false;
		boolean built = false;
		for (int y = world.getChunk(x >> 4, z >> 4).sampleHeightmap(Heightmap.Type.WORLD_SURFACE, x & 15, z & 15); y >= world.getBottomY(); y--) {
			final BlockState state = world.getBlockState(pos.setY(y));
			if (state.isAir()) {
				continue;
			}
			if (SiteGuard.isFluid(state) || state.isIn(BlockTags.ICE)) {
				wet = true;
			} else if (SiteGuard.playerPlaced(world, pos, state, seen)) {
				built = true;
				if (firstBlocker == null) {
					firstBlocker = new SiteGuard.Blocker(pos.toImmutable(), state);
				}
				if (!state.getCollisionShape(world, pos).isEmpty()) {
					return (wet ? WET : 0) | BUILT | y & 0xFFFFFFFFL;
				}
			} else if (!state.isIn(BlockTags.LOGS) && !state.isIn(BlockTags.LEAVES) && !state.getCollisionShape(world, pos).isEmpty() && !SiteGuard.wildPlant(state)) {
				return (wet ? WET : 0) | (built ? BUILT : 0) | y & 0xFFFFFFFFL;
			}
		}
		return NONE;
	}
}
