package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.mod.packet.PacketAddBalance;
import org.mtr.mod.screen.TicketMachineScreen;

import java.util.function.IntConsumer;

/** The front of a ticket machine: its screen with what is on the ticket, and a key for every amount with its price. */
final class TicketMachineFace extends PictureWidget {

	private static final int OFFERS = 10;
	private static final int SCREEN = 34;
	private static final int GLOW = 0xFF9FE8C4;

	private final TicketMachineScreen machine;
	private final IntConsumer buy;

	TicketMachineFace(TicketMachineScreen machine, IntConsumer buy) {
		super(100, Text.translatable("gui.aurelia.block.ticket.title"));
		this.machine = machine;
		this.buy = buy;
	}

	@Override
	protected void paint(DrawContext context, int mouseX, int mouseY) {
		final int x = getX();
		final int y = getY();
		final ItemStack coin = new ItemStack(machine.atr$currency());
		final int purse = machine.atr$count();
		context.fillGradient(x, y, x + width, y + height, 0xFF31506B, 0xFF1D3145);
		AureliaChrome.frame(context, x, y, width, height, 0xFF5B84A8);

		context.fill(x + 6, y + 6, x + width - 6, y + 6 + SCREEN, 0xFF07140F);
		AureliaChrome.frame(context, x + 5, y + 5, width - 10, SCREEN + 2, 0xFF0B1621);
		context.drawText(font(), fitted(machine.atr$balance(), width - 24), x + 12, y + 11, GLOW, false);
		context.drawText(font(), fitted(machine.atr$countText(), width - 24), x + 12, y + 25, AureliaChrome.fade(GLOW, 0.65F), false);

		final int top = y + SCREEN + 12;
		final int rows = OFFERS / 2;
		final int pitch = Math.max(14, (y + height - top - 4) / rows);
		for (int i = 0; i < OFFERS; i++) {
			final int offer = i;
			final int price = 1 << i;
			final boolean can = purse >= price;
			final int left = x + 6 + (i / rows) * (width - 8) / 2;
			final Box key = new Box(left, top + i % rows * pitch, (width - 8) / 2 - 4, Math.min(22, pitch - 2));
			final boolean hot = place(key, mouseX, mouseY, can ? machine.atr$offer(offer) : Text.translatable("gui.aurelia.block.ticket.short", price - purse), can ? () -> buy.accept(offer) : null);
			AureliaChrome.button(context, key.x(), key.y(), key.w(), key.h(), hot, can, false);
			final int textY = key.y() + (key.h() - 8) / 2;
			context.drawText(font(), "+$" + PacketAddBalance.getAddAmount(i), key.x() + 7, textY, AureliaChrome.labelColor(can), false);
			final String cost = String.valueOf(price);
			final int right = key.right() - 18;
			context.drawText(font(), cost, right - font().getWidth(cost) - 2, textY, can ? AureliaPalette.TEXT_DIM : AureliaPalette.TEXT_DISABLED, false);
			// the coin is an item picture, smaller than its usual 16 pixels where the keys are low
			final float scale = Math.min(1, (key.h() - 2) / 16F);
			context.getMatrices().push();
			context.getMatrices().translate(right, key.y() + (key.h() - 16 * scale) / 2, 0);
			context.getMatrices().scale(scale, scale, 1);
			context.drawItem(coin, 0, 0);
			context.getMatrices().pop();
		}
	}
}
