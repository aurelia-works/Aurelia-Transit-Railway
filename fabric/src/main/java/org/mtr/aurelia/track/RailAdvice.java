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

	private static final DecimalFormat DEGREES = new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.ROOT));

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

	/** For two places whose rail came out invalid: the smallest turn at the aimed end that makes it fit. */
	public static Text wrongShape(BlockPos first, float firstAngle, BlockPos aimed, float aimedAngle, boolean aimedIsNode, TransportMode transportMode, boolean platformOrSiding) {
		if (transportMode.continuousMovement) {
			return text(platformOrSiding ? "cable_car_platform" : "cable_car");
		}
		final float turn = turnToFit(Init.blockPosToPosition(first), firstAngle, Init.blockPosToPosition(aimed), aimedAngle);
		if (turn == 0) {
			return text("node_between");
		}
		return text((aimedIsNode ? "turn_node_" : "turn_you_") + (turn > 0 ? "right" : "left"), DEGREES.format(Math.abs(turn)));
	}

	/** Degrees to turn the aimed end, clockwise positive, in the node's own steps; 0 when no turn helps. */
	static float turnToFit(Position first, float firstAngle, Position aimed, float aimedAngle) {
		for (int step = 1; step <= NodeTurn.STEPS / 2; step++) {
			for (int side = 1; side >= -1; side -= 2) {
				final float turn = side * step * NodeTurn.STEP_DEGREES;
				final ObjectObjectImmutablePair<Angle, Angle> angles = Rail.getAngles(aimed, aimedAngle + turn, first, firstAngle);
				if (Rail.newPlatformRail(aimed, angles.left(), first, angles.right(), Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TransportMode.TRAIN).isValid()) {
					return turn;
				}
			}
		}
		return 0;
	}

	public static MutableText text(String key, Object... arguments) {
		return Text.translatable("message.aurelia_transit_architecture.rail." + key, arguments).formatted(Formatting.RED);
	}
}
