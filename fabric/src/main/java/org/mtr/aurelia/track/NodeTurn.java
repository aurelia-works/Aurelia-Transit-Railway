package org.mtr.aurelia.track;

import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.com.google.gson.JsonObject;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * The rails joined to a node, rebuilt for a new node angle. Only the turned end's angle changes: the other end keeps the
 * angle it had, and everything else on the rail stays (see {@link RailJson}). The turned end's angle is the one MTR's
 * connector would give it, from {@link Rail#getAngles} with the node's new angle and the other node's angle. No Minecraft
 * here, so it runs in plain tests.
 */
public final class NodeTurn {

	/** Node angles come in 16 steps of 11.25 degrees over 180 degrees ({@link org.mtr.aurelia.NodeAngles}). */
	public static final int STEPS = 16;
	public static final float STEP_DEGREES = 11.25F;

	private NodeTurn() {
	}

	/** The node step for a node angle in degrees (0 to 168.75). */
	public static int stepOf(float nodeAngle) {
		return Math.floorMod(Math.round(nodeAngle / STEP_DEGREES), STEPS);
	}

	public static int turn(int step, boolean clockwise) {
		return Math.floorMod(step + (clockwise ? 1 : -1), STEPS);
	}

	public static float degrees(int step) {
		return Math.floorMod(step, STEPS) * STEP_DEGREES;
	}

	/**
	 * Every rail in {@code rails} rebuilt with the end at {@code node} at the new node angle {@code newNodeAngle};
	 * {@code otherNodeAngle} gives the node angle at a rail's other end (null: no node there, so the rail's own angle is
	 * used). The answer has either all the rebuilt rails or, when one can't be built, the reason and no rails.
	 */
	public static Result rebuild(List<Rail> rails, Position node, float newNodeAngle, Function<Position, Float> otherNodeAngle) {
		final List<Rail> rebuilt = new ArrayList<>();
		for (final Rail rail : rails) {
			final JsonObject jsonObject = RailJson.write(rail);
			final Position position1 = RailJson.position(jsonObject, RailJson.POSITION_1);
			final Position position2 = RailJson.position(jsonObject, RailJson.POSITION_2);
			final boolean atStart = position1.equals(node);
			if (!atStart && !position2.equals(node)) {
				continue;
			}
			if (position1.equals(position2)) {
				return Result.refused(Reason.INVALID);
			}

			final Position other = atStart ? position2 : position1;
			final Float otherAngle = otherNodeAngle.apply(other);
			final float otherNode = otherAngle != null ? otherAngle : RailJson.angle(jsonObject, atStart ? RailJson.ANGLE_2 : RailJson.ANGLE_1).angleDegrees;
			final ObjectObjectImmutablePair<Angle, Angle> angles = atStart ? Rail.getAngles(node, newNodeAngle, other, otherNode) : Rail.getAngles(other, otherNode, node, newNodeAngle);
			final Angle newAngle = atStart ? angles.left() : angles.right();
			jsonObject.addProperty(atStart ? RailJson.ANGLE_1 : RailJson.ANGLE_2, newAngle.toString());

			final Rail newRail = RailJson.read(jsonObject);
			if (newRail == null || !newRail.isValid()) {
				return Result.refused(newRail != null && (newRail.isPlatform() || newRail.isSiding()) ? Reason.PLATFORM_OR_SIDING : Reason.TOO_TIGHT);
			}
			rebuilt.add(newRail);
		}
		return new Result(rebuilt, null);
	}

	public enum Reason {
		/** The rebuilt rail's curve can't be made at the new angle (MTR's own rule for a valid rail). */
		TOO_TIGHT,
		/** A platform or siding can't be laid at the new angle. */
		PLATFORM_OR_SIDING,
		INVALID,
		/** The node's track couldn't be read. */
		NO_ANSWER,
		/** Cable car nodes turn in 45 degree steps only, with their own rules. */
		CABLE_CAR
	}

	public static final class Result {

		public final List<Rail> rails;
		@Nullable
		public final Reason refused;

		Result(List<Rail> rails, @Nullable Reason refused) {
			this.rails = rails;
			this.refused = refused;
		}

		static Result refused(Reason reason) {
			return new Result(new ArrayList<>(), reason);
		}
	}
}
