package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.core.data.Lift;
import org.mtr.core.data.LiftDirection;
import org.mtr.core.operation.PressLift;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mod.Init;
import org.mtr.mod.InitClient;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.packet.PacketPressLiftButton;
import org.mtr.mod.screen.LiftSelectionScreen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Inside a lift: the floors, top one first. A press sends the lift there. */
public final class LiftFloorsScreen extends AureliaFrame {

	private final long liftId;
	private final List<BlockPos> floors;
	private final List<String> descriptions;
	private PickList<Integer> list;
	private String shown = "";

	public LiftFloorsScreen(LiftSelectionScreen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.block.floors.title"), parent);
		liftId = mtrScreen.atr$liftId();
		floors = mtrScreen.atr$floors();
		descriptions = mtrScreen.atr$descriptions();
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_WORLD;
	}

	@Override
	protected Text hint() {
		return Text.translatable("gui.aurelia.block.floors.hint");
	}

	@Override
	protected void build() {
		list = addDrawableChild(new PickList<Integer>(body, accent(), value -> {
		}).onPress((floor, again) -> {
			final PressLift pressLift = new PressLift();
			pressLift.add(Init.blockPosToPosition(floors.get(floor)), LiftDirection.NONE);
			InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketPressLiftButton(pressLift));
			close();
		}));
		shown = "";
		fill();
	}

	@Override
	public void tick() {
		// the lift was taken away while the player chose
		if (MinecraftClientData.getLift(liftId) == null) {
			close();
			return;
		}
		fill();
	}

	/** Rebuilt only when a floor is called or served. */
	private void fill() {
		final Lift lift = MinecraftClientData.getLift(liftId);
		if (lift == null) {
			return;
		}
		final StringBuilder called = new StringBuilder("-");
		for (final BlockPos floor : floors) {
			called.append(lift.hasInstruction(lift.getFloorIndex(Init.blockPosToPosition(floor))).contains(LiftDirection.NONE) ? '1' : '0');
		}
		if (called.toString().equals(shown)) {
			return;
		}
		shown = called.toString();
		final List<PickList.Row<Integer>> rows = new ArrayList<>();
		for (int i = floors.size() - 1; i >= 0; i--) {
			final boolean waiting = shown.charAt(i + 1) == '1';
			// MTR writes "number name"
			final String[] parts = descriptions.get(i).split(" ", 2);
			rows.add(new PickList.Row<>(i, Text.literal(parts[0] + (parts.length > 1 && !parts[1].isBlank() ? "  " + MtrBridge.displayName(parts[1]) : "")),
					waiting ? Text.translatable("gui.aurelia.block.floors.called") : null, waiting ? AureliaPalette.DANGER : 0, PickList.State.NONE));
		}
		list.set(rows, list.picked());
	}
}
