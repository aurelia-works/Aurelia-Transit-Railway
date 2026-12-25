package com.aureliatransit.architecture.client.wayfinding;

import com.aureliatransit.architecture.AureliaTransitArchitecture;
import com.aureliatransit.architecture.block.entity.WayfindingSignBlockEntity;
import com.aureliatransit.architecture.client.FarePolicyClient;
import com.aureliatransit.architecture.client.wayfinding.logic.ClientServiceMessages;
import com.aureliatransit.architecture.fare.FarePolicy;
import com.aureliatransit.architecture.client.wayfinding.logic.ClientStationSuffixes;
import com.aureliatransit.architecture.wayfinding.SuffixContext;
import com.aureliatransit.architecture.terminal.JourneyPlanner;
import com.aureliatransit.architecture.terminal.MapLine;
import com.aureliatransit.architecture.terminal.StationInfo;
import com.aureliatransit.architecture.terminal.SystemMap;
import com.aureliatransit.architecture.terminal.Terminals;
import com.aureliatransit.architecture.transit.StationAssociation;
import com.aureliatransit.architecture.transit.StationData;
import com.aureliatransit.architecture.transit.StationSnapshot;
import com.aureliatransit.architecture.wayfinding.LineBadge;
import com.aureliatransit.architecture.text.Tr;
import com.aureliatransit.architecture.wayfinding.MessageRotation;
import com.aureliatransit.architecture.wayfinding.ServiceMessage;
import com.aureliatransit.architecture.wayfinding.ServiceMessages;
import com.aureliatransit.architecture.wayfinding.Wayfinding;
import com.aureliatransit.architecture.wayfinding.WayfindingData;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

import org.mtr.aurelia.client.ui.AureliaButton;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.aurelia.client.ui.TileGrid;

import java.util.ArrayList;
import java.util.List;

/**
 * The passenger information terminal: a touch machine. Large buttons along the top of its screen are the pages (home,
 * departures, system map, station, journey plan); home has the clock and the next train large enough to read from a step away.
 * It consumes the shared model only: departures from the cached station data provider, everything else from the
 * {@link Terminals} source and the synced service messages. Departures refresh at most once a second while open; map and
 * station information are fetched on open and then at most every 10 seconds. Drawing replays cached rows; nothing runs when
 * the screen is closed and nothing is registered globally.
 */
public class PassengerTerminalScreen extends AureliaFrame {

	/** The terminal's own line colour. */
	private static final int LIT = AureliaPalette.ACCENT;
	private static final long DEPARTURES_MILLIS = 1000;
	/** The Plan tab's fare when the server charges no zone fare: a guess, labelled as one. */
	private static final int ESTIMATE_BASE = 2;
	private static final int ESTIMATE_PER_CHANGE = 2;
	private static final long INFO_MILLIS = 10_000;
	private static final int DEPARTURE_ROW = 16;
	private static final int TEXT_ROW = 10;
	private static final int NOTICE = 24;
	/** The buttons along the top, and the glass under them. */
	private static final int TAB = 30;
	private static final int GLASS = AureliaPalette.FIELD;
	private static final int GLASS_ROW = AureliaPalette.RAISED;
	private static final int GLASS_EDGE = AureliaPalette.LINE;
	/** The next train's card on the home page. */
	private static final int CARD = 48;
	/** One picture for each of {@link #TABS}, as lines through points in a square of 14: a house, a clock, a line map, an i, a way there. */
	private static final double[][][] ICONS = {
			{{1, 7, 7, 1.5, 13, 7}, {3, 5.5, 3, 12.5, 11, 12.5, 11, 5.5}, {5.5, 12.5, 5.5, 9, 8.5, 9, 8.5, 12.5}},
			{{4.5, 1.5, 9.5, 1.5, 12.5, 4.5, 12.5, 9.5, 9.5, 12.5, 4.5, 12.5, 1.5, 9.5, 1.5, 4.5, 4.5, 1.5}, {7, 4, 7, 7.5, 9.5, 9}},
			{{1, 3, 4.5, 3, 9.5, 11, 13, 11}, {1, 11, 4.5, 11, 9.5, 3, 13, 3}},
			{{4.5, 1.5, 9.5, 1.5, 12.5, 4.5, 12.5, 9.5, 9.5, 12.5, 4.5, 12.5, 1.5, 9.5, 1.5, 4.5, 4.5, 1.5}, {7, 6.5, 7, 10.25}, {7, 3.75, 7, 5}},
			{{1.5, 7, 12.5, 7}, {8.5, 3, 12.5, 7, 8.5, 11}}};
	private static final String KEY = "screen." + AureliaTransitArchitecture.MOD_ID + ".";

	private final BlockPos pos;
	private final WayfindingSignBlockEntity terminal;

	/** Notices and accessibility are on the station's page, which is never empty. */
	private static final List<TerminalPage> TABS = List.of(TerminalPage.HOME, TerminalPage.DEPARTURES, TerminalPage.MAP, TerminalPage.STATION, TerminalPage.PLAN);

	private TerminalPage page = TerminalPage.HOME;
	private int subPage;
	private StationSnapshot snapshot = StationSnapshot.EMPTY;
	private StationInfo info = StationInfo.EMPTY;
	private SystemMap map = SystemMap.EMPTY;
	private long nextDepartures;
	private long nextInfo;
	/** The notice last wrapped on the home page, kept while it and its width stay the same. */
	private ServiceMessage wrappedMessage;
	private int wrappedWidth;
	private List<OrderedText> wrappedLines = List.of();

	// cached rows of the current page
	private List<TerminalFeed.Row> departureRows = List.of();
	private List<MapLayout.Strip> strips = List.of();
	private int pageCount = 1;
	private String clock = "";
	private List<ServiceMessage> homeMessages = List.of();
	private long[] homeSlots = new long[0];
	/** What is under the buttons, inside the glass. */
	private Box content = new Box(0, 0, 0, 0);
	private AureliaButton prevButton;
	private AureliaButton nextButton;
	/** The text pages' rows, and on the Plan page the journey. */
	private OptionList text;
	private PickList<String> goals;
	private List<String> destinations = List.of();
	/** The destination picked on the Plan page, kept by name so a map refresh does not move it. */
	private String goal = "";

	public PassengerTerminalScreen(BlockPos pos, WayfindingSignBlockEntity terminal) {
		super(Text.translatable(KEY + "term_title"), null);
		this.pos = pos;
		this.terminal = terminal;
	}

	@Override
	protected int accent() {
		return LIT;
	}

	@Override
	protected Text board() {
		final String name = stationName();
		return name.isEmpty() ? title : Text.literal(name);
	}

	@Override
	protected Text hint() {
		return pageCount > 1 ? Text.translatable(KEY + "term_page", subPage + 1, pageCount) : Text.translatable(KEY + "term_touch");
	}

	@Override
	protected Text searchHint() {
		return page == TerminalPage.PLAN ? Text.translatable("gui.aurelia.kit.search") : null;
	}

	@Override
	protected void searched(String search) {
		if (goals != null) {
			goals.search(search);
		}
	}

	@Override
	protected void build() {
		text = null;
		goals = null;
		final List<TileGrid.Tile> tabs = new ArrayList<>();
		final int wide = (body.w() - 8) / TABS.size() - 2;
		for (final TerminalPage tab : TABS) {
			final Text name = Text.translatable(KEY + "term_tab." + tab.id());
			tabs.add(new TileGrid.Tile(name, wide, (context, box) -> drawTab(context, box, tab, name), () -> page == tab, () -> select(tab)));
		}
		addDrawableChild(new TileGrid(body.top(TAB + 4), LIT, TAB).set(tabs));
		content = body.afterTop(TAB + 8).inset(5);
		if (page == TerminalPage.PLAN) {
			final int w = Math.max(96, content.w() * 2 / 5);
			goals = addDrawableChild(new PickList<String>(content.left(w), LIT, this::pickGoal).whenEmpty(Text.translatable(KEY + "term_plan_none")));
			goals.search(searchText());
			text = addDrawableChild(new OptionList(content.afterLeft(w + 6), LIT).face(GLASS));
		} else if (page != TerminalPage.HOME && page != TerminalPage.DEPARTURES && page != TerminalPage.MAP) {
			text = addDrawableChild(new OptionList(content, LIT).face(GLASS));
		}
		nextButton = foot(Text.literal(">"), false, () -> turn(1));
		prevButton = foot(Text.literal("<"), false, () -> turn(-1));
		nextDepartures = 0;
		nextInfo = 0;
		refresh();
	}

	private void turn(int delta) {
		subPage = TerminalPaging.clamp(subPage + delta, pageCount);
		rebuild();
	}

	private void pickGoal(String destination) {
		goal = destination;
		// remembered so the next gate tap-in can say the fare to it
		org.mtr.aurelia.client.FareQuoteClient.setGoal(goal);
		text.toTop();
		rebuild();
	}

	private int indexOfGoal() {
		for (int i = 0; i < destinations.size(); i++) {
			if (destinations.get(i).equalsIgnoreCase(goal)) {
				return i;
			}
		}
		return -1;
	}

	private void select(TerminalPage tab) {
		page = tab;
		subPage = 0;
		clearSearch();
		clearAndInit();
	}

	@Override
	public void tick() {
		if (terminal.isRemoved()) {
			close();
			return;
		}
		refresh();
	}

	/** Departures at most once a second, the station and map information at most every ten. */
	private void refresh() {
		final long now = System.currentTimeMillis();
		boolean changed = false;
		if (now >= nextDepartures) {
			nextDepartures = now + DEPARTURES_MILLIS;
			snapshot = StationData.provider().resolve(pos, terminal.getWayfinding().autoStation() ? terminal.getWayfinding().association() : StationAssociation.AUTO, true);
			clock = clock();
			changed = true;
		}
		if (now >= nextInfo) {
			nextInfo = now + INFO_MILLIS;
			final WayfindingData data = terminal.getWayfinding();
			info = Terminals.source().stationInfo(pos, data);
			final long stationId = snapshot.station() == null ? 0 : snapshot.station().id();
			map = Terminals.source().systemMap(stationId);
			changed = true;
		}
		if (changed) {
			rebuild();
		}
	}

	private String clock() {
		final long ticks = Math.floorMod(terminal.getWorld() == null ? 0 : terminal.getWorld().getTimeOfDay(), 24000L);
		final int hour = (int) ((ticks / 1000 + 6) % 24);
		final int minute = (int) ((ticks % 1000) * 60 / 1000);
		return (hour < 10 ? "0" : "") + hour + ":" + (minute < 10 ? "0" : "") + minute;
	}

	private String stationName() {
		if (!info.stationName().isEmpty()) {
			return ClientStationSuffixes.apply(info.stationName(), SuffixContext.TERMINALS);
		}
		final String resolved = Wayfinding.resolve(pos, terminal.getWayfinding(), SuffixContext.TERMINALS).stationName();
		if (!resolved.isEmpty()) {
			return resolved;
		}
		return snapshot.station() == null ? "" : ClientStationSuffixes.apply(snapshot.station().displayName(), SuffixContext.TERMINALS);
	}

	// ---- cached page content --------------------------------------------------------------------------------------

	private void rebuild() {
		final long now = System.currentTimeMillis();
		final String name = stationName();
		// messages are keyed by MTR's station name; a manual name override is only the fallback (B10)
		final List<ServiceMessage> notices = ClientServiceMessages.allFor(ServiceMessages.messageStation(snapshot.station() == null ? "" : snapshot.station().displayName(), name));
		strips = List.of();
		departureRows = List.of();
		pageCount = 1;
		homeMessages = notices;
		homeSlots = new long[notices.size()];
		java.util.Arrays.fill(homeSlots, MessageRotation.DWELL_MILLIS);

		switch (page) {
			case HOME -> departureRows = TerminalFeed.rows(TerminalFeed.select(snapshot, now, 1 + Math.max(0, (content.h() - CARD - 3 - (notices.isEmpty() ? 0 : NOTICE)) / DEPARTURE_ROW)), now);
			case DEPARTURES -> {
				final int perPage = Math.max(1, content.h() / DEPARTURE_ROW);
				final List<TerminalFeed.Row> all = TerminalFeed.rows(TerminalFeed.select(snapshot, now, StationSnapshot.MAX_SERVICES), now);
				pageCount = TerminalPaging.pageCount(all.size(), perPage);
				subPage = TerminalPaging.clamp(subPage, pageCount);
				departureRows = all.subList(TerminalPaging.first(subPage, perPage), TerminalPaging.end(subPage, perPage, all.size()));
			}
			case MAP -> {
				final int perPage = MapLayout.linesPerPage(content.h());
				pageCount = TerminalPaging.pageCount(map.lines().size(), perPage);
				subPage = TerminalPaging.clamp(subPage, pageCount);
				strips = MapLayout.layout(map, subPage, content.w(), content.h(), s -> textRenderer.getWidth(s));
			}
			case STATION -> {
				final List<TerminalText.Line> lines = new ArrayList<>(TerminalText.serviceLines(notices));
				lines.addAll(TerminalText.stationLines(info));
				if (!info.accessibility().isEmpty()) {
					lines.add(new TerminalText.Line(Tr.t("term_accessibility"), TerminalText.Kind.HEADING));
					lines.addAll(TerminalText.accessibilityLines(info));
				}
				show(lines);
			}
			case PLAN -> {
				show(planLines());
				goals.set(destinations.stream().map(destination -> PickList.Row.of(destination, Text.literal(destination), null)).toList(), goal);
			}
		}
		prevButton.visible = pageCount > 1;
		nextButton.visible = pageCount > 1;
		prevButton.active = subPage > 0;
		nextButton.active = subPage < pageCount - 1;
	}

	/**
	 * This station to the destination picked with the goal button (the first by name until one is picked). The fare is
	 * the server's zone fare when it charges one at the card readers, else an estimate of the barriers' fare (or, before
	 * the server has said its rules, 2 plus 2 per change), followed by a table of fares from here.
	 */
	private List<TerminalText.Line> planLines() {
		final String here = stationName();
		destinations = JourneyPlanner.destinations(map, here);
		if (indexOfGoal() < 0) {
			goal = destinations.isEmpty() ? "" : destinations.get(0);
		}
		final JourneyPlanner.Journey journey = JourneyPlanner.plan(map, here, goal.isEmpty() ? here : goal, ESTIMATE_BASE, ESTIMATE_PER_CHANGE);
		final List<TerminalText.Line> lines = new ArrayList<>();
		lines.add(new TerminalText.Line(here + " → " + (goal.isEmpty() ? here : goal), TerminalText.Kind.HEADING));
		if (!journey.found()) {
			lines.add(new TerminalText.Line(Text.translatable("screen." + AureliaTransitArchitecture.MOD_ID + ".term_plan_none").getString(), TerminalText.Kind.DIM));
			return lines;
		}
		for (final JourneyPlanner.Leg leg : journey.legs()) {
			lines.add(new TerminalText.Line(leg.line() + "  " + String.join(" – ", leg.stops()), TerminalText.Kind.BODY));
			final var next = JourneyPlanner.nextDeparture(snapshot.services(), leg.line(), System.currentTimeMillis());
			if (next != null) {
				final long minutes = Math.max(0, (next.departureMillis() - System.currentTimeMillis()) / 60_000);
				lines.add(new TerminalText.Line(Text.translatable("screen." + AureliaTransitArchitecture.MOD_ID + ".term_plan_next", minutes, next.destination()).getString(), TerminalText.Kind.DIM));
				// the minutes above already count the delay; this says why the train is later than the timetable
				if (next.realtime() && next.deviationMillis() >= 60_000) {
					lines.add(new TerminalText.Line(Text.translatable("screen." + AureliaTransitArchitecture.MOD_ID + ".term_plan_late", next.deviationMillis() / 60_000).getString(), TerminalText.Kind.DISRUPTION));
				}
			}
		}
		final FarePolicy policy = FarePolicyClient.policy();
		// zones are keyed by MTR's station name, like the card readers use, not the terminal's display name
		final String zoneHere = snapshot.station() == null ? here : snapshot.station().displayName();
		// the card readers' zone fare first, then the barriers' distance or zone fare, then the old rough guess
		final int barrierFare = org.mtr.aurelia.client.FareQuoteClient.estimate(map, here, goal);
		final String fare = policy.enabled()
				? Text.translatable(KEY + "term_plan_fare", journey.transfers(), policy.quote(zoneHere, goal, 0)).getString()
				: Text.translatable(KEY + "term_plan_fare_estimate", journey.transfers(), barrierFare >= 0 ? barrierFare : journey.fare()).getString();
		lines.add(new TerminalText.Line(fare, TerminalText.Kind.INFO));
		if (!policy.enabled()) {
			final List<String> table = org.mtr.aurelia.client.FareQuoteClient.table(map, here);
			if (!table.isEmpty()) {
				lines.add(new TerminalText.Line(Text.translatable("gui.aurelia.fare.table_title").getString(), TerminalText.Kind.HEADING));
				table.forEach(row -> lines.add(new TerminalText.Line(row, TerminalText.Kind.BODY)));
			}
		}
		return lines;
	}

	private void show(List<TerminalText.Line> lines) {
		text.set(lines.stream().map(line -> Option.info(() -> Text.literal(line.text())).colour(colour(line.kind()))).toList());
	}

	private static int colour(TerminalText.Kind kind) {
		return switch (kind) {
			case HEADING -> LIT;
			case BODY, INFO -> AureliaPalette.TEXT;
			case DIM -> AureliaPalette.TEXT_DIM;
			case GOOD -> AureliaPalette.SUCCESS;
			case WARNING -> AureliaPalette.CAUTION;
			case DISRUPTION -> AureliaPalette.DANGER;
		};
	}

	// ---- drawing ----------------------------------------------------------------------------------------------------

	@Override
	protected void drawBody(DrawContext context, int mouseX, int mouseY, float delta) {
		// the machine's own screen: glass with an edge, brighter than the window around it
		AureliaChrome.rounded(context, content.x() - 5, content.y() - 5, content.w() + 10, content.h() + 10, 2, GLASS_EDGE);
		context.fill(content.x() - 4, content.y() - 4, content.right() + 4, content.bottom() + 4, GLASS);
		switch (page) {
			case HOME -> drawHome(context);
			case DEPARTURES -> drawDepartures(context, content.y(), departureRows);
			case MAP -> drawMap(context);
			default -> {
			}
		}
	}

	private void drawHome(DrawContext context) {
		final int clockW = textRenderer.getWidth(clock) * 2;
		large(context, clock, content.right() - clockW, content.y() + 1, AureliaPalette.TEXT);
		context.drawText(textRenderer, Text.translatable(KEY + "term_next"), content.x() + 2, content.y() + 1, AureliaPalette.TEXT_DIM, false);
		if (departureRows.isEmpty()) {
			drawDepartures(context, content.y() + 20, departureRows);
		} else {
			// the next train, twice the size of the others
			final TerminalFeed.Row next = departureRows.get(0);
			final int y = content.y() + 20;
			context.fill(content.x(), y, content.right(), y + CARD - 22, GLASS_ROW);
			context.fill(content.x(), y, content.x() + 4, y + CARD - 22, 0xFF000000 | next.routeRgb());
			final int statusW = textRenderer.getWidth(next.status()) * 2;
			large(context, next.status(), content.right() - 5 - statusW, y + 6, next.delayed() ? AureliaPalette.DANGER : LIT);
			final int room = content.w() - statusW - 24;
			final boolean big = textRenderer.getWidth(next.destination()) * 2 <= room;
			if (big) {
				large(context, next.destination(), content.x() + 10, y + 2, AureliaPalette.TEXT);
			} else {
				context.drawText(textRenderer, OptionList.fitted(textRenderer, next.destination(), room), content.x() + 10, y + 4, AureliaPalette.TEXT, false);
			}
			final String under = next.platform().isEmpty() ? next.route() : next.route() + " · " + Text.translatable(KEY + "term_platform", next.platform()).getString();
			context.drawText(textRenderer, OptionList.fitted(textRenderer, under, room), content.x() + 10, y + (big ? 18 : 15), AureliaPalette.TEXT_DIM, false);
			drawDepartures(context, content.y() + CARD + 3, departureRows.subList(1, departureRows.size()));
		}
		if (!homeMessages.isEmpty()) {
			// the current notice follows the wall clock; the list itself only changes when the server syncs it
			final int index = MessageRotation.index(System.currentTimeMillis(), homeSlots);
			final ServiceMessage homeMessage = homeMessages.get(index);
			final int color = switch (homeMessage.severity()) {
				case INFO -> AureliaPalette.TEXT;
				case WARNING -> AureliaPalette.CAUTION;
				case DISRUPTION, SEVERE -> AureliaPalette.DANGER;
			};
			final int stripY = content.bottom() - NOTICE + 2;
			context.fill(content.x(), stripY, content.right(), content.bottom(), GLASS_ROW);
			final String counter = homeMessages.size() > 1 ? (index + 1) + "/" + homeMessages.size() : "";
			final int textW = content.w() - 8 - (counter.isEmpty() ? 0 : textRenderer.getWidth(counter) + 4);
			if (homeMessage != wrappedMessage || textW != wrappedWidth) {
				wrappedLines = textRenderer.wrapLines(Text.literal(TerminalText.severityPrefix(homeMessage.severity()) + homeMessage.text()), textW);
				wrappedMessage = homeMessage;
				wrappedWidth = textW;
			}
			for (int line = 0; line < Math.min(2, wrappedLines.size()); line++) {
				context.drawText(textRenderer, wrappedLines.get(line), content.x() + 4, stripY + 2 + line * TEXT_ROW, color, false);
			}
			if (!counter.isEmpty()) {
				context.drawText(textRenderer, counter, content.right() - textRenderer.getWidth(counter) - 4, stripY + 2, AureliaPalette.TEXT_DIM, false);
			}
		}
	}

	private void large(DrawContext context, String text, int x, int y, int colour) {
		context.getMatrices().push();
		context.getMatrices().translate(x, y, 0);
		context.getMatrices().scale(2, 2, 1);
		context.drawText(textRenderer, text, 0, 0, colour, false);
		context.getMatrices().pop();
	}

	private void drawTab(DrawContext context, Box box, TerminalPage tab, Text name) {
		final boolean here = page == tab;
		AureliaChrome.smooth(context, box.x(), box.y(), box.w(), box.h(), AureliaPalette.RADIUS_SMALL, here ? AureliaPalette.RAISED_HOVER : GLASS_ROW);
		final double left = box.x() + box.w() / 2.0 - 7;
		for (final double[] line : ICONS[TABS.indexOf(tab)]) {
			final double[] at = new double[line.length];
			for (int i = 0; i < line.length; i++) {
				at[i] = line[i] + (i % 2 == 0 ? left : box.y() + 3);
			}
			AureliaChrome.line(context, here ? LIT : AureliaPalette.TEXT_DIM, at);
		}
		final String shown = OptionList.fitted(textRenderer, name.getString(), box.w() - 2);
		context.drawText(textRenderer, shown, box.x() + (box.w() - textRenderer.getWidth(shown) + 1) / 2, box.bottom() - 10, here ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM, false);
	}

	private void drawDepartures(DrawContext context, int startY, List<TerminalFeed.Row> rows) {
		if (departureRows.isEmpty()) {
			final String empty = snapshot.station() == null ? Tr.t(TerminalText.NO_STATION_KEY) : Tr.t("term_no_departures");
			int y = startY + 2;
			for (final OrderedText line : textRenderer.wrapLines(Text.literal(empty), content.w())) {
				context.drawText(textRenderer, line, content.x(), y, AureliaPalette.TEXT_DIM, false);
				y += TEXT_ROW;
			}
			return;
		}
		for (int i = 0; i < rows.size(); i++) {
			final TerminalFeed.Row row = rows.get(i);
			final int y = startY + i * DEPARTURE_ROW;
			if ((i & 1) == 0) {
				context.fill(content.x(), y, content.right(), y + DEPARTURE_ROW - 1, GLASS_ROW);
			}
			final int chipW = 30;
			context.fill(content.x() + 2, y + 2, content.x() + 2 + chipW, y + DEPARTURE_ROW - 3, 0xFF000000 | row.routeRgb());
			final String route = textRenderer.trimToWidth(row.route(), chipW);
			context.drawText(textRenderer, route, content.x() + 2 + chipW / 2 - textRenderer.getWidth(route) / 2, y + 4, TerminalFace.contrast(row.routeRgb()), false);
			final int statusW = textRenderer.getWidth(row.status());
			final int right = content.right() - 3;
			context.drawText(textRenderer, row.status(), right - statusW, y + 4, row.delayed() ? AureliaPalette.DANGER : LIT, false);
			final int platW = row.platform().isEmpty() ? 0 : Math.max(14, textRenderer.getWidth(row.platform()) + 6);
			if (platW > 0) {
				final int px = right - statusW - 6 - platW;
				context.fill(px, y + 2, px + platW, y + DEPARTURE_ROW - 3, AureliaPalette.CHROME);
				context.drawText(textRenderer, row.platform(), px + platW / 2 - textRenderer.getWidth(row.platform()) / 2, y + 4, AureliaPalette.TEXT, false);
			}
			final int destX = content.x() + chipW + 7;
			final int destEnd = right - statusW - 10 - (platW > 0 ? platW + 4 : 0);
			context.drawText(textRenderer, OptionList.fitted(textRenderer, row.destination(), Math.max(0, destEnd - destX)), destX, y + 4, AureliaPalette.TEXT, false);
		}
	}

	private void drawMap(DrawContext context) {
		if (map.lines().isEmpty()) {
			context.drawText(textRenderer, Text.translatable(KEY + "term_no_map"), content.x(), content.y() + 2, AureliaPalette.TEXT_DIM, false);
			return;
		}
		final var matrices = context.getMatrices();
		for (final MapLayout.Strip strip : strips) {
			final MapLine line = map.lines().get(strip.lineIndex());
			final LineBadge badge = line.badge();
			final int x0 = content.x();
			final int bandY = content.y() + Math.round(strip.bandTop());
			final int rgb = badge.argb();
			final int badgeW = Math.max(14, textRenderer.getWidth(badge.label()) + 6);
			context.fill(x0, bandY, x0 + badgeW, bandY + 10, rgb);
			context.drawText(textRenderer, badge.label(), x0 + badgeW / 2 - textRenderer.getWidth(badge.label()) / 2, bandY + 1, TerminalFace.contrast(badge.rgb()), false);
			context.drawText(textRenderer, textRenderer.trimToWidth(line.name(), content.w() - badgeW - 8), x0 + badgeW + 5, bandY + 1, AureliaPalette.TEXT_DIM, false);
			final int sy = content.y() + Math.round(strip.stripY());
			context.fill(x0 + Math.round(strip.left()), sy - 1, x0 + Math.round(strip.right()), sy + 2, rgb);
			for (final MapLayout.Dot dot : strip.dots()) {
				final int dx = x0 + Math.round(dot.x());
				if (dot.current()) {
					AureliaChrome.smooth(context, dx - 5, sy - 4, 9, 9, 4, 0xFFFFFFFF);
					AureliaChrome.smooth(context, dx - 4, sy - 3, 7, 7, 3, LIT);
				} else if (dot.transfer()) {
					AureliaChrome.smooth(context, dx - 4, sy - 3, 7, 7, 3, 0xFFFFFFFF);
					AureliaChrome.smooth(context, dx - 3, sy - 2, 5, 5, 2, AureliaPalette.SURFACE);
				} else {
					AureliaChrome.smooth(context, dx - 3, sy - 2, 5, 5, 2, 0xFFFFFFFF);
				}
				if (dot.label() != null) {
					matrices.push();
					final float ly = dot.labelAbove() ? sy - 13 : sy + 6;
					matrices.translate(x0 + dot.labelLeft(), ly, 0);
					context.drawText(textRenderer, dot.label(), 0, 0, dot.current() ? LIT : AureliaPalette.TEXT, false);
					matrices.pop();
				}
			}
		}
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	@Override
	protected boolean onMouseScrolled(double mouseX, double mouseY, double amount) {
		if (pageCount > 1) {
			turn(amount < 0 ? 1 : -1);
			return true;
		}
		return super.onMouseScrolled(mouseX, mouseY, amount);
	}
}
