package org.mtr.aurelia.client;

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
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.config.AureliaSettings;
import org.mtr.aurelia.driving.DriverClient;
import org.mtr.aurelia.ride.RideInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * The box at the top of the screen while riding: where the service goes, the speed, the route, the next stop ("Arriving
 * at" when it is close) and, on request, the stops after it. The ride-info key (I by default) shows or hides the stops; a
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
	private static final int PAD = 5;
	private static final int LINE = 10;
	private static final int MIN_WIDTH = 170;
	private static final long DOUBLE_TAP_MILLIS = 350;
	private static final int REFRESH_TICKS = 2;

	private static boolean enabled = true;
	private static boolean showStops;
	private static int pixelScale = SCALE_AUTO;
	private static int opacityPercent = 75;
	private static int offset = 4;
	private static boolean loaded;

	private static KeyBinding key;
	private static RideInfo info;
	/** Dev only: the perf bench's screenshots show the box with made-up ride data while not riding. */
	private static RideInfo preview;
	private static boolean hiddenThisRide;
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

	private static void render(DrawContext context) {
		final MinecraftClient client = MinecraftClient.getInstance();
		final RideInfo ride = info;
		if (!enabled || ride == null || hiddenThisRide || client.options.hudHidden || DriverClient.isDriving()) {
			return;
		}
		final TextRenderer font = client.textRenderer;
		final List<Line> lines = lines(ride, font);
		final String speed = Text.translatable("gui.aurelia.ride_box.speed", ride.speedKmh()).getString();
		int width = MIN_WIDTH;
		for (final Line line : lines) {
			width = Math.max(width, line.indent + font.getWidth(line.text) + PAD * 2 + 2);
		}
		width = Math.max(width, font.getWidth(lines.get(0).text) + font.getWidth(speed) + PAD * 3 + 2 + 12);
		final int height = PAD * 2 + lines.size() * LINE - 1;
		// whole screen pixels per font pixel, so the text stays crisp and the size doesn't follow the GUI scale
		final double guiScale = client.getWindow().getScaleFactor();
		final float scale = (float) (screenPixels(guiScale) / guiScale);

		final MatrixStack matrices = context.getMatrices();
		matrices.push();
		matrices.translate((context.getScaledWindowWidth() - width * scale) / 2, offset, 0);
		matrices.scale(scale, scale, 1);
		final int background = Math.round(opacityPercent * 2.55F) << 24 | 0x101317;
		context.fill(0, 0, width, height, background);
		context.fill(0, 0, 2, height, 0xFF000000 | (ride.onRoute() ? ride.routeColor() : AureliaPalette.ACCENT_LIGHT));
		final int left = PAD + 2;
		int y = PAD;
		for (int i = 0; i < lines.size(); i++) {
			final Line line = lines.get(i);
			if (line.badge) {
				context.fill(left, y - 1, left + 8, y + 8, 0xFF000000 | ride.routeColor());
			}
			context.drawText(font, line.text, left + line.indent, y, line.colour, false);
			if (i == 0) {
				context.drawText(font, speed, width - PAD - font.getWidth(speed), y, AureliaPalette.TEXT, false);
			}
			y += LINE;
		}
		matrices.pop();
	}

	private static List<Line> lines(RideInfo ride, TextRenderer font) {
		final List<Line> lines = new ArrayList<>();
		final String keyName = key.getBoundKeyLocalizedText().getString();
		if (!ride.onRoute()) {
			lines.add(new Line(Text.translatable("gui.aurelia.ride_box.in_transit").getString(), AureliaPalette.TEXT, 0, false));
			lines.add(new Line(Text.translatable("gui.aurelia.ride_box.hint_hide", keyName).getString(), AureliaPalette.TEXT_DISABLED, 0, false));
			return lines;
		}
		lines.add(new Line(Text.translatable("gui.aurelia.ride_box.service_to", ride.destination()).getString(), AureliaPalette.TEXT, 0, false));
		lines.add(new Line(ride.routeName(), AureliaPalette.TEXT_DIM, 11, true));
		if (showStops && !ride.nextStop().isEmpty()) {
			final int stopColour = readable(ride.routeColor());
			lines.add(new Line("• " + ride.nextStop(), stopColour, 0, false));
			final int shown = Math.min(ride.laterStops().size(), MAX_STOPS - 1);
			for (int i = 0; i < shown; i++) {
				lines.add(new Line("• " + ride.laterStops().get(i), stopColour, 0, false));
			}
			if (ride.laterStops().size() > shown) {
				lines.add(new Line(Text.translatable("gui.aurelia.ride_box.more", ride.laterStops().size() - shown).getString(), AureliaPalette.TEXT_DIM, 0, false));
			}
		}
		final String status;
		if (ride.nextStop().isEmpty() && ride.currentStop().isEmpty()) {
			status = "";
		} else if (!ride.currentStop().isEmpty()) {
			status = Text.translatable("gui.aurelia.ride_box.at", ride.currentStop()).getString();
		} else if (ride.arriving()) {
			status = Text.translatable("gui.aurelia.ride_box.arriving", ride.nextStop()).getString();
		} else {
			status = Text.translatable("gui.aurelia.ride_box.next", ride.nextStop()).getString();
		}
		if (!status.isEmpty()) {
			lines.add(new Line(status, AureliaPalette.TEXT, 0, false));
		}
		final String hint = showStops ? Text.translatable("gui.aurelia.ride_box.hint_hide", keyName).getString() : Text.translatable("gui.aurelia.ride_box.hint_stops", keyName).getString();
		lines.add(new Line(hint, AureliaPalette.TEXT_DISABLED, 0, false));
		return lines;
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
	}

	private record Line(String text, int colour, int indent, boolean badge) {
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
		return pixelScale == SCALE_AUTO ? Math.max(1, (int) Math.round(guiScale) - 1) : pixelScale;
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
		AureliaSettings.put(AureliaSettings.RIDE_BOX, json);
	}
}
