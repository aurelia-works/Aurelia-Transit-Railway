package com.aureliatransit.architecture.client.live;

import com.aureliatransit.architecture.AureliaTransitArchitecture;
import com.aureliatransit.architecture.transit.PlatformReference;
import com.aureliatransit.architecture.transit.StationAssociation;
import com.aureliatransit.architecture.transit.StationAssociationMode;
import com.aureliatransit.architecture.transit.StationData;
import com.aureliatransit.architecture.transit.StationReference;
import com.aureliatransit.architecture.transit.StationSnapshot;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import org.mtr.aurelia.client.ui.AureliaListFrame;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.Option;
import org.mtr.aurelia.client.ui.PickList;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Base of the display and speaker configuration screens: which MTR station it is about on the left (Automatic, or one from
 * the searchable list), and on the right the subclass's settings and, for a chosen station, its platforms. Saved when the
 * screen closes.
 */
abstract class LiveConfigScreen extends AureliaListFrame<Long> {

	/** The "Automatic" row, and "manual, with no station chosen yet". */
	private static final long AUTO = 0;
	private static final long NONE = -1;

	protected final BlockPos pos;
	private StationAssociationMode mode;
	private long stationId;
	private final List<Long> platformIds = new ArrayList<>();
	private boolean sent;

	LiveConfigScreen(Text title, @Nullable Screen parent, BlockPos pos, StationAssociation initial) {
		super(title, parent);
		this.pos = pos;
		this.mode = initial.mode();
		this.stationId = initial.stationId();
		this.platformIds.addAll(initial.platformIds());
		picked = mode == StationAssociationMode.AUTO ? AUTO : stationId == 0 ? NONE : stationId;
	}

	protected StationAssociation association() {
		return new StationAssociation(mode, mode == StationAssociationMode.MANUAL ? stationId : 0, mode == StationAssociationMode.MANUAL ? platformIds : List.of());
	}

	protected static Text tr(String key, Object... args) {
		return Text.translatable(key(key), args);
	}

	protected static String key(String key) {
		return "screen." + AureliaTransitArchitecture.MOD_ID + "." + key;
	}

	/** What this block can be set to, apart from its station. */
	protected List<Option> settings() {
		return List.of();
	}

	@Override
	protected int accent() {
		return AureliaPalette.LINE_WORLD;
	}

	@Override
	protected Text searchHint() {
		return tr("live_filter");
	}

	@Override
	protected List<PickList.Row<Long>> rows() {
		final List<PickList.Row<Long>> rows = new ArrayList<>();
		final StationSnapshot snapshot = StationData.provider().resolve(pos, StationAssociation.AUTO, false);
		rows.add(PickList.Row.of(AUTO, tr("live_mode_auto"),
				snapshot.station() == null ? tr("live_auto_none") : tr("live_auto_found", snapshot.station().displayName())));
		final List<StationReference> stations = StationData.provider().listStations(512);
		final var names = stations.stream().collect(Collectors.groupingBy(StationReference::displayName, Collectors.counting()));
		for (final StationReference station : stations) {
			// two stations of one name are told apart by their platforms
			final Text detail = names.get(station.displayName()) < 2 ? null : tr("live_platform_names",
					StationData.provider().listPlatforms(station.id()).stream().map(PlatformReference::name).collect(Collectors.joining(", ")));
			rows.add(new PickList.Row<>(station.id(), Text.literal(station.displayName()), detail, station.color(), PickList.State.NONE));
		}
		return rows;
	}

	@Override
	protected Text emptyText() {
		return Text.empty();
	}

	@Override
	protected Text pickText() {
		return Text.empty();
	}

	@Override
	protected void pickedAnother(@Nullable Long before) {
		mode = picked == AUTO ? StationAssociationMode.AUTO : StationAssociationMode.MANUAL;
		if (picked != AUTO && picked != stationId) {
			stationId = picked;
			platformIds.clear();
		}
	}

	@Override
	protected List<Option> options(Long station) {
		final List<Option> options = new ArrayList<>(settings());
		if (station == AUTO) {
			options.add(Option.info(() -> tr("live_auto_hint")).colour(AureliaPalette.TEXT_DIM));
		} else if (station > AUTO) {
			options.add(Option.heading(key("live_platforms")));
			options.add(Option.info(() -> tr("live_platforms_hint")).colour(AureliaPalette.TEXT_DIM));
			for (final PlatformReference platform : StationData.provider().listPlatforms(station)) {
				options.add(Option.toggle(tr("live_platform", platform.name()), () -> platformIds.contains(platform.id()), () -> {
					if (!platformIds.remove(platform.id()) && platformIds.size() < StationAssociation.MAX_PLATFORMS) {
						platformIds.add(platform.id());
					}
				}));
			}
		}
		return options;
	}

	/**
	 * Sends the edited configuration to the server. Called once when the screen closes.
	 */
	protected abstract void save();

	protected abstract boolean stillValid();

	@Override
	public void tick() {
		if (!stillValid()) {
			sent = true;
			close();
		}
	}

	@Override
	public void removed() {
		if (!sent) {
			sent = true;
			save();
		}
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
