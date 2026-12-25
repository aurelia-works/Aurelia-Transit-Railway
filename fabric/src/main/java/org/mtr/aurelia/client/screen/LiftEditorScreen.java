package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.core.data.Lift;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.tool.Angle;
import org.mtr.mapping.holder.Direction;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mod.InitClient;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.packet.PacketUpdateData;
import org.mtr.mod.render.RenderLifts;
import org.mtr.mod.screen.LiftCustomizationScreen;
import org.mtr.mod.screen.LiftStyleSelectorScreen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;

/** A lift's cabin, set beside the lift itself so every change is seen where it happens. */
public final class LiftEditorScreen extends AureliaFrame {

	private final LiftCustomizationScreen mtrScreen;
	private final Lift lift;

	public LiftEditorScreen(LiftCustomizationScreen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.block.lift.title"), parent);
		this.mtrScreen = mtrScreen;
		lift = mtrScreen.atr$lift();
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_BUILD;
	}

	@Override
	protected boolean docked() {
		return true;
	}

	@Override
	protected Text hint() {
		return Text.translatable("gui.aurelia.block.lift.hint");
	}

	@Override
	protected void build() {
		final List<Option> rows = new ArrayList<>();
		rows.add(Option.action(() -> Text.translatable("gui.mtr.lift_style", RenderLifts.getLiftResource(lift.getStyle()).getName()),
				() -> MinecraftClient.getInstance().openScreen(new org.mtr.mapping.holder.Screen(LiftStyleSelectorScreen.create(lift, mtrScreen)))).primary());
		rows.add(Option.widget(Text::empty, new CabinPlan(lift)).wide());
		rows.add(Option.heading("gui.aurelia.block.lift.size"));
		rows.add(size("height", 2, 16, 0.5, lift::getHeight, value -> lift.setDimensions(value, lift.getWidth(), lift.getDepth(), lift.getOffsetX(), lift.getOffsetY(), lift.getOffsetZ())));
		rows.add(size("width", 2, 16, 1, lift::getWidth, value -> lift.setDimensions(lift.getHeight(), value, lift.getDepth(), lift.getOffsetX(), lift.getOffsetY(), lift.getOffsetZ())));
		rows.add(size("depth", 2, 16, 1, lift::getDepth, value -> lift.setDimensions(lift.getHeight(), lift.getWidth(), value, lift.getOffsetX(), lift.getOffsetY(), lift.getOffsetZ())));
		rows.add(Option.heading("gui.aurelia.block.lift.move"));
		rows.add(size("x", -16, 16, 0.5, lift::getOffsetX, value -> lift.setDimensions(lift.getHeight(), lift.getWidth(), lift.getDepth(), value, lift.getOffsetY(), lift.getOffsetZ())));
		rows.add(size("y", -16, 16, 1, lift::getOffsetY, value -> lift.setDimensions(lift.getHeight(), lift.getWidth(), lift.getDepth(), lift.getOffsetX(), value, lift.getOffsetZ())));
		rows.add(size("z", -16, 16, 0.5, lift::getOffsetZ, value -> lift.setDimensions(lift.getHeight(), lift.getWidth(), lift.getDepth(), lift.getOffsetX(), lift.getOffsetY(), value)));
		rows.add(Option.heading("gui.aurelia.block.lift.doors"));
		rows.add(Option.action("gui.mtr.rotate_anticlockwise", () -> turn(false)));
		rows.add(Option.action("gui.mtr.rotate_clockwise", () -> turn(true)));
		rows.add(Option.toggle("gui.aurelia.block.lift.both_sides", lift::getIsDoubleSided, () -> {
			lift.setIsDoubleSided(!lift.getIsDoubleSided());
			send();
		}));
		addDrawableChild(new OptionList(body, accent()).set(rows));
	}

	private Option size(String key, double min, double max, double step, DoubleSupplier value, DoubleConsumer change) {
		return Option.slider(min, max, step, value, change,
				shown -> Text.translatable("gui.aurelia.block.lift." + key, shown == Math.floor(shown) ? String.valueOf((int) shown) : String.valueOf(shown))).released(this::send);
	}

	private void turn(boolean clockwise) {
		final Direction direction = Direction.fromRotation(lift.getAngle().angleDegrees);
		lift.setAngle(Angle.fromAngle((clockwise ? direction.rotateYClockwise() : direction.rotateYCounterclockwise()).asRotation()));
		send();
	}

	private void send() {
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateData(new UpdateDataRequest(MinecraftClientData.getInstance()).addLift(lift)));
	}
}
