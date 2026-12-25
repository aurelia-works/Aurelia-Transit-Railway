package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.mod.InitClient;
import org.mtr.mod.packet.PacketAddBalance;
import org.mtr.mod.screen.TicketMachineScreen;

import javax.annotation.Nullable;

/** The ticket machine: what is on the ticket, and the ten amounts to add. */
public final class TicketScreen extends AureliaFrame {

	private final TicketMachineScreen mtrScreen;
	private TicketMachineFace machine;

	public TicketScreen(TicketMachineScreen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.block.ticket.title"), parent);
		this.mtrScreen = mtrScreen;
	}

	@Override
	protected int maxWidth() {
		return 300;
	}

	@Override
	protected int maxHeight() {
		return 240;
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_BUILD;
	}

	@Override
	protected Text hint() {
		return machine != null && machine.help() != null ? machine.help() : Text.translatable("gui.aurelia.block.ticket.hint");
	}

	@Override
	protected void build() {
		machine = new TicketMachineFace(mtrScreen, offer -> {
			InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketAddBalance(offer));
			client.setScreen(null);
		});
		addDrawableChild(machine.at(body));
	}
}
