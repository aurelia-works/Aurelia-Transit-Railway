package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Station;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongAVLTreeSet;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectImmutableList;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mod.InitClient;
import org.mtr.mod.block.BlockPIDSBase;
import org.mtr.mod.packet.PacketUpdatePIDSConfig;
import org.mtr.mod.screen.DashboardListItem;
import org.mtr.mod.screen.DashboardListSelectorScreen;
import org.mtr.mod.screen.PIDSConfigScreen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** An arrival board: which platforms it shows, and a message of your own for any of its rows. Saves when it closes. */
public final class ArrivalBoardScreen extends AureliaFrame {

	private final PIDSConfigScreen mtrScreen;
	private final BlockPos pos;
	/** The block's own set, which the chooser changes in place as it does for MTR's screen. */
	private final LongAVLTreeSet platforms;
	private final TextFieldWidget page;
	private final TextFieldWidget[] messages;
	private final boolean[] hidden;
	private boolean nearest;

	public ArrivalBoardScreen(PIDSConfigScreen mtrScreen, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.block.board.title"), parent);
		this.mtrScreen = mtrScreen;
		pos = mtrScreen.atr$pos();
		final BlockPIDSBase.BlockEntityBase data = BlockScreens.data(pos, BlockPIDSBase.BlockEntityBase.class);
		platforms = data == null ? new LongAVLTreeSet() : data.getPlatformIds();
		nearest = platforms.isEmpty();
		page = EditorRows.field(String.valueOf(data == null ? 1 : data.getDisplayPage() + 1), 3, text -> text.matches("\\d*"), text -> {
		});
		messages = new TextFieldWidget[mtrScreen.atr$rows()];
		hidden = new boolean[messages.length];
		for (int i = 0; i < messages.length; i++) {
			messages[i] = EditorRows.field(data == null ? "" : data.getMessage(i), 2048, text -> {
			});
			hidden[i] = data != null && data.getHideArrival(i);
		}
	}

	@Override
	protected int maxWidth() {
		return 360;
	}

	@Override
	protected int maxHeight() {
		return 300;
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
		return Text.translatable("gui.aurelia.block.board.hint");
	}

	@Override
	protected void build() {
		final List<Option> rows = new ArrayList<>();
		rows.add(Option.heading("gui.aurelia.block.board.platforms"));
		rows.add(Option.toggle("gui.aurelia.block.board.nearest", () -> nearest, () -> nearest = !nearest).help("gui.aurelia.block.board.nearest.help"));
		rows.add(Option.action(() -> nearest || platforms.isEmpty() ? Text.translatable("gui.aurelia.block.board.choose_any") : Text.translatable("gui.aurelia.block.board.choose", platforms.size()), this::choosePlatforms));
		rows.add(EditorRows.row("gui.aurelia.block.board.page", page).help("gui.aurelia.block.board.page.help"));
		rows.add(Option.heading("gui.aurelia.block.board.messages"));
		for (int i = 0; i < messages.length; i++) {
			final int row = i;
			rows.add(Option.widget(() -> Text.translatable("gui.aurelia.block.board.row", row + 1), messages[i]).help("gui.aurelia.block.board.message.help").wide());
			rows.add(Option.toggle("gui.aurelia.block.board.hide", () -> hidden[row], () -> hidden[row] = !hidden[row]).help("gui.aurelia.block.board.hide.help"));
		}
		addDrawableChild(new OptionList(body, accent()).set(rows));
	}

	/** The platforms of the station here, or the close ones when it stands in no station. */
	private void choosePlatforms() {
		final Station station = InitClient.findStation(pos);
		final ObjectArrayList<Platform> found = new ObjectArrayList<>();
		if (station == null) {
			InitClient.findClosePlatform(pos.down(4), 5, found::add);
		} else {
			found.addAll(station.savedRails);
		}
		final ObjectImmutableList<DashboardListItem> all = PIDSConfigScreen.getPlatformsForList(found);
		if (nearest) {
			platforms.clear();
		}
		org.mtr.mapping.holder.MinecraftClient.getInstance().openScreen(new org.mtr.mapping.holder.Screen(
				new DashboardListSelectorScreen(() -> nearest = platforms.isEmpty(), all, platforms, false, false, mtrScreen)));
	}

	@Override
	public void close() {
		final String[] text = new String[messages.length];
		for (int i = 0; i < messages.length; i++) {
			text[i] = messages[i].getText();
		}
		if (nearest) {
			platforms.clear();
		}
		int shown = 0;
		try {
			shown = Math.max(0, Integer.parseInt(page.getText()) - 1);
		} catch (NumberFormatException ignored) {
		}
		InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdatePIDSConfig(pos, text, hidden, platforms, shown));
		super.close();
	}
}
