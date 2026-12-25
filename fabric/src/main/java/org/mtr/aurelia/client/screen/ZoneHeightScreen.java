package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaListFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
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
public final class ZoneHeightScreen extends AureliaListFrame<AreaBase<?, ?>> {

	private final TextFieldWidget bottomField = heightField("gui.aurelia.height.bottom");
	private final TextFieldWidget topField = heightField("gui.aurelia.height.top");
	@Nullable
	private HeightRange pending;
	/** What saving would change, worked out on each edit. */
	private Text preview = Text.empty();
	private int previewColour = AureliaPalette.TEXT;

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
					Text.literal((area.getMinX() + area.getMaxX()) / 2 + ", " + (area.getMinZ() + area.getMaxZ()) / 2 + " · " + height), 0xFF000000 | area.getColor(), PickList.State.NONE));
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

	@Override
	protected void pickedAnother(@Nullable AreaBase<?, ?> before) {
		if (picked != null) {
			final HeightRange range = HeightRange.of(MtrBridge.box(picked));
			bottomField.setText(range.bottomField());
			topField.setText(range.topField());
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
		final Zones zones = isStation ? MtrBridge.zones(picked.getTransportMode()) : MtrBridge.depotZones(picked.getTransportMode());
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
