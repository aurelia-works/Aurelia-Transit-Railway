package org.mtr.aurelia.track;

import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

/** Track undo put a player's old rails and nodes back over whatever another player had changed there since. */
public class TrackUndoTest {

	private static final String BEFORE = rail(0, 80);
	private static final String AFTER = rail(0, 120);

	@BeforeAll
	public static void bootstrap() {
		SharedConstants.createGameVersion();
		Bootstrap.initialize();
	}

	@Test
	public void putsBackOnlyRailsStillAsTheStepLeftThem() {
		final TrackUndo.Step step = new TrackUndo.Step(World.OVERWORLD)
				.rail(BEFORE, AFTER)
				.rail(rail(8, 80), rail(8, 120))
				.rail(rail(16, 80), rail(16, 120));
		// untouched, repainted by someone else, and removed
		final TrackUndo.Plan plan = plan(step, Blocks.AIR.getDefaultState(), Arrays.asList(AFTER, rail(8, 40), null));
		Assertions.assertEquals(List.of(BEFORE), plan.rails);
		Assertions.assertEquals(2, plan.skipped);
	}

	@Test
	public void undoesYourOwnChangesNewestFirst() {
		final String newest = rail(0, 160);
		final TrackUndo.Plan second = plan(new TrackUndo.Step(World.OVERWORLD).rail(AFTER, newest), Blocks.AIR.getDefaultState(), List.of(newest));
		Assertions.assertEquals(List.of(AFTER), second.rails);
		final TrackUndo.Plan first = plan(new TrackUndo.Step(World.OVERWORLD).rail(BEFORE, AFTER), Blocks.AIR.getDefaultState(), second.rails);
		Assertions.assertEquals(List.of(BEFORE), first.rails);
		Assertions.assertEquals(0, first.skipped);
	}

	/** MTR keeps the signal colours a rail had when it takes a changed one, and signalling a rail is not one of these tools' changes. */
	@Test
	public void signalColoursDoNotStandInTheWay() {
		final TrackUndo.Step step = new TrackUndo.Step(World.OVERWORLD).rail(BEFORE, AFTER);
		final TrackUndo.Plan plan = plan(step, Blocks.AIR.getDefaultState(), List.of(AFTER.replaceFirst("}$", ",\"signalColors\":[16711680]}")));
		Assertions.assertEquals(List.of(BEFORE), plan.rails);
		Assertions.assertEquals(0, plan.skipped);
	}

	@Test
	public void aTurnGoesBackWholeOrNotAtAll() {
		final TrackUndo.Step step = new TrackUndo.Step(World.OVERWORLD)
				.block(BlockPos.ORIGIN, Blocks.STONE.getDefaultState(), Blocks.DIRT.getDefaultState())
				.rail(BEFORE, AFTER);
		final TrackUndo.Plan untouched = plan(step, Blocks.DIRT.getDefaultState(), List.of(AFTER));
		Assertions.assertEquals(1, untouched.blocks.size());
		Assertions.assertEquals(List.of(BEFORE), untouched.rails);

		for (final TrackUndo.Plan changed : List.of(plan(step, Blocks.GLASS.getDefaultState(), List.of(AFTER)), plan(step, Blocks.DIRT.getDefaultState(), List.of(rail(0, 40))))) {
			Assertions.assertTrue(changed.blocks.isEmpty());
			Assertions.assertTrue(changed.rails.isEmpty());
			Assertions.assertEquals(2, changed.skipped);
		}
	}

	private static TrackUndo.Plan plan(TrackUndo.Step step, BlockState node, List<String> currentRails) {
		return TrackUndo.plan(step, pos -> node, pos -> true, currentRails);
	}

	private static String rail(int x, int speed) {
		return "{\"position1\":{\"x\":" + x + ",\"y\":0,\"z\":0},\"position2\":{\"x\":" + x + ",\"y\":0,\"z\":6},\"speedLimit1\":" + speed + "}";
	}
}
