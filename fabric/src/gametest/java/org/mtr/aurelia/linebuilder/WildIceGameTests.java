package org.mtr.aurelia.linebuilder;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;

/** A frozen river is land; a roof of ice is somebody's. */
public final class WildIceGameTests implements FabricGameTest {

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, batchId = "wild_ice")
	public void iceOnWaterIsWildAndAnIceRoofIsNot(TestContext context) {
		final ServerWorld world = context.getWorld();
		final BlockPos far = context.getAbsolutePos(BlockPos.ORIGIN).add(40_000, 0, -40_000);
		world.getChunk(far);
		// above the land the world generated, where a natural block that stands like a roof counts as built
		final BlockPos ice = world.getTopPosition(Heightmap.Type.WORLD_SURFACE, far).up(3);
		world.setBlockState(ice, Blocks.ICE.getDefaultState(), 2);
		context.assertTrue(SiteGuard.playerPlaced(world, ice, world.getBlockState(ice), new SiteGuard.Seen()), "ice over air is a roof");
		world.setBlockState(ice.down(), Blocks.WATER.getDefaultState(), 2);
		context.assertTrue(!SiteGuard.playerPlaced(world, ice, world.getBlockState(ice), new SiteGuard.Seen()), "ice on water is a frozen river");
		world.setBlockState(ice, Blocks.STONE.getDefaultState(), 2);
		context.assertTrue(SiteGuard.playerPlaced(world, ice, world.getBlockState(ice), new SiteGuard.Seen()), "stone laid over water is a path");
		world.setBlockState(ice, Blocks.AIR.getDefaultState(), 2);
		world.setBlockState(ice.down(), Blocks.AIR.getDefaultState(), 2);
		context.complete();
	}
}
