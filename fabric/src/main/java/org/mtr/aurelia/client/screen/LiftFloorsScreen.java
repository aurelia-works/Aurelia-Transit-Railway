package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.core.data.LiftDirection;
import org.mtr.core.operation.PressLift;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mod.Init;
import org.mtr.mod.InitClient;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.packet.PacketPressLiftButton;
import org.mtr.mod.screen.LiftSelectionScreen;

import javax.annotation.Nullable;
import java.util.List;

/** Inside a lift: the floors, top one first. A press sends the lift there. */
public final class LiftFloorsScreen extends AureliaFrame {

	private final long liftId;
	private final List<BlockPos> floors;
	private final List<String> descriptions;

	public LiftFloorsScreen(LiftSelectionScreen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.block.floors.title"), parent);
		liftId = mtrScreen.atr$liftId();
		floors = mtrScreen.atr$floors();
		descriptions = mtrScreen.atr$descriptions();
	}

	@Override
	protected int maxWidth() {
		return floors.size() > LiftPanel.ONE_COLUMN ? 320 : 210;
	}

	@Override
	protected int maxHeight() {
		return 92 + LiftPanel.heightFor(floors.size());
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
		final LiftPanel panel = new LiftPanel(liftId, floors, descriptions, body.w() - 20, floor -> {
			final PressLift pressLift = new PressLift();
			pressLift.add(Init.blockPosToPosition(floors.get(floor)), LiftDirection.NONE);
			InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketPressLiftButton(pressLift));
			close();
		});
		addDrawableChild(new OptionList(body, accent()).set(List.of(Option.widget(Text::empty, panel).wide())));
	}

	@Override
	public void tick() {
		// the lift was taken away while the player chose
		if (MinecraftClientData.getLift(liftId) == null) {
			close();
		}
	}
}
