package org.mtr.aurelia.client;

import com.aureliatransit.architecture.client.live.LiveClient;
import org.mtr.aurelia.announce.Announcement;
import org.mtr.aurelia.announce.AnnouncerLogic;
import org.mtr.aurelia.announce.OnboardWording;
import org.mtr.aurelia.announce.PlatformCalls;
import org.mtr.aurelia.announce.RideSnapshot;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import org.mtr.core.data.Platform;
import org.mtr.mod.config.Client;
import org.mtr.mod.data.VehicleExtension;
import org.mtr.mod.config.Config;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Properties;

/**
 * Station announcements on the MTR train the player rides: "next station" after departure, "arriving" before the
 * platform, "change here for" other routes and the last stop. Clips are {@code mtr:aureliaex_ann_<key>} sound events
 * from a resource pack (the AureliaEX pack ships them); a missing station clip falls back to {@code chime}, and without
 * any clips the announcement is text only. The text goes to chat, in place of MTR's own chat announcement: while the
 * player rides with the Announcer on, MTR's "chat announcements" setting is switched off in memory (MTR only writes its
 * config from its own settings screen) and switched back when the ride ends, the Announcer is turned off or the game closes.
 * <p>
 * On foot, {@link PlatformCalls} announce the next train of the platform the player stands at ("platform calls", a
 * separate switch), from MTR's shared arrival cache.
 */
public final class Announcer {

	private static final String CLIP_PREFIX = "aureliaex_ann_";
	/** Five checks a second; when not riding a check is one riding test per loaded vehicle. */
	private static final int CHECK_EVERY_TICKS = 4;
	/** MTR can report "not riding" for a moment (e.g. between cars); the ride is only over after this many checks. */
	private static final int LEFT_AFTER_CHECKS = 10;
	/** A sound reports "not playing" until the sound system has started it. */
	private static final int START_GRACE_TICKS = 10;

	/** Platform calls are checked once a second, on foot only. */
	private static final int PLATFORM_CHECK_TICKS = 20;
	private static final double PLATFORM_RADIUS = 4;

	private static final AnnouncerLogic LOGIC = new AnnouncerLogic();
	private static final PlatformCalls PLATFORM = new PlatformCalls();
	private static final ArrayDeque<String> CLIPS = new ArrayDeque<>();
	private static boolean enabled = true;
	private static boolean platformEnabled = true;
	/** Action-bar line as well as chat. Saved in announcer.properties; missing means on. */
	private static boolean actionBar = true;
	private static OnboardWording wording = OnboardWording.STANDARD;
	/** Whether on-train lines use their line style's recorded phrases (and voice); off: the voice says the whole line. */
	private static boolean recorded = true;
	/** {@link #offerRideAnnouncements()} ran recently, so the client tick must not step the ride logic again. */
	private static long drivenAt;
	private static int ticks;
	private static int missedChecks;
	private static SoundInstance playing;
	private static int playingTicks;
	/** MTR's chat announcements were on and the Announcer switched them off for this ride. */
	private static boolean mtrChatMuted;
	private static boolean warnedNoClips;

	private Announcer() {
	}

	public static void register() {
		load();
		VehicleExtension.aureliaRideAnnouncements = Announcer::offerRideAnnouncements;
		ScriptingHandshake.register(enabled);
		ClientTickEvents.END_CLIENT_TICK.register(Announcer::tick);
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> restoreMtrChat());
	}

	public static boolean enabled() {
		return enabled;
	}

	public static void setEnabled(boolean value) {
		enabled = value;
		save();
		if (!enabled) {
			restoreMtrChat();
		}
		ScriptingHandshake.publish(enabled);
	}

	public static boolean platformEnabled() {
		return platformEnabled;
	}

	public static void setPlatformEnabled(boolean value) {
		platformEnabled = value;
		save();
		if (!platformEnabled) {
			PLATFORM.reset();
		}
	}

	public static boolean actionBar() {
		return actionBar;
	}

	public static void setActionBar(boolean value) {
		actionBar = value;
		save();
	}

	public static boolean recorded() {
		return recorded;
	}

	public static void setRecorded(boolean value) {
		recorded = value;
		save();
	}

	public static OnboardWording wording() {
		return wording;
	}

	public static void cycleWording() {
		wording = wording.next();
		save();
	}

	/**
	 * Called from the ridden vehicle each client tick. When the Announcer is on, this owns next-stop chat and the
	 * action bar (voice-pack clips included) and the caller should skip MTR's own chat announcement. When it is off,
	 * returns false so MTR's announcement runs unchanged.
	 */
	public static boolean offerRideAnnouncements() {
		drivenAt = System.currentTimeMillis();
		if (!enabled) {
			return false;
		}
		final MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null || client.player == null) {
			return true;
		}
		final RideSnapshot ride = MtrBridge.ridingSnapshot();
		if (ride == null) {
			return true;
		}
		missedChecks = 0;
		muteMtrChat();
		final Announcement announcement = LOGIC.update(ride, Util.getMeasuringTimeMs(), key -> hasClip(client, key));
		if (announcement != null) {
			start(client, announcement, ride.route());
		}
		pump(client);
		return true;
	}

	private static void tick(MinecraftClient client) {
		if (++ticks % CHECK_EVERY_TICKS != 0) {
			return;
		}
		if (client.world == null || client.player == null || !enabled && !platformEnabled) {
			missedChecks = LEFT_AFTER_CHECKS;
			LOGIC.reset();
			PLATFORM.reset();
			stop(client);
			restoreMtrChat();
			return;
		}
		final RideSnapshot ride = MtrBridge.ridingSnapshot();
		if (ride != null && System.currentTimeMillis() - drivenAt < 1000) {
			// The ridden vehicle is already stepping the announcer this second.
			pump(client);
			return;
		}
		if (ride == null) {
			// The ride is only over after a grace period; then the player may be waiting on a platform.
			if (missedChecks < LEFT_AFTER_CHECKS && ++missedChecks == LEFT_AFTER_CHECKS) {
				LOGIC.reset();
				stop(client);
				restoreMtrChat();
			}
			if (missedChecks >= LEFT_AFTER_CHECKS && platformEnabled && ticks % PLATFORM_CHECK_TICKS == 0) {
				checkPlatform(client);
			}
			pump(client);
			return;
		}
		missedChecks = 0;
		if (!enabled) {
			restoreMtrChat();
			pump(client);
			return;
		}
		muteMtrChat();
		final Announcement announcement = LOGIC.update(ride, Util.getMeasuringTimeMs(), key -> hasClip(client, key));
		if (announcement != null) {
			start(client, announcement, ride.route());
		}
		pump(client);
	}

	/** Platform calls for the platform the player stands at (within {@link #PLATFORM_RADIUS} blocks). */
	private static void checkPlatform(MinecraftClient client) {
		final Platform platform = MtrBridge.platformNear(client.player.getX(), client.player.getY(), client.player.getZ(), PLATFORM_RADIUS);
		if (platform == null) {
			return;
		}
		final Announcement announcement = PLATFORM.update(MtrBridge.platformArrivals(platform), System.currentTimeMillis(), key -> hasClip(client, key));
		if (announcement != null) {
			start(client, announcement, null);
		}
	}

	/** The voice-pack style of the line a route belongs to (see {@link TrainScreens#style}), or null when recorded phrases are off. */
	private static String voiceStyle(String routeName) {
		return recorded && routeName != null ? TrainScreens.style(routeName).id : null;
	}

	/** @param routeName the route the announcement is about, for its line style's voice; null when there is none */
	private static void start(MinecraftClient client, Announcement announcement, String routeName) {
		stop(client);
		final java.util.List<String> lines = wording.lines(announcement);
		final boolean voice = !announcement.fragments().isEmpty() && LiveClient.playOnboard(client, announcement.fragments(), String.join(" ", lines), voiceStyle(routeName));
		if (!voice) {
			CLIPS.addAll(announcement.clips());
		}
		// local chat only (nothing is sent to the server), like MTR's own announcement
		lines.forEach(line -> client.player.sendMessage(Text.literal(line), false));
		// the ride card already shows the next stop; the line above the hotbar would say it twice
		if (actionBar && !RideInfoBox.showing()) {
			final String bar = wording.actionBar(announcement);
			if (!bar.isEmpty()) {
				client.player.sendMessage(Text.literal(bar), true);
			}
		}
	}

	/**
	 * "Doors closing" in the line's style, for the train the player rides ({@code onboard}) or one standing at the player's
	 * platform. Spoken by the voice packs or the system voice, else the {@code doors_closing} clip when a pack has it; the
	 * words go above the hotbar, not into chat, since every stop has one. Follows the onboard and platform switches.
	 */
	public static void doorsClosing(MinecraftClient client, org.mtr.aurelia.line.LineStyle style, boolean onboard) {
		if (client.player == null || (onboard ? !enabled : !platformEnabled)) {
			return;
		}
		final String text = Text.translatable("gui.aurelia.doors_closing." + style.id).getString();
		final String key = style == org.mtr.aurelia.line.LineStyle.US ? "phrase.stand_clear_closing_doors" : "phrase.doors_closing";
		stop(client);
		if (!LiveClient.playOnboard(client, java.util.List.of(new Announcement.VoiceFragment(key, text)), text, recorded ? style.id : null) && hasClip(client, "doors_closing")) {
			CLIPS.add("doors_closing");
		}
		if (actionBar && !RideInfoBox.showing()) {
			client.player.sendMessage(Text.literal(text), true);
		}
	}

	/** Plays the queued clips one after another. */
	private static void pump(MinecraftClient client) {
		if (playing != null) {
			playingTicks += CHECK_EVERY_TICKS;
			if (playingTicks < START_GRACE_TICKS || client.getSoundManager().isPlaying(playing)) {
				return;
			}
			playing = null;
		}
		while (!CLIPS.isEmpty()) {
			final Identifier id = new Identifier("mtr", CLIP_PREFIX + CLIPS.poll());
			if (client.getSoundManager().get(id) == null) {
				if (!warnedNoClips) {
					warnedNoClips = true;
					AureliaClient.LOGGER.info("[ATR] Announcer: sound {} is not in any loaded resource pack; announcements without it are text only", id);
				}
				continue;
			}
			playing = new PositionedSoundInstance(id, SoundCategory.VOICE, 1, 1, SoundInstance.createRandom(), false, 0, SoundInstance.AttenuationType.NONE, 0, 0, 0, true);
			playingTicks = 0;
			client.getSoundManager().play(playing);
			break;
		}
	}

	private static void muteMtrChat() {
		try {
			final Client mtr = Config.getClient();
			if (!mtrChatMuted && mtr.getChatAnnouncements()) {
				mtr.toggleChatAnnouncements();
				mtrChatMuted = true;
			}
		} catch (RuntimeException | LinkageError e) {
			AureliaClient.LOGGER.warn("[ATR] Announcer: could not switch MTR's chat announcements off", e);
		}
	}

	private static void restoreMtrChat() {
		if (!mtrChatMuted) {
			return;
		}
		mtrChatMuted = false;
		try {
			final Client mtr = Config.getClient();
			if (!mtr.getChatAnnouncements()) {
				mtr.toggleChatAnnouncements();
			}
		} catch (RuntimeException | LinkageError e) {
			AureliaClient.LOGGER.warn("[ATR] Announcer: could not switch MTR's chat announcements back on", e);
		}
	}

	private static void stop(MinecraftClient client) {
		CLIPS.clear();
		LiveClient.stopOnboard();
		if (playing != null) {
			client.getSoundManager().stop(playing);
			playing = null;
		}
	}

	private static boolean hasClip(MinecraftClient client, String key) {
		return client.getSoundManager().get(new Identifier("mtr", CLIP_PREFIX + key)) != null;
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(AureliaClient.MOD_ID).resolve("announcer.properties");
	}

	private static void load() {
		final Path file = file();
		if (!Files.exists(file)) {
			return;
		}
		try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			final Properties properties = new Properties();
			properties.load(reader);
			enabled = !"false".equals(properties.getProperty("enabled"));
			platformEnabled = !"false".equals(properties.getProperty("platform"));
			actionBar = !"false".equals(properties.getProperty("actionBar", "true"));
			wording = OnboardWording.byId(properties.getProperty("wording", "standard"));
			recorded = !"false".equals(properties.getProperty("recorded", "true"));
		} catch (IOException e) {
			AureliaClient.LOGGER.error("[ATR] Could not read {}; the Announcer stays on", file, e);
		}
	}

	private static void save() {
		final Path file = file();
		try {
			Files.createDirectories(file.getParent());
			try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
				final Properties properties = new Properties();
				properties.setProperty("enabled", Boolean.toString(enabled));
				properties.setProperty("platform", Boolean.toString(platformEnabled));
				properties.setProperty("actionBar", Boolean.toString(actionBar));
				properties.setProperty("wording", wording.id());
				properties.setProperty("recorded", Boolean.toString(recorded));
				properties.store(writer, "Aurelia Transit Utilities announcer");
			}
		} catch (IOException e) {
			AureliaClient.LOGGER.error("[ATR] Could not save {}", file, e);
		}
	}
}
