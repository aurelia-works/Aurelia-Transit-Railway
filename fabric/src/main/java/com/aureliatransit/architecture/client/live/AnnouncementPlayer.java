package com.aureliatransit.architecture.client.live;

import com.aureliatransit.architecture.live.LiveDebug;
import com.aureliatransit.architecture.live.announce.AnnouncementText;
import com.aureliatransit.architecture.live.announce.VoicePack;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.random.Random;

import java.util.ArrayList;
import java.util.List;

/**
 * Plays one announcement at a time as a timed sequence of sound events (chime first). The sentence is spoken as fully as
 * the active voice packs allow: fragments with a sound play in order. When a fragment has no sound (a pack never holds the
 * player's own station names), the chime plays and then the computer's own voice ({@link SystemVoice}) says the whole
 * sentence; without one, the missing fragments are skipped and the full text goes to the action bar so the missing word
 * stays readable. All sounds use {@link SoundCategory#VOICE}, so the player's Voice volume slider controls them.
 * <p>
 * An on-train announcement can carry its line's style ({@link #start(MinecraftClient, AnnouncementText.Announcement,
 * VoicePack.Stack, String, double, double, double, float, long, String)}): it is then said from that style's recorded
 * phrases, and only the words no pack holds (station and line names) come from a voice, in between.
 */
final class AnnouncementPlayer {

	private static final int GAP_MILLIS = 60;
	private static final boolean ALWAYS_SUBTITLE = Boolean.getBoolean("aurelia.live.subtitles");

	/** One step: a recorded sound, or words for the voice to say ({@code say} set, {@code sound} null). */
	private record Step(VoicePack.FragmentSound sound, String say) {
	}

	private final List<Step> steps = new ArrayList<>();
	private int next;
	private long nextAt;
	private long endAt;
	private double x;
	private double y;
	private double z;
	private float volume;
	/** Said by the system voice once the chime has played; null when the recorded fragments speak. */
	private String systemLine;
	/** The line style the voice speaks in (null: none). */
	private String style;

	boolean busy(long now) {
		return next < steps.size() || systemLine != null || now < endAt;
	}

	boolean active() {
		return next < steps.size() || systemLine != null;
	}

	void stop() {
		steps.clear();
		next = 0;
		endAt = 0;
		systemLine = null;
		style = null;
	}

	/**
	 * @param volume sound volume; values above 1 also widen the distance the sound can be heard from
	 */
	void start(MinecraftClient client, AnnouncementText.Announcement announcement, VoicePack.Stack stack, double x, double y, double z, float volume, long now) {
		start(client, announcement, stack, x, y, z, volume, now, null);
	}

	/**
	 * @param subtitle text to show in the action bar even when the voice speaks it (null: only when it cannot)
	 */
	void start(MinecraftClient client, AnnouncementText.Announcement announcement, VoicePack.Stack stack, double x, double y, double z, float volume, long now,
			   String subtitle) {
		stop();
		this.x = x;
		this.y = y;
		this.z = z;
		this.volume = volume;
		final VoicePack.FragmentSound chime = stack.find(announcement.chimeKey());
		if (chime != null) {
			steps.add(new Step(chime, null));
		}
		final List<String> missing = new ArrayList<>();
		final List<VoicePack.FragmentSound> spoken = stack.resolvePartial(announcement.fragments(), missing);
		if (!missing.isEmpty() && SystemVoice.available(client)) {
			systemLine = announcement.subtitle();
		} else {
			spoken.forEach(sound -> steps.add(new Step(sound, null)));
		}
		if (spoken.isEmpty() && systemLine == null) {
			LiveDebug.count(LiveDebug.Counter.ANNOUNCEMENTS_FALLBACK);
		}
		begin(client, announcement, missing, subtitle, now);
	}

	/**
	 * Plays an announcement in a line style ({@code "uk"}, {@code "eu"}, {@code "us"}). The style's recorded phrases speak,
	 * and each fragment no pack holds (a station or line name) is said by a voice in its place: ATR's own voice in the
	 * style's voice when downloaded, which then says the whole sentence so it stays one speaker, else the computer's voice
	 * for just those words. Without the style's phrases it is {@link #start(MinecraftClient, AnnouncementText.Announcement,
	 * VoicePack.Stack, double, double, double, float, long, String)}.
	 */
	void start(MinecraftClient client, AnnouncementText.Announcement announcement, VoicePack.Stack stack, String style, double x, double y, double z, float volume,
			   long now, String subtitle) {
		if (style == null) {
			start(client, announcement, stack, x, y, z, volume, now, subtitle);
			return;
		}
		final List<Step> plan = new ArrayList<>();
		final List<String> missing = new ArrayList<>();
		boolean recorded = false;
		for (final AnnouncementText.Fragment fragment : announcement.fragments()) {
			final VoicePack.FragmentSound sound = stack.find(fragment.key(), style);
			if (sound != null) {
				plan.add(new Step(sound, null));
				recorded = true;
			} else {
				missing.add(fragment.key());
				plan.add(new Step(null, fragment.text()));
			}
		}
		if (!recorded) {
			start(client, announcement, stack, x, y, z, volume, now, subtitle);
			return;
		}
		stop();
		this.x = x;
		this.y = y;
		this.z = z;
		this.volume = volume;
		this.style = style;
		final VoicePack.FragmentSound chime = stack.find(announcement.chimeKey(), style);
		if (chime != null) {
			steps.add(new Step(chime, null));
		}
		if (missing.isEmpty()) {
			steps.addAll(plan);
		} else if (SystemVoice.styleVoiceReady(style)) {
			systemLine = announcement.subtitle();
		} else if (SystemVoice.available(client)) {
			steps.addAll(plan);
		} else {
			plan.stream().filter(step -> step.sound() != null).forEach(steps::add);
		}
		begin(client, announcement, missing, subtitle, now);
	}

	private void begin(MinecraftClient client, AnnouncementText.Announcement announcement, List<String> missing, String subtitle, long now) {
		if (subtitle != null && client.inGameHud != null) {
			client.inGameHud.setOverlayMessage(Text.literal(subtitle), false);
		} else if ((!missing.isEmpty() || ALWAYS_SUBTITLE) && client.inGameHud != null) {
			client.inGameHud.setOverlayMessage(Text.literal(announcement.subtitle()), false);
		}
		LiveDebug.count(LiveDebug.Counter.ANNOUNCEMENTS_PLAYED);
		next = 0;
		nextAt = now;
		endAt = now;
		tick(client, now);
	}

	void tick(MinecraftClient client, long now) {
		while (next < steps.size() && now >= nextAt) {
			final Step step = steps.get(next++);
			if (step.sound() == null) {
				SystemVoice.say(step.say(), style);
				nextAt = now + SystemVoice.durationMillis(step.say()) + GAP_MILLIS;
				endAt = nextAt;
				continue;
			}
			final Identifier id = Identifier.tryParse(step.sound().soundId());
			if (id != null) {
				client.getSoundManager().play(new PositionedSoundInstance(SoundEvent.of(id), SoundCategory.VOICE, volume, 1.0F, Random.create(), x, y, z));
			}
			nextAt = now + step.sound().durationMillis() + GAP_MILLIS;
			endAt = nextAt;
		}
		if (next >= steps.size() && systemLine != null && now >= nextAt) {
			SystemVoice.say(systemLine, style);
			endAt = now + SystemVoice.durationMillis(systemLine);
			systemLine = null;
		}
		if (next >= steps.size()) {
			steps.clear();
			next = 0;
		}
	}
}
