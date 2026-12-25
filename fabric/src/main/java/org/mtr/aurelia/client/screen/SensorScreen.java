package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.MtrBridge;
import org.mtr.aurelia.client.ui.AureliaFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.OptionList;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongAVLTreeSet;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectImmutableList;
import org.mtr.mapping.holder.BlockPos;
import org.mtr.mod.InitClient;
import org.mtr.mod.block.BlockTrainAnnouncer;
import org.mtr.mod.block.BlockTrainScheduleSensor;
import org.mtr.mod.block.BlockTrainSensorBase;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.packet.PacketUpdateTrainAnnouncerConfig;
import org.mtr.mod.packet.PacketUpdateTrainScheduleSensorConfig;
import org.mtr.mod.packet.PacketUpdateTrainSensorConfig;
import org.mtr.mod.screen.DashboardListItem;
import org.mtr.mod.screen.DashboardListSelectorScreen;
import org.mtr.mod.screen.TrainAnnouncerScreen;
import org.mtr.mod.screen.TrainSensorScreenBase;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The three blocks that act when a train passes: the plain sensor, the schedule sensor and the announcer. What it does
 * comes first, then which trains set it off. Saves when it closes, like MTR's screens.
 */
public final class SensorScreen extends AureliaFrame {

	private final BlockPos pos;
	private final TrainSensorScreenBase mtrScreen;
	private final boolean schedule;
	private final boolean announcer;
	/** The block's own set, which the chooser changes in place as it does for MTR's screen. */
	private final LongAVLTreeSet routes;
	private boolean stoppedOnly;
	private boolean movingOnly;
	private boolean realtimeOnly;
	@Nullable
	private TextFieldWidget message;
	@Nullable
	private TextFieldWidget sound;
	@Nullable
	private TextFieldWidget seconds;
	@Nullable
	private TextFieldWidget delay;

	public SensorScreen(TrainSensorScreenBase mtrScreen, BlockPos pos, @Nullable Screen parent) {
		super(Text.translatable("gui.aurelia.block.sensor.title"), parent);
		this.mtrScreen = mtrScreen;
		this.pos = pos;
		announcer = mtrScreen.getClass() == TrainAnnouncerScreen.class;
		schedule = !announcer && BlockScreens.data(pos, BlockTrainScheduleSensor.BlockEntity.class) != null;
		final BlockTrainSensorBase.BlockEntityBase data = BlockScreens.data(pos, BlockTrainSensorBase.BlockEntityBase.class);
		routes = data == null ? new LongAVLTreeSet() : data.getRouteIds();
		if (data != null) {
			stoppedOnly = data.getStoppedOnly();
			movingOnly = data.getMovingOnly();
		}
		if (announcer) {
			final BlockTrainAnnouncer.BlockEntity block = BlockScreens.data(pos, BlockTrainAnnouncer.BlockEntity.class);
			message = EditorRows.field(block == null ? "" : block.getMessage(), 256, text -> {
			});
			sound = EditorRows.field(block == null ? "" : block.getSoundId(), 256, text -> {
			});
			delay = EditorRows.field(String.valueOf(block == null ? 0 : block.getDelay()), 3, text -> text.matches("\\d*"), text -> {
			});
		}
		if (schedule) {
			final BlockTrainScheduleSensor.BlockEntity block = BlockScreens.data(pos, BlockTrainScheduleSensor.BlockEntity.class);
			seconds = EditorRows.field(String.valueOf(block.getSeconds()), 5, text -> text.matches("-?\\d*"), text -> {
			});
			realtimeOnly = block.getRealtimeOnly();
		}
	}

	@Override
	protected int maxWidth() {
		return 340;
	}

	@Override
	protected int maxHeight() {
		return announcer ? 270 : 220;
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_BUILD;
	}

	@Override
	protected Text board() {
		return Text.translatable(announcer ? "gui.aurelia.block.sensor.announcer" : schedule ? "gui.aurelia.block.sensor.schedule" : "gui.aurelia.block.sensor.plain");
	}

	@Override
	protected boolean helpBeside() {
		return true;
	}

	@Override
	protected Text hint() {
		return Text.translatable(announcer ? "gui.aurelia.block.sensor.hint_announcer" : schedule ? "gui.aurelia.block.sensor.hint_schedule" : "gui.aurelia.block.sensor.hint_plain");
	}

	@Override
	protected void build() {
		final List<Option> rows = new ArrayList<>();
		if (announcer) {
			rows.add(EditorRows.row("gui.aurelia.block.sensor.message", message).help("gui.aurelia.block.sensor.message.help").wide());
			rows.add(EditorRows.row("gui.aurelia.block.sensor.sound", sound).help("gui.aurelia.block.sensor.sound.help").wide());
			rows.add(Option.action("gui.aurelia.block.sensor.browse", () -> client.setScreen(new SoundScreen(this, pos, sound))));
			rows.add(EditorRows.row("gui.aurelia.block.sensor.delay", delay).help("gui.aurelia.block.sensor.delay.help"));
		}
		if (schedule) {
			rows.add(EditorRows.row("gui.aurelia.block.sensor.seconds", seconds).help("gui.aurelia.block.sensor.seconds.help"));
			rows.add(Option.toggle("gui.aurelia.block.sensor.realtime", () -> realtimeOnly, () -> realtimeOnly = !realtimeOnly).help("gui.aurelia.block.sensor.realtime.help"));
		} else {
			rows.add(Option.heading("gui.aurelia.block.sensor.when"));
			rows.add(Option.segments("gui.aurelia.block.sensor.trains",
					List.of(Text.translatable("gui.aurelia.block.sensor.any"), Text.translatable("gui.aurelia.block.sensor.stopped"), Text.translatable("gui.aurelia.block.sensor.moving")),
					() -> stoppedOnly ? 1 : movingOnly ? 2 : 0, pick -> {
				stoppedOnly = pick == 1;
				movingOnly = pick == 2;
			}).help("gui.aurelia.block.sensor.trains.help"));
		}
		rows.add(Option.heading("gui.aurelia.block.sensor.lines"));
		if (routes.isEmpty()) {
			rows.add(Option.info(() -> Text.translatable("gui.aurelia.block.sensor.all_lines")).colour(AureliaPalette.TEXT_DIM));
		}
		MinecraftClientData.getInstance().simplifiedRoutes.stream().filter(route -> routes.contains(route.getId())).sorted().forEach(route -> rows.add(Option.info(() -> Text.empty()
				.append(Text.literal("■ ").styled(style -> style.withColor(route.getColor() & 0xFFFFFF)))
				.append(MtrBridge.displayName(route.getName()))).colour(AureliaPalette.TEXT)));
		rows.add(Option.action("gui.aurelia.block.sensor.choose_lines", this::chooseLines));
		addDrawableChild(new OptionList(body, accent()).set(rows));
	}

	private void chooseLines() {
		final ObjectArrayList<DashboardListItem> all = MinecraftClientData.getInstance().simplifiedRoutes.stream()
				.map(route -> new DashboardListItem(route.getId(), route.getName(), route.getColor())).sorted()
				.collect(Collectors.toCollection(ObjectArrayList::new));
		org.mtr.mapping.holder.MinecraftClient.getInstance().openScreen(new org.mtr.mapping.holder.Screen(new DashboardListSelectorScreen(new ObjectImmutableList<>(all), routes, false, false, mtrScreen)));
	}

	@Override
	public void close() {
		if (announcer) {
			InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateTrainAnnouncerConfig(pos, routes, stoppedOnly, movingOnly, message.getText(), sound.getText(), number(delay, 0)));
		} else if (schedule) {
			InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateTrainScheduleSensorConfig(pos, routes, stoppedOnly, movingOnly, number(seconds, 10), realtimeOnly));
		} else {
			InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketUpdateTrainSensorConfig(pos, routes, stoppedOnly, movingOnly));
		}
		super.close();
	}

	private static int number(TextFieldWidget field, int otherwise) {
		try {
			return Integer.parseInt(field.getText());
		} catch (NumberFormatException e) {
			return otherwise;
		}
	}
}
