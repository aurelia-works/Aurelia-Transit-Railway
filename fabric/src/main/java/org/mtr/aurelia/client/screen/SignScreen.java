package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaButton;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.TileGrid;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongAVLTreeSet;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectImmutableList;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mapping.holder.Direction;
import org.mtr.mapping.holder.MinecraftClient;
import org.mtr.mapping.mapper.GraphicsHolder;
import org.mtr.mapping.mapper.GuiDrawing;
import org.mtr.mod.InitClient;
import org.mtr.mod.packet.PacketUpdateRailwaySignConfig;
import org.mtr.mod.render.RenderRailwaySign;
import org.mtr.mod.resource.SignResource;
import org.mtr.mod.screen.DashboardListItem;
import org.mtr.mod.screen.DashboardListSelectorScreen;
import org.mtr.mod.screen.RailwaySignScreen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A station sign: its panels along the top, every picture it can carry underneath. Press a panel, then a picture. */
public final class SignScreen extends AureliaFrame {

	/** The sign is the subject: its panels are as large as the window allows. */
	private static final int LARGEST_PANEL = 72;
	private static final int SMALLEST_PANEL = 24;
	private static final int PICTURE = 22;

	private final RailwaySignScreen mtrScreen;
	private final BlockPos pos;
	private final String[] signIds;
	private final LongAVLTreeSet selected;
	private int editing;
	private int panel;
	private TileGrid panels;
	private TileGrid pictures;
	private AureliaButton choose;

	public SignScreen(RailwaySignScreen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.block.sign.title"), parent);
		this.mtrScreen = mtrScreen;
		pos = mtrScreen.atr$pos();
		signIds = mtrScreen.atr$signIds();
		selected = mtrScreen.atr$selectedIds();
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_BUILD;
	}

	@Override
	protected Text searchHint() {
		return Text.translatable("gui.aurelia.kit.search");
	}

	@Override
	protected void searched(String text) {
		fillPictures();
	}

	@Override
	protected Text hint() {
		return Text.translatable("gui.aurelia.block.sign.hint");
	}

	@Override
	protected void build() {
		editing = Math.min(editing, signIds.length - 1);
		panel = Math.max(SMALLEST_PANEL, Math.min(LARGEST_PANEL, Math.min(body.h() / 3, (body.w() - 10) / Math.max(1, signIds.length) - 2)));
		panels = addDrawableChild(new TileGrid(body.top(panel + 4), accent(), panel));
		pictures = addDrawableChild(new TileGrid(new Box(body.x(), body.y() + panel + 8, body.w(), body.h() - panel - 30), accent(), PICTURE));
		final int half = (body.w() - 4) / 2;
		final Box buttons = new Box(body.x(), body.bottom() - 18, half, 18);
		addDrawableChild(new AureliaButton(buttons, Text.translatable("gui.aurelia.block.sign.clear"), false, () -> set(null)));
		choose = addDrawableChild(new AureliaButton(new Box(buttons.right() + 4, buttons.y(), half, 18), Text.translatable("gui.aurelia.block.sign.choose"), true, this::choose));
		fillPanels();
		fillPictures();
	}

	private void fillPanels() {
		final List<TileGrid.Tile> tiles = new ArrayList<>();
		// the panels stand side by side as on the block, narrowed when the window cannot hold them
		final int size = Math.min(panel, (panels.getWidth() - 10) / Math.max(1, signIds.length) - 2);
		for (int i = 0; i < signIds.length; i++) {
			final int index = i;
			tiles.add(new TileGrid.Tile(Text.translatable("gui.aurelia.block.sign.panel", i + 1), size, (context, box) -> {
				if (signIds[index] != null) {
					draw(context, signIds[index], box.x(), box.y() + (box.h() - size) / 2F, size,
							RenderRailwaySign.getMaxWidth(signIds, index, false), RenderRailwaySign.getMaxWidth(signIds, index, true));
				}
			}, () -> editing == index, () -> {
				editing = index;
				updateChoose();
			}));
		}
		panels.set(tiles);
		updateChoose();
	}

	/** Plain pictures first, then the wide ones that carry words. */
	private void fillPictures() {
		if (pictures == null) {
			return;
		}
		final String search = searchText().toLowerCase(Locale.ROOT).strip().replace(' ', '_');
		final List<TileGrid.Tile> plain = new ArrayList<>();
		final List<TileGrid.Tile> worded = new ArrayList<>();
		for (final String id : mtrScreen.atr$allSignIds()) {
			final SignResource sign = RenderRailwaySign.getSign(id);
			if (sign == null || !id.toLowerCase(Locale.ROOT).contains(search)) {
				continue;
			}
			final boolean moveRight = sign.hasCustomText && sign.getFlipCustomText();
			(sign.hasCustomText ? worded : plain).add(new TileGrid.Tile(Text.literal(org.apache.commons.lang3.StringUtils.capitalize(id.replace('_', ' '))), sign.hasCustomText ? PICTURE * 3 : PICTURE,
					(context, box) -> draw(context, id, box.x() + 1 + (moveRight ? PICTURE * 2 : 0), box.y() + 1, PICTURE - 2, 2, 2),
					() -> editing >= 0 && id.equals(signIds[editing]), () -> set(id)));
		}
		plain.addAll(worded);
		pictures.set(plain);
	}

	private void draw(DrawContext context, String signId, float x, float y, float size, float maxLeft, float maxRight) {
		GraphicsHolder.createInstanceSafe(context.getMatrices(), context.getVertexConsumers(), graphicsHolder -> RenderRailwaySign.drawSign(graphicsHolder, null, pos, signId, x, y, size, maxLeft, maxRight, selected, Direction.UP, 0, (textureId, x1, y1, side, flip) -> {
			final GuiDrawing drawing = new GuiDrawing(graphicsHolder);
			drawing.beginDrawingTexture(textureId);
			drawing.drawTexture(x1, y1, x1 + side, y1 + side, flip ? 1 : 0, 0, flip ? 0 : 1, 1);
			drawing.finishDrawingTexture();
		}));
	}

	private void set(@Nullable String signId) {
		if (editing < 0) {
			return;
		}
		signIds[editing] = signId;
		updateChoose();
		if (mtrScreen.atr$choices(signId) != null) {
			choose();
		}
	}

	private void updateChoose() {
		choose.active = editing >= 0 && mtrScreen.atr$choices(signIds[editing]) != null;
	}

	/** The platforms, lines, stations or exits such a sign names. */
	private void choose() {
		final ObjectImmutableList<DashboardListItem> choices = editing < 0 ? null : mtrScreen.atr$choices(signIds[editing]);
		if (choices != null) {
			MinecraftClient.getInstance().openScreen(new org.mtr.mapping.holder.Screen(new DashboardListSelectorScreen(choices, selected, false, false, mtrScreen)));
		}
	}

	@Override
	public void close() {
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateRailwaySignConfig(pos, selected, signIds));
		super.close();
	}
}
