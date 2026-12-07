// Ported from StationSticker (github.com/rstr1nity/StationStickerMTR), MIT licence, Copyright (c) 2026 Tr1nity. See CREDITS.md.
package com.aureliatransit.architecture.client.wayfinding;

import com.aureliatransit.architecture.block.TextSignBlock;
import com.aureliatransit.architecture.client.wayfinding.logic.LineSignSource;
import com.aureliatransit.architecture.terminal.LineDiagramBuilder;
import com.aureliatransit.architecture.terminal.SystemMap;
import com.aureliatransit.architecture.terminal.Terminals;
import com.aureliatransit.architecture.text.PanelLayout;
import com.aureliatransit.architecture.text.Tr;
import com.aureliatransit.architecture.transit.PlatformReference;
import com.aureliatransit.architecture.transit.ServiceSnapshot;
import com.aureliatransit.architecture.transit.StationNames;
import com.aureliatransit.architecture.transit.StationSnapshot;
import com.aureliatransit.architecture.wayfinding.BadgeShape;
import com.aureliatransit.architecture.wayfinding.LineBadge;
import com.aureliatransit.architecture.wayfinding.LineBadges;
import com.aureliatransit.architecture.wayfinding.WayfindingPanelKind;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

import java.util.List;
import java.util.function.ToIntFunction;

/**
 * The line signs' facts, read for one sign once a second ({@link #model}), and their faces, built only when the facts change
 * ({@link #faces}). A hanging sign is read from both sides, so a line diagram's face over each side shows the platform on that
 * side and runs the way its trains go as seen from there, and the next-stations sign swaps its sides on the back.
 *
 * <p>Ported from StationSticker (MIT licence, Copyright (c) 2026 Tr1nity, {@code stationsticker}): the platform a face shows is
 * found from where the platforms lie, and the sides of the next-stations sign are the nearest platforms of the line on the
 * viewer's left and right, a platform where trains run on before one where they terminate.
 */
public final class LineSigns {

	/** Facts of a line diagram: each face's diagram and whether it reads from the right. */
	record DiagramModel(LineDiagramBuilder.Diagram front, boolean frontReversed, LineDiagramBuilder.Diagram back, boolean backReversed) {
	}

	/** Facts of a next-stations sign, as its front's viewer sees them. */
	record StationsModel(LineDiagramBuilder.Side left, LineDiagramBuilder.Side right) {
	}

	record MapModel(SystemMap map, String here) {
	}

	record TrainModel(LineSignFaces.NextTrain train, String platform) {
	}

	public record Faces(PanelLayout.Panel front, PanelLayout.Panel back) {
	}

	private LineSigns() {
	}

	public static boolean draws(WayfindingPanelKind kind) {
		return kind.automatic();
	}

	/** What the sign at {@code pos} shows now; equal facts give an equal model. */
	public static Object model(WayfindingPanelKind kind, BlockPos pos, Direction facing, long nowMillis) {
		return switch (kind) {
			case LINE_DIAGRAM -> diagram(pos, facing);
			case NEXT_STATIONS -> stations(pos, facing);
			case NETWORK_MAP -> map(pos);
			default -> train(pos, nowMillis);
		};
	}

	public static Faces faces(Object model, float w, float h, ToIntFunction<String> measure) {
		if (model instanceof DiagramModel d) {
			return new Faces(LineSignFaces.lineDiagram(d.front(), d.frontReversed(), w, h, measure),
					LineSignFaces.lineDiagram(d.back(), d.backReversed(), w, h, measure));
		}
		if (model instanceof StationsModel s) {
			return new Faces(LineSignFaces.nextStations(s.left(), s.right(), w, h, measure), LineSignFaces.nextStations(s.right(), s.left(), w, h, measure));
		}
		if (model instanceof MapModel m) {
			return new Faces(LineSignFaces.networkMap(m.map(), m.here(), w, h, measure), null);
		}
		final TrainModel t = (TrainModel) model;
		return new Faces(LineSignFaces.nextTrain(t.train(), t.platform(), w, h, measure), null);
	}

	// ---- line diagram ------------------------------------------------------------------------------------------------

	private static DiagramModel diagram(BlockPos pos, Direction facing) {
		final List<LineDiagramBuilder.Route> routes = LineSignSource.routes();
		final List<Long> here = LineSignSource.platformsHere(pos);
		final Direction right = TextSignBlock.localRight(facing);
		final long frontPlatform = onSide(pos, here, facing);
		final long backPlatform = onSide(pos, here, facing.getOpposite());
		final LineDiagramBuilder.Diagram front = LineDiagramBuilder.diagram(routes, frontPlatform);
		final LineDiagramBuilder.Diagram back = LineDiagramBuilder.diagram(routes, backPlatform);
		return new DiagramModel(front, runsLeft(front, frontPlatform, right), back, runsLeft(back, backPlatform, right.getOpposite()));
	}

	/** The platform of {@code here} lying on the {@code side} of the sign, else the closest one; 0 when there is none. */
	private static long onSide(BlockPos pos, List<Long> here, Direction side) {
		for (final long id : here) {
			final double[] mid = LineSignSource.mid(id);
			if (mid != null && (mid[0] - pos.getX() - 0.5) * side.getOffsetX() + (mid[2] - pos.getZ() - 0.5) * side.getOffsetZ() > 0) {
				return id;
			}
		}
		return here.isEmpty() ? 0 : here.get(0);
	}

	/** True when trains at {@code platformId} run to the left of a viewer whose right is {@code right}. */
	private static boolean runsLeft(LineDiagramBuilder.Diagram diagram, long platformId, Direction right) {
		final double[] from = LineSignSource.mid(platformId);
		final double[] to = LineSignSource.mid(diagram.nextPlatformId());
		if (diagram.isEmpty() || from == null || to == null) {
			return false;
		}
		final double along = (to[0] - from[0]) * right.getOffsetX() + (to[2] - from[2]) * right.getOffsetZ();
		return diagram.towardsNext() ? along < 0 : along > 0;
	}

	// ---- next-stations sign ------------------------------------------------------------------------------------------

	private static StationsModel stations(BlockPos pos, Direction facing) {
		final List<LineDiagramBuilder.Route> routes = LineSignSource.routes();
		final List<PlatformReference> platforms = LineSignSource.stationPlatforms(pos);
		final Direction right = TextSignBlock.localRight(facing);
		final double cx = pos.getX() + 0.5;
		final double cy = pos.getY() + 0.5;
		final double cz = pos.getZ() + 0.5;
		// both sides show the line of the platform nearest the sign
		Integer line = null;
		double nearest = Double.MAX_VALUE;
		for (final PlatformReference platform : platforms) {
			final double[] mid = LineSignSource.mid(platform.id());
			final LineDiagramBuilder.Side side = LineDiagramBuilder.side(routes, platform.id(), null);
			if (mid == null || side == null) {
				continue;
			}
			final double distance = square(mid[0] - cx) + square(mid[1] - cy) + square(mid[2] - cz);
			if (distance < nearest) {
				nearest = distance;
				line = side.badge().rgb();
			}
		}
		if (line == null) {
			return new StationsModel(null, null);
		}
		LineDiagramBuilder.Side left = null;
		LineDiagramBuilder.Side rightSide = null;
		double leftDistance = Double.MAX_VALUE;
		double rightDistance = Double.MAX_VALUE;
		for (final PlatformReference platform : platforms) {
			final double[] mid = LineSignSource.mid(platform.id());
			final LineDiagramBuilder.Side side = LineDiagramBuilder.side(routes, platform.id(), line);
			if (mid == null || side == null) {
				continue;
			}
			final double distance = square(mid[0] - cx) + square(mid[1] - cy) + square(mid[2] - cz);
			if ((mid[0] - cx) * right.getOffsetX() + (mid[2] - cz) * right.getOffsetZ() < 0) {
				if (left == null || better(side, distance, left, leftDistance)) {
					left = side;
					leftDistance = distance;
				}
			} else if (rightSide == null || better(side, distance, rightSide, rightDistance)) {
				rightSide = side;
				rightDistance = distance;
			}
		}
		return new StationsModel(left, rightSide);
	}

	private static boolean better(LineDiagramBuilder.Side candidate, double distance, LineDiagramBuilder.Side current, double currentDistance) {
		return candidate.boarding() != current.boarding() ? candidate.boarding() : distance < currentDistance;
	}

	private static double square(double value) {
		return value * value;
	}

	// ---- network map and next train ----------------------------------------------------------------------------------

	private static MapModel map(BlockPos pos) {
		final StationSnapshot snapshot = LineSignSource.station(pos);
		final long id = snapshot.station() == null ? 0 : snapshot.station().id();
		final String name = snapshot.station() == null ? "" : snapshot.station().displayName();
		return new MapModel(Terminals.source().systemMap(id), name);
	}

	private static TrainModel train(BlockPos pos, long nowMillis) {
		final List<Long> here = LineSignSource.platformsHere(pos);
		final long platform = here.isEmpty() ? 0 : here.get(0);
		final ServiceSnapshot service = LineSignSource.nextTrain(pos, platform, nowMillis);
		if (service == null) {
			return new TrainModel(null, "");
		}
		final long seconds = Math.max(0, (service.arrivalMillis() - nowMillis) / 1000);
		// the face shows whole minutes or "due", so the model keeps only that: it changes once a minute, not every second
		final long shown = seconds <= 30 ? 0 : (seconds + 30) / 60 * 60;
		final LineBadge badge = new LineBadge(LineBadges.label(service.routeNumber(), service.routeName()), service.routeColor(), BadgeShape.ROUNDED);
		final String platformName = service.platformName().isEmpty() ? "" : Tr.t("linemap_platform", service.platformName());
		return new TrainModel(new LineSignFaces.NextTrain(badge, StationNames.display(service.destination()), shown, service.terminating()), platformName);
	}
}
