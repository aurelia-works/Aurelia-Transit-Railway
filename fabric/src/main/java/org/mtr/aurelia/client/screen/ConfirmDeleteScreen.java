package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaFont;
import org.mtr.atr.compat.ClientCompat;
import org.mtr.atr.compat.CompatScreen;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaButton;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.AureliaUi;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.core.data.Depot;
import org.mtr.core.data.NameColorDataBase;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Route;
import org.mtr.core.data.Station;
import org.mtr.mod.screen.DeleteConfirmationScreen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/** MTR's "delete this?" question as a small sign: the name, what goes with it, and the two answers. Keeping it is the default. */
public final class ConfirmDeleteScreen extends CompatScreen {

	private static final int WIDTH = 256;
	private static final int LINE = 10;
	private static final int MOST_NAMES = 3;

	private final Runnable delete;
	private final Text question;
	private final List<Text> consequences = new ArrayList<>();
	@Nullable
	private final NameColorDataBase about;
	@Nullable
	private final Screen parent;
	private final List<OrderedText> lines = new ArrayList<>();
	private Box box = new Box(0, 0, 0, 0);
	private int questionLines;

	public ConfirmDeleteScreen(DeleteConfirmationScreen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.edit.delete.title"));
		delete = mtrScreen.atr$deleteCallback();
		about = mtrScreen.atr$about();
		final String name = MtrBridge.displayName(mtrScreen.atr$name());
		question = name.isBlank() ? Text.translatable("gui.aurelia.edit.delete.unnamed") : Text.translatable("gui.mtr.delete_confirmation", name);
		this.parent = parent;
		if (about instanceof Station station) {
			final List<Route> routes = MtrBridge.dashboardData().routes.stream().filter(route -> route.getRoutePlatforms().stream().anyMatch(stop -> isIn(stop.platform, station))).toList();
			if (!routes.isEmpty()) {
				consequences.add(Text.translatable("gui.aurelia.edit.delete.station_lines", names(routes)));
			}
			if (!station.savedRails.isEmpty()) {
				consequences.add(Text.translatable(station.savedRails.size() == 1 ? "gui.aurelia.edit.delete.station_track.one" : "gui.aurelia.edit.delete.station_track", station.savedRails.size()));
			}
		} else if (about instanceof Route route) {
			final List<Depot> depots = MtrBridge.dashboardData().depots.stream().filter(depot -> depot.getRouteIds().contains(route.getId())).toList();
			consequences.add(depots.isEmpty() ? Text.translatable("gui.aurelia.edit.delete.route_idle") : Text.translatable("gui.aurelia.edit.delete.route_depots", names(depots)));
			consequences.add(Text.translatable("gui.aurelia.edit.delete.route_track"));
		} else if (about instanceof Depot depot) {
			final long trains = depot.savedRails.stream().filter(siding -> !siding.getVehicleCars().isEmpty()).count();
			final List<Route> routes = MtrBridge.dashboardData().routes.stream().filter(route -> depot.getRouteIds().contains(route.getId())).toList();
			consequences.add(trains == 0 || routes.isEmpty() ? Text.translatable("gui.aurelia.edit.delete.depot_idle") : Text.translatable("gui.aurelia.edit.delete.depot_lines", names(routes)));
			consequences.add(Text.translatable(depot.savedRails.size() == 1 ? "gui.aurelia.edit.delete.depot_track.one" : "gui.aurelia.edit.delete.depot_track", depot.savedRails.size()));
		}
	}

	private static boolean isIn(@Nullable Platform platform, Station station) {
		return platform != null && platform.area != null && platform.area.getId() == station.getId();
	}

	/** "Red Line, Blue Line and 3 more". */
	private static Text names(Collection<? extends NameColorDataBase> all) {
		final List<String> names = all.stream().map(each -> NetworkRows.title(each).getString()).distinct().toList();
		final Text first = Text.literal(names.stream().limit(MOST_NAMES).collect(Collectors.joining(", ")));
		return names.size() <= MOST_NAMES ? first : Text.translatable("gui.aurelia.edit.delete.more", first, names.size() - MOST_NAMES);
	}

	@Override
	protected void init() {
		lines.clear();
		lines.addAll(AureliaFont.strong().wrapLines(question, WIDTH - 40));
		questionLines = lines.size();
		consequences.forEach(text -> lines.addAll(textRenderer.wrapLines(text, WIDTH - 34)));
		lines.addAll(textRenderer.wrapLines(Text.translatable("gui.aurelia.edit.delete.forever"), WIDTH - 34));
		final int h = Math.min(height - 8, 58 + lines.size() * LINE);
		box = new Box((width - WIDTH) / 2, (height - h) / 2, WIDTH, h);
		final int w = 96;
		addDrawableChild(new DeleteButton(new Box(box.right() - 14 - 2 * w, box.bottom() - 28, w, 18), () -> {
			delete.run();
			close();
		}));
		setInitialFocus(addDrawableChild(new AureliaButton(new Box(box.right() - 10 - w, box.bottom() - 28, w, 18), Text.translatable("gui.aurelia.edit.delete.keep"), false, this::close)));
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		ClientCompat.renderBackground(this, context, mouseX, mouseY, delta);
		AureliaChrome.panel(context, box.x(), box.y(), box.w(), box.h(), AureliaPalette.SURFACE);
		// the thing's own colour beside its name
		AureliaChrome.smooth(context, box.x() + 12, box.y() + 12, 4, questionLines * LINE, 2, about == null ? AureliaPalette.DANGER : TrainStrip.visible(0xFF000000 | about.getColor()));
		int y = box.y() + 12;
		for (int i = 0; i < lines.size(); i++) {
			context.drawText(i < questionLines ? AureliaFont.strong() : textRenderer, lines.get(i), box.x() + 22, y, i < questionLines ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM, false);
			y += i == questionLines - 1 ? LINE + 5 : LINE;
		}
		super.render(context, mouseX, mouseY, delta);
	}

	@Override
	public void close() {
		client.setScreen(parent);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	/** The one red button in the mod: what it does cannot be undone. */
	private static final class DeleteButton extends ButtonWidget {

		private static final int FACE = 0xFFB3382F;
		private static final int HOVER = 0xFFCB463C;

		private DeleteButton(Box box, Runnable press) {
			super(box.x(), box.y(), box.w(), box.h(), Text.translatable("gui.aurelia.edit.delete.yes"), button -> press.run(), DEFAULT_NARRATION_SUPPLIER);
		}

		/** Minecraft 1.20.4's name for {@link #renderButton}; nothing calls it on 1.20.1. */
		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
			renderButton(context, mouseX, mouseY, delta);
		}

		protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
			AureliaChrome.smooth(context, getX(), getY(), width, height, AureliaPalette.RADIUS_SMALL, isHovered() ? HOVER : FACE);
			context.drawCenteredTextWithShadow(AureliaFont.strong(), getMessage(), getX() + width / 2, getY() + (height - 8) / 2, 0xFFFFFFFF);
			if (isFocused() && AureliaUi.keyboardNavigation()) {
				AureliaChrome.focusRing(context, getX(), getY(), width, height);
			}
		}
	}
}
