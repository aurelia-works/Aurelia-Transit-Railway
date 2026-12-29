package org.mtr.aurelia.track;

import org.junit.jupiter.api.Test;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.TransportMode;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The turn the rail connector advises has to work when the player does exactly what it says, and be the smallest that does. */
class RailAdviceTest {

	private static final Position FIRST = new Position(0, 64, 0);

	@Test
	void theAdvisedTurnMakesTheRailFitAndNoSmallerOneDoes() {
		int advised = 0;
		int hopeless = 0;
		for (int x = -24; x <= 24; x += 6) {
			for (int z = -24; z <= 24; z += 6) {
				if (x == 0 && z == 0) {
					continue;
				}
				final Position aimed = new Position(x, 64, z);
				for (int first = 0; first < NodeTurn.STEPS; first += 2) {
					for (int at = 0; at < NodeTurn.STEPS; at++) {
						final float firstAngle = NodeTurn.degrees(first);
						final float angle = NodeTurn.degrees(at);
						if (fits(aimed, angle, firstAngle)) {
							continue; // the connector lays this one and gives no advice
						}
						final String place = aimed.getX() + " " + aimed.getZ() + " first " + firstAngle + " aimed " + angle;
						final float turn = RailAdvice.turnToFit(FIRST, firstAngle, aimed, angle);
						final int steps = Math.round(Math.abs(turn) / NodeTurn.STEP_DEGREES);
						if (turn == 0) {
							hopeless++;
						} else {
							advised++;
							assertTrue(fits(aimed, angle + turn, firstAngle), place);
						}
						for (int smaller = 1; smaller < (turn == 0 ? NodeTurn.STEPS / 2 + 1 : steps); smaller++) {
							assertFalse(fits(aimed, angle + smaller * NodeTurn.STEP_DEGREES, firstAngle), place + " right " + smaller);
							assertFalse(fits(aimed, angle - smaller * NodeTurn.STEP_DEGREES, firstAngle), place + " left " + smaller);
						}
					}
				}
			}
		}
		assertTrue(advised > 100, "places that need a turn: " + advised);
		System.out.println("advised " + advised + ", needs a node in between " + hopeless);
	}

	/** The Track Rotator turns a node by whole steps over half a circle, so the advised turn has to work from there too. */
	@Test
	void theAdviceHoldsForTheAngleTheNodeEndsUpWith() {
		for (int at = 0; at < NodeTurn.STEPS; at++) {
			final Position aimed = new Position(20, 64, 0);
			final float turn = RailAdvice.turnToFit(FIRST, 0, aimed, NodeTurn.degrees(at));
			if (turn != 0 && !fits(aimed, NodeTurn.degrees(at), 0)) {
				final int step = at + Math.round(turn / NodeTurn.STEP_DEGREES);
				assertEquals(true, fits(aimed, NodeTurn.degrees(step), 0), "from step " + at + " by " + turn);
			}
		}
	}

	private static boolean fits(Position aimed, float aimedAngle, float firstAngle) {
		final ObjectObjectImmutablePair<Angle, Angle> angles = Rail.getAngles(aimed, aimedAngle, FIRST, firstAngle);
		return Rail.newRail(aimed, angles.left(), FIRST, angles.right(), Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), 80, 80, false, false, true, false, false, TransportMode.TRAIN).isValid();
	}
}
