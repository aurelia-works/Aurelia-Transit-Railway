package org.mtr.aurelia.linebuilder;

/** A rectangle of columns, both corners included. */
public record Area(long minX, long minZ, long maxX, long maxZ) {

	public Area {
		if (minX > maxX) {
			final long swap = minX;
			minX = maxX;
			maxX = swap;
		}
		if (minZ > maxZ) {
			final long swap = minZ;
			minZ = maxZ;
			maxZ = swap;
		}
	}

	public Area grown(long by) {
		return new Area(minX - by, minZ - by, maxX + by, maxZ + by);
	}

	public Area with(Area other) {
		return new Area(Math.min(minX, other.minX), Math.min(minZ, other.minZ), Math.max(maxX, other.maxX), Math.max(maxZ, other.maxZ));
	}

	public boolean contains(double x, double z) {
		return x >= minX && x <= maxX + 1 && z >= minZ && z <= maxZ + 1;
	}

	public boolean overlaps(Area other) {
		return minX <= other.maxX && other.minX <= maxX && minZ <= other.maxZ && other.minZ <= maxZ;
	}

	public long centerX() {
		return Math.floorDiv(minX + maxX, 2);
	}

	public long centerZ() {
		return Math.floorDiv(minZ + maxZ, 2);
	}
}
