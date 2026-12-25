package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mod.InitClient;
import org.mtr.mod.block.BlockLiftTrackFloor;
import org.mtr.mod.packet.PacketUpdateLiftTrackFloorConfig;
import org.mtr.mod.screen.LiftTrackFloorScreen;

import javax.annotation.Nullable;
import java.util.List;

/** One floor of a lift shaft: its number on the buttons and its name. */
public final class FloorScreen extends AureliaFrame {

	private static final int BUTTON = 34;

	private final BlockPos pos;
	private final TextFieldWidget number;
	private final TextFieldWidget name;
	private final boolean ding;

	public FloorScreen(LiftTrackFloorScreen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.block.floor.title"), parent);
		pos = mtrScreen.atr$pos();
		final BlockLiftTrackFloor.BlockEntity block = BlockScreens.data(pos, BlockLiftTrackFloor.BlockEntity.class);
		number = EditorRows.field(block == null ? "1" : block.getFloorNumber(), 8, text -> {
		});
		name = EditorRows.field(block == null ? "" : block.getFloorDescription(), 256, text -> {
		});
		ding = block != null && block.getShouldDing();
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_BUILD;
	}

	@Override
	protected int maxWidth() {
		return 270;
	}

	@Override
	protected int maxHeight() {
		return 150;
	}

	@Override
	protected Text hint() {
		return Text.translatable("gui.aurelia.block.floor.hint");
	}

	@Override
	protected void build() {
		addDrawableChild(new OptionList(body.afterLeft(BUTTON + 10), accent()).set(List.of(
				EditorRows.row("gui.aurelia.block.floor.number", number).help("gui.aurelia.block.floor.number.help"),
				EditorRows.row("gui.aurelia.block.floor.name", name).help("gui.aurelia.block.floor.name.help").wide())));
	}

	/** The button this floor gets in the lift. */
	@Override
	protected void drawBody(DrawContext context, int mouseX, int mouseY, float delta) {
		LiftPanel.button(context, body.x() + 2, body.y() + 8, BUTTON, number.getText().isBlank() ? "?" : number.getText(), true, false);
	}

	@Override
	public void close() {
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateLiftTrackFloorConfig(pos, number.getText(), name.getText(), ding));
		super.close();
	}
}
