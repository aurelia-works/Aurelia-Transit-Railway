package org.mtr.aurelia.client.screen;

import net.minecraft.text.Text;
import org.mtr.aurelia.client.LineStarterClient;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.screen.panel.PanelSettings;
import org.mtr.aurelia.depot.DepotHealth;
import org.mtr.aurelia.depot.LineStarter;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Position;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.packet.PacketFetchNetworkData;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Objects;

/** What the panel's Home knows about the player's railway: whether there is a line yet, and which step of building the first one comes now. */
final class PanelHome {

	private PanelHome() {
	}

	private static boolean hasLine() {
		return !MtrBridge.dashboardData().routes.isEmpty();
	}

	/** The server has not said yet whether this world has a railway. */
	static boolean unknown() {
		return !hasLine() && !PanelSettings.homeSkipped() && LineStarterClient.answer() == null && !PacketFetchNetworkData.ensureLoaded();
	}

	/** A line is known only once the server has sent the network; without the starter, stations are enough for the full page. */
	static boolean firstLine() {
		if (PanelSettings.homeSkipped()) {
			return false;
		}
		final boolean hasStations = !MinecraftClientData.getInstance().stations.isEmpty() || !MtrBridge.dashboardData().stations.isEmpty();
		return LineStarterClient.answer() != null || !hasLine() && (!hasStations || LineStarterClient.available() && PacketFetchNetworkData.ensureLoaded());
	}

	/** The step the player is at: 0 and 1 the stations, 2 the track, 3 start, 4 ride. */
	static int step() {
		final LineStarter.Answer answer = LineStarterClient.answer();
		if (answer != null && answer.outcome() == LineStarter.Outcome.STARTED) {
			return 4;
		}
		final int stations = Math.max((int) MtrBridge.dashboardData().stations.stream().filter(station -> !station.savedRails.isEmpty()).count(),
				(int) MinecraftClientData.getInstance().stations.stream().filter(station -> !station.savedRails.isEmpty()).count());
		if (stations < 2) {
			return stations;
		}
		return answer != null && answer.outcome() == LineStarter.Outcome.NOT_JOINED ? 2 : 3;
	}
	/** Where the track between the stations stops, once the server said so. */
	@Nullable
	static Position lineGap() {
		final LineStarter.Answer answer = LineStarterClient.answer();
		return answer == null || answer.gap() == null ? null : answer.gap().from();
	}
	/** What to do now, in one or two short sentences. */
	static Text stepText(int step) {
		final LineStarter.Answer answer = LineStarterClient.answer();
		if (answer != null && answer.gap() != null) {
			return DepotHealthScreen.describeGap(answer.gap());
		}
		if (answer != null) {
			return Text.translatable("gui.aurelia.home.line." + answer.outcome().name().toLowerCase(Locale.ROOT), answer.name());
		}
		return Text.translatable("gui.aurelia.home.new.body." + (step + 1));
	}
	static int brokenDepots() {
		int broken = 0;
		for (final Depot depot : MtrBridge.dashboardData().depots) {
			if (!DepotHealth.check(MtrBridge.depotInfo(depot)).isEmpty()) {
				broken++;
			}
		}
		return broken;
	}
	/** What Home shows of the railway; when it changes, the page is made again. */
	static int state() {
		return Objects.hash(firstLine(), step(), LineStarterClient.waiting(), LineStarterClient.answer(), brokenDepots());
	}
}
