package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.aurelia.announce.StationName;
import org.mtr.aurelia.client.ClientOperators;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.TrainView;
import org.mtr.aurelia.client.ui.AureliaListFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.PickList;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

/**
 * Every train MTR has sent to this client (those within render distance), the one the player rides first: route,
 * next stop, depot and siding, speed against the rail's limit, and the delay MTR predicts. Read-only; refreshes once a
 * second while open.
 */
public final class TrainInspectorScreen extends AureliaListFrame<Long> {

	private static final int REFRESH_TICKS = 20;
	/** A train this close to its time is on time. */
	private static final long ON_TIME_SECONDS = 30;

	private List<TrainView> trains = List.of();
	private int ticks;

	public TrainInspectorScreen(Screen parent) {
		super(Text.translatable("gui.aurelia.trains.title"), parent);
		load();
	}

	private void load() {
		final net.minecraft.client.network.ClientPlayerEntity player = net.minecraft.client.MinecraftClient.getInstance().player;
		if (player != null) {
			trains = MtrBridge.loadedTrains(player.getX(), player.getY(), player.getZ());
		}
	}

	@Override
	public void tick() {
		if (++ticks % REFRESH_TICKS != 0) {
			return;
		}
		load();
		if (train(picked) == null) {
			pick(pickAtStart());
		} else {
			// the options read the picked train themselves
			refreshList();
		}
	}

	@Override
	protected List<PickList.Row<Long>> rows() {
		return trains.stream().map(train -> {
			final String next = name(train.nextStation());
			// a parked train is told apart by its depot
			final String distance = Math.round(train.distance()) + " m" + (name(train.route()).isEmpty() && !train.depot().isEmpty() ? " · " + MtrBridge.displayName(train.depot()) : "");
			final Long delay = train.delaySeconds();
			return new PickList.Row<>(train.id(), Text.literal(title(train)),
					Text.literal(next.isEmpty() ? distance : distance + " · " + Text.translatable("gui.aurelia.trains.next_station", next).getString()),
					name(train.route()).isEmpty() ? AureliaPalette.TEXT_DISABLED : 0xFF000000 | train.routeColor(),
					delay != null && delay >= ON_TIME_SECONDS ? PickList.State.WARNING : train.riding() ? PickList.State.OK : PickList.State.NONE);
		}).toList();
	}

	@Override
	protected Text emptyText() {
		return Text.translatable("gui.aurelia.trains.none");
	}

	@Override
	protected Text pickText() {
		return Text.translatable("gui.aurelia.trains.pick");
	}

	@Nullable
	@Override
	protected Long pickAtStart() {
		return trains.isEmpty() ? null : trains.get(0).id();
	}

	@Override
	protected List<Option> options(Long id) {
		return List.of(
				Option.action("gui.aurelia.jump.go", this::jump).primary()
						.help(() -> Text.translatable(canTeleport() ? "gui.aurelia.trains.jump.tooltip" : "gui.aurelia.jump.no_permission"))
						.enabled(() -> train(id) != null && !train(id).riding() && canTeleport()),
				Option.info(() -> about(train(id))),
				Option.info(() -> timing(train(id))).colour(() -> {
					final TrainView train = train(id);
					return train == null || train.delaySeconds() == null || Math.abs(train.delaySeconds()) < ON_TIME_SECONDS ? AureliaPalette.SUCCESS : AureliaPalette.CAUTION;
				}));
	}

	/** One fact a line. */
	private static Text about(@Nullable TrainView train) {
		if (train == null) {
			return Text.empty();
		}
		final StringJoiner lines = new StringJoiner("\n");
		lines.add(title(train));
		if (!name(train.thisStation()).isEmpty()) {
			lines.add(Text.translatable("gui.aurelia.trains.this_station", name(train.thisStation())).getString());
		}
		if (!name(train.nextStation()).isEmpty()) {
			lines.add(Text.translatable("gui.aurelia.trains.next_station", name(train.nextStation())).getString());
		}
		final String state = train.doorsOpen() ? "doors" : train.manual() ? "manual" : train.onRoute() ? "running" : "depot";
		lines.add(Text.translatable("gui.aurelia.trains.state." + state).getString());
		lines.add(Text.translatable("gui.aurelia.trains.speed", train.speedKmh(), train.limitKmh()).getString());
		lines.add(Text.translatable("gui.aurelia.trains.cars", train.cars(), Math.round(train.length())).getString());
		lines.add(Text.translatable("gui.aurelia.trains.depot", train.depot().isEmpty() ? "?" : MtrBridge.displayName(train.depot()), train.siding().isEmpty() ? "?" : train.siding()).getString());
		return Text.literal(lines.toString());
	}

	private static Text timing(@Nullable TrainView train) {
		if (train == null || train.delaySeconds() == null) {
			return Text.empty();
		}
		final long delay = train.delaySeconds();
		return Math.abs(delay) < ON_TIME_SECONDS ? Text.translatable("gui.aurelia.trains.on_time")
				: delay > 0 ? Text.translatable("gui.aurelia.trains.late", duration(delay)) : Text.translatable("gui.aurelia.trains.early", duration(-delay));
	}

	private static String title(TrainView train) {
		final String route = name(train.route());
		final String destination = name(train.destination());
		final String text = route.isEmpty() ? Text.translatable("gui.aurelia.trains.not_in_service").getString() : route + (destination.isEmpty() ? "" : " → " + destination);
		return (train.riding() ? "★ " : "") + text;
	}

	private static String name(String raw) {
		return MtrBridge.displayName(StationName.routeName(raw)).strip();
	}

	private static String duration(long seconds) {
		return seconds >= 60 ? String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60) : seconds + " s";
	}

	@Nullable
	private TrainView train(@Nullable Long id) {
		return id == null ? null : trains.stream().filter(train -> train.id() == id).findFirst().orElse(null);
	}

	private boolean canTeleport() {
		return ClientOperators.isOperator(client);
	}

	private void jump() {
		final TrainView train = train(picked);
		if (train != null && canTeleport()) {
			client.player.networkHandler.sendCommand(String.format(Locale.ROOT, "atr_jump %.1f %.1f %.1f", train.x(), train.y() + 1, train.z()));
			client.setScreen(null);
		}
	}
}
