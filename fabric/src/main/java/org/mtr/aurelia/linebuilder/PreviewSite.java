package org.mtr.aurelia.linebuilder;

import com.aureliatransit.architecture.station.CellKind;
import com.aureliatransit.architecture.station.SiteProbe;
import com.aureliatransit.architecture.station.world.WorldSiteProbe;
import net.minecraft.server.world.ServerWorld;

/** The world for a hologram: land in chunks that are not loaded counts as flat, at the level the line starts from. */
final class PreviewSite implements SiteProbe {

	private final ServerWorld world;
	private final WorldSiteProbe site;
	private final int rail;

	PreviewSite(ServerWorld world, int rail) {
		this.world = world;
		site = new WorldSiteProbe(world);
		this.rail = rail;
	}

	@Override
	public CellKind kind(int x, int y, int z) {
		return world.isChunkLoaded(x >> 4, z >> 4) ? site.kind(x, y, z) : y < rail ? CellKind.SOLID : CellKind.AIR;
	}

	@Override
	public boolean sturdyTop(int x, int y, int z) {
		return world.isChunkLoaded(x >> 4, z >> 4) ? site.sturdyTop(x, y, z) : y < rail;
	}

	@Override
	public String describe(int x, int y, int z) {
		return world.isChunkLoaded(x >> 4, z >> 4) ? site.describe(x, y, z) : "minecraft:dirt";
	}
}
