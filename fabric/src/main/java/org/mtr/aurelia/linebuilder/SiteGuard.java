package org.mtr.aurelia.linebuilder;

import com.aureliatransit.architecture.station.StylePalette;
import com.aureliatransit.architecture.station.WorldOp;
import net.minecraft.block.AttachedStemBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.block.FluidBlock;
import net.minecraft.block.LeavesBlock;
import net.minecraft.block.NetherWartBlock;
import net.minecraft.block.StemBlock;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Decides whether a cell holds something a player probably placed (as opposed to air, water, natural terrain, wild plants
 * or a natural tree), and checks the full set of cells a line-builder click will write or clear, plus what stands on them.
 */
final class SiteGuard {

	/** Maximum connected logs walked when deciding whether a log belongs to a natural tree. */
	private static final int MAX_TRUNK = 64;

	record Blocker(BlockPos pos, BlockState state) {
		String blockName() {
			return state.getBlock().getName().getString().toLowerCase(Locale.ROOT);
		}
	}

	private SiteGuard() {
	}

	/**
	 * Checks every cell {@code ops} will write or clear, and the cell directly above each replaced cell.
	 *
	 * @param load when false, cells in unloaded chunks are skipped (for preview)
	 * @return the first player-placed block found, or null when the footprint is clear
	 */
	@Nullable
	static Blocker findBlocker(ServerWorld world, List<WorldOp> ops, boolean load) {
		final Map<BlockPos, Boolean> logCache = new HashMap<>();
		final Set<Long> planned = new HashSet<>(ops.size() * 2);
		for (final WorldOp op : ops) {
			planned.add(BlockPos.asLong(op.x(), op.y(), op.z()));
		}
		for (final WorldOp op : ops) {
			if (world.isOutOfHeightLimit(op.y()) || !load && !world.isChunkLoaded(op.x() >> 4, op.z() >> 4)) {
				continue;
			}
			final BlockPos pos = new BlockPos(op.x(), op.y(), op.z());
			final BlockState state = world.getBlockState(pos);
			if (op.kind() == WorldOp.Kind.CLEAR && state.isAir()) {
				continue;
			}
			if (playerPlaced(world, pos, state, logCache)) {
				return new Blocker(pos, state);
			}
			final BlockPos above = pos.up();
			if (!world.isOutOfHeightLimit(above.getY()) && !planned.contains(above.asLong())) {
				final BlockState aboveState = world.getBlockState(above);
				if (!aboveState.isAir()
						&& !(op.kind() != WorldOp.Kind.CLEAR && isRailNode(aboveState))
						&& playerPlaced(world, above, aboveState, logCache)) {
					return new Blocker(above, aboveState);
				}
			}
		}
		return null;
	}

	static boolean playerPlaced(ServerWorld world, BlockPos pos, BlockState state, Map<BlockPos, Boolean> logCache) {
		if (state.isAir()) {
			return false;
		}
		if (state.hasBlockEntity()) {
			return true;
		}
		if (isFluid(state) || natural(state) || wildPlant(state)) {
			return false;
		}
		if (state.isIn(BlockTags.LEAVES)) {
			return state.contains(LeavesBlock.PERSISTENT) && state.get(LeavesBlock.PERSISTENT);
		}
		if (state.isIn(BlockTags.LOGS)) {
			return !naturalTree(world, pos.toImmutable(), logCache);
		}
		return true;
	}

	static boolean isFluid(BlockState state) {
		return state.getBlock() instanceof FluidBlock
				|| state.isOf(Blocks.BUBBLE_COLUMN)
				|| state.isOf(Blocks.SEAGRASS)
				|| state.isOf(Blocks.TALL_SEAGRASS)
				|| state.isOf(Blocks.KELP)
				|| state.isOf(Blocks.KELP_PLANT);
	}

	static boolean wildPlant(BlockState state) {
		if (state.getBlock() instanceof CropBlock
				|| state.getBlock() instanceof StemBlock
				|| state.getBlock() instanceof AttachedStemBlock
				|| state.getBlock() instanceof NetherWartBlock) {
			return false;
		}
		return state.isReplaceable() && state.getFluidState().isEmpty()
				|| state.isIn(BlockTags.FLOWERS)
				|| state.isIn(BlockTags.REPLACEABLE_BY_TREES)
				|| state.isOf(Blocks.CACTUS)
				|| state.isOf(Blocks.BAMBOO)
				|| state.isOf(Blocks.BAMBOO_SAPLING)
				|| state.isOf(Blocks.SUGAR_CANE)
				|| state.isOf(Blocks.LILY_PAD)
				|| state.isOf(Blocks.VINE)
				|| state.isOf(Blocks.BROWN_MUSHROOM)
				|| state.isOf(Blocks.RED_MUSHROOM)
				|| state.isOf(Blocks.BROWN_MUSHROOM_BLOCK)
				|| state.isOf(Blocks.RED_MUSHROOM_BLOCK)
				|| state.isOf(Blocks.MUSHROOM_STEM)
				|| state.isOf(Blocks.MANGROVE_ROOTS)
				|| state.isOf(Blocks.PUMPKIN)
				|| state.isOf(Blocks.MELON)
				|| state.isOf(Blocks.AZALEA)
				|| state.isOf(Blocks.FLOWERING_AZALEA)
				|| state.isOf(Blocks.BIG_DRIPLEAF)
				|| state.isOf(Blocks.BIG_DRIPLEAF_STEM)
				|| state.isOf(Blocks.SMALL_DRIPLEAF)
				|| state.isOf(Blocks.SPORE_BLOSSOM)
				|| state.isOf(Blocks.HANGING_ROOTS)
				|| state.isOf(Blocks.GLOW_LICHEN)
				|| state.isOf(Blocks.MOSS_CARPET)
				|| state.isOf(Blocks.PINK_PETALS)
				|| state.isOf(Blocks.SWEET_BERRY_BUSH)
				|| state.isOf(Blocks.CAVE_VINES)
				|| state.isOf(Blocks.CAVE_VINES_PLANT)
				|| state.isOf(Blocks.TWISTING_VINES)
				|| state.isOf(Blocks.TWISTING_VINES_PLANT)
				|| state.isOf(Blocks.WEEPING_VINES)
				|| state.isOf(Blocks.WEEPING_VINES_PLANT)
				|| state.isOf(Blocks.DEAD_BUSH)
				|| state.isOf(Blocks.FERN)
				|| state.isOf(Blocks.LARGE_FERN)
				|| state.isOf(Blocks.GRASS)
				|| state.isOf(Blocks.TALL_GRASS);
	}

	/** Natural terrain the world generates by itself. Farmland and dirt paths are excluded as player-made. */
	static boolean natural(BlockState state) {
		return state.isIn(BlockTags.DIRT)
				|| state.isIn(BlockTags.SAND)
				|| state.isIn(BlockTags.BASE_STONE_OVERWORLD)
				|| state.isIn(BlockTags.BASE_STONE_NETHER)
				|| state.isIn(BlockTags.TERRACOTTA)
				|| state.isIn(BlockTags.NYLIUM)
				|| state.isIn(BlockTags.SNOW)
				|| state.isIn(BlockTags.ICE)
				|| state.isIn(BlockTags.COAL_ORES)
				|| state.isIn(BlockTags.IRON_ORES)
				|| state.isIn(BlockTags.COPPER_ORES)
				|| state.isIn(BlockTags.GOLD_ORES)
				|| state.isIn(BlockTags.EMERALD_ORES)
				|| state.isIn(BlockTags.DIAMOND_ORES)
				|| state.isIn(BlockTags.LAPIS_ORES)
				|| state.isIn(BlockTags.REDSTONE_ORES)
				|| state.isOf(Blocks.NETHER_QUARTZ_ORE)
				|| state.isOf(Blocks.ANCIENT_DEBRIS)
				|| state.isOf(Blocks.GRAVEL)
				|| state.isOf(Blocks.CLAY)
				|| state.isOf(Blocks.SANDSTONE)
				|| state.isOf(Blocks.RED_SANDSTONE)
				|| state.isOf(Blocks.END_STONE)
				|| state.isOf(Blocks.CALCITE)
				|| state.isOf(Blocks.BEDROCK)
				|| state.isOf(Blocks.SOUL_SAND)
				|| state.isOf(Blocks.SOUL_SOIL)
				|| state.isOf(Blocks.OBSIDIAN)
				|| state.isOf(Blocks.MAGMA_BLOCK)
				|| state.isOf(Blocks.DRIPSTONE_BLOCK)
				|| state.isOf(Blocks.POINTED_DRIPSTONE)
				|| state.isOf(Blocks.SMOOTH_BASALT)
				|| state.isOf(Blocks.INFESTED_STONE)
				|| state.isOf(Blocks.POWDER_SNOW)
				|| state.isOf(Blocks.AMETHYST_BLOCK)
				|| state.isOf(Blocks.BUDDING_AMETHYST)
				|| state.isOf(Blocks.SCULK)
				|| state.isOf(Blocks.SCULK_VEIN);
	}

	/** A log belongs to a natural tree only if non-persistent leaves hang on its connected trunk. */
	private static boolean naturalTree(ServerWorld world, BlockPos start, Map<BlockPos, Boolean> cache) {
		final Boolean cached = cache.get(start);
		if (cached != null) {
			return cached;
		}
		final Deque<BlockPos> queue = new ArrayDeque<>();
		final Set<BlockPos> visited = new HashSet<>();
		final List<BlockPos> trunk = new ArrayList<>();
		queue.add(start);
		visited.add(start);
		boolean natural = false;
		while (!queue.isEmpty() && trunk.size() < MAX_TRUNK && !natural) {
			final BlockPos current = queue.poll();
			trunk.add(current);
			for (int dx = -1; dx <= 1 && !natural; dx++) {
				for (int dy = -1; dy <= 1 && !natural; dy++) {
					for (int dz = -1; dz <= 1 && !natural; dz++) {
						if (dx == 0 && dy == 0 && dz == 0) {
							continue;
						}
						final BlockPos next = current.add(dx, dy, dz);
						if (world.isOutOfHeightLimit(next.getY()) || !world.isChunkLoaded(next.getX() >> 4, next.getZ() >> 4)) {
							continue;
						}
						final BlockState nextState = world.getBlockState(next);
						if (nextState.isIn(BlockTags.LEAVES)
								&& (!nextState.contains(LeavesBlock.PERSISTENT) || !nextState.get(LeavesBlock.PERSISTENT))) {
							natural = true;
						} else if (nextState.isIn(BlockTags.LOGS) && visited.add(next)) {
							queue.add(next);
						}
					}
				}
			}
		}
		for (final BlockPos log : trunk) {
			cache.put(log, natural);
		}
		return natural;
	}

	private static boolean isRailNode(BlockState state) {
		return Registries.BLOCK.getId(state.getBlock()).toString().equals(StylePalette.MTR_RAIL_NODE);
	}
}
