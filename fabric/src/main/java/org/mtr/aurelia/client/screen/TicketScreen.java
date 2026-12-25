package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.mod.InitClient;
import org.mtr.mod.packet.PacketAddBalance;
import org.mtr.mod.screen.TicketMachineScreen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** The ticket machine: what is on the ticket, and the ten amounts to add. */
public final class TicketScreen extends AureliaFrame {

	private static final int OFFERS = 10;

	private final TicketMachineScreen mtrScreen;

	public TicketScreen(TicketMachineScreen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.block.ticket.title"), parent);
		this.mtrScreen = mtrScreen;
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_BUILD;
	}

	@Override
	protected Text hint() {
		return Text.translatable("gui.aurelia.block.ticket.hint");
	}

	@Override
	protected void build() {
		final List<Option> rows = new ArrayList<>();
		rows.add(Option.info(mtrScreen::atr$balance).colour(AureliaPalette.TEXT));
		rows.add(Option.info(mtrScreen::atr$countText).colour(AureliaPalette.TEXT_DIM));
		rows.add(Option.heading("gui.aurelia.block.ticket.add"));
		for (int i = 0; i < OFFERS; i++) {
			final int offer = i;
			rows.add(Option.action(() -> mtrScreen.atr$offer(offer), () -> {
				InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketAddBalance(offer));
				client.setScreen(null);
			}).enabled(() -> mtrScreen.atr$count() >= 1 << offer));
		}
		addDrawableChild(new OptionList(body, accent()).set(rows));
	}
}
