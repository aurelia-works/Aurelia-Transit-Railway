package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.screen.narration.NarrationPart;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.mtr.atr.compat.ClientCompat;
import org.mtr.atr.mixin.EditDepotScreenAccessor;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.timetable.Timetable;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Route;
import org.mtr.core.data.TransportMode;
import org.mtr.core.tool.Utilities;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectImmutableList;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.screen.DashboardListItem;
import org.mtr.mod.screen.DashboardListSelectorScreen;
import org.mtr.mod.screen.EditDepotScreen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * ATR's depot window, in MTR 4.1's layout: one dark window with three tabs. Edit holds the name, the instructions (the
 * routes the depot's trains run), Refresh path, Instant-deploy and Clear vehicles, and MTR's own path status. Colour holds
 * the depot colour. Timetable switches between Minecraft-time trains per hour (a row per hour) and real-time departures,
 * which ATR's departure editor builds. It edits the same depot MTR's screen does and saves it the same way when it closes.
 */
public final class DepotWindowScreen extends Screen {

	private enum Tab {
		EDIT("gui.aurelia.depot_window.tab.edit"),
		COLOUR("gui.aurelia.depot_window.tab.colour"),
		TIMETABLE("gui.aurelia.depot_window.tab.timetable");

		final String key;

		Tab(String key) {
			this.key = key;
		}
	}

	private static final int MAX_WIDTH = 340;
	private static final int MAX_HEIGHT = 260;
	private static final int PAD = 10;
	private static final int TAB_HEIGHT = 18;
	private static final int ROW = 22;
	private static final int HOUR_ROW = 16;
	private static final int DEFAULT_CRUISING_ALTITUDE = 256;
	private static Tab lastTab = Tab.EDIT;

	private final Depot depot;
	/** MTR's own screen for this depot; MTR's route picker goes back to it, and this window opens again in its place. */
	private final EditDepotScreen mtrScreen;
	@Nullable
	private final Screen parent;
	private final boolean scheduleControls;
	private final boolean cruisingAltitude;
	private final Map<Tab, List<ClickableWidget>> tabWidgets = new EnumMap<>(Tab.class);
	private final int[] frequencies = new int[24];

	private Tab tab = lastTab;
	private TextFieldWidget nameField;
	private TextFieldWidget altitudeField;
	private Tick repeatTick;
	private int colour;
	private int hourFirst;
	private int left;
	private int top;
	private int sidebar;
	private int windowWidth;
	private int windowHeight;
	private int statusTop;
	private int hourTop;

	public DepotWindowScreen(Depot depot, EditDepotScreen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.depot_window.title", depot.getName()));
		this.depot = depot;
		this.mtrScreen = mtrScreen;
		this.parent = parent;
		scheduleControls = ((EditDepotScreenAccessor) mtrScreen).atr$showScheduleControls();
		cruisingAltitude = ((EditDepotScreenAccessor) mtrScreen).atr$showCruisingAltitude();
		colour = depot.getColor() & 0xFFFFFF;
		for (int hour = 0; hour < 24; hour++) {
			frequencies[hour] = (int) depot.getFrequency(hour);
		}
		if (!scheduleControls && tab == Tab.TIMETABLE) {
			tab = Tab.EDIT;
		}
	}

	/** Dev only: the perf bench's screenshots open the window on a given tab ("EDIT", "COLOUR" or "TIMETABLE"). */
	public static void openOnTabForScreenshots(String name) {
		lastTab = Tab.valueOf(name);
	}

	@Override
	protected void init() {
		sidebar = width >= 430 ? 88 : 0;
		windowWidth = Math.min(MAX_WIDTH, width - 16 - sidebar);
		windowHeight = Math.min(MAX_HEIGHT, height - (sidebar > 0 ? 16 : TAB_HEIGHT + 8));
		left = (width - windowWidth + sidebar) / 2;
		top = (height - windowHeight) / 2 + TAB_HEIGHT / 2;
		tabWidgets.clear();
		for (final Tab each : Tab.values()) {
			tabWidgets.put(each, new ArrayList<>());
		}

		final int tabWidth = sidebar > 0 ? sidebar - 8 : (windowWidth - 4) / Tab.values().length;
		for (final Tab each : Tab.values()) {
			final int x = sidebar > 0 ? left - sidebar + 3 : left + each.ordinal() * (tabWidth + 2);
			final int y = sidebar > 0 ? top + PAD + each.ordinal() * ROW : top - TAB_HEIGHT;
			final ButtonWidget button = addDrawableChild(ButtonWidget.builder(Text.translatable(each.key), b -> showTab(each))
					.dimensions(x, y, tabWidth, TAB_HEIGHT).build());
			button.active = each != Tab.TIMETABLE || scheduleControls;
		}

		initEdit();
		initColour();
		initTimetable();
		showTab(tab);
	}

	private void initEdit() {
		final int x = left + PAD;
		final int w = windowWidth - PAD * 2;
		int y = top + PAD + 22;
		final String name = nameField == null ? depot.getName() : nameField.getText();
		nameField = new TextFieldWidget(textRenderer, x, y, w, 18, Text.translatable("gui.aurelia.depot_window.name"));
		nameField.setMaxLength(1024);
		nameField.setText(name);
		add(Tab.EDIT, nameField);
		y += ROW + 12;
		add(Tab.EDIT, ButtonWidget.builder(Text.translatable("gui.aurelia.depot_window.edit_instructions"), b -> openInstructions()).dimensions(x, y, w, 20).build());
		y += ROW;
		final int third = (w - 4) / 3;
		add(Tab.EDIT, ButtonWidget.builder(Text.translatable("gui.aurelia.depot_window.refresh_path"), b -> refreshPath()).dimensions(x, y, third, 20).build());
		add(Tab.EDIT, ButtonWidget.builder(Text.translatable("gui.aurelia.depot_window.instant_deploy"), b -> {
			save();
			MtrBridge.instantDeploy(depot);
		}).dimensions(x + third + 2, y, third, 20).build());
		final ButtonWidget clear = add(Tab.EDIT, ButtonWidget.builder(Text.translatable("gui.aurelia.depot_window.clear_vehicles"), b -> {
			save();
			MtrBridge.clearVehicles(depot);
		}).dimensions(x + (third + 2) * 2, y, w - (third + 2) * 2, 20).build());
		clear.active = scheduleControls;
		y += ROW;
		repeatTick = add(Tab.EDIT, new Tick(x, y, w, Text.translatable("gui.aurelia.depot_window.repeat"), depot.getRepeatInfinitely(), value -> {
			depot.setRepeatInfinitely(value);
			save();
			MtrBridge.regenerateDepots(List.of(depot));
		}));
		if (repeatTick.visible = scheduleControls && canRepeat()) {
			y += ROW;
		}
		if (cruisingAltitude) {
			final int labelWidth = textRenderer.getWidth(Text.translatable("gui.aurelia.depot_window.altitude")) + 8;
			altitudeField = new TextFieldWidget(textRenderer, x + labelWidth, y + 1, Math.min(60, w - labelWidth), 18, Text.translatable("gui.aurelia.depot_window.altitude"));
			altitudeField.setMaxLength(5);
			altitudeField.setText(String.valueOf(depot.getCruisingAltitude()));
			altitudeField.setTextPredicate(text -> text.matches("-?\\d*"));
			add(Tab.EDIT, altitudeField);
			y += ROW;
		}
		statusTop = y + 4;
	}

	private void initColour() {
		final int x = left + PAD;
		final int w = windowWidth - PAD * 2;
		add(Tab.COLOUR, new ColourPickerWidget(x, top + PAD + 22, w, Math.max(40, windowHeight - PAD * 2 - 40), colour, value -> colour = value, value -> {
			colour = value;
			save();
		}));
	}

	private void initTimetable() {
		final int x = left + PAD;
		final int w = windowWidth - PAD * 2;
		int y = top + PAD;
		add(Tab.TIMETABLE, new Tick(x, y, w, Text.translatable("gui.aurelia.depot_window.minecraft_time"), !depot.getUseRealTime(), value -> setRealTime(!value)));
		y += 16;
		add(Tab.TIMETABLE, new Tick(x, y, w, Text.translatable("gui.aurelia.depot_window.real_time"), depot.getUseRealTime(), value -> setRealTime(value)));
		y += 20;
		hourTop = y;
		final String resetLabel = Text.translatable("gui.aurelia.depot_window.reset").getString();
		final int resetWidth = textRenderer.getWidth(resetLabel) + 16;
		add(Tab.TIMETABLE, ButtonWidget.builder(Text.translatable("gui.aurelia.depot_window.reset"), b -> {
			// MTR's Reset: every hour to none and every timed departure gone
			java.util.Arrays.fill(frequencies, 0);
			depot.getRealTimeDepartures().clear();
			save();
			clearAndInit();
		}).dimensions(left + windowWidth - PAD - resetWidth, top + PAD + 14, resetWidth, 18).build())
				.setTooltip(net.minecraft.client.gui.tooltip.Tooltip.of(Text.translatable("gui.aurelia.depot_window.reset.tooltip")));
		if (depot.getUseRealTime()) {
			add(Tab.TIMETABLE, ButtonWidget.builder(Text.translatable("gui.aurelia.depot_window.edit_departures"), b -> {
				save();
				client.setScreen(new DepartureEditorScreen(this));
			}).dimensions(x, top + windowHeight - PAD - 20 - TAB_HEIGHT / 2, w, 20).build());
			return;
		}
		final int rows = visibleHours();
		hourFirst = Math.max(0, Math.min(hourFirst, 24 - rows));
		final int labelWidth = textRenderer.getWidth("00:00-00:59") + 8;
		for (int hour = hourFirst; hour < hourFirst + rows; hour++) {
			add(Tab.TIMETABLE, new HourSlider(x + labelWidth, hourTop + (hour - hourFirst) * HOUR_ROW, w - labelWidth, hour));
		}
	}

	private int visibleHours() {
		// one line kept free at the bottom for the scroll and shift-drag hint
		return Math.max(1, Math.min(24, (top + windowHeight - TAB_HEIGHT / 2 - PAD - 12 - hourTop) / HOUR_ROW));
	}

	private <T extends ClickableWidget> T add(Tab owner, T widget) {
		tabWidgets.get(owner).add(widget);
		return addDrawableChild(widget);
	}

	private void showTab(Tab next) {
		tab = next;
		lastTab = next;
		// hidden widgets take no clicks or keys, so only visibility changes with the tab
		tabWidgets.forEach((owner, widgets) -> widgets.forEach(widget -> widget.visible = owner == next && (widget != repeatTick || scheduleControls && canRepeat())));
		if (next != Tab.EDIT) {
			setFocused(null);
		}
	}

	private void setRealTime(boolean realTime) {
		if (depot.getUseRealTime() == realTime) {
			// a tick box can't be turned off directly here: the other one is the way to switch
			clearAndInit();
			return;
		}
		depot.setUseRealTime(realTime);
		save();
		clearAndInit();
	}

	/** MTR's rule: a depot's trains can loop for ever when its first route starts where its last route ends. */
	private boolean canRepeat() {
		if (depot.routes.isEmpty()) {
			return false;
		}
		final Route first = MinecraftClientData.getDashboardInstance().routeIdMap.get(Utilities.getElement(depot.routes, 0).getId());
		final Route last = MinecraftClientData.getDashboardInstance().routeIdMap.get(Utilities.getElement(depot.routes, -1).getId());
		return first != null && last != null && !first.getRoutePlatforms().isEmpty() && !last.getRoutePlatforms().isEmpty()
				&& Utilities.getElement(first.getRoutePlatforms(), 0).getPlatform().getId() == Utilities.getElement(last.getRoutePlatforms(), -1).getPlatform().getId();
	}

	private void openInstructions() {
		save();
		final TransportMode mode = depot.getTransportMode();
		final ObjectArrayList<DashboardListItem> routes = new ObjectArrayList<>(MinecraftClientData.getFilteredDataSet(mode, MinecraftClientData.getDashboardInstance().routes));
		Collections.sort(routes);
		org.mtr.mapping.holder.MinecraftClient.getInstance().openScreen(new org.mtr.mapping.holder.Screen(
				new DashboardListSelectorScreen(new ObjectImmutableList<>(routes), depot.getRouteIds(), false, true, mtrScreen)));
	}

	private void refreshPath() {
		save();
		EditDepotScreenAccessor.atr$generationStartTimes().put(depot.getId(), System.currentTimeMillis());
		MtrBridge.regenerateDepots(List.of(depot));
	}

	private void save() {
		if (nameField != null) {
			depot.setName(nameField.getText());
		}
		depot.setColor(colour);
		for (int hour = 0; hour < 24; hour++) {
			depot.setFrequency(hour, frequencies[hour]);
		}
		if (repeatTick != null) {
			// MTR's rule, not the tick's visibility: the tick is hidden on the other tabs, and saving there must keep it
			depot.setRepeatInfinitely(scheduleControls && canRepeat() && repeatTick.checked);
		}
		if (cruisingAltitude && altitudeField != null) {
			try {
				depot.setCruisingAltitude(Integer.parseInt(altitudeField.getText()));
			} catch (NumberFormatException e) {
				depot.setCruisingAltitude(DEFAULT_CRUISING_ALTITUDE);
			}
		}
		MtrBridge.send(request -> request.addDepot(depot));
	}

	@Override
	public void close() {
		save();
		client.setScreen(parent);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
		if (tab == Tab.TIMETABLE && !depot.getUseRealTime()) {
			final int next = Math.max(0, Math.min(24 - visibleHours(), hourFirst - (int) Math.signum(amount) * 2));
			if (next != hourFirst) {
				hourFirst = next;
				clearAndInit();
			}
			return true;
		}
		return false;
	}

	/** Minecraft 1.20.4's scroll signature; nothing calls it on 1.20.1. */
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		return mouseScrolled(mouseX, mouseY, verticalAmount);
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		ClientCompat.renderBackground(this, context, mouseX, mouseY, delta);
		AureliaChrome.shadow(context, left - sidebar, top, windowWidth + sidebar, windowHeight - TAB_HEIGHT / 2, 6);
		if (sidebar > 0) {
			AureliaChrome.rounded(context, left - sidebar, top, sidebar, windowHeight - TAB_HEIGHT / 2, 4, AureliaPalette.FIELD);
		}
		AureliaChrome.rounded(context, left, top, windowWidth, windowHeight - TAB_HEIGHT / 2, 4, AureliaPalette.SURFACE);
		AureliaChrome.roundedFrame(context, left, top, windowWidth, windowHeight - TAB_HEIGHT / 2, 4, AureliaPalette.LINE);
		final int x = left + PAD;
		final int w = windowWidth - PAD * 2;
		switch (tab) {
			case EDIT -> renderEdit(context, x, w);
			case COLOUR -> renderColour(context, x);
			case TIMETABLE -> renderTimetable(context, x, w);
		}
		super.render(context, mouseX, mouseY, delta);
		if (sidebar > 0) {
			final int y = top + PAD + tab.ordinal() * ROW;
			context.fill(left - sidebar + 3, y + 1, left - sidebar + 5, y + TAB_HEIGHT - 1, AureliaPalette.ACCENT_LIGHT);
		} else {
			final int tabWidth = (windowWidth - 4) / 3;
			final int tabX = left + tab.ordinal() * (tabWidth + 2);
			context.fill(tabX + 1, top - 2, tabX + tabWidth - 1, top, AureliaPalette.ACCENT_LIGHT);
		}
	}

	private void renderEdit(DrawContext context, int x, int w) {
		context.fill(x, top + PAD, x + 8, top + PAD + 8, 0xFF000000 | colour);
		final Text title = Text.translatable("gui.aurelia.depot_window.title", nameField.getText());
		context.drawText(textRenderer, textRenderer.trimToWidth(title.getString(), w - 12), x + 12, top + PAD, AureliaPalette.TEXT, false);
		context.drawText(textRenderer, Text.translatable("gui.aurelia.depot_window.name"), x, top + PAD + 12, AureliaPalette.TEXT_DIM, false);
		context.drawText(textRenderer, Text.translatable("gui.aurelia.depot_window.instructions", depot.getRouteIds().size()), x, top + PAD + 22 + ROW + 2, AureliaPalette.TEXT_DIM, false);
		if (cruisingAltitude && altitudeField != null) {
			context.drawText(textRenderer, Text.translatable("gui.aurelia.depot_window.altitude"), x, altitudeField.getY() + 5, AureliaPalette.TEXT, false);
		}
		int y = statusTop;
		context.fill(x, y - 3, x + w, y - 2, AureliaPalette.LINE);
		context.drawText(textRenderer, Text.translatable("gui.aurelia.depot_window.sidings", depot.savedRails.size()), x, y, AureliaPalette.TEXT_DIM, false);
		y += 14;
		final Depot latest = MinecraftClientData.getDashboardInstance().depotIdMap.get(depot.getId());
		if (latest == null) {
			return;
		}
		for (final String part : EditDepotScreenAccessor.atr$pathStatus(latest).split("\\|")) {
			for (final OrderedText line : textRenderer.wrapLines(Text.literal(part), w)) {
				if (y + 9 > top + windowHeight - TAB_HEIGHT / 2 - PAD) {
					return;
				}
				context.drawText(textRenderer, line, x, y, AureliaPalette.TEXT, false);
				y += 10;
			}
		}
	}

	private void renderColour(DrawContext context, int x) {
		context.drawText(textRenderer, Text.translatable("gui.aurelia.depot_window.colour"), x, top + PAD, AureliaPalette.TEXT, false);
		final String hex = String.format("#%06X", colour);
		final int swatchX = left + windowWidth - PAD - 14;
		context.fill(swatchX, top + PAD - 2, swatchX + 14, top + PAD + 10, 0xFF000000 | colour);
		context.drawText(textRenderer, hex, swatchX - 6 - textRenderer.getWidth(hex), top + PAD, AureliaPalette.TEXT_DIM, false);
	}

	private void renderTimetable(DrawContext context, int x, int w) {
		if (depot.getUseRealTime()) {
			final List<Long> departures = MtrBridge.localDepartures(depot);
			final Text summary = departures.isEmpty() ? Text.translatable("gui.aurelia.depot_window.no_departures")
					: Text.translatable("gui.aurelia.depot_window.departures", departures.size(), Timetable.format(departures.get(0)), Timetable.format(departures.get(departures.size() - 1)));
			int y = hourTop;
			for (final OrderedText line : textRenderer.wrapLines(summary, w)) {
				context.drawText(textRenderer, line, x, y, AureliaPalette.TEXT, false);
				y += 10;
			}
			return;
		}
		for (int hour = hourFirst; hour < hourFirst + visibleHours(); hour++) {
			final String label = String.format("%02d:00-%02d:59", hour, hour);
			context.drawText(textRenderer, label, x, hourTop + (hour - hourFirst) * HOUR_ROW + 4, AureliaPalette.TEXT_DIM, false);
		}
		final String hint = visibleHours() < 24
				? Text.translatable("gui.aurelia.depot_window.scroll_hours").getString() + " · " + Text.translatable("gui.aurelia.depot_window.shift_hint").getString()
				: Text.translatable("gui.aurelia.depot_window.shift_hint").getString();
		context.drawText(textRenderer, textRenderer.trimToWidth(hint, w), x, top + windowHeight - TAB_HEIGHT / 2 - PAD - 8, AureliaPalette.TEXT_DISABLED, false);
	}

	/** One hour's trains per hour, in MTR's quarter steps: "2.5 trains, one every 20 s". */
	private final class HourSlider extends SliderWidget {

		private final int hour;

		private HourSlider(int x, int y, int width, int hour) {
			super(x, y, width, HOUR_ROW - 2, Text.empty(), frequencies[hour] / (double) Timetable.MAX_FREQUENCY);
			this.hour = hour;
			updateMessage();
		}

		private int current() {
			return (int) Math.round(value * Timetable.MAX_FREQUENCY);
		}

		@Override
		protected void updateMessage() {
			// quarter steps; a Minecraft hour lasts 50 real seconds
			final double perHour = current() / 4.0;
			setMessage(perHour == 0 ? Text.translatable("gui.aurelia.depot_window.no_trains")
					: Text.translatable("gui.aurelia.depot_window.per_hour", trim(perHour), trim(50 / perHour)));
		}

		private static String trim(double value) {
			return value == Math.rint(value) ? String.valueOf((long) value) : String.format(java.util.Locale.ROOT, "%.1f", value);
		}

		@Override
		protected void applyValue() {
			frequencies[hour] = current();
		}

		@Override
		public void onRelease(double mouseX, double mouseY) {
			super.onRelease(mouseX, mouseY);
			if (hasShiftDown()) {
				// MTR's shift-drag: one hour's value for the whole day
				java.util.Arrays.fill(frequencies, current());
				save();
				clearAndInit();
				return;
			}
			save();
		}
	}

	/** A tick box with its label, drawn in the Aurelia look. */
	private final class Tick extends ClickableWidget {

		private final java.util.function.Consumer<Boolean> changed;
		private boolean checked;

		private Tick(int x, int y, int width, Text label, boolean checked, java.util.function.Consumer<Boolean> changed) {
			// only as wide as the box and its label, so a button beside it on the same row still gets its clicks
			super(x, y, Math.min(width, 24 + DepotWindowScreen.this.textRenderer.getWidth(label)), 16, label);
			this.checked = checked;
			this.changed = changed;
		}

		@Override
		public void onClick(double mouseX, double mouseY) {
			checked = !checked;
			changed.accept(checked);
		}

		/** Minecraft 1.20.4's name for {@link #renderButton}; nothing calls it on 1.20.1. */
		protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
			renderButton(context, mouseX, mouseY, delta);
		}

		/** Minecraft 1.20.1's name; no @Override, because 1.20.4's ClickableWidget has no such method. */
		protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
			AureliaChrome.checkbox(context, getX(), getY(), height, checked, isHovered(), isFocused());
			context.drawText(textRenderer, getMessage(), getX() + 20, getY() + (height - 8) / 2, AureliaPalette.TEXT, false);
		}

		@Override
		protected void appendClickableNarrations(NarrationMessageBuilder builder) {
			builder.put(NarrationPart.TITLE, getMessage());
		}
	}
}
