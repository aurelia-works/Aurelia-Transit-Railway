package com.aureliatransit.architecture.client.live;

import com.aureliatransit.architecture.live.LiveSystems;
import com.aureliatransit.architecture.live.SpeakerBlockEntity;
import com.aureliatransit.architecture.live.SpeakerConfig;
import com.aureliatransit.architecture.live.announce.AnnouncementCategory;
import com.aureliatransit.architecture.live.announce.AnnouncementStyle;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import org.mtr.aurelia.client.ui.Option;

import java.util.ArrayList;
import java.util.List;

/**
 * Configuration screen of a speaker: hearing radius, volume, wording style, announcement categories and the station.
 */
final class SpeakerScreen extends LiveConfigScreen {

	private static final int[] RADII = {4, 8, 12, 16, 24, 32};

	private final SpeakerBlockEntity speaker;
	private int radius;
	private int volume;
	private int categories;
	private AnnouncementStyle style;

	SpeakerScreen(BlockPos pos, SpeakerBlockEntity speaker) {
		super(tr("live_speaker_title"), null, pos, speaker.config().association());
		this.speaker = speaker;
		this.radius = speaker.config().radius();
		this.volume = speaker.config().volume();
		this.categories = speaker.config().categories();
		this.style = speaker.config().style();
	}

	@Override
	protected List<Option> settings() {
		final List<Option> options = new ArrayList<>();
		options.add(Option.slider(20, 100, 20, () -> volume, value -> volume = (int) value, value -> tr("live_volume", (int) value)));
		options.add(Option.choice(() -> tr("live_radius", radius), () -> radius = next(RADII, radius)));
		options.add(Option.choice(() -> tr("live_announce_style", Text.translatable(key(style.translationKey()))), () -> style = style.next()));
		options.add(Option.heading(key("live_announces")));
		for (final AnnouncementCategory category : AnnouncementCategory.values()) {
			options.add(Option.toggle(Text.translatable(key(category.translationKey())), () -> category.enabledIn(categories), () -> categories ^= category.bit()));
		}
		return options;
	}

	private static int next(int[] values, int current) {
		for (int i = 0; i < values.length; i++) {
			if (values[i] > current) {
				return values[i];
			}
		}
		return values[0];
	}

	@Override
	protected boolean stillValid() {
		return !speaker.isRemoved();
	}

	@Override
	protected void save() {
		final SpeakerConfig config = new SpeakerConfig(association(), radius, volume, categories, style);
		if (!config.equals(speaker.config())) {
			ClientPlayNetworking.send(LiveSystems.UPDATE_SPEAKER, LiveSystems.writeSpeakerUpdate(pos, config));
		}
	}
}
