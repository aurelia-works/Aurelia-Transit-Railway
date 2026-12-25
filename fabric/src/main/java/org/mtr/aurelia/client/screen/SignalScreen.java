package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.signal.SignalLookahead;
import org.mtr.mapping.holder.ClientWorld;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mod.render.RenderSignalBase;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.DyeColor;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.aurelia.client.ui.TileGrid;
import org.mtr.libraries.it.unimi.dsi.fastutil.ints.IntAVLTreeSet;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mod.InitClient;
import org.mtr.mod.block.BlockSignalBase;
import org.mtr.mod.item.ItemSignalModifier;
import org.mtr.mod.packet.PacketUpdateSignalConfig;
import org.mtr.mod.screen.SignalColorScreen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** A signal: which of the sixteen track colours it watches, and what redstone does. */
public final class SignalScreen extends AureliaFrame {

	private static final int TILE = 24;
	/** Room for the signal itself, left of its controls. */
	private static final int HEAD = 62;

	private final BlockPos pos;
	private final boolean backSide;
	private final IntAVLTreeSet colours;
	private final IntAVLTreeSet detected;
	private TileGrid grid;
	private boolean accept;
	private boolean output;

	public SignalScreen(SignalColorScreen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.block.signal.title"), parent);
		pos = mtrScreen.atr$pos();
		backSide = mtrScreen.atr$backSide();
		colours = mtrScreen.atr$colours();
		detected = mtrScreen.atr$detected();
		final BlockSignalBase.BlockEntityBase block = BlockScreens.data(pos, BlockSignalBase.BlockEntityBase.class);
		if (block != null) {
			accept = block.getAcceptRedstone();
			output = block.getOutputRedstone();
		}
	}

	@Override
	protected int maxWidth() {
		return 350;
	}

	@Override
	protected int maxHeight() {
		return 192;
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_BUILD;
	}

	@Override
	protected Text hint() {
		return grid != null && grid.help() != null ? grid.help() : Text.translatable("gui.aurelia.block.signal.hint");
	}

	@Override
	protected void build() {
		final int tiles4 = 4 * (TILE + 2) + 8;
		final Box controls = body.afterLeft(HEAD);
		final List<TileGrid.Tile> tiles = new ArrayList<>();
		for (int i = 0; i < ItemSignalModifier.COLORS.length; i++) {
			final int colour = ItemSignalModifier.COLORS[i];
			final boolean found = detected.contains(colour);
			final Text name = dyeName(colour);
			tiles.add(new TileGrid.Tile(found ? Text.translatable("gui.aurelia.block.signal.found", name) : name, TILE, (context, box) -> {
				context.fill(box.x() + 3, box.y() + 3, box.right() - 3, box.bottom() - 3, 0xFF000000 | colour);
				// a colour with track beside this signal carries a mark
				if (found) {
					context.fill(box.x() + 8, box.y() + 8, box.right() - 8, box.bottom() - 8, 0xFF000000);
					context.fill(box.x() + 9, box.y() + 9, box.right() - 9, box.bottom() - 9, 0xFFFFFFFF);
				}
			}, () -> colours.contains(colour), () -> {
				if (!colours.remove(colour)) {
					colours.add(colour);
				}
			}));
		}
		grid = addDrawableChild(new TileGrid(controls.left(tiles4).top(tiles4 - 4), accent(), TILE).set(tiles));

		final List<Option> rows = new ArrayList<>();
		rows.add(Option.toggle("gui.aurelia.block.signal.every", colours::isEmpty, () -> {
			if (colours.isEmpty()) {
				colours.add(ItemSignalModifier.COLORS[0]);
			} else {
				colours.clear();
			}
		}).help("gui.aurelia.block.signal.every.help"));
		rows.add(Option.heading("gui.aurelia.block.signal.redstone"));
		rows.add(Option.toggle("gui.aurelia.block.signal.accept", () -> accept, () -> {
			accept = !accept;
			output &= !accept;
		}).help("gui.aurelia.block.signal.accept.help"));
		rows.add(Option.toggle("gui.aurelia.block.signal.output", () -> output, () -> {
			output = !output;
			accept &= !output;
		}).help("gui.aurelia.block.signal.output.help"));
		addDrawableChild(new OptionList(controls.afterLeft(tiles4 + 6), accent()).set(rows));
	}

	/** The lamp that burns in the world now, for the colours chosen here; none beside track the signal cannot find. */
	private int lamp() {
		final ClientWorld world = MinecraftClient.getInstance().getWorldMapped();
		if (world == null || !(world.getBlockState(pos).getBlock().data instanceof BlockSignalBase)) {
			return 0;
		}
		final float angle = BlockSignalBase.getAngle(world.getBlockState(pos)) + (backSide ? 180 : 0) + 90;
		final RenderSignalBase.AspectState state = RenderSignalBase.getAspectState(pos, angle);
		if (state == null || state.detectedColors.isEmpty()) {
			return 0;
		}
		return state.atr$occupied(colours) ? AureliaPalette.DANGER : SignalLookahead.lamp(pos, angle, backSide, 4, colours, 0) == 0 ? AureliaPalette.SUCCESS : AureliaPalette.CAUTION;
	}

	/** The signal itself on its post, as it stands in the world. */
	@Override
	protected void drawBody(DrawContext context, int mouseX, int mouseY, float delta) {
		final int lamp = lamp();
		final int middle = body.x() + HEAD / 2 - 5;
		context.fill(middle - 2, body.y() + 60, middle + 2, body.bottom() - 14, AureliaPalette.OUTLINE);
		context.fill(middle - 9, body.bottom() - 16, middle + 9, body.bottom() - 13, AureliaPalette.CONTROL_BORDER);
		SignalHead.draw(context, middle - 11, body.y() + 2, 20, lamp);
		final Text name = Text.translatable("gui.aurelia.block.signal.lamp." + (lamp == 0 ? "none" : lamp == AureliaPalette.DANGER ? "stop" : lamp == AureliaPalette.CAUTION ? "caution" : "clear"));
		final String label = OptionList.fitted(textRenderer, name.getString(), HEAD - 8);
		context.drawText(textRenderer, label, middle - textRenderer.getWidth(label) / 2, body.bottom() - 9, lamp == 0 ? AureliaPalette.TEXT_DIM : lamp, false);
	}

	/** The signal colours are the dye colours; the name of the dye says which one a tile is. */
	private static Text dyeName(int colour) {
		for (final DyeColor dye : DyeColor.values()) {
			if (dye.getMapColor().color == colour) {
				return Text.translatable("color.minecraft." + dye.getName());
			}
		}
		return Text.literal(String.format("#%06X", colour));
	}

	@Override
	public void close() {
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateSignalConfig(pos, accept, output, colours, backSide));
		super.close();
	}
}
