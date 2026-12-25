package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.core.data.Depot;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mod.InitClient;
import org.mtr.mod.block.BlockDriverKeyDispenser;
import org.mtr.mod.packet.PacketUpdateKeyDispenserConfig;
import org.mtr.mod.screen.DriverKeyDispenserScreen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** A driver key dispenser: which keys it hands out, and for how long each works. */
public final class KeyDispenserScreen extends AureliaFrame {

	private static final String[] KEYS = {"item.mtr.basic_driver_key", "item.mtr.advanced_driver_key", "item.mtr.guard_key"};

	private final BlockPos pos;
	private final boolean[] gives = new boolean[3];
	private int hours = 1;
	private int minutes;

	public KeyDispenserScreen(DriverKeyDispenserScreen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.block.keys.title"), parent);
		pos = mtrScreen.atr$pos();
		final BlockDriverKeyDispenser.BlockEntity block = BlockScreens.data(pos, BlockDriverKeyDispenser.BlockEntity.class);
		if (block != null) {
			gives[0] = block.getDispenseBasicDriverKey();
			gives[1] = block.getDispenseAdvancedDriverKey();
			gives[2] = block.getDispenseGuardKey();
			hours = (int) (block.getTimeout() / Depot.MILLIS_PER_HOUR);
			minutes = (int) (block.getTimeout() % Depot.MILLIS_PER_HOUR / 60 / Depot.MILLIS_PER_SECOND);
		}
	}

	@Override
	protected int maxWidth() {
		return 320;
	}

	@Override
	protected int maxHeight() {
		return 246;
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_BUILD;
	}

	@Override
	protected boolean helpBeside() {
		return true;
	}

	@Override
	protected Text hint() {
		return Text.translatable("gui.aurelia.block.keys.hint");
	}

	@Override
	protected void build() {
		final List<Option> rows = new ArrayList<>();
		final Depot depot = InitClient.findDepot(pos);
		rows.add(Option.info(() -> depot == null ? Text.translatable("gui.aurelia.block.keys.no_depot") : Text.translatable("gui.aurelia.block.keys.depot", MtrBridge.displayName(depot.getName())))
				.colour(depot == null ? AureliaPalette.DANGER : AureliaPalette.TEXT));
		rows.add(Option.heading("gui.aurelia.block.keys.gives"));
		for (int i = 0; i < KEYS.length; i++) {
			final int key = i;
			rows.add(Option.toggle(KEYS[i], () -> gives[key], () -> gives[key] = !gives[key]).help("gui.aurelia.block.keys.gives.help"));
		}
		rows.add(Option.heading("gui.aurelia.block.keys.lasts"));
		// a longer time set in MTR's screen stays as it is until the slider is moved
		rows.add(Option.slider(0, Math.max(48, hours), 1, () -> hours, value -> hours = (int) value, value -> Text.translatable("gui.aurelia.block.keys.hours", (int) value)).help("gui.aurelia.block.keys.lasts.help"));
		rows.add(Option.slider(0, 59, 1, () -> minutes, value -> minutes = (int) value, value -> Text.translatable("gui.aurelia.block.keys.minutes", (int) value)).help("gui.aurelia.block.keys.lasts.help"));
		addDrawableChild(new OptionList(body, accent()).set(rows));
	}

	@Override
	public void close() {
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateKeyDispenserConfig(pos, gives[0], gives[1], gives[2], hours * (long) Depot.MILLIS_PER_HOUR + minutes * 60L * Depot.MILLIS_PER_SECOND));
		super.close();
	}
}
