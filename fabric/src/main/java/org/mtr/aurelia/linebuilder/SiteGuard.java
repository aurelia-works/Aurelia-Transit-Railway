package org.mtr.aurelia.linebuilder;

import com.aureliatransit.architecture.station.StylePalette;
import com.aureliatransit.architecture.station.WorldOp;
import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import net.minecraft.block.AttachedStemBlock;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.block.FluidBlock;
import net.minecraft.block.LeavesBlock;
import net.minecraft.block.NetherWartBlock;
import net.minecraft.block.StemBlock;
import net.minecraft.registry.Registries;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerChunkManager;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.Heightmap;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.BiomeKeys;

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
import java.util.WeakHashMap;

/**
 * Decides whether a cell holds something a player probably placed (as opposed to air, water, natural terrain, wild plants
 * or a natural tree), and checks the full set of cells a line-builder click will write or clear, plus what stands on them.
 */
final class SiteGuard {

	/** Connected logs walked when deciding whether a log belongs to a natural tree. The tallest trees have about 200. */
	private static final int MAX_TRUNK = 512;

	/** About 2 MB for a world. */
	private static final int MAX_GENERATED = 1 << 16;
	/** Server thread only. */
	private static final Map<ServerWorld, Long2IntLinkedOpenHashMap> GENERATED = new WeakHashMap<>();

	/** What one look at a site found out already. */
	static final class Seen {
		private final Map<BlockPos, Boolean> logs = new HashMap<>();
	}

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
		final Seen seen = new Seen();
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
			if (playerPlaced(world, pos, state, seen)) {
				return new Blocker(pos, state);
			}
			final BlockPos above = pos.up();
			if (!world.isOutOfHeightLimit(above.getY()) && !planned.contains(above.asLong())) {
				final BlockState aboveState = world.getBlockState(above);
				if (!aboveState.isAir()
						&& !(op.kind() != WorldOp.Kind.CLEAR && isRailNode(aboveState))
						&& playerPlaced(world, above, aboveState, seen)) {
					return new Blocker(above, aboveState);
				}
			}
		}
		return null;
	}

	static boolean playerPlaced(ServerWorld world, BlockPos pos, BlockState state, Seen seen) {
		if (state.isAir()) {
			return false;
		}
		// before the block entities: a wild bee nest is one
		if (isFluid(state) || wildPlant(state)) {
			return false;
		}
		if (state.hasBlockEntity()) {
			return true;
		}
		if (natural(state)) {
			return !(state.isOf(Blocks.ICE) && world.getBlockState(pos.down()).isOf(Blocks.WATER)) && standsLikeAWall(world, pos, state) && aboveTheLand(world, pos, state);
		}
		if (state.isIn(BlockTags.LEAVES)) {
			return state.contains(LeavesBlock.PERSISTENT) && state.get(LeavesBlock.PERSISTENT);
		}
		if (state.isIn(BlockTags.LOGS)) {
			return !naturalTree(world, pos.toImmutable(), seen.logs);
		}
		return true;
	}

	/** A roof, a wall or a post: open below, or on two opposite sides. Hills and cliffs hardly ever are. */
	private static boolean standsLikeAWall(ServerWorld world, BlockPos pos, BlockState state) {
		return state.isFullCube(world, pos) && (open(world, pos.down())
				|| open(world, pos.west()) && open(world, pos.east())
				|| open(world, pos.north()) && open(world, pos.south()));
	}

	private static boolean open(ServerWorld world, BlockPos pos) {
		return !world.isOutOfHeightLimit(pos.getY()) && world.isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)
				&& world.getBlockState(pos).getCollisionShape(world, pos).isEmpty();
	}

	/** Whether the cell is higher than the land the world generated there, so somebody put it there. */
	private static boolean aboveTheLand(ServerWorld world, BlockPos pos, BlockState state) {
		return pos.getY() > generatedTop(world, pos.getX(), pos.getZ()) && !spires(world, pos, state);
	}

	/** The land's height as the world generated it. Working it out takes milliseconds and it never changes, so it is kept. */
	private static int generatedTop(ServerWorld world, int x, int z) {
		final Long2IntLinkedOpenHashMap heights = GENERATED.computeIfAbsent(world, key -> new Long2IntLinkedOpenHashMap());
		final long column = ChunkPos.toLong(x, z);
		if (heights.containsKey(column)) {
			return heights.getAndMoveToLast(column);
		}
		final ServerChunkManager chunks = world.getChunkManager();
		final int top = chunks.getChunkGenerator().getHeight(x, z, Heightmap.Type.WORLD_SURFACE_WG, world, chunks.getNoiseConfig());
		if (heights.size() >= MAX_GENERATED) {
			heights.removeFirstInt();
		}
		heights.put(column, top);
		return top;
	}

	/** Pillars of clay and ice that grow on top of the land in a few biomes. */
	private static boolean spires(ServerWorld world, BlockPos pos, BlockState state) {
		final RegistryEntry<Biome> biome = world.getBiome(pos);
		return state.isIn(BlockTags.TERRACOTTA) ? biome.matchesKey(BiomeKeys.ERODED_BADLANDS)
				: (state.isIn(BlockTags.ICE) || state.isIn(BlockTags.SNOW))
				&& (biome.matchesKey(BiomeKeys.ICE_SPIKES) || biome.matchesKey(BiomeKeys.FROZEN_OCEAN) || biome.matchesKey(BiomeKeys.DEEP_FROZEN_OCEAN));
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
				|| state.isOf(Blocks.COCOA)
				|| state.isOf(Blocks.BEE_NEST)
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
				|| state.isOf(Blocks.MOSSY_COBBLESTONE)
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

	/**
	 * A log belongs to a natural tree when wild leaves hang on its connected trunk and nothing about that trunk is a building:
	 * no row of three logs stands on the ground, and no door, plank or other made block touches it.
	 */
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
		boolean leaves = false;
		boolean building = false;
		while (!queue.isEmpty() && trunk.size() < MAX_TRUNK && !building) {
			final BlockPos current = queue.poll();
			trunk.add(current);
			building = rowOnTheGround(world, current, 1, 0) || rowOnTheGround(world, current, 0, 1);
			for (final BlockPos near : BlockPos.iterate(current.add(-1, -1, -1), current.add(1, 1, 1))) {
				if (near.equals(current) || world.isOutOfHeightLimit(near.getY()) || !world.isChunkLoaded(near.getX() >> 4, near.getZ() >> 4)) {
					continue;
				}
				final BlockState state = world.getBlockState(near);
				if (state.isIn(BlockTags.LOGS)) {
					if (!visited.contains(near)) {
						final BlockPos next = near.toImmutable();
						visited.add(next);
						queue.add(next);
					}
				} else if (state.isIn(BlockTags.LEAVES)) {
					leaves |= !state.contains(LeavesBlock.PERSISTENT) || !state.get(LeavesBlock.PERSISTENT);
				} else if (near.getManhattanDistance(current) == 1 && made(state)) {
					building = true;
				}
			}
		}
		final boolean natural = leaves && !building;
		for (final BlockPos log : trunk) {
			cache.put(log, natural);
		}
		return natural;
	}

	/** Three logs side by side with something solid under each, as the bottom of a log wall. A 2x2 trunk has two. */
	private static boolean rowOnTheGround(ServerWorld world, BlockPos first, int dx, int dz) {
		for (int i = 0; i < 3; i++) {
			final BlockPos log = first.add(dx * i, 0, dz * i);
			if (!world.isChunkLoaded(log.getX() >> 4, log.getZ() >> 4) || !world.getBlockState(log).isIn(BlockTags.LOGS)) {
				return false;
			}
			final BlockState below = world.getBlockState(log.down());
			if (below.isIn(BlockTags.LOGS) || below.isIn(BlockTags.LEAVES) || below.isOf(Blocks.MANGROVE_ROOTS) || open(world, log.down())) {
				return false;
			}
		}
		return true;
	}

	private static boolean made(BlockState state) {
		return !state.isAir() && !natural(state) && !isFluid(state) && !wildPlant(state);
	}

	private static boolean isRailNode(BlockState state) {
		return Registries.BLOCK.getId(state.getBlock()).toString().equals(StylePalette.MTR_RAIL_NODE);
	}
}
