package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ClientOperators;
import org.mtr.aurelia.client.EngineClient;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.mod.InitClient;
import org.mtr.mod.engine.JunctionPriority;
import org.mtr.mod.packet.PacketFetchNetworkData;

import java.util.Comparator;
import java.util.Locale;

/**
 * The signaller: which lines go first at junctions. High Speed lines always do; an operator switches any other line to
 * go first too. Reached only from the Engine tab of the Aurelia panel.
 */
public final class SignallerScreen extends AureliaFrame {

	private OptionList lines;
	/** How many routes the list was drawn from; the network can arrive after the screen opens. */
	private int shown;
	/** Ticks left to wait for the network before saying the world has no lines. */
	private int loadingTicks;

	public SignallerScreen(Screen parent) {
		super(Text.translatable("gui.aurelia.signaller.title"), parent);
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_WORLD;
	}

	@Override
	protected int maxWidth() {
		return 420;
	}

	@Override
	protected Text searchHint() {
		return Text.translatable("gui.aurelia.kit.search");
	}

	@Override
	protected void searched(String text) {
		lines.search(text);
	}

	@Override
	protected Text hint() {
		return Text.translatable("gui.aurelia.signaller.hint");
	}

	@Override
	protected void build() {
		lines = addDrawableChild(new OptionList(body, accent()));
		lines.search(searchText());
		if (MtrBridge.dashboardData().routes.isEmpty()) {
			// the Dashboard has not loaded the network this session: load it without opening the Dashboard
			loadingTicks = 60;
			InitClient.REGISTRY_CLIENT.sendPacketToServer(PacketFetchNetworkData.create());
		}
		fill();
	}

	/** Each switch reads the server's answer itself, so the list is only rebuilt when lines come or go. */
	private void fill() {
		shown = MtrBridge.dashboardData().routes.size();
		lines.whenEmpty(Text.translatable(loadingTicks > 0 ? "gui.aurelia.signaller.loading" : "gui.aurelia.signaller.none"));
		lines.set(MtrBridge.dashboardData().routes.stream().sorted(Comparator.comparing(route -> MtrBridge.displayName(route.getName()).toLowerCase(Locale.ROOT))).map(route -> {
			final boolean express = JunctionPriority.isExpress(route);
			final String name = MtrBridge.displayName(route.getName());
			final Text stops = NetworkRows.route(route).detail();
			return Option.toggle(express ? Text.translatable("gui.aurelia.signaller.express", name) : Text.literal(name),
							() -> express || JunctionPriority.signallerRoutes().contains(route.getId()),
							() -> EngineClient.requestFirst(route.getId(), !JunctionPriority.signallerRoutes().contains(route.getId())))
					.detail(() -> stops)
					.help(express ? "gui.aurelia.signaller.express.tooltip" : ClientOperators.isOperatorOrCreative(client) ? "gui.aurelia.signaller.hint" : "gui.aurelia.signaller.line.tooltip")
					.enabled(() -> !express && ClientOperators.isOperatorOrCreative(client));
		}).toList());
	}

	@Override
	public void tick() {
		final boolean gaveUp = loadingTicks > 0 && --loadingTicks == 0;
		if (gaveUp || shown != MtrBridge.dashboardData().routes.size()) {
			fill();
		}
	}

	/** In single player a pausing screen stops the train simulation, which would never answer the network request. */
	@Override
	public boolean shouldPause() {
		return false;
	}
}
