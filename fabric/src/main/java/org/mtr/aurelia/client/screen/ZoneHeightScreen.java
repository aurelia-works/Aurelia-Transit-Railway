package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.aurelia.overlap.HeightRange;
import org.mtr.aurelia.overlap.Zones;
import org.mtr.core.data.AreaBase;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Station;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Edit the height (Y range) of a station or depot zone. MTR stores it but its dashboard always draws zones with no
 * height limit (MTR issue #815). Limiting heights separates stations stacked above each other.
 */
public final class ZoneHeightScreen extends NetworkListFrame<AreaBase<?, ?>> {

	private final TextFieldWidget bottomField = heightField("gui.aurelia.height.bottom");
	private final TextFieldWidget topField = heightField("gui.aurelia.height.top");
	@Nullable
	private HeightRange pending;
	/** What saving would change, worked out on each edit. */
	private Text preview = Text.empty();
	private int previewColour = AureliaPalette.TEXT;
	private Box side = new Box(0, 0, 0, 0);
	/** What the picked zone is seen beside: its platforms (or sidings), and the zones over the same ground. */
	private List<Zones.Platform> tracks = List.of();
	private List<Zones.Station> others = List.of();

	public ZoneHeightScreen(Screen parent) {
		super(Text.translatable("gui.aurelia.height.title"), parent);
	}

	private TextFieldWidget heightField(String key) {
		final TextFieldWidget field = field(Text.translatable("gui.aurelia.height.no_limit"), 9);
		field.setMessage(Text.translatable(key));
		field.setChangedListener(text -> preview());
		return field;
	}

	@Override
	protected List<PickList.Row<AreaBase<?, ?>>> rows() {
		final List<PickList.Row<AreaBase<?, ?>>> rows = new ArrayList<>();
		addRows(rows, "gui.aurelia.rows.stations", MtrBridge.dashboardData().stations);
		addRows(rows, "gui.aurelia.rows.depots", MtrBridge.dashboardData().depots);
		return rows;
	}

	private static void addRows(List<PickList.Row<AreaBase<?, ?>>> rows, String heading, Collection<? extends AreaBase<?, ?>> areas) {
		final List<? extends AreaBase<?, ?>> shown = areas.stream().filter(MtrBridge::validCorners).sorted(Comparator.comparing(area -> MtrBridge.displayName(area.getName()).toLowerCase(Locale.ROOT))).toList();
		if (!shown.isEmpty()) {
			rows.add(PickList.Row.heading(Text.translatable(heading)));
		}
		for (final AreaBase<?, ?> area : shown) {
			final HeightRange range = HeightRange.of(MtrBridge.box(area));
			final String height = range.hasBottom() || range.hasTop() ? range.describe() : Text.translatable("gui.aurelia.height.any").getString();
			rows.add(new PickList.Row<>(area, Text.literal(MtrBridge.displayName(area.getName())),
					Text.literal(height + " · " + (area.getMinX() + area.getMaxX()) / 2 + ", " + (area.getMinZ() + area.getMaxZ()) / 2), 0xFF000000 | area.getColor(), PickList.State.NONE));
		}
	}

	@Override
	protected Text emptyText() {
		return Text.translatable("gui.aurelia.height.nothing");
	}

	@Override
	protected Text pickText() {
		return Text.translatable("gui.aurelia.height.pick");
	}

	/** The station the player stands nearest to. */
	@Nullable
	@Override
	protected AreaBase<?, ?> pickAtStart() {
		final var player = net.minecraft.client.MinecraftClient.getInstance().player;
		return player == null ? null : MtrBridge.dashboardData().stations.stream().filter(MtrBridge::validCorners)
				.min(Comparator.comparingDouble(station -> Math.hypot(station.getCenter().getX() - player.getX(), station.getCenter().getZ() - player.getZ()))).orElse(null);
	}

	@Override
	protected void pickedAnother(@Nullable AreaBase<?, ?> before) {
		if (picked != null) {
			final HeightRange range = HeightRange.of(MtrBridge.box(picked));
			bottomField.setText(range.bottomField());
			topField.setText(range.topField());
			final Zones zones = zones();
			final org.mtr.aurelia.overlap.Box zone = MtrBridge.box(picked);
			tracks = zones.platforms().stream().filter(track -> track.midpoint().x() >= zone.minX() && track.midpoint().x() <= zone.maxX() && track.midpoint().z() >= zone.minZ() && track.midpoint().z() <= zone.maxZ()).toList();
			others = zones.stations().stream().filter(other -> other.id() != picked.getId() && other.box().minX() <= zone.maxX() && other.box().maxX() >= zone.minX() && other.box().minZ() <= zone.maxZ() && other.box().maxZ() >= zone.minZ()).toList();
		}
		preview();
	}

	@Override
	protected List<Option> options(AreaBase<?, ?> area) {
		return List.of(
				Option.widget(() -> Text.translatable("gui.aurelia.height.bottom"), bottomField).help("gui.aurelia.height.help"),
				Option.widget(() -> Text.translatable("gui.aurelia.height.top"), topField).help("gui.aurelia.height.help"),
				Option.action("gui.aurelia.height.my_bottom", () -> bottomField.setText(playerY())).tile(),
				Option.action("gui.aurelia.height.my_top", () -> topField.setText(playerY())).tile(),
				Option.action("gui.aurelia.height.save", this::save).primary().help("gui.aurelia.height.save.help").enabled(this::canSave),
				Option.info(() -> preview).colour(() -> previewColour),
				Option.action("gui.aurelia.height.clear", () -> {
					bottomField.setText("");
					topField.setText("");
				}));
	}

	private Zones zones() {
		return picked instanceof Station ? MtrBridge.zones(picked.getTransportMode()) : MtrBridge.depotZones(picked.getTransportMode());
	}

	@Override
	protected int detailTop(Box detail) {
		return Math.max(56, Math.min(120, detail.h() * 2 / 5)) + 4;
	}

	@Override
	protected void buildDetail(Box top) {
		side = top;
	}

	/** The zone from the side: how high it reaches with the heights in the fields, its tracks, the zones above and below it, and the player. */
	@Override
	protected void drawBody(DrawContext context, int mouseX, int mouseY, float delta) {
		context.fill(side.x(), side.y(), side.right(), side.bottom(), AureliaPalette.FIELD);
		if (picked == null || client.player == null) {
			return;
		}
		final HeightRange range = pending == null ? HeightRange.of(MtrBridge.box(picked)) : pending;
		final org.mtr.aurelia.overlap.Box zone = range.applyTo(MtrBridge.box(picked));
		long low = client.player.getBlockPos().getY();
		long high = low;
		for (final Zones.Platform track : tracks) {
			low = Math.min(low, track.midpoint().y());
			high = Math.max(high, track.midpoint().y());
		}
		low = Math.min(low, range.hasBottom() ? zone.minY() : low) - 6;
		high = Math.max(high, range.hasTop() ? zone.maxY() : high) + 8;
		context.enableScissor(side.x(), side.y(), side.right(), side.bottom());
		final int left = side.x() + 30;
		final int right = side.right() - 8;
		final double wide = Math.max(1, zone.maxX() - zone.minX() + 1);
		for (final Zones.Station other : others) {
			final int x1 = (int) (left + Math.max(0, other.box().minX() - zone.minX()) / wide * (right - left));
			final int x2 = (int) (left + Math.min(wide, other.box().maxX() + 1 - zone.minX()) / wide * (right - left));
			layer(context, x1, x2, other.box(), low, high, AureliaPalette.TEXT_DISABLED);
			context.drawText(textRenderer, textRenderer.trimToWidth(areaName(other.id(), picked instanceof Station), Math.max(0, x2 - x1 - 6)), x1 + 3, Math.max(side.y() + 3, y(Math.min(high, other.box().maxY()) + 1, low, high) + 3), AureliaPalette.TEXT_DISABLED, false);
		}
		layer(context, left, right, zone, low, high, previewColour == AureliaPalette.CAUTION ? AureliaPalette.CAUTION : AureliaPalette.LINE_WORLD);
		for (final Zones.Platform track : tracks) {
			final int x = (int) (left + (track.midpoint().x() + 0.5 - zone.minX()) / wide * (right - left));
			final int y = y(track.midpoint().y(), low, high);
			context.fill(x - 9, y, x + 10, y + 2, zone.contains(track.midpoint()) ? 0xFFFFFFFF : AureliaPalette.DANGER);
		}
		// the player's own height, which "my Y" takes
		final int here = y(client.player.getY(), low, high);
		context.drawText(textRenderer, "Y " + client.player.getBlockPos().getY(), side.x() + 2, Math.max(side.y() + 1, Math.min(side.bottom() - 9, here - 4)), AureliaPalette.TEXT_DIM, false);
		for (int x = left; x < side.right(); x += 5) {
			context.fill(x, here, x + 2, here + 1, AureliaPalette.TEXT_DIM);
		}
		context.disableScissor();
	}

	private void layer(DrawContext context, int left, int right, org.mtr.aurelia.overlap.Box zone, long low, long high, int colour) {
		// no limit runs out of the picture
		final int top = zone.maxY() > high ? side.y() - 2 : y(zone.maxY() + 1, low, high);
		final int bottom = zone.minY() < low ? side.bottom() + 2 : y(zone.minY(), low, high);
		context.fill(left, top, right, bottom, colour & 0xFFFFFF | 0x40000000);
		AureliaChrome.frame(context, left, top, right - left, bottom - top, colour);
	}

	private int y(double height, long low, long high) {
		return (int) Math.round(side.bottom() - (Math.max(low - 9, Math.min(high + 9, height)) - low) / (high - low) * side.h());
	}

	private String playerY() {
		return Integer.toString(client.player == null ? 0 : client.player.getBlockPos().getY());
	}

	/** Runs on field edits only. Shows which platforms (or sidings) would change station (or depot). */
	private void preview() {
		pending = null;
		preview = Text.empty();
		previewColour = AureliaPalette.TEXT;
		if (picked == null) {
			return;
		}
		final Optional<HeightRange> range = HeightRange.parse(bottomField.getText(), topField.getText());
		if (range.isEmpty()) {
			preview = Text.translatable("gui.aurelia.height.invalid");
			previewColour = AureliaPalette.DANGER;
			return;
		}
		pending = range.get();
		final boolean isStation = picked instanceof Station;
		final Zones zones = zones();
		final Zones after = zones.withBox(picked.getId(), pending.applyTo(MtrBridge.box(picked)));
		final Map<Long, Long[]> changes = zones.changesTo(after);
		if (changes.isEmpty()) {
			preview = Text.translatable(isStation ? "gui.aurelia.height.no_changes" : "gui.aurelia.height.no_changes_depot");
			previewColour = AureliaPalette.SUCCESS;
		} else {
			final StringBuilder lines = new StringBuilder(Text.translatable(isStation ? "gui.aurelia.height.changes" : "gui.aurelia.height.changes_depot", changes.size()).getString());
			changes.forEach((id, areas) -> lines.append('\n').append(savedRailName(id, isStation)).append(": ").append(areaName(areas[0], isStation)).append(" → ").append(areaName(areas[1], isStation)));
			preview = Text.literal(lines.toString());
			previewColour = AureliaPalette.CAUTION;
		}
	}

	private boolean canSave() {
		return MtrBridge.canEdit() && picked != null && pending != null && !pending.equals(HeightRange.of(MtrBridge.box(picked)));
	}

	private void save() {
		if (!MtrBridge.canEdit() || picked == null || pending == null) {
			return;
		}
		MtrBridge.applyHeight(picked, pending);
		say(Text.translatable("gui.aurelia.height.saved", MtrBridge.displayName(picked.getName()), pending.describe()), PickList.State.OK);
		preview();
		refresh();
	}

	private static String savedRailName(long id, boolean isStation) {
		final var savedRail = isStation ? MtrBridge.dashboardData().platformIdMap.get(id) : MtrBridge.dashboardData().sidingIdMap.get(id);
		final String name = savedRail == null ? "?" : savedRail.getName();
		return Text.translatable(isStation ? "gui.aurelia.stops.platform" : "gui.aurelia.height.siding", name).getString();
	}

	private static String areaName(Long id, boolean isStation) {
		if (id == null) {
			return Text.translatable("gui.aurelia.height.none").getString();
		}
		final AreaBase<?, ?> area = isStation ? MtrBridge.dashboardData().stationIdMap.get(id.longValue()) : MtrBridge.dashboardData().depotIdMap.get(id.longValue());
		return area == null ? "?" : MtrBridge.displayName(area.getName());
	}
}
