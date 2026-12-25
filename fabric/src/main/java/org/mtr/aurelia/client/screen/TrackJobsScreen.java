package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaButton;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.PickList;
import org.mtr.mod.InitClient;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.packet.PacketDeleteRailAction;
import org.mtr.mod.screen.DashboardListItem;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** The bridge, tunnel and clearing jobs the server is still working on, with a way to stop one. */
public final class TrackJobsScreen extends AureliaFrame {

	private PickList<Long> list;
	private AureliaButton stop;
	private String shown = "";

	public TrackJobsScreen(@Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.block.jobs.title"), parent);
	}

	@Override
	protected int maxWidth() {
		return 320;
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
		return Text.translatable("gui.aurelia.block.jobs.hint");
	}

	@Override
	protected void build() {
		list = addDrawableChild(new PickList<Long>(body.top(body.h() - 22), accent(), value -> stop.active = true)
				.whenEmpty(Text.translatable("gui.aurelia.block.jobs.none")));
		stop = addDrawableChild(new AureliaButton(new org.mtr.aurelia.client.ui.Box(body.x(), body.bottom() - 18, body.w(), 18), Text.translatable("gui.aurelia.block.jobs.stop"), false, () -> {
			if (list.picked() != null) {
				InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketDeleteRailAction(list.picked()));
			}
		}));
		shown = "-";
		fill();
	}

	@Override
	public void tick() {
		fill();
	}

	private void fill() {
		final List<DashboardListItem> jobs = MinecraftClientData.getInstance().railActions;
		final String now = jobs.stream().map(job -> job.id + job.getName(false)).collect(Collectors.joining());
		if (!now.equals(shown)) {
			shown = now;
			final List<PickList.Row<Long>> rows = new ArrayList<>();
			jobs.forEach(job -> rows.add(new PickList.Row<>(job.id, Text.literal(job.getName(false)), null, 0xFF000000 | job.getColor(false), PickList.State.NONE)));
			list.set(rows, list.picked());
			stop.active = jobs.stream().anyMatch(job -> list.picked() != null && job.id == list.picked());
		}
	}
}
