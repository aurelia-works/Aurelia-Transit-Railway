package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.core.data.Lift;
import org.mtr.core.data.LiftDirection;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mod.Init;
import org.mtr.mod.client.MinecraftClientData;

import java.util.List;
import java.util.function.IntConsumer;

/** The panel inside a lift: where it is now on a lit display, and a round button for every floor, the top one first. */
final class LiftPanel extends PictureWidget {

	static final int ONE_COLUMN = 7;
	private static final int ROW = 24;
	private static final int BUTTON = 20;
	private static final int DISPLAY = 24;
	private static final int STEEL = 0xFF2A313D;
	private static final int STEEL_LIGHT = 0xFF465063;
	private static final int LIT = 0xFFFFB02E;

	private final long liftId;
	private final List<BlockPos> floors;
	private final List<String> descriptions;
	private final IntConsumer press;
	private final int columns;

	LiftPanel(long liftId, List<BlockPos> floors, List<String> descriptions, int width, IntConsumer press) {
		super(1, Text.translatable("gui.aurelia.block.floors.title"));
		this.liftId = liftId;
		this.floors = floors;
		this.descriptions = descriptions;
		this.press = press;
		columns = floors.size() > ONE_COLUMN && width >= 200 ? 2 : 1;
		height = DISPLAY + 10 + (floors.size() + columns - 1) / columns * ROW + 4;
	}

	static int heightFor(int floors) {
		return DISPLAY + 14 + (floors > ONE_COLUMN ? (floors + 1) / 2 : floors) * ROW;
	}

	@Override
	protected void paint(DrawContext context, int mouseX, int mouseY) {
		final Lift lift = MinecraftClientData.getLift(liftId);
		if (lift == null) {
			return;
		}
		context.fillGradient(getX(), getY(), getX() + width, getY() + height, STEEL_LIGHT, STEEL);
		AureliaChrome.frame(context, getX(), getY(), width, height, 0xFF6A7690);
		final int here = lift.getFloorIndex(lift.getCurrentFloor().getPosition());
		final int current = floors.indexOf(Init.positionToBlockPos(lift.getCurrentFloor().getPosition()));
		display(context, current < 0 ? String.valueOf(here + 1) : number(current), current < 0 ? "" : name(current), lift.getDirection());
		for (int i = 0; i < floors.size(); i++) {
			final int floor = floors.size() - 1 - i;
			final int left = getX() + 5 + i % columns * (width - 6) / columns;
			final Box row = new Box(left, getY() + DISPLAY + 10 + i / columns * ROW, (width - 6) / columns - 4, ROW - 2);
			final boolean called = lift.hasInstruction(lift.getFloorIndex(Init.blockPosToPosition(floors.get(floor)))).contains(LiftDirection.NONE);
			final boolean hot = place(row, mouseX, mouseY, called ? Text.translatable("gui.aurelia.block.floors.called") : null, () -> press.accept(floor));
			button(context, row.x() + 2, row.y() + 1, BUTTON, number(floor), called, hot);
			context.drawText(font(), fitted(Text.literal(name(floor)), row.w() - BUTTON - 10), row.x() + BUTTON + 8, row.y() + 7, hot || called ? AureliaPalette.TEXT : 0xFFD5DAE3, false);
		}
	}

	private void display(DrawContext context, String number, String name, LiftDirection direction) {
		final int x = getX() + 5;
		final int y = getY() + 5;
		context.fill(x, y, getX() + width - 5, y + DISPLAY, 0xFF0A0705);
		AureliaChrome.frame(context, x, y, width - 10, DISPLAY, 0xFF11151C);
		if (direction != LiftDirection.NONE) {
			for (int i = 0; i < 5; i++) {
				final int row = direction == LiftDirection.UP ? i : 4 - i;
				context.fill(x + 10 - i, y + 8 + row, x + 11 + i, y + 9 + row, LIT);
			}
		}
		context.getMatrices().push();
		context.getMatrices().translate(x + 20, y + 4, 0);
		context.getMatrices().scale(2, 2, 1);
		context.drawText(font(), number, 0, 0, LIT, false);
		context.getMatrices().pop();
		final int left = x + 28 + font().getWidth(number) * 2;
		context.drawText(font(), fitted(Text.literal(name), getX() + width - 10 - left), left, y + 9, AureliaChrome.fade(LIT, 0.8F), false);
	}

	/** MTR writes "number name". */
	private String number(int floor) {
		return descriptions.get(floor).split(" ", 2)[0];
	}

	private String name(int floor) {
		final String[] parts = descriptions.get(floor).split(" ", 2);
		return parts.length > 1 ? MtrBridge.displayName(parts[1]) : "";
	}

	/** A round lift button with its number, its ring lit when the lift is called there. */
	static void button(DrawContext context, int x, int y, int size, String number, boolean lit, boolean hot) {
		final int radius = size / 2;
		if (lit) {
			AureliaChrome.rounded(context, x - 1, y - 1, size + 2, size + 2, radius + 1, AureliaChrome.fade(LIT, 0.35F));
		}
		AureliaChrome.rounded(context, x, y, size, size, radius, lit ? LIT : hot ? 0xFFE8ECF3 : 0xFF8C97AB);
		AureliaChrome.rounded(context, x + 2, y + 2, size - 4, size - 4, radius - 2, hot ? 0xFF323B4B : 0xFF161B25);
		final String shown = fitted(Text.literal(number), size - 5);
		context.drawText(font(), shown, x + (size - font().getWidth(shown) + 1) / 2, y + (size - 7) / 2, lit ? LIT : 0xFFFFFFFF, false);
	}
}
