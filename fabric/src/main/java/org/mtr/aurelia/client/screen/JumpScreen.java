package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ClientOperators;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.aurelia.dashboard.DashboardParentAccess;
import org.mtr.aurelia.jump.JumpTarget;
import org.mtr.aurelia.overlap.Point;
import org.mtr.core.data.AreaBase;
import org.mtr.core.data.Position;
import org.mtr.core.data.SavedRailBase;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Jump to any station, platform, depot or siding (MTR #1112). Sends a normal /tp command, so the server decides who may
 * use it (operators / cheats on), exactly as if the player typed it.
 */
public final class JumpScreen extends AureliaFrame implements DashboardParentAccess {

	/** A place to go: what to show and the command that gets there. */
	private record Target(String name, String where, String command) {
	}

	private OptionList places;

	public JumpScreen(Screen parent) {
		super(Text.translatable("gui.aurelia.jump.title"), parent);
	}

	@Override
	protected int maxWidth() {
		return 420;
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_BUILD;
	}

	@Override
	protected Text searchHint() {
		return Text.translatable("gui.aurelia.jump.search");
	}

	@Override
	protected void searched(String text) {
		places.search(text);
	}

	@Override
	protected Text hint() {
		return Text.translatable(canTeleport() ? "gui.aurelia.jump.help" : "gui.aurelia.jump.no_permission");
	}

	@Override
	protected int hintColour() {
		return canTeleport() ? AureliaPalette.TEXT_DIM : AureliaPalette.DANGER;
	}

	private boolean canTeleport() {
		return ClientOperators.isOperator(client);
	}

	/** Stations and depots jump onto their first platform or siding. */
	@Override
	protected void build() {
		final var data = MtrBridge.dashboardData();
		final List<Option> options = new ArrayList<>();
		add(options, "gui.aurelia.rows.stations", areas(data.stations));
		add(options, "gui.aurelia.rows.depots", areas(data.depots));
		final List<Target> platforms = new ArrayList<>();
		data.platforms.forEach(platform -> addRail(platforms, platform, "gui.aurelia.stops.platform"));
		add(options, "gui.aurelia.rows.platforms_heading", platforms);
		final List<Target> sidings = new ArrayList<>();
		data.sidings.forEach(siding -> addRail(sidings, siding, "gui.aurelia.height.siding"));
		add(options, "gui.aurelia.rows.sidings_heading", sidings);
		places = addDrawableChild(new OptionList(body, accent()).whenEmpty(Text.translatable("gui.aurelia.jump.none")));
		places.set(options);
		places.search(searchText());
		focusSearch();
	}

	private void add(List<Option> options, String heading, List<Target> targets) {
		if (targets.isEmpty()) {
			return;
		}
		options.add(Option.heading(heading));
		targets.stream().sorted(Comparator.comparing((Target target) -> target.name().toLowerCase(Locale.ROOT))).forEach(target ->
				options.add(Option.action(() -> Text.literal(target.name()), () -> jump(target)).tile().detail(() -> Text.literal(target.where())).enabled(this::canTeleport)));
	}

	private static List<Target> areas(Collection<? extends AreaBase<?, ?>> areas) {
		final List<Target> targets = new ArrayList<>();
		for (final AreaBase<?, ?> area : areas) {
			areaCommand(area).ifPresent(command -> targets.add(new Target(MtrBridge.displayName(area.getName()),
					(area.getMinX() + area.getMaxX()) / 2 + ", " + (area.getMinZ() + area.getMaxZ()) / 2, command)));
		}
		return targets;
	}

	/** The jump command for a station or depot: onto its first platform or siding, else its centre at the player's height. */
	public static Optional<String> areaCommand(AreaBase<?, ?> area) {
		final List<Point> mids = new ArrayList<>();
		area.savedRails.forEach(rail -> mids.add(point(rail.getMidPosition())));
		final Optional<Point> standOn = JumpTarget.standOn(mids);
		if (standOn.isPresent()) {
			return Optional.of(JumpTarget.command(standOn.get()));
		}
		if (MtrBridge.validCorners(area)) {
			final Position center = area.getCenter();
			return Optional.of(JumpTarget.commandKeepingHeight(center.getX(), center.getZ()));
		}
		return Optional.empty();
	}

	/** A platform or siding, named with its station or depot so two "Platform 1" read apart. */
	private static void addRail(List<Target> targets, SavedRailBase<?, ?> rail, String key) {
		final Position mid = rail.getMidPosition();
		final String name = Text.translatable(key, rail.getName()).getString();
		JumpTarget.standOn(List.of(point(mid))).ifPresent(point -> targets.add(new Target(
				rail.area == null ? name : MtrBridge.displayName(rail.area.getName()) + " · " + name, mid.getX() + ", " + mid.getY() + ", " + mid.getZ(), JumpTarget.command(point))));
	}

	private static Point point(Position position) {
		return new Point(position.getX(), position.getY(), position.getZ());
	}

	private void jump(Target target) {
		if (client.player == null || !canTeleport()) {
			return;
		}
		client.player.networkHandler.sendCommand(target.command());
		close();
		client.setScreen(null);
	}

	@Override
	public Screen atr$parentScreen() {
		return parent;
	}
}
