package org.mtr.aurelia.linebuilder;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;

/** The land of a world. Each column is read once, so one of these lasts for one plan. */
final class WorldGround implements Ground {

	private static final long WET = 1L << 32;
	private static final long BUILT = 1L << 33;
	private static final long NONE = Long.MIN_VALUE;

	private final ServerWorld world;
	private final boolean load;
	private final Long2LongOpenHashMap columns = new Long2LongOpenHashMap();

	/** @param load whether chunks that are not loaded are loaded; a preview leaves them alone */
	WorldGround(ServerWorld world, boolean load) {
		this.world = world;
		this.load = load;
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
			return NONE;
		}
		final BlockPos.Mutable pos = new BlockPos.Mutable(x, 0, z);
		boolean wet = false;
		for (int y = world.getChunk(x >> 4, z >> 4).sampleHeightmap(Heightmap.Type.WORLD_SURFACE, x & 15, z & 15); y >= world.getBottomY(); y--) {
			final BlockState state = world.getBlockState(pos.setY(y));
			if (!state.getFluidState().isEmpty() || state.isIn(BlockTags.ICE)) {
				wet = true;
			} else if (!state.isAir() && !state.isIn(BlockTags.LOGS) && !state.isIn(BlockTags.LEAVES) && !state.getCollisionShape(world, pos).isEmpty() && !plant(state)) {
				return (wet ? WET : 0) | (natural(state) ? 0 : BUILT) | y & 0xFFFFFFFFL;
			}
		}
		return NONE;
	}

	private static boolean plant(BlockState state) {
		return state.isReplaceable() || state.isOf(Blocks.CACTUS) || state.isOf(Blocks.BAMBOO) || state.isOf(Blocks.MANGROVE_ROOTS)
				|| state.isOf(Blocks.BROWN_MUSHROOM_BLOCK) || state.isOf(Blocks.RED_MUSHROOM_BLOCK) || state.isOf(Blocks.MUSHROOM_STEM) || state.isOf(Blocks.PUMPKIN) || state.isOf(Blocks.MELON);
	}

	/** Blocks the world makes by itself; anything else was put there. A track's own gravel counts as land. */
	private static boolean natural(BlockState state) {
		return state.isIn(BlockTags.DIRT) || state.isIn(BlockTags.SAND) || state.isIn(BlockTags.BASE_STONE_OVERWORLD) || state.isIn(BlockTags.BASE_STONE_NETHER)
				|| state.isIn(BlockTags.TERRACOTTA) || state.isIn(BlockTags.NYLIUM) || state.isIn(BlockTags.SNOW) || state.isIn(BlockTags.COAL_ORES) || state.isIn(BlockTags.IRON_ORES)
				|| state.isIn(BlockTags.COPPER_ORES) || state.isIn(BlockTags.GOLD_ORES) || state.isIn(BlockTags.EMERALD_ORES) || state.isOf(Blocks.GRAVEL) || state.isOf(Blocks.CLAY)
				|| state.isOf(Blocks.SANDSTONE) || state.isOf(Blocks.RED_SANDSTONE) || state.isOf(Blocks.END_STONE) || state.isOf(Blocks.CALCITE) || state.isOf(Blocks.DIRT_PATH)
				|| state.isOf(Blocks.FARMLAND) || state.isOf(Blocks.BEDROCK) || state.isOf(Blocks.SOUL_SAND) || state.isOf(Blocks.SOUL_SOIL) || state.isOf(Blocks.OBSIDIAN)
				|| state.isOf(Blocks.MAGMA_BLOCK) || state.isOf(Blocks.DRIPSTONE_BLOCK) || state.isOf(Blocks.SMOOTH_BASALT) || state.isOf(Blocks.INFESTED_STONE);
	}
}
