package org.mtr.aurelia.track;

import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.TransportMode;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import org.mtr.core.tool.Angle;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.BlockState;
import org.mtr.mod.Init;
import org.mtr.mod.block.BlockNode;

import javax.annotation.Nullable;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Why a rail connector can't join two places, in words that say what to do. The preview shows it while the player aims and
 * the server gives the same answer to a click, so both always agree. {@code first} is the node clicked first, {@code aimed}
 * the node, or the free block, being pointed at.
 */
public final class RailAdvice {

	private RailAdvice() {
	}

	/** Checks that need no geometry; null when the two places may be joined. */
	@Nullable
	public static Text wrongPlace(BlockState first, BlockState aimed, boolean aimedHasRoom, TransportMode transportMode, boolean fitsConnector) {
		if (!(first.getBlock().data instanceof BlockNode)) {
			return text("first_gone");
		}
		if (aimed.getBlock().data instanceof BlockNode) {
			return ((BlockNode) aimed.getBlock().data).transportMode == transportMode && fitsConnector ? null : text("other_kind");
		}
		return aimedHasRoom ? null : text("no_room");
	}

	/**
	 * For two places whose rail came out invalid: the smallest turn at the aimed end that makes it fit. {@code bothStations}:
	 * both ends are, or will be, cable car station nodes.
	 */
	public static Text wrongShape(BlockPos first, float firstAngle, BlockPos aimed, float aimedAngle, boolean aimedIsNode, TransportMode transportMode, boolean platformOrSiding, boolean bothStations) {
		if (transportMode.continuousMovement) {
			return text(platformOrSiding && !bothStations ? "cable_car_platform" : "cable_car");
		}
		final float turn = turnToFit(Init.blockPosToPosition(first), firstAngle, Init.blockPosToPosition(aimed), aimedAngle, aimedIsNode);
		if (turn == 0) {
			return text("node_between");
		}
		// made here: the render thread and the server thread both come through, and a DecimalFormat can't be shared
		final DecimalFormat degrees = new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.ROOT));
		return text((aimedIsNode ? "turn_node_" : "turn_you_") + (turn > 0 ? "right" : "left"), degrees.format(Math.abs(turn)));
	}

	/**
	 * Degrees to turn the aimed end, clockwise positive, in the node's own steps; 0 when no turn helps. A node wraps from
	 * 168.75 back to 0, which is not the same rail end as 180; the player's view ({@code aimedIsNode} false) does not wrap.
	 */
	static float turnToFit(Position first, float firstAngle, Position aimed, float aimedAngle, boolean aimedIsNode) {
		for (int step = 1; step <= NodeTurn.STEPS / 2; step++) {
			for (int side = 1; side >= -1; side -= 2) {
				final float turn = side * step * NodeTurn.STEP_DEGREES;
				final ObjectObjectImmutablePair<Angle, Angle> angles = Rail.getAngles(aimed, aimedIsNode ? NodeTurn.degrees(NodeTurn.stepOf(aimedAngle) + side * step) : aimedAngle + turn, first, firstAngle);
				if (Rail.newPlatformRail(aimed, angles.left(), first, angles.right(), Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TransportMode.TRAIN).isValid()) {
					return turn;
				}
			}
		}
		return 0;
	}

	/**
	 * Changes whenever {@link #turnToFit} can answer differently for the same two places. The core rounds an end to 22.5
	 * degrees and flips it where it is 90 degrees off the line to the other end; turns come in node steps, so both can only
	 * happen as the angle, or its difference from that line, passes a whole step.
	 */
	public static String angleKey(Position first, Position aimed, float aimedAngle) {
		final float line = (float) Math.toDegrees(Math.atan2(first.getZ() - aimed.getZ(), first.getX() - aimed.getX()));
		return Math.floor(aimedAngle / NodeTurn.STEP_DEGREES) + "/" + Math.floor((aimedAngle - line) / NodeTurn.STEP_DEGREES);
	}

	public static MutableText text(String key, Object... arguments) {
		return Text.translatable("message.aurelia_transit_architecture.rail." + key, arguments).formatted(Formatting.RED);
	}
}
