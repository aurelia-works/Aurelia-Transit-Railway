package org.mtr.aurelia.client.screen;

import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.TrackGapClient;
import org.mtr.aurelia.jump.JumpTarget;
import org.mtr.aurelia.depot.DepotHealth;
import org.mtr.aurelia.depot.TrackGap;
import org.mtr.aurelia.depot.TrackGapSync;
import org.mtr.aurelia.overlap.Point;
import org.mtr.core.data.Position;

import javax.annotation.Nullable;
import java.util.Locale;

/** What is wrong with a depot in words, and the place where its track stops. */
final class DepotProblems {

	private DepotProblems() {
	}

	static Text describe(DepotHealth.Problem problem) {
		final String key = "gui.aurelia.depots.problem." + problem.key();
		return problem.key().equals("path_between")
				? Text.translatable(key, MtrBridge.platformLabel((Long) problem.args().get(0)), MtrBridge.platformLabel((Long) problem.args().get(1)))
				: Text.translatable(key, problem.args().toArray());
	}

	/** What the server found for {@link TrackGapClient#ask}, or null when nobody asked. */
	@Nullable
	static Text gap() {
		if (TrackGapClient.state() == TrackGapClient.State.IDLE) {
			return null;
		}
		final TrackGapSync.Answer answer = TrackGapClient.answer();
		if (answer == null) {
			return Text.translatable(TrackGapClient.state() == TrackGapClient.State.ASKED ? "gui.aurelia.depots.gap.looking" : "gui.aurelia.depots.gap.unknown");
		}
		final TrackGap.Result gap = answer.gap();
		final Text found = Text.translatable("gui.aurelia.depots.gap." + gap.kind().name().toLowerCase(Locale.ROOT), coordinates(gap.from()), coordinates(gap.to()), gap.from().manhattanDistance(gap.to()));
		return answer.siding().isEmpty() ? found : Text.translatable("gui.aurelia.depots.gap.siding", answer.siding(), found);
	}

	/** Where the track stops for this depot, or null when that is not known or nothing is in the way. */
	@Nullable
	static Position gapPosition(long depotId) {
		final TrackGapSync.Answer answer = TrackGapClient.answer();
		return answer == null || answer.depotId() != depotId || answer.gap().kind() == TrackGap.Kind.OPEN ? null : answer.gap().from();
	}

	static void goTo(Position position) {
		final MinecraftClient client = MinecraftClient.getInstance();
		if (client.player != null) {
			client.player.networkHandler.sendCommand(JumpTarget.command(new Point(position.getX(), position.getY() + 1, position.getZ())));
			client.setScreen(null);
		}
	}

	private static String coordinates(Position position) {
		return position.getX() + " " + position.getY() + " " + position.getZ();
	}
}
