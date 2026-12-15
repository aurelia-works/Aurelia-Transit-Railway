package org.mtr.aurelia.render.rail;

import net.minecraft.block.BlockState;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mod.block.BlockNode;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** The rail tool's warning markers. Check the live palettes, not a cache that can lag an edit or a chunk change. */
public final class NearbyRailNodes {

	private static final Comparator<BlockPos> SCAN_ORDER = Comparator.comparingInt(BlockPos::getX).thenComparingInt(BlockPos::getY).thenComparingInt(BlockPos::getZ);

	private NearbyRailNodes() {
	}

	/** Only loaded sections intersecting the player's inclusive cube can contribute nodes. */
	public static List<BlockPos> find(ClientWorld world, BlockPos center, int radius) {
		final int minX = center.getX() - radius;
		final int maxX = center.getX() + radius;
		final int minY = Math.max(world.getBottomY(), center.getY() - radius);
		final int maxY = Math.min(world.getTopY() - 1, center.getY() + radius);
		final int minZ = center.getZ() - radius;
		final int maxZ = center.getZ() + radius;
		if (minY > maxY) {
			return List.of();
		}

		final List<BlockPos> nodes = new ArrayList<>();
		for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
			for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
				if (!(world.getChunk(cx, cz, ChunkStatus.FULL, false) instanceof WorldChunk chunk)) {
					continue;
				}
				for (int cy = minY >> 4; cy <= maxY >> 4; cy++) {
					final ChunkSection section = chunk.getSection(world.sectionCoordToIndex(cy));
					if (section == null || section.isEmpty() || !section.hasAny(NearbyRailNodes::isNode)) {
						continue;
					}
					final int baseX = cx << 4;
					final int baseY = cy << 4;
					final int baseZ = cz << 4;
					for (int x = Math.max(minX, baseX); x <= Math.min(maxX, baseX + 15); x++) {
						for (int y = Math.max(minY, baseY); y <= Math.min(maxY, baseY + 15); y++) {
							for (int z = Math.max(minZ, baseZ); z <= Math.min(maxZ, baseZ + 15); z++) {
								if (isNode(section.getBlockState(x & 15, y & 15, z & 15))) {
									nodes.add(new BlockPos(x, y, z));
								}
							}
						}
					}
				}
			}
		}
		// Section order differs from MTR's x, then y, then z draw order.
		nodes.sort(SCAN_ORDER);
		return nodes;
	}

	private static boolean isNode(BlockState state) {
		return state.getBlock() instanceof BlockNode;
	}
}
