package org.mtr.aurelia.client.screen;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.PresetStore;
import org.mtr.aurelia.client.ui.AureliaListFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.aurelia.preset.PresetCheck;
import org.mtr.aurelia.preset.PresetLibrary;
import org.mtr.aurelia.preset.TrainPreset;
import org.mtr.core.data.Position;
import org.mtr.core.data.Siding;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Save a siding's train as a named preset, or apply a preset to a siding. */
public final class TrainPresetScreen extends AureliaListFrame<Siding> {

	/** Pre-select the closest siding when the player stands this close to it (blocks). */
	private static final double NEAR_SIDING_DISTANCE = 32;

	private final TextFieldWidget presetName = field(Text.translatable("gui.aurelia.presets.name"), 48);
	private boolean includeSettings = true;
	private double trainLength;
	@Nullable
	private TrainPreset preset;

	public TrainPresetScreen(Screen parent) {
		super(Text.translatable("gui.aurelia.presets.title"), parent);
		if (PresetStore.lastError() != null) {
			say(Text.literal(PresetStore.lastError()), PickList.State.FAULT);
		}
	}

	@Override
	protected List<PickList.Row<Siding>> rows() {
		return MtrBridge.dashboardData().sidings.stream()
				.sorted(Comparator.comparing((Siding siding) -> depotName(siding).toLowerCase(Locale.ROOT)).thenComparing(siding -> siding))
				.map(siding -> {
					final int cars = siding.getVehicleCars().size();
					final Position mid = siding.getMidPosition();
					// where it is: sidings outside a depot are all "Siding 1"
					final String where = mid.getX() + ", " + mid.getZ();
					final String depot = depotName(siding);
					return new PickList.Row<>(siding, depot.isEmpty() ? Text.translatable("gui.aurelia.presets.no_depot", siding.getName()) : Text.literal(depot + " / " + siding.getName()),
							cars == 0 ? Text.translatable("gui.aurelia.presets.no_train", where) : Text.translatable("gui.aurelia.presets.train", cars, where),
							siding.area == null ? 0 : 0xFF000000 | siding.area.getColor(), PickList.State.NONE);
				}).toList();
	}

	@Override
	protected Text emptyText() {
		return Text.translatable("gui.aurelia.presets.no_sidings");
	}

	@Override
	protected Text pickText() {
		return Text.translatable("gui.aurelia.presets.pick_siding");
	}

	@Nullable
	@Override
	protected Siding pickAtStart() {
		final var player = MinecraftClient.getInstance().player;
		if (player == null) {
			return null;
		}
		final BlockPos blockPos = player.getBlockPos();
		final Position position = new Position(blockPos.getX(), blockPos.getY(), blockPos.getZ());
		Siding closest = null;
		double closestDistance = NEAR_SIDING_DISTANCE;
		for (final Siding siding : MtrBridge.dashboardData().sidings) {
			final double distance = siding.getApproximateClosestDistance(position, MtrBridge.dashboardData());
			if (distance < closestDistance) {
				closestDistance = distance;
				closest = siding;
			}
		}
		return closest;
	}

	@Override
	protected void pickedAnother(@Nullable Siding before) {
		trainLength = picked == null ? 0 : MtrBridge.toPreset("", picked).totalLength();
		if (preset != null && (picked == null || !presets().contains(preset))) {
			preset = null;
		}
	}

	private List<TrainPreset> presets() {
		return List.copyOf(PresetStore.library().forMode(picked.getTransportMode().name()));
	}

	@Override
	protected List<Option> options(Siding siding) {
		final List<Option> options = new ArrayList<>();
		options.add(Option.info(() -> Text.translatable("gui.aurelia.presets.current", siding.getVehicleCars().size(), formatLength(trainLength), formatLength(siding.getRailLength())))
				.colour(AureliaPalette.TEXT_DIM));
		options.add(Option.heading("gui.aurelia.presets.saved_heading"));
		final List<TrainPreset> presets = presets();
		if (presets.isEmpty()) {
			options.add(Option.info(() -> Text.translatable("gui.aurelia.presets.none")).colour(AureliaPalette.TEXT_DIM));
		}
		for (final TrainPreset each : presets) {
			addPreset(options, siding, each);
		}
		options.add(Option.heading("gui.aurelia.presets.save_heading"));
		options.add(Option.widget(() -> Text.translatable("gui.aurelia.presets.name"), presetName));
		options.add(Option.toggle("gui.aurelia.presets.settings", () -> includeSettings, () -> includeSettings = !includeSettings).help("gui.aurelia.presets.settings.tooltip"));
		options.add(Option.action("gui.aurelia.presets.save", this::save).enabled(() -> !siding.getVehicleCars().isEmpty() && !presetName.getText().isBlank()));
		return options;
	}

	/** A preset; the selected one shows what can be done with it. */
	private void addPreset(List<Option> options, Siding siding, TrainPreset each) {
		final boolean selected = preset != null && preset.equals(each);
		final boolean fits = each.totalLength() <= siding.getRailLength() + 1e-6;
		final Text length = Text.translatable("gui.aurelia.presets.entry", each.cars().size(), formatLength(each.totalLength()));
		final Text detail = !fits ? Text.translatable("gui.aurelia.presets.too_long", length)
				: each.settings() == null ? length : Text.translatable("gui.aurelia.presets.with_settings", length);
		options.add(Option.action(() -> Text.literal((selected ? "✔ " : "") + each.name()), () -> {
			preset = each;
			presetName.setText(each.name());
			refreshDetails();
		}).detail(() -> detail).colour(selected ? AureliaPalette.SUCCESS : fits ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM));
		if (selected) {
			options.add(Option.action("gui.aurelia.presets.apply", this::apply).primary().enabled(MtrBridge::canEdit));
			options.add(Option.action("gui.aurelia.presets.apply_depot", this::applyToDepot).tile().help(siding.area == null ? "gui.aurelia.presets.not_in_depot" : "gui.aurelia.presets.apply_depot.tooltip").enabled(() -> MtrBridge.canEdit() && siding.area != null));
			options.add(Option.action("gui.aurelia.presets.delete", this::delete).tile());
		}
	}

	private void save() {
		if (picked == null) {
			return;
		}
		final TrainPreset full = MtrBridge.toPreset(presetName.getText(), picked);
		final TrainPreset saved = includeSettings ? full : full.withoutSettings();
		final PresetLibrary.PutResult result = PresetStore.library().put(saved);
		switch (result) {
			case ADDED, REPLACED -> {
				if (PresetStore.save()) {
					say(Text.translatable(result == PresetLibrary.PutResult.ADDED ? "gui.aurelia.presets.saved" : "gui.aurelia.presets.replaced", saved.name()), PickList.State.OK);
				} else {
					say(Text.literal(PresetStore.lastError()), PickList.State.FAULT);
				}
				preset = PresetStore.library().get(saved.name());
				refreshDetails();
			}
			default -> say(Text.translatable("gui.aurelia.presets.put." + result.name().toLowerCase(Locale.ROOT)), PickList.State.FAULT);
		}
	}

	private void apply() {
		if (picked == null || preset == null || !MtrBridge.canEdit()) {
			return;
		}
		final List<PresetCheck.Problem> problems = PresetCheck.check(preset, picked.getTransportMode().name(), picked.getRailLength(), MtrBridge.knownVehicleIds(picked.getTransportMode()));
		if (!problems.isEmpty()) {
			say(describe(problems.get(0)), PickList.State.FAULT);
			return;
		}
		MtrBridge.applyPreset(preset, picked);
		say(Text.translatable("gui.aurelia.presets.applied", preset.name(), picked.getName()), PickList.State.OK);
		reload();
	}

	/** The preset on every siding of the selected siding's depot (same transport mode) that passes the checks. */
	private void applyToDepot() {
		if (picked == null || preset == null || picked.area == null || !MtrBridge.canEdit()) {
			return;
		}
		final Set<String> known = MtrBridge.knownVehicleIds(picked.getTransportMode());
		final List<Siding> targets = new ArrayList<>();
		int skipped = 0;
		Text firstProblem = null;
		for (final Siding siding : picked.area.savedRails) {
			final List<PresetCheck.Problem> problems = PresetCheck.check(preset, siding.getTransportMode().name(), siding.getRailLength(), known);
			if (problems.isEmpty()) {
				targets.add(siding);
			} else {
				skipped++;
				if (firstProblem == null) {
					firstProblem = Text.literal(siding.getName() + ": ").append(describe(problems.get(0)));
				}
			}
		}
		if (targets.isEmpty()) {
			say(firstProblem == null ? Text.translatable("gui.aurelia.presets.no_sidings") : firstProblem, PickList.State.FAULT);
			return;
		}
		MtrBridge.applyPreset(preset, targets);
		final Text applied = Text.translatable("gui.aurelia.presets.applied_depot", preset.name(), targets.size(), MtrBridge.displayName(picked.area.getName()));
		say(skipped == 0 ? applied : applied.copy().append(" ").append(Text.translatable("gui.aurelia.presets.skipped", skipped)), skipped == 0 ? PickList.State.OK : PickList.State.WARNING);
		reload();
	}

	/** After a siding changed: its train's length is read again. */
	private void reload() {
		trainLength = MtrBridge.toPreset("", picked).totalLength();
		refresh();
	}

	private void delete() {
		if (preset == null) {
			return;
		}
		final String name = preset.name();
		PresetStore.library().remove(name);
		preset = null;
		if (PresetStore.save()) {
			say(Text.translatable("gui.aurelia.presets.deleted", name), PickList.State.OK);
		} else {
			say(Text.literal(PresetStore.lastError()), PickList.State.FAULT);
		}
		refreshDetails();
	}

	private static Text describe(PresetCheck.Problem problem) {
		if (problem instanceof PresetCheck.WrongMode wrongMode) {
			return Text.translatable("gui.aurelia.presets.problem.mode", wrongMode.presetMode(), wrongMode.sidingMode());
		} else if (problem instanceof PresetCheck.MissingVehicles missingVehicles) {
			return Text.translatable("gui.aurelia.presets.problem.missing", String.join(", ", missingVehicles.vehicleIds()));
		} else if (problem instanceof PresetCheck.TooLong tooLong) {
			return Text.translatable("gui.aurelia.presets.problem.length", formatLength(tooLong.trainLength()), formatLength(tooLong.railLength()));
		}
		return Text.literal(problem.toString());
	}

	private static String depotName(Siding siding) {
		final String depotName = siding.getDepotName();
		return depotName == null ? "" : MtrBridge.displayName(depotName);
	}

	private static String formatLength(double length) {
		return String.format(Locale.ROOT, "%.1f m", length);
	}
}
