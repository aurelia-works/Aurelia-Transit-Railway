package org.mtr.aurelia.linebuilder;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LeavesBlock;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.Heightmap;

import java.util.ArrayList;
import java.util.List;

/** What the line builder takes for wild, on trees the game itself grew and on huts a player would build. */
public final class WildTreesGameTests implements FabricGameTest {

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 2000, batchId = "wild_trees")
	public void noWildTreeIsAPlayersBuild(TestContext context) {
		final ServerWorld world = context.getWorld();
		final BlockPos base = context.getAbsolutePos(BlockPos.ORIGIN).add(40_000, 0, 40_000);
		final Random random = Random.create(7);
		final List<String> refused = new ArrayList<>();
		int n = 0;
		for (final String name : List.of("oak", "birch", "fancy_oak", "spruce", "pine", "mega_spruce", "mega_pine", "jungle_tree", "mega_jungle_tree", "dark_oak", "acacia", "cherry", "mangrove", "swamp_oak")) {
			int grown = 0;
			for (int i = 0; i < 12; i++, n++) {
				final BlockPos ground = ground(world, base.add((n % 16) * 48, 0, (n / 16) * 48));
				if (!world.getRegistryManager().get(RegistryKeys.CONFIGURED_FEATURE).get(new Identifier("minecraft", name)).generate(world, world.getChunkManager().getChunkGenerator(), random, ground)) {
					continue;
				}
				grown++;
				final SiteGuard.Seen seen = new SiteGuard.Seen();
				for (final BlockPos pos : BlockPos.iterate(ground.add(-12, 0, -12), ground.add(12, 45, 12))) {
					final BlockState state = world.getBlockState(pos);
					if (SiteGuard.playerPlaced(world, pos, state, seen)) {
						refused.add(name + " " + i + ": " + Registries.BLOCK.getId(state.getBlock()).getPath());
						break;
					}
				}
			}
			check(grown > 3, "only " + grown + " " + name + " grew, so this says little");
		}
		check(refused.isEmpty(), "wild trees taken for a build: " + refused);
		context.complete();
	}

	/** Each hut has to be noticed at every wall and on its roof, whatever it is made of. */
	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 2000, batchId = "wild_huts")
	public void aHutOfLandBlocksIsAPlayersBuild(TestContext context) {
		final ServerWorld world = context.getWorld();
		final BlockPos base = context.getAbsolutePos(BlockPos.ORIGIN).add(40_000, 0, 48_000);
		int n = 0;
		for (final Block block : List.of(Blocks.TERRACOTTA, Blocks.WHITE_TERRACOTTA, Blocks.DIRT, Blocks.STONE, Blocks.DEEPSLATE, Blocks.SANDSTONE, Blocks.SNOW_BLOCK, Blocks.PACKED_ICE, Blocks.MOSS_BLOCK, Blocks.SPRUCE_LOG)) {
			final BlockPos at = ground(world, base.add(n++ * 48, 0, 0));
			for (int x = 0; x < 5; x++) {
				for (int z = 0; z < 5; z++) {
					for (int h = 0; h < 4; h++) {
						if (h == 3 || x % 4 == 0 || z % 4 == 0) {
							world.setBlockState(at.add(x, h, z), block.getDefaultState(), 2);
						}
					}
				}
			}
			// a forest hut: the wild leaves of the next tree touch it
			world.setBlockState(at.add(-1, 3, 0), Blocks.OAK_LEAVES.getDefaultState().with(LeavesBlock.DISTANCE, 1), 2);
			final SiteGuard.Seen seen = new SiteGuard.Seen();
			for (final BlockPos pos : List.of(at.add(0, 2, 2), at.add(4, 2, 2), at.add(2, 2, 0), at.add(2, 2, 4), at.add(2, 3, 2))) {
				check(SiteGuard.playerPlaced(world, pos, world.getBlockState(pos), seen), Registries.BLOCK.getId(block) + " at " + pos.subtract(at) + " was taken for land");
			}
			check(!SiteGuard.playerPlaced(world, at.down(), world.getBlockState(at.down()), seen), "the ground itself is land");
		}
		context.complete();
	}

	private static BlockPos ground(ServerWorld world, BlockPos at) {
		for (int cx = -2; cx <= 2; cx++) {
			for (int cz = -2; cz <= 2; cz++) {
				world.getChunk((at.getX() >> 4) + cx, (at.getZ() >> 4) + cz);
			}
		}
		return world.getTopPosition(Heightmap.Type.WORLD_SURFACE, at);
	}

	private static void check(boolean ok, String reason) {
		if (!ok) {
			throw new IllegalStateException(reason);
		}
	}
}
