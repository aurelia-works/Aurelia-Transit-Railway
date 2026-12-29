package org.mtr.aurelia.track;

import net.minecraft.text.TranslatableTextContent;
import org.junit.jupiter.api.Test;
import org.mtr.atr.mixin.OverlayMessageAccessor;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.TransportMode;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;

import java.util.HashMap;
import java.util.Map;

import java.lang.reflect.Modifier;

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
						final float turn = RailAdvice.turnToFit(FIRST, firstAngle, aimed, angle, true);
						final int steps = Math.round(Math.abs(turn) / NodeTurn.STEP_DEGREES);
						if (turn == 0) {
							hopeless++;
						} else {
							advised++;
							// NodeTurn.degrees wraps as the Track Rotator does
							assertTrue(fits(aimed, NodeTurn.degrees(at + Math.round(turn / NodeTurn.STEP_DEGREES)), firstAngle), place);
						}
						for (int smaller = 1; smaller < (turn == 0 ? NodeTurn.STEPS / 2 + 1 : steps); smaller++) {
							assertFalse(fits(aimed, NodeTurn.degrees(at + smaller), firstAngle), place + " right " + smaller);
							assertFalse(fits(aimed, NodeTurn.degrees(at - smaller), firstAngle), place + " left " + smaller);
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
		// right of 168.75 is 0, not 180: 180 would fit here and 0 does not, so the answer is one step back
		final Position wrapping = new Position(0, 64, -20);
		assertEquals(-NodeTurn.STEP_DEGREES, RailAdvice.turnToFit(FIRST, 157.5F, wrapping, 168.75F, true));
		assertTrue(fits(wrapping, 157.5F, 157.5F));
		assertFalse(fits(wrapping, 0, 157.5F));
		for (int at = 0; at < NodeTurn.STEPS; at++) {
			final Position aimed = new Position(20, 64, 0);
			final float turn = RailAdvice.turnToFit(FIRST, 0, aimed, NodeTurn.degrees(at), true);
			if (turn != 0 && !fits(aimed, NodeTurn.degrees(at), 0)) {
				final int step = at + Math.round(turn / NodeTurn.STEP_DEGREES);
				assertEquals(true, fits(aimed, NodeTurn.degrees(step), 0), "from step " + at + " by " + turn);
			}
		}
	}

	/** On a free block the angle is the player's view: any value, not wrapped, and the preview keeps one answer per key. */
	@Test
	void theViewKeepsOneAnswerPerKeyAndTheAnswerFits() {
		int advised = 0;
		for (final Position aimed : new Position[]{new Position(20, 64, 0), new Position(0, 64, -20), new Position(17, 64, 6), new Position(-9, 64, 23)}) {
			final Map<String, Float> answers = new HashMap<>();
			for (int i = -1440; i < 1440; i++) {
				final float view = i * 0.25F + 0.1F;
				final float turn = RailAdvice.turnToFit(FIRST, 0, aimed, view, false);
				final String place = aimed.getX() + " " + aimed.getZ() + " view " + view;
				final Float before = answers.put(RailAdvice.angleKey(FIRST, aimed, view), turn);
				assertTrue(before == null || before == turn, place);
				if (turn != 0 && !fits(aimed, view, 0)) {
					advised++;
					assertTrue(fits(aimed, view + turn, 0), place);
				}
			}
		}
		assertTrue(advised > 100, "views that need a turn: " + advised);
	}

	@Test
	void aCableCarPlatformBetweenStationNodesIsNotToldToUseStationNodes() {
		assertEquals("message.aurelia_transit_architecture.rail.cable_car", cableCarKey(true, true));
		assertEquals("message.aurelia_transit_architecture.rail.cable_car_platform", cableCarKey(true, false));
		assertEquals("message.aurelia_transit_architecture.rail.cable_car", cableCarKey(false, false));
	}

	private static String cableCarKey(boolean platformOrSiding, boolean bothStations) {
		return ((TranslatableTextContent) RailAdvice.wrongShape(null, 0, null, 0, false, TransportMode.CABLE_CAR, platformOrSiding, bothStations).getContent()).getKey();
	}

	private static boolean fits(Position aimed, float aimedAngle, float firstAngle) {
		final ObjectObjectImmutablePair<Angle, Angle> angles = Rail.getAngles(aimed, aimedAngle, FIRST, firstAngle);
		return Rail.newRail(aimed, angles.left(), FIRST, angles.right(), Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), 80, 80, false, false, true, false, false, TransportMode.TRAIN).isValid();
	}

	/** The advice reads the action bar through this accessor; a renamed field would only show up as a crash in the game. */
	@Test
	void theActionBarAccessorIsApplied() throws ReflectiveOperationException {
		final Class<?> hud = Class.forName("net.minecraft.client.gui.hud.InGameHud", false, getClass().getClassLoader());
		assertTrue(OverlayMessageAccessor.class.isAssignableFrom(hud));
		assertFalse(Modifier.isAbstract(hud.getMethod("atr$overlayMessage").getModifiers()));
	}
}
