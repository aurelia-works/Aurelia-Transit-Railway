package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.text.Text;
import org.mtr.aurelia.announce.StationName;
import org.mtr.aurelia.client.ClientOperators;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.TrainView;
import org.mtr.aurelia.client.ui.AureliaButton;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaListFrame;
import org.mtr.aurelia.client.map.PlacePicture;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.core.tool.Vector;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.VehicleExtension;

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
	private PlacePicture picture;
	private AureliaButton go;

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
				Option.info(() -> timing(train(id))).colour(() -> timingColour(train(id))),
				Option.info(() -> about(train(id))));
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
		lines.add(Text.translatable("gui.aurelia.trains.cars", train.cars(), Math.round(train.length())).getString());
		lines.add(Text.translatable("gui.aurelia.trains.depot", train.depot().isEmpty() ? "?" : MtrBridge.displayName(train.depot()), train.siding().isEmpty() ? "?" : train.siding()).getString());
		return Text.literal(lines.toString());
	}

	@Override
	protected int detailTop(Box detail) {
		return PlacePicture.room(detail);
	}

	@Override
	protected void buildDetail(Box top) {
		picture = new PlacePicture(top);
	}

	/** The map moves along with the train, which has its route's colour. */
	@Override
	protected void drawBody(DrawContext context, int mouseX, int mouseY, float delta) {
		final TrainView train = train(picked);
		go.active = train != null && !train.riding() && canTeleport();
		if (train == null) {
			picture.drawHere(context);
			return;
		}
		double x = train.x();
		double z = train.z();
		for (final VehicleExtension vehicle : MinecraftClientData.getInstance().vehicles) {
			final Vector head = vehicle.getId() == train.id() ? vehicle.getHeadPosition() : null;
			if (head != null) {
				x = head.x;
				z = head.z;
			}
		}
		picture.draw(context, x, z, 120);
		picture.sign(context, x, z, Text.translatable("gui.aurelia.trains.here").getString(), train.routeColor() == 0 ? AureliaPalette.LINE_HOME : AureliaChrome.mix(0xFF000000 | train.routeColor(), 0xFF000000, 0.25F));
		final String state = train.doorsOpen() ? "doors" : train.manual() ? "manual" : train.onRoute() ? "running" : "depot";
		picture.value(context, Text.literal(train.speedKmh() + " km/h"), AureliaPalette.TEXT, Text.translatable("gui.aurelia.trains.state." + state), Text.translatable("gui.aurelia.trains.limit", train.limitKmh()));
	}

	@Override
	protected void buildFooter() {
		go = foot(Text.translatable("gui.aurelia.jump.go"), true, this::jump);
		go.setTooltip(Tooltip.of(Text.translatable(canTeleport() ? "gui.aurelia.trains.jump.tooltip" : "gui.aurelia.jump.no_permission")));
	}

	private static int timingColour(@Nullable TrainView train) {
		return train == null || train.delaySeconds() == null || Math.abs(train.delaySeconds()) < ON_TIME_SECONDS ? AureliaPalette.SUCCESS : AureliaPalette.CAUTION;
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
