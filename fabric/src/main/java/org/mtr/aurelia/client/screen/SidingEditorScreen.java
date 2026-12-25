package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.core.data.Siding;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.tool.Utilities;
import org.mtr.mod.data.RailType;
import org.mtr.mod.screen.AtrScreenData;
import org.mtr.mod.screen.SidingScreen;
import org.mtr.mod.screen.VehicleSelectorScreen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * A siding, where a train waits between runs: which train it is, how many may run, and how it drives. Saves like MTR's
 * siding screen: when it closes, and before the train picker opens.
 */
public final class SidingEditorScreen extends AureliaFrame {

	/** MTR's slider steps per m/ms². */
	private static final int SCALE = 1000 * 50 * 50 * 4;

	private final Siding siding;
	private final SidingScreen mtrScreen;
	private final boolean schedule;
	private final TextFieldWidget number;
	private final TextFieldWidget most;
	private boolean unlimited;
	private boolean manual;
	private boolean early;
	private int acceleration;
	private int deceleration;
	private int catchUpSpeed;
	private int catchUpWait;
	private int manualSpeed;
	private final WaitTime untilAutomatic;
	private OptionList options;

	public SidingEditorScreen(SidingScreen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.edit.siding.title"), parent);
		this.mtrScreen = mtrScreen;
		siding = AtrScreenData.savedRail(mtrScreen);
		schedule = AtrScreenData.hasSchedule(mtrScreen);
		number = EditorRows.field(siding.getName(), 10, siding::setName);
		unlimited = siding.getIsUnlimited();
		manual = siding.getIsManual();
		early = siding.getEarlyVehicleIncreaseDwellTime();
		most = EditorRows.field(unlimited ? "" : String.valueOf(siding.getMaxVehicles()), 3, text -> text.matches("\\d*"), text -> {
			unlimited = text.isEmpty();
			if (!text.equals("1")) {
				manual = false;
			}
		});
		acceleration = (int) Math.round((siding.getAcceleration() - Siding.MIN_ACCELERATION) * SCALE);
		deceleration = (int) Math.round((siding.getDeceleration() - Siding.MIN_ACCELERATION) * SCALE);
		catchUpSpeed = siding.getDelayedVehicleSpeedIncreasePercentage();
		catchUpWait = siding.getDelayedVehicleReduceDwellTimePercentage();
		for (final RailType railType : RailType.values()) {
			if (railType.ordinal() <= RailType.DIAMOND.ordinal() && Math.abs(Utilities.kilometersPerHourToMetersPerMillisecond(railType.speedLimit) - siding.getMaxManualSpeed()) < 0.001) {
				manualSpeed = railType.ordinal();
				break;
			}
		}
		untilAutomatic = new WaitTime(siding.getManualToAutomaticTime());
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_BUILD;
	}

	@Override
	protected Text board() {
		final Text shown = Text.translatable("gui.aurelia.edit.siding.board", number.getText());
		return siding.area == null ? shown : Text.literal(MtrBridge.displayName(siding.area.getName()) + "  ·  " + shown.getString());
	}

	@Override
	protected int maxWidth() {
		return 350;
	}

	@Override
	protected int maxHeight() {
		return 270;
	}

	@Override
	protected Text hint() {
		return Text.translatable(siding.getVehicleCars().isEmpty() ? "gui.aurelia.edit.siding.hint_empty" : "gui.aurelia.edit.siding.hint");
	}

	@Override
	protected void build() {
		options = addDrawableChild(new OptionList(body, accent()).set(options()));
		foot(Text.translatable(siding.getVehicleCars().isEmpty() ? "gui.aurelia.edit.siding.choose" : "gui.aurelia.edit.siding.change"), true, this::chooseTrain);
	}

	private List<Option> options() {
		final List<Option> rows = new ArrayList<>();
		final StandingTrain standing = new StandingTrain(siding, this::chooseTrain);
		rows.add(Option.widget(this::train, standing).wide().help(standing::help));
		if (schedule) {
			rows.add(Option.heading("gui.aurelia.edit.siding.how_many"));
			rows.add(Option.toggle("gui.aurelia.edit.siding.unlimited", () -> unlimited, this::flipUnlimited).help("gui.aurelia.edit.siding.unlimited.help"));
			rows.add(EditorRows.row("gui.aurelia.edit.siding.most", most).help("gui.aurelia.edit.siding.most.help"));
		}
		rows.add(EditorRows.row("gui.aurelia.edit.siding.number", number).help("gui.aurelia.edit.siding.number.help"));
		if (schedule) {
			rows.add(Option.heading("gui.aurelia.edit.siding.driving"));
			rows.add(Option.toggle("gui.aurelia.edit.siding.manual", () -> manual, this::flipManual).help("gui.aurelia.edit.siding.manual.help"));
			if (manual) {
				rows.add(Option.slider(0, RailType.DIAMOND.ordinal(), 1, () -> manualSpeed, value -> manualSpeed = (int) value,
						value -> Text.translatable("gui.aurelia.edit.siding.top_speed", RailType.values()[(int) value].speedLimit)).help("gui.aurelia.edit.siding.top_speed.help"));
				rows.addAll(untilAutomatic.rows("gui.aurelia.edit.siding.hands_back", "gui.aurelia.edit.siding.hands_back.help"));
			}
			rows.add(acceleration("gui.aurelia.edit.siding.acceleration", true).advanced());
			rows.add(acceleration("gui.aurelia.edit.siding.deceleration", false).advanced());
			rows.add(Option.slider(0, 100, 1, () -> catchUpSpeed, value -> catchUpSpeed = (int) value, value -> Text.translatable("gui.aurelia.edit.siding.late_speed", (int) value))
					.help("gui.aurelia.edit.siding.late_speed.help").advanced());
			rows.add(Option.slider(0, 100, 1, () -> catchUpWait, value -> catchUpWait = (int) value, value -> Text.translatable("gui.aurelia.edit.siding.late_wait", (int) value))
					.help("gui.aurelia.edit.siding.late_wait.help").advanced());
			rows.add(Option.toggle("gui.aurelia.edit.siding.early", () -> early, () -> early = !early).help("gui.aurelia.edit.siding.early.help").advanced());
		}
		rows.add(AureliaEditors.mtrsOwn(mtrScreen, this::save));
		return rows;
	}

	private Option acceleration(String key, boolean speedingUp) {
		return Option.slider(0, Math.round((Siding.MAX_ACCELERATION - Siding.MIN_ACCELERATION) * SCALE), 1, () -> speedingUp ? acceleration : deceleration, value -> {
			if (speedingUp) {
				acceleration = (int) value;
			} else {
				deceleration = (int) value;
			}
		}, value -> Text.translatable(key, Utilities.round(metresPerSecondSquared((int) value), 1))).help(() -> {
			final double value = metresPerSecondSquared(speedingUp ? acceleration : deceleration);
			return Text.translatable("gui.aurelia.edit.siding.rate.help", Utilities.round(value * 3.6, 1));
		});
	}

	private static double metresPerSecondSquared(int step) {
		return ((double) step / SCALE + Siding.MIN_ACCELERATION) * 1_000_000;
	}

	/** What stands in the siding: "4 cars, 96 m of 144 m". */
	private Text train() {
		final List<VehicleCar> cars = siding.getVehicleCars();
		if (cars.isEmpty()) {
			return Text.translatable("gui.aurelia.edit.siding.no_train", Math.round(siding.getRailLength()));
		}
		double used = 0;
		for (int i = 0; i < cars.size(); i++) {
			used += cars.get(i).getTotalLength(i == 0, false);
		}
		return Text.translatable(cars.size() == 1 ? "gui.aurelia.edit.siding.one_car" : "gui.aurelia.edit.siding.cars", cars.size(), Math.round(used), Math.round(siding.getRailLength()));
	}

	private void flipUnlimited() {
		final boolean next = !unlimited;
		most.setText(next ? "" : "1");
		unlimited = next;
	}

	/** A player-driven siding holds one train, as in MTR. */
	private void flipManual() {
		if (!manual) {
			most.setText("1");
			unlimited = false;
		}
		manual = !manual;
		options.set(options());
	}

	private void chooseTrain() {
		save();
		org.mtr.mapping.holder.MinecraftClient.getInstance().openScreen(new org.mtr.mapping.holder.Screen(new VehicleSelectorScreen(siding, mtrScreen)));
	}

	private void save() {
		int maxTrains;
		try {
			maxTrains = Math.max(0, Integer.parseInt(most.getText()));
		} catch (NumberFormatException ignored) {
			maxTrains = 0;
		}
		if (manual) {
			siding.setIsManual(true);
		} else if (unlimited) {
			siding.setUnlimitedVehicles(true);
		} else {
			siding.setMaxVehicles(maxTrains);
		}
		siding.setAcceleration(rate(acceleration));
		siding.setDeceleration(rate(deceleration));
		siding.setDelayedVehicleSpeedIncreasePercentage(catchUpSpeed);
		siding.setDelayedVehicleReduceDwellTimePercentage(catchUpWait);
		siding.setEarlyVehicleIncreaseDwellTime(early);
		siding.setMaxManualSpeed(Utilities.kilometersPerHourToMetersPerMillisecond(RailType.values()[manualSpeed].speedLimit));
		siding.setManualToAutomaticTime((int) untilAutomatic.millis());
		MtrBridge.send(request -> request.addSiding(siding));
	}

	private static double rate(int step) {
		return Utilities.round(Math.max(Siding.MIN_ACCELERATION, Math.min(Siding.MAX_ACCELERATION, (float) step / SCALE + Siding.MIN_ACCELERATION)), 8);
	}

	@Override
	public void close() {
		save();
		super.close();
	}
}
