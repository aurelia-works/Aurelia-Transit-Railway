package com.aureliatransit.architecture.client.live;

import com.aureliatransit.architecture.live.BoardAlignment;
import com.aureliatransit.architecture.live.DisplayConfig;
import com.aureliatransit.architecture.live.DisplayKind;
import com.aureliatransit.architecture.live.DisplayStyle;
import com.aureliatransit.architecture.live.LiveSystems;
import com.aureliatransit.architecture.live.PidsBlockEntity;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import org.mtr.aurelia.client.ui.Box;
import org.mtr.aurelia.client.ui.Option;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Configuration screen of a live display: style, rows, clock, calling-at, page time, the service message and the station.
 */
final class PidsScreen extends LiveConfigScreen {

	private static final int[] PAGE_SECONDS = {3, 4, 5, 6, 8, 10, 15, 20};

	private final PidsBlockEntity display;
	private final DisplayKind kind;
	private DisplayStyle style;
	private int rows;
	private boolean clock;
	private boolean callingAt;
	private boolean callingTimes;
	private boolean arrivals;
	private boolean summary;
	private int pageSeconds;
	private BoardAlignment alignment;
	private String message;
	private TextFieldWidget messageField;
	private BoardPicture picture;
	private Box board = new Box(0, 0, 0, 0);

	PidsScreen(BlockPos pos, PidsBlockEntity display) {
		super(tr("live_display_title"), null, pos, display.config().association());
		this.display = display;
		this.kind = display.kind();
		final DisplayConfig config = display.config();
		this.style = config.style();
		this.rows = config.rows();
		this.clock = config.clock();
		this.callingAt = config.callingAt();
		this.callingTimes = config.callingTimes();
		this.arrivals = config.arrivals();
		this.summary = config.summary();
		this.pageSeconds = config.pageSeconds();
		this.alignment = config.alignment();
		this.message = config.message();
	}

	@Override
	protected List<Option> settings() {
		if (messageField == null) {
			// local service message (1.2): shown in a strip on this display, overriding station and network messages
			messageField = new TextFieldWidget(textRenderer, 0, 0, 100, 18, tr("live_message"));
			messageField.setMaxLength(DisplayConfig.MAX_MESSAGE);
			messageField.setText(message);
			messageField.setChangedListener(text -> message = text);
		}
		final List<Option> options = new ArrayList<>();
		for (final DisplayStyle each : DisplayStyle.values()) {
			options.add(Option.action(() -> Text.translatable(key(each.translationKey())), () -> style = each).chosen(() -> style == each).tile());
		}
		options.add(Option.widget(() -> tr("live_message"), messageField).wide());
		if (kind.hasRowChoice()) {
			options.add(Option.slider(kind.minRows(), kind.maxRows(), 1, () -> rows, value -> rows = (int) value, value -> tr("live_rows", (int) value)));
		}
		options.add(Option.toggle(key("live_clock"), () -> clock, () -> clock = !clock));
		if (kind != DisplayKind.CONCOURSE) {
			options.add(Option.toggle(key("live_calling_at"), () -> callingAt, () -> callingAt = !callingAt));
			// calling-point times (A14): off by default, it widens the arrivals request by the calling points' platforms
			options.add(Option.toggle(key("live_calling_times"), () -> callingTimes, () -> callingTimes = !callingTimes).help(key("live_calling_times.tip")));
		} else {
			// concourse board (1.4): departures or arrivals, and the station summary line
			options.add(Option.segments(key("live_trains"), List.of(tr("live_mode_departures"), tr("live_mode_arrivals")),
					() -> arrivals ? 1 : 0, index -> arrivals = index == 1));
			options.add(Option.toggle(key("live_summary"), () -> summary, () -> summary = !summary));
		}
		options.add(Option.choice(() -> tr("live_page_seconds", pageSeconds), () -> {
			int index = 0;
			for (int i = 0; i < PAGE_SECONDS.length; i++) {
				if (PAGE_SECONDS[i] == pageSeconds) {
					index = i;
				}
			}
			pageSeconds = PAGE_SECONDS[(index + 1) % PAGE_SECONDS.length];
		}));
		options.add(Option.segments(key("live_alignment_row"), List.of(BoardAlignment.values()).stream()
				.map(value -> tr("live_alignment." + value.name().toLowerCase(Locale.ROOT))).toList(),
				() -> alignment.ordinal(), index -> alignment = BoardAlignment.values()[index]));
		return options;
	}

	/** The board itself over its settings, no more than half of the room. */
	@Override
	protected int detailTop(Box detail) {
		if (picture == null) {
			picture = new BoardPicture(display, textRenderer);
		}
		return Math.min(detail.h() / 2, picture.height(detail.w())) + 6;
	}

	@Override
	protected void buildDetail(Box top) {
		board = top.top(top.h() - 2);
	}

	@Override
	protected void drawBody(DrawContext context, int mouseX, int mouseY, float delta) {
		picture.draw(context, textRenderer, board, config());
	}

	private DisplayConfig config() {
		return new DisplayConfig(association(), style, rows, clock, callingAt, pageSeconds, alignment, message, callingTimes, arrivals, summary);
	}

	@Override
	protected boolean stillValid() {
		return !display.isRemoved();
	}

	@Override
	protected void save() {
		final DisplayConfig config = config();
		if (!config.equals(display.config())) {
			ClientPlayNetworking.send(LiveSystems.UPDATE_DISPLAY, LiveSystems.writeDisplayUpdate(pos, config));
		}
	}
}
