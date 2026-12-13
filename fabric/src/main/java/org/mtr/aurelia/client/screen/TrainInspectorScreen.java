package org.mtr.aurelia.client.screen;

import org.mtr.aurelia.announce.StationName;
import org.mtr.atr.compat.ClientCompat;
import org.mtr.aurelia.client.ClientOperators;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.TrainView;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaPalette;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Every train MTR has sent to this client (those within render distance), the one the player rides first: route,
 * next stop, depot and siding, speed against the rail's limit, and the delay MTR predicts. Read-only; refreshes once a
 * second while open.
 */
public final class TrainInspectorScreen extends Screen {

	private static final int MARGIN = 8;
	private static final int TOP = 32;
	private static final int REFRESH_TICKS = 20;
	private static final int COLOR_TEXT = AureliaPalette.TEXT;
	private static final int COLOR_DIM = AureliaPalette.TEXT_DIM;
	private static final int COLOR_OK = AureliaPalette.SUCCESS;
	private static final int COLOR_WARN = AureliaPalette.CAUTION;

	private final Screen parent;
	private SimpleListWidget<Long> list;
	private ButtonWidget jumpButton;
	private List<TrainView> trains = List.of();
	private Long selectedId;
	private int ticks;

	public TrainInspectorScreen(Screen parent) {
		super(Text.translatable("gui.aurelia.trains.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		final int half = (width - MARGIN * 3) / 2;
		final int rightX = MARGIN * 2 + half;
		final int listBottom = height - 58;
		list = addDrawableChild(new SimpleListWidget<>(client, MARGIN, TOP, half, listBottom - TOP, id -> {
			selectedId = id;
			updateButtons();
		}));
		jumpButton = addDrawableChild(ButtonWidget.builder(Text.translatable("gui.aurelia.jump.go"), button -> jump()).dimensions(rightX, listBottom - 20, half, 20).build());
		addDrawableChild(ButtonWidget.builder(Text.translatable("gui.done"), button -> close()).dimensions(width / 2 - 75, height - 26, 150, 20).build());
		refresh();
	}

	@Override
	public void tick() {
		if (++ticks % REFRESH_TICKS == 0) {
			refresh();
		}
	}

	private void refresh() {
		if (client.player == null) {
			return;
		}
		trains = MtrBridge.loadedTrains(client.player.getX(), client.player.getY(), client.player.getZ());
		final List<SimpleListWidget.Item<Long>> items = new ArrayList<>();
		boolean keep = false;
		for (final TrainView train : trains) {
			items.add(new SimpleListWidget.Item<>(Text.literal(label(train)), train.riding() ? COLOR_OK : train.onRoute() ? COLOR_TEXT : COLOR_DIM, train.id()));
			keep |= selectedId != null && selectedId == train.id();
		}
		if (!keep) {
			selectedId = trains.isEmpty() ? null : trains.get(0).id();
		}
		list.setItems(items, selectedId);
		updateButtons();
	}

	private static String label(TrainView train) {
		final String route = name(train.route());
		final String destination = name(train.destination());
		final String text = route.isEmpty() ? Text.translatable("gui.aurelia.trains.not_in_service").getString() : route + (destination.isEmpty() ? "" : " → " + destination);
		return (train.riding() ? "★ " : "") + text + String.format(Locale.ROOT, " (%d m)", Math.round(train.distance()));
	}

	private static String name(String raw) {
		return MtrBridge.displayName(StationName.routeName(raw)).strip();
	}

	private TrainView selected() {
		for (final TrainView train : trains) {
			if (selectedId != null && train.id() == selectedId) {
				return train;
			}
		}
		return null;
	}

	private boolean canTeleport() {
		return ClientOperators.isOperator(client);
	}

	private void updateButtons() {
		final TrainView train = selected();
		jumpButton.active = train != null && !train.riding() && canTeleport();
	}

	private void jump() {
		final TrainView train = selected();
		if (train == null || !canTeleport()) {
			return;
		}
		client.player.networkHandler.sendCommand(String.format(Locale.ROOT, "atr_jump %.1f %.1f %.1f", train.x(), train.y() + 1, train.z()));
		client.setScreen(null);
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		ClientCompat.renderBackground(this, context, mouseX, mouseY, delta);
		super.render(context, mouseX, mouseY, delta);
		context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 12, COLOR_TEXT);
		final int half = (width - MARGIN * 3) / 2;
		final int rightX = MARGIN * 2 + half;
		final TrainView train = selected();
		if (train == null) {
			context.drawCenteredTextWithShadow(textRenderer, Text.translatable("gui.aurelia.trains.none"), MARGIN + half / 2, height / 2, COLOR_DIM);
			return;
		}
		int y = TOP + 2;
		y = line(context, Text.literal(label(train)), rightX, y, train.riding() ? COLOR_OK : COLOR_TEXT);
		y += 4;
		if (!name(train.thisStation()).isEmpty()) {
			y = line(context, Text.translatable("gui.aurelia.trains.this_station", name(train.thisStation())), rightX, y, COLOR_DIM);
		}
		if (!name(train.nextStation()).isEmpty()) {
			y = line(context, Text.translatable("gui.aurelia.trains.next_station", name(train.nextStation())), rightX, y, COLOR_TEXT);
		}
		y = line(context, Text.translatable("gui.aurelia.trains.depot", train.depot().isEmpty() ? "?" : MtrBridge.displayName(train.depot()), train.siding().isEmpty() ? "?" : train.siding()), rightX, y, COLOR_DIM);
		y = line(context, Text.translatable("gui.aurelia.trains.cars", train.cars(), Math.round(train.length())), rightX, y, COLOR_DIM);
		final boolean atLimit = train.limitKmh() > 0 && train.speedKmh() >= train.limitKmh() - 2;
		y = line(context, Text.translatable("gui.aurelia.trains.speed", train.speedKmh(), train.limitKmh()), rightX, y, atLimit ? COLOR_WARN : COLOR_TEXT);
		final String state = train.doorsOpen() ? "doors" : train.manual() ? "manual" : train.onRoute() ? "running" : "depot";
		y = line(context, Text.translatable("gui.aurelia.trains.state." + state), rightX, y, COLOR_DIM);
		if (train.delaySeconds() != null) {
			final long delay = train.delaySeconds();
			final Text text = Math.abs(delay) < 30 ? Text.translatable("gui.aurelia.trains.on_time")
					: delay > 0 ? Text.translatable("gui.aurelia.trains.late", formatDuration(delay)) : Text.translatable("gui.aurelia.trains.early", formatDuration(-delay));
			line(context, text, rightX, y, Math.abs(delay) < 30 ? COLOR_OK : COLOR_WARN);
		}
	}

	private int line(DrawContext context, Text text, int x, int y, int color) {
		final int half = (width - MARGIN * 3) / 2;
		if (y < height - 90) {
			context.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(text, half).getString(), x, y, color);
		}
		return y + 11;
	}

	private static String formatDuration(long seconds) {
		return seconds >= 60 ? String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60) : seconds + " s";
	}

	@Override
	public void close() {
		client.setScreen(parent);
	}
}
