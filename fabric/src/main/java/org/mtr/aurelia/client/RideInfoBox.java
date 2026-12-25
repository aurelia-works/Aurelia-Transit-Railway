package org.mtr.aurelia.client;

import org.mtr.aurelia.client.ui.AureliaFont;
import org.mtr.libraries.com.google.gson.JsonObject;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import org.mtr.aurelia.client.screen.panel.PanelSettings;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaMotion;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.config.AureliaSettings;
import org.mtr.aurelia.driving.DriverClient;
import org.mtr.aurelia.ride.RideInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * The card at the top of the screen while riding: the route as a coloured pill, where the service goes, the speed, the
 * next stop ("Arriving" when it is close) and, on request, the stops after it on a line in the route's colour. It grows
 * in when a ride starts and fades out when it ends (the panel's "Windows pop in" switch turns the motion off). While it
 * shows, the announcer's line above the hotbar is left out, so the next stop is not shown twice. The key hint shows for
 * the first seconds of a ride only. The ride-info key (I by default) shows or hides the stops; a
 * double tap hides the box until the next ride. The Riding tab of the panel turns it off and sets its size, background and
 * height on screen.
 */
public final class RideInfoBox {

	/** Screen pixels per font pixel, like Xaero's minimap scale; 0 is Auto, one step below Minecraft's GUI scale. */
	public static final int SCALE_AUTO = 0;
	public static final int SCALE_MAX = 6;
	public static final int OPACITY_MIN = 0;
	public static final int OPACITY_MAX = 100;
	public static final int OFFSET_MAX = 120;
	private static final int MAX_STOPS = 6;
	private static final int PAD = 6;
	private static final int LINE = 11;
	private static final int MIN_WIDTH = 170;
	private static final int RADIUS = 4;
	/** The timeline's left edge, its dots and the gap to the stop names. */
	private static final int RAIL_X = PAD + 3;
	private static final int DOT = 5;
	private static final long ENTER_MILLIS = 220;
	private static final long EXIT_MILLIS = 140;
	private static final long HINT_MILLIS = 6000;
	private static final long DOUBLE_TAP_MILLIS = 350;
	private static final int REFRESH_TICKS = 2;

	private static boolean enabled = true;
	private static boolean showStops;
	private static int pixelScale = SCALE_AUTO;
	private static int opacityPercent = 75;
	/** Miles, feet and mph instead of kilometres, metres and km/h. */
	private static boolean imperial;
	private static int offset = 4;
	private static boolean loaded;

	private static KeyBinding key;
	private static RideInfo info;
	/** Dev only: the perf bench's screenshots show the box with made-up ride data while not riding. */
	private static RideInfo preview;
	private static boolean hiddenThisRide;
	/** When the card started showing (0: not showing), and the last ride drawn, kept so the card can fade out. */
	private static long shownAt;
	private static long goneAt;
	private static RideInfo lastDrawn;
	/** The longest distance seen to the current next stop: the length of this leg, for the progress bar. */
	private static String legStop = "";
	private static double legMetres;
	private static long lastTap;
	private static int ticks;

	private RideInfoBox() {
	}

	public static void register() {
		key = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.aurelia.ride_info", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_I, "key.categories.mtr"));
		ClientTickEvents.END_CLIENT_TICK.register(RideInfoBox::tick);
		HudRenderCallback.EVENT.register((context, tickDelta) -> render(context));
	}

	private static void tick(MinecraftClient client) {
		load();
		if (client.player == null) {
			info = null;
			return;
		}
		if (!enabled) {
			info = null;
		} else if (++ticks % REFRESH_TICKS == 0) {
			final RideInfo live = MtrBridge.rideInfo();
			final RideInfo next = live == null ? preview : live;
			if (next == null) {
				hiddenThisRide = false;
			}
			info = next;
		}
		while (key.wasPressed()) {
			if (info == null) {
				continue;
			}
			final long now = System.currentTimeMillis();
			if (hiddenThisRide) {
				// bringing the box back changes nothing else, so a quick next tap is a plain tap, not the second of a double
				hiddenThisRide = false;
				lastTap = 0;
				continue;
			} else if (now - lastTap < DOUBLE_TAP_MILLIS) {
				// the first tap of a double tap already flipped the stops; put them back as they were
				setShowStops(!showStops);
				hiddenThisRide = true;
				lastTap = 0;
				continue;
			} else {
				setShowStops(!showStops);
			}
			lastTap = now;
		}
	}

	/** True while the card is on screen; the announcer then leaves its line above the hotbar out. */
	public static boolean showing() {
		final MinecraftClient client = MinecraftClient.getInstance();
		return enabled && info != null && !hiddenThisRide && !client.options.hudHidden && !DriverClient.isDriving();
	}

	private static void render(DrawContext context) {
		final MinecraftClient client = MinecraftClient.getInstance();
		final long now = AureliaMotion.now();
		final boolean motion = PanelSettings.popIn();
		final RideInfo ride;
		final float alpha;
		final float grow;
		if (showing()) {
			if (shownAt == 0) {
				shownAt = now;
			}
			goneAt = 0;
			ride = info;
			lastDrawn = info;
			final float t = motion ? AureliaMotion.easeOutStrong(AureliaMotion.progress(shownAt, ENTER_MILLIS)) : 1;
			alpha = t;
			grow = t;
		} else {
			if (shownAt != 0) {
				shownAt = 0;
				goneAt = now;
			}
			if (!motion || lastDrawn == null || goneAt == 0 || client.options.hudHidden || AureliaMotion.progress(goneAt, EXIT_MILLIS) >= 1) {
				lastDrawn = null;
				return;
			}
			// leaving: fade out where it is, faster than it came in
			ride = lastDrawn;
			alpha = 1 - AureliaMotion.progress(goneAt, EXIT_MILLIS);
			grow = 1;
		}
		if (alpha <= 0.02F) {
			return;
		}
		final TextRenderer font = AureliaFont.ui();
		final Card card = card(ride, font, shownAt != 0 && now - shownAt < HINT_MILLIS);
		// whole screen pixels per font pixel, so the text stays crisp and the size doesn't follow the GUI scale
		final double guiScale = client.getWindow().getScaleFactor();
		final float scale = (float) (screenPixels(guiScale) / guiScale);

		final MatrixStack matrices = context.getMatrices();
		matrices.push();
		matrices.translate((context.getScaledWindowWidth() - card.width * scale) / 2, offset - (1 - grow) * 6, 0);
		matrices.scale(scale, scale, 1);
		if (grow < 1) {
			final float s = 0.96F + 0.04F * grow;
			matrices.translate(card.width / 2F, 0, 0);
			matrices.scale(s, s, 1);
			matrices.translate(-card.width / 2F, 0, 0);
		}
		drawCard(context, font, ride, card, alpha);
		matrices.pop();
	}

	/** What the card shows and how big it is. */
	private record Card(int width, int height, String title, String speed, String statusLabel, String status, String distance, float progress,
						List<RideInfo.Change> changes, List<String> stops, String more, String hint) {
	}

	/** How far along the leg to the next stop the train is, 0 to 1, or -1 when the distance is unknown. */
	private static float legProgress(RideInfo ride) {
		if (Double.isNaN(ride.metresToNext()) || ride.nextStop().isEmpty()) {
			return -1;
		}
		if (!ride.nextStop().equals(legStop) || ride.metresToNext() > legMetres) {
			if (!ride.nextStop().equals(legStop)) {
				legStop = ride.nextStop();
			}
			legMetres = ride.metresToNext();
		}
		return legMetres <= 0 ? 1 : (float) (1 - ride.metresToNext() / legMetres);
	}

	/** " · 0:42": real minutes and seconds to the next stop at the current speed, or nothing when the train stands still. */
	private static String eta(RideInfo ride) {
		final double metresPerSecond = ride.speedKmh() / 3.6;
		if (metresPerSecond < 1) {
			return "";
		}
		final long seconds = Math.round(ride.metresToNext() / metresPerSecond);
		return seconds >= 3600 ? "" : String.format(java.util.Locale.ROOT, " · %d:%02d", seconds / 60, seconds % 60);
	}

	/** "850 m" or "1.4 km"; with imperial units "900 ft" or "0.9 mi". */
	private static String distanceText(double metres) {
		if (imperial) {
			final double feet = metres / 0.3048;
			return feet >= 1000 ? String.format(java.util.Locale.ROOT, "%.1f mi", metres / 1609.344) : Math.max(0, Math.round(feet / 10) * 10) + " ft";
		}
		return metres >= 1000 ? String.format(java.util.Locale.ROOT, "%.1f km", metres / 1000) : Math.max(0, Math.round(metres / 10) * 10) + " m";
	}

	private static Card card(RideInfo ride, TextRenderer font, boolean withHint) {
		final String keyName = key.getBoundKeyLocalizedText().getString();
		final String speed = imperial ? Text.translatable("gui.aurelia.ride_box.speed_mph", Math.round(ride.speedKmh() / 1.609344)).getString()
				: Text.translatable("gui.aurelia.ride_box.speed", ride.speedKmh()).getString();
		final String title;
		String statusLabel = "";
		String status = "";
		final List<String> stops = new ArrayList<>();
		String more = "";
		String distance = "";
		float progress = -1;
		List<RideInfo.Change> changes = List.of();
		if (!ride.onRoute()) {
			title = Text.translatable("gui.aurelia.ride_box.in_transit").getString();
		} else {
			title = Text.translatable("gui.aurelia.ride_box.service_to", ride.destination()).getString();
			if (!ride.currentStop().isEmpty()) {
				statusLabel = Text.translatable("gui.aurelia.ride_box.label_at").getString();
				status = ride.currentStop();
			} else if (!ride.nextStop().isEmpty()) {
				statusLabel = Text.translatable(ride.arriving() ? "gui.aurelia.ride_box.label_arriving" : "gui.aurelia.ride_box.label_next").getString();
				status = ride.nextStop();
				progress = legProgress(ride);
				if (progress >= 0) {
					distance = distanceText(ride.metresToNext()) + eta(ride);
				}
			}
			// the lines to change to, once the next stop is close or the train stands there
			if (ride.arriving() || !ride.currentStop().isEmpty()) {
				changes = ride.changes();
			}
			if (showStops && !ride.nextStop().isEmpty()) {
				stops.add(ride.nextStop());
				final int shown = Math.min(ride.laterStops().size(), MAX_STOPS - 1);
				stops.addAll(ride.laterStops().subList(0, shown));
				if (ride.laterStops().size() > shown) {
					more = Text.translatable("gui.aurelia.ride_box.more", ride.laterStops().size() - shown).getString();
				}
			}
		}
		final String hint = !withHint ? "" : Text.translatable(showStops ? "gui.aurelia.ride_box.hint_hide" : "gui.aurelia.ride_box.hint_stops", keyName).getString();
		final int pill = ride.onRoute() ? font.getWidth(ride.routeName()) + 8 + 6 : 0;
		int width = Math.max(MIN_WIDTH, pill + font.getWidth(speed) + 14 + PAD * 2);
		width = Math.max(width, font.getWidth(title) + PAD * 2);
		width = Math.max(width, font.getWidth(statusLabel) + 6 + font.getWidth(status) + (distance.isEmpty() ? 0 : font.getWidth(distance) + 10) + PAD * 2);
		int changesWidth = font.getWidth(Text.translatable("gui.aurelia.ride_box.change_for").getString()) + 4;
		for (final RideInfo.Change change : changes) {
			changesWidth += font.getWidth(change.routeName()) + 8 + 3;
		}
		if (!changes.isEmpty()) {
			width = Math.max(width, Math.min(changesWidth + PAD * 2, 320));
		}
		for (final String stop : stops) {
			width = Math.max(width, RAIL_X + DOT + 6 + font.getWidth(stop) + PAD);
		}
		width = Math.max(width, font.getWidth(hint) + PAD * 2);
		int height = PAD + LINE + 1 + LINE;
		if (!status.isEmpty()) {
			height += LINE + 2;
		}
		if (progress >= 0) {
			height += 5;
		}
		if (!changes.isEmpty()) {
			height += LINE + 3;
		}
		if (!stops.isEmpty()) {
			height += 4 + stops.size() * LINE + (more.isEmpty() ? 0 : LINE);
		}
		if (!hint.isEmpty()) {
			height += LINE;
		}
		height += PAD - 2;
		return new Card(width, height, title, speed, statusLabel, status, distance, progress, changes, stops, more, hint);
	}

	private static void drawCard(DrawContext context, TextRenderer font, RideInfo ride, Card card, float alpha) {
		final int fill = Math.round(opacityPercent * 2.55F * alpha) << 24 | 0x101317;
		AureliaChrome.shadow(context, 0, 0, card.width, card.height, RADIUS);
		AureliaChrome.rounded(context, 0, 0, card.width, card.height, RADIUS, fill);
		AureliaChrome.roundedFrame(context, 0, 0, card.width, card.height, RADIUS, AureliaChrome.fade(0x33FFFFFF, alpha));
		final int routeColor = 0xFF000000 | (ride.onRoute() ? ride.routeColor() : AureliaPalette.ACCENT_LIGHT);
		int y = PAD;
		// top row: the route as a pill in its own colour, the speed on the right
		int x = PAD;
		if (ride.onRoute()) {
			final int pillW = font.getWidth(ride.routeName()) + 8;
			AureliaChrome.rounded(context, x, y - 2, pillW, 11, 3, AureliaChrome.fade(routeColor, alpha));
			context.drawText(font, ride.routeName(), x + 4, y, fade(onColour(ride.routeColor()), alpha), false);
		}
		context.drawText(font, card.speed, card.width - PAD - font.getWidth(card.speed), y, fade(AureliaPalette.TEXT_DIM, alpha), false);
		y += LINE + 1;
		context.drawTextWithShadow(font, card.title, PAD, y, fade(AureliaPalette.TEXT, alpha));
		y += LINE;
		if (!card.status.isEmpty()) {
			y += 2;
			final int labelColour = ride.arriving() || !ride.currentStop().isEmpty() ? readable(ride.routeColor()) : AureliaPalette.TEXT_DIM;
			context.drawText(font, card.statusLabel, PAD, y, fade(labelColour, alpha), false);
			context.drawTextWithShadow(font, card.status, PAD + font.getWidth(card.statusLabel) + 6, y, fade(AureliaPalette.TEXT, alpha));
			if (!card.distance.isEmpty()) {
				context.drawText(font, card.distance, card.width - PAD - font.getWidth(card.distance), y, fade(AureliaPalette.TEXT_DIM, alpha), false);
			}
			y += LINE;
		}
		if (card.progress >= 0) {
			// how far along the leg to the next stop
			final int barRight = card.width - PAD;
			context.fill(PAD, y, barRight, y + 2, fade(0x33FFFFFF, alpha));
			context.fill(PAD, y, PAD + Math.round((barRight - PAD) * Math.max(0, Math.min(1, card.progress))), y + 2, fade(readable(ride.routeColor()), alpha));
			y += 5;
		}
		if (!card.changes.isEmpty()) {
			y += 1;
			final String label = Text.translatable("gui.aurelia.ride_box.change_for").getString();
			context.drawText(font, label, PAD, y, fade(AureliaPalette.TEXT_DIM, alpha), false);
			int pillX = PAD + font.getWidth(label) + 4;
			for (final RideInfo.Change change : card.changes) {
				final int pillW = font.getWidth(change.routeName()) + 8;
				if (pillX + pillW > card.width - PAD) {
					break;
				}
				AureliaChrome.rounded(context, pillX, y - 2, pillW, 11, 3, fade(0xFF000000 | change.color(), alpha));
				context.drawText(font, change.routeName(), pillX + 4, y, fade(onColour(change.color()), alpha), false);
				pillX += pillW + 3;
			}
			y += LINE + 2;
		}
		if (!card.stops.isEmpty()) {
			y += 4;
			final int lineColour = fade(readable(ride.routeColor()), alpha);
			final int railCentre = RAIL_X + DOT / 2;
			final int lastDot = y + (card.stops.size() - 1) * LINE + 1 + DOT / 2;
			context.fill(railCentre, y + 3, railCentre + 1, card.more.isEmpty() ? lastDot : lastDot + LINE - 2, lineColour);
			for (int i = 0; i < card.stops.size(); i++) {
				final int dotY = y + 1;
				AureliaChrome.rounded(context, RAIL_X, dotY, DOT, DOT, 2, i == 0 ? lineColour : fade(0xFF101317, alpha));
				if (i > 0) {
					AureliaChrome.roundedFrame(context, RAIL_X, dotY, DOT, DOT, 2, lineColour);
				}
				context.drawText(font, card.stops.get(i), RAIL_X + DOT + 6, y, fade(i == 0 ? AureliaPalette.TEXT : AureliaPalette.TEXT_DIM, alpha), false);
				y += LINE;
			}
			if (!card.more.isEmpty()) {
				context.drawText(font, card.more, RAIL_X + DOT + 6, y, fade(AureliaPalette.TEXT_DISABLED, alpha), false);
				y += LINE;
			}
		}
		if (!card.hint.isEmpty()) {
			context.drawText(font, card.hint, PAD, y, fade(AureliaPalette.TEXT_DISABLED, alpha), false);
		}
	}

	private static int fade(int argb, float alpha) {
		return AureliaChrome.fade(argb, alpha);
	}

	/** Black or white, whichever reads better on the route colour. */
	private static int onColour(int rgb) {
		final double luminance = 0.2126 * (rgb >> 16 & 0xFF) + 0.7152 * (rgb >> 8 & 0xFF) + 0.0722 * (rgb & 0xFF);
		return luminance > 150 ? 0xFF101317 : 0xFFFFFFFF;
	}

	/** The route colour, lifted towards white when it is too dark to read on the dark box. */
	private static int readable(int rgb) {
		final int r = rgb >> 16 & 0xFF;
		final int g = rgb >> 8 & 0xFF;
		final int b = rgb & 0xFF;
		final double luminance = 0.2126 * r + 0.7152 * g + 0.0722 * b;
		if (luminance >= 90) {
			return 0xFF000000 | rgb;
		}
		final double mix = (90 - luminance) / 160;
		return 0xFF000000 | lift(r, mix) << 16 | lift(g, mix) << 8 | lift(b, mix);
	}

	private static int lift(int channel, double mix) {
		return (int) Math.round(channel + (255 - channel) * Math.min(1, mix));
	}

	public static void previewForScreenshots(RideInfo ride, boolean stops) {
		preview = ride;
		showStops = stops;
		hiddenThisRide = false;
		// as if the leg began three times further back, so the progress bar shows part filled
		legStop = ride == null ? "" : ride.nextStop();
		legMetres = ride == null ? 0 : ride.metresToNext() * 3;
	}


	public static boolean enabled() {
		load();
		return enabled;
	}

	public static void setEnabled(boolean value) {
		load();
		enabled = value;
		save();
	}

	public static int pixelScale() {
		load();
		return pixelScale;
	}

	/** Screen pixels per font pixel: the setting, or on Auto one less than the GUI scale. */
	private static int screenPixels(double guiScale) {
		return pixelScale == SCALE_AUTO ? Math.max(Math.min(2, (int) Math.round(guiScale)), (int) Math.round(guiScale) - 1) : pixelScale;
	}

	public static void setPixelScale(int value) {
		load();
		pixelScale = Math.max(SCALE_AUTO, Math.min(SCALE_MAX, value));
		save();
	}

	public static int opacityPercent() {
		load();
		return opacityPercent;
	}

	public static void setOpacityPercent(int value) {
		load();
		opacityPercent = Math.max(OPACITY_MIN, Math.min(OPACITY_MAX, value));
		save();
	}

	public static int offset() {
		load();
		return offset;
	}

	public static void setOffset(int value) {
		load();
		offset = Math.max(0, Math.min(OFFSET_MAX, value));
		save();
	}

	public static boolean imperial() {
		load();
		return imperial;
	}

	public static void setImperial(boolean value) {
		load();
		imperial = value;
		save();
	}

	private static void setShowStops(boolean value) {
		load();
		showStops = value;
		save();
	}

	private static void load() {
		if (loaded) {
			return;
		}
		loaded = true;
		final JsonObject json = AureliaSettings.section(AureliaSettings.RIDE_BOX);
		try {
			if (json.has("enabled")) {
				enabled = json.get("enabled").getAsBoolean();
			}
			if (json.has("show_stops")) {
				showStops = json.get("show_stops").getAsBoolean();
			}
			if (json.has("pixel_scale")) {
				pixelScale = Math.max(SCALE_AUTO, Math.min(SCALE_MAX, json.get("pixel_scale").getAsInt()));
			}
			if (json.has("opacity")) {
				opacityPercent = Math.max(OPACITY_MIN, Math.min(OPACITY_MAX, json.get("opacity").getAsInt()));
			}
			if (json.has("imperial")) {
				imperial = json.get("imperial").getAsBoolean();
			}
			if (json.has("offset")) {
				offset = Math.max(0, Math.min(OFFSET_MAX, json.get("offset").getAsInt()));
			}
		} catch (RuntimeException e) {
			AureliaClient.LOGGER.warn("[ATR] Ignoring a bad ride_box setting", e);
		}
	}

	private static void save() {
		final JsonObject json = new JsonObject();
		json.addProperty("enabled", enabled);
		json.addProperty("show_stops", showStops);
		json.addProperty("pixel_scale", pixelScale);
		json.addProperty("opacity", opacityPercent);
		json.addProperty("offset", offset);
		json.addProperty("imperial", imperial);
		AureliaSettings.put(AureliaSettings.RIDE_BOX, json);
	}
}
