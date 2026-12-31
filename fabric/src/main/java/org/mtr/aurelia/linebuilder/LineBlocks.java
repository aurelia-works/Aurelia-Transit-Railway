package org.mtr.aurelia.linebuilder;

import com.aureliatransit.architecture.bridge.BridgeStampPlan;
import com.aureliatransit.architecture.bridge.span.BridgeMember;
import com.aureliatransit.architecture.bridge.span.RailBridgePlanner;
import com.aureliatransit.architecture.bridge.span.SpanSettings;
import com.aureliatransit.architecture.bridge.span.SpanStyle;
import com.aureliatransit.architecture.station.CellKind;
import com.aureliatransit.architecture.station.Heading;
import com.aureliatransit.architecture.station.LocalDir;
import com.aureliatransit.architecture.station.LocalFrame;
import com.aureliatransit.architecture.station.PlannedBlock;
import com.aureliatransit.architecture.station.Role;
import com.aureliatransit.architecture.station.SiteProbe;
import com.aureliatransit.architecture.station.StylePalette;
import com.aureliatransit.architecture.station.WorldOp;
import org.mtr.core.data.Position;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The blocks a planned line needs besides its stop: the ground, bridges, cuttings and tunnels along its track, planned by the
 * wrench's {@link RailBridgePlanner}, ballast where it lies on the land, and the rail nodes. No Minecraft classes.
 */
final class LineBlocks {

	private static final String BALLAST = "minecraft:gravel";
	private static final String SUPPORT = "minecraft:stone";
	private static final String MEMBER = "aurelia_transit_architecture:bridge_member";
	/** Trees and bushes are cleared this far up over the rail. */
	private static final int HEADROOM = 5;
	/** A station whose area is no bigger than this was made round its own blocks; a bigger one was drawn by hand. */
	private static final int STATION_SIZE = 130;

	private final Map<Long, WorldOp> ops = new LinkedHashMap<>();
	private final SiteProbe site;
	private final Network network;
	private final List<Area> stations;
	private int bridges;
	private int tunnels;

	private LineBlocks(LinePlan plan, Network network, SiteProbe site) {
		this.site = site;
		this.network = network;
		stations = new ArrayList<>();
		if (plan.stop() != null) {
			stations.add(plan.stop().area());
		}
		for (final Network.Place place : network.places()) {
			final Area area = place.area();
			if (area.maxX() - area.minX() <= STATION_SIZE && area.maxZ() - area.minZ() <= STATION_SIZE) {
				stations.add(area);
			} else if (plan.source() != null && plan.source().station() == place.id()) {
				stations.add(LinePlanner.core(plan.source().pair()));
			}
		}
	}

	/** What the track of a plan changes in the world, and how much of it is bridge or tunnel, for the player. */
	record Result(List<WorldOp> ops, int bridges, int tunnels) {
	}

	/** @param stop the changes the stop itself makes; they win where both want a cell */
	static Result plan(LinePlan plan, Network network, SiteProbe site, List<WorldOp> stop) {
		final LineBlocks blocks = new LineBlocks(plan, network, site);
		for (final LinePlan.Bed bed : plan.beds()) {
			blocks.bed(bed);
		}
		blocks.nodes(plan);
		for (final WorldOp op : stop) {
			blocks.ops.put(key(op.x(), op.y(), op.z()), op);
		}
		final List<WorldOp> ops = new ArrayList<>(blocks.ops.values());
		ops.sort(Comparator.comparing(WorldOp::kind));
		return new Result(ops, blocks.bridges, blocks.tunnels);
	}

	private void bed(LinePlan.Bed bed) {
		final RailBridgePlanner.Result result = RailBridgePlanner.plan(bed.course(), site, new SpanSettings(SpanStyle.AUTO, bed.half(), 20, false, 30, 1, true));
		for (final RailBridgePlanner.Stretch stretch : result.stretches()) {
			bridges += stretch.kind() == RailBridgePlanner.Kind.BRIDGE ? 1 : 0;
			tunnels += stretch.kind() == RailBridgePlanner.Kind.TUNNEL ? 1 : 0;
		}
		for (final RailBridgePlanner.Cell cell : result.cells()) {
			if (cell.block().equals(RailBridgePlanner.AIR)) {
				put(new WorldOp(WorldOp.Kind.CLEAR, cell.x(), cell.y(), cell.z(), null, WorldOp.AIR, Heading.NORTH, ""));
			} else {
				final int state = cell.block().indexOf('[');
				put(new WorldOp(WorldOp.Kind.PLACE, cell.x(), cell.y(), cell.z(), Role.BRIDGE_DECK, state < 0 ? cell.block() : cell.block().substring(0, state), Heading.NORTH, "",
						state < 0 ? "" : cell.block().substring(state + 1, cell.block().length() - 1)));
			}
		}
		for (final RailBridgePlanner.Anchor anchor : result.anchors()) {
			// packed as seen from a block facing north: u to the east, v to the north, from the cell's middle
			final List<BridgeMember> members = anchor.members().stream().map(member -> new BridgeMember(member.material(), member.x0() - 0.5F, member.y0(), 0.5F - member.z0(),
					member.x1() - 0.5F, member.y1(), 0.5F - member.z1(), member.thickness())).toList();
			put(new WorldOp(WorldOp.Kind.PLACE, anchor.x(), anchor.y(), anchor.z(), Role.BRIDGE_DECK, MEMBER, Heading.NORTH,
					BridgeMember.pack(anchor.skin() == null ? "" : anchor.skin(), members), "full=" + (anchor.skin() != null)));
		}
		ballast(bed, result);
	}

	/** Ballast where the track lies on the land, and no trees or bushes in the trains' way. */
	private void ballast(LinePlan.Bed bed, RailBridgePlanner.Result result) {
		final Set<Long> seen = new HashSet<>();
		for (double at = 0; at <= bed.course().length(); at += 0.5) {
			final double here = at;
			final boolean covered = result.stretches().stream().anyMatch(stretch -> stretch.kind() == RailBridgePlanner.Kind.TUNNEL && here >= stretch.s0() && here <= stretch.s1());
			final BridgeStampPlan.Sample sample = bed.course().at(at);
			final double size = Math.max(1E-9, Math.hypot(sample.dx(), sample.dz()));
			final int rail = (int) Math.floor(sample.y() + 1E-3);
			for (double across = -bed.half(); across <= bed.half(); across += 0.5) {
				final int x = (int) Math.floor(sample.x() - sample.dz() / size * across);
				final int z = (int) Math.floor(sample.z() + sample.dx() / size * across);
				if (covered || !seen.add(key(x, rail, z))) {
					continue;
				}
				if (Math.abs(across) < bed.half() - 0.25 && !ops.containsKey(key(x, rail - 1, z)) && site.kind(x, rail - 1, z) == CellKind.SOLID) {
					put(new WorldOp(WorldOp.Kind.PLACE, x, rail - 1, z, Role.FOUNDATION, BALLAST, Heading.NORTH, ""));
				}
				for (int y = rail; y < rail + HEADROOM; y++) {
					final CellKind kind = site.kind(x, y, z);
					if ((kind == CellKind.SOFT || kind == CellKind.SOLID) && !ops.containsKey(key(x, y, z))) {
						put(new WorldOp(WorldOp.Kind.CLEAR, x, y, z, null, WorldOp.AIR, Heading.NORTH, ""));
					}
				}
			}
		}
	}

	private void nodes(LinePlan plan) {
		final Set<Position> done = new HashSet<>();
		for (final Track track : plan.tracks()) {
			if (track.kind() != Track.Kind.PLATFORM) {
				node(track.from(), track.start(), done);
				node(track.to(), track.end(), done);
			}
		}
	}

	private void node(Position position, Heading heading, Set<Position> done) {
		final int x = (int) position.getX();
		final int y = (int) position.getY();
		final int z = (int) position.getZ();
		if (!done.add(position) || site.kind(x, y, z) == CellKind.RAIL_NODE) {
			return;
		}
		ops.put(key(x, y, z), new WorldOp(WorldOp.Kind.PLACE, x, y, z, Role.RAIL_NODE, StylePalette.MTR_RAIL_NODE, heading, ""));
		if (!ops.containsKey(key(x, y - 1, z)) && !site.sturdyTop(x, y - 1, z) && !inStation(x, z)) {
			ops.put(key(x, y - 1, z), new WorldOp(WorldOp.Kind.FILL, x, y - 1, z, Role.FOUNDATION, SUPPORT, Heading.NORTH, ""));
		}
	}

	private boolean inStation(int x, int z) {
		for (final Area area : stations) {
			if (x >= area.minX() && x <= area.maxX() && z >= area.minZ() && z <= area.maxZ()) {
				return true;
			}
		}
		return false;
	}

	/** Nothing in a station, nor in the space of trains on other track. */
	private void put(WorldOp op) {
		final CellKind kind = site.kind(op.x(), op.y(), op.z());
		if (kind == CellKind.RAIL_NODE || kind == CellKind.PROTECTED || kind == CellKind.UNLOADED || kind == CellKind.OUT_OF_WORLD || inStation(op.x(), op.z())
				|| !Double.isNaN(network.rails().near(op.x() + 0.5, op.y() - 1.5, op.z() + 0.5, 2.5, 3))) {
			return;
		}
		ops.put(key(op.x(), op.y(), op.z()), op);
	}

	/** The changes as blocks of a plan placed in {@code frame}, for the hologram. */
	static List<PlannedBlock> picture(List<WorldOp> ops, LocalFrame frame) {
		final List<PlannedBlock> blocks = new ArrayList<>();
		for (final WorldOp op : ops) {
			if (op.kind() == WorldOp.Kind.PLACE && op.role() != null && !op.blockId().equals(MEMBER)) {
				LocalDir front = LocalDir.PLUS_V;
				for (final LocalDir each : LocalDir.values()) {
					if (frame.heading(each) == op.facing()) {
						front = each;
					}
				}
				blocks.add(new PlannedBlock(frame.u(op.x(), op.z()), op.y() - frame.oy(), frame.v(op.x(), op.z()), op.role(), op.blockId(), front, "", op.state()));
			}
		}
		return blocks;
	}

	private static long key(int x, int y, int z) {
		return ((long) x & 0x3FFFFFF) << 38 | ((long) z & 0x3FFFFFF) << 12 | (long) y & 0xFFF;
	}
}
