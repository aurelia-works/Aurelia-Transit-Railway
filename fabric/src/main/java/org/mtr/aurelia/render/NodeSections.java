package org.mtr.aurelia.render;

import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkSection;
import org.mtr.mod.block.BlockNode;

/**
 * Which 16-block chunk sections around a position may hold a rail node, so that the search for unconnected nodes reads only
 * those instead of all 35937 blocks every frame. A section's palette can still list a node that was broken, which only
 * means that section is read; it never misses one.
 */
public final class NodeSections {

	private final int minX;
	private final int minY;
	private final int minZ;
	private final int sizeY;
	private final int sizeZ;
	private final boolean[] mayHoldNode;

	public NodeSections(World world, int centerX, int centerY, int centerZ, int radius) {
		minX = (centerX - radius) >> 4;
		minY = (centerY - radius) >> 4;
		minZ = (centerZ - radius) >> 4;
		final int sizeX = ((centerX + radius) >> 4) - minX + 1;
		sizeY = ((centerY + radius) >> 4) - minY + 1;
		sizeZ = ((centerZ + radius) >> 4) - minZ + 1;
		mayHoldNode = new boolean[sizeX * sizeY * sizeZ];
		for (int x = 0; x < sizeX; x++) {
			for (int z = 0; z < sizeZ; z++) {
				final ChunkSection[] sections = world.getChunk(minX + x, minZ + z).getSectionArray();
				for (int y = 0; y < sizeY; y++) {
					final int index = world.sectionCoordToIndex(minY + y);
					mayHoldNode[(x * sizeY + y) * sizeZ + z] = index >= 0 && index < sections.length && sections[index].hasAny(state -> state.getBlock() instanceof BlockNode);
				}
			}
		}
	}

	/**
	 * @return -1 when the block at this position has to be read, otherwise how many further blocks along +Z are in the same
	 * section and can be skipped with it
	 */
	public int blocksToSkip(int x, int y, int z) {
		return mayHoldNode[(((x >> 4) - minX) * sizeY + (y >> 4) - minY) * sizeZ + (z >> 4) - minZ] ? -1 : 15 - (z & 15);
	}
}
