package org.mtr.aurelia.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import org.mtr.aurelia.ride.RidePose;
import org.mtr.mod.InitClient;
import org.mtr.mod.client.VehicleRidingMovement;
import org.mtr.mod.packet.PacketRidePose;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.UUID;

/**
 * Sitting or standing while riding a train or bus. The sit key (X by default; shift is MTR's "get off") flips the pose for
 * the current ride; each ride starts from the panel's "Sit when boarding". The pose goes to the server, which tells the
 * other players, so they see it too. The body and camera drop by the panel's sit height while sitting. Trains whose models
 * have seats can be sat in properly ({@link RideSeats}).
 */
public final class RideClient {

	public static final double MAX_SIT_DROP = 1;
	/**
	 * Ticks between repeats of the pose while riding, so players who arrive later see it; well inside
	 * {@link RidePose.Others#EXPIRE_MILLIS}.
	 */
	private static final int RESEND_TICKS = 100;

	private static final RidePose LOCAL = new RidePose(false);
	private static final RidePose.Others OTHERS = new RidePose.Others();
	private static boolean sitWhenBoarding;
	private static boolean sitInSeats = true;
	private static boolean seatHighlight = true;
	private static boolean sendSoon;
	private static double sitDrop = 0.35;
	private static int resendTicks;
	/**
	 * Dev only: the perf bench's screenshots draw the local player sitting without a vehicle.
	 */
	private static boolean forceSitting;

	private RideClient() {
	}

	public static void register() {
		load();
		LOCAL.setDefault(sitWhenBoarding);
		final KeyBinding sitKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.aurelia.sit", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_X, "key.categories.mtr"));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> OTHERS.clear());
		RideSeats.register();
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (client.player == null) {
				return;
			}
			while (sitKey.wasPressed()) {
				// In a seat the key stands up; looking at a free seat it sits there; otherwise it sits or stands where you are
				if (RideSeats.inSeat()) {
					LOCAL.setSitting(false);
				} else if (!RideSeats.sitInTarget(client)) {
					LOCAL.toggle();
				}
			}
			final boolean riding = VehicleRidingMovement.isRidingAnyVehicle();
			LOCAL.tick(riding);
			if (!LOCAL.isSitting()) {
				RideSeats.release();
			}
			if (LOCAL.changed() || sendSoon || riding && ++resendTicks >= RESEND_TICKS) {
				resendTicks = 0;
				sendSoon = false;
				InitClient.REGISTRY_CLIENT.sendPacketToServer(new PacketRidePose(client.player.getUuid(), LOCAL.isSitting(), RideSeats.heldVehicle(), RideSeats.heldCar(), RideSeats.heldSeat()));
			}
		});
	}

	/**
	 * Whether a player is drawn sitting: the local player from the key and panel, others as the server reported.
	 */
	public static boolean isSitting(UUID uuid) {
		final MinecraftClient client = MinecraftClient.getInstance();
		return client.player != null && client.player.getUuid().equals(uuid) ? forceSitting || LOCAL.isSitting() : OTHERS.isSitting(uuid, System.currentTimeMillis());
	}

	public static void forceSittingForScreenshots(boolean value) {
		forceSitting = value;
	}

	public static void setOther(UUID uuid, boolean sitting, long vehicleId, int car, int seat) {
		OTHERS.set(uuid, sitting, System.currentTimeMillis());
		RideSeats.setOther(uuid, vehicleId, car, seat);
	}

	/**
	 * A seat sits the rider down.
	 */
	static void sitDown() {
		LOCAL.setSitting(true);
		sendSoon = true;
	}

	/**
	 * Moving, or a seat the server turned down, stands the rider up.
	 */
	static void standUp() {
		LOCAL.setSitting(false);
	}

	/**
	 * The pose goes to the server on the next tick, also when only the seat changed.
	 */
	static void sendSoon() {
		sendSoon = true;
	}

	public static boolean sitInSeats() {
		return sitInSeats;
	}

	public static void setSitInSeats(boolean value) {
		sitInSeats = value;
		save();
	}

	public static boolean seatHighlight() {
		return seatHighlight;
	}

	public static void setSeatHighlight(boolean value) {
		seatHighlight = value;
		save();
	}

	public static boolean sitWhenBoarding() {
		return sitWhenBoarding;
	}

	public static void setSitWhenBoarding(boolean value) {
		sitWhenBoarding = value;
		LOCAL.setDefault(value);
		save();
	}

	public static double sitDrop() {
		return sitDrop;
	}

	/**
	 * Applied at once; saved by {@link #saveSitDrop} when the slider is let go.
	 */
	public static void setSitDrop(double value) {
		sitDrop = Math.max(0, Math.min(MAX_SIT_DROP, value));
	}

	public static void saveSitDrop() {
		save();
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(AureliaClient.MOD_ID).resolve("riding.properties");
	}

	private static void load() {
		final Path file = file();
		if (!Files.exists(file)) {
			return;
		}
		try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			final Properties properties = new Properties();
			properties.load(reader);
			sitWhenBoarding = "true".equals(properties.getProperty("sit_when_boarding"));
			sitInSeats = !"false".equals(properties.getProperty("sit_in_seats"));
			seatHighlight = !"false".equals(properties.getProperty("seat_highlight"));
			final String drop = properties.getProperty("sit_drop");
			if (drop != null) {
				sitDrop = Math.max(0, Math.min(MAX_SIT_DROP, Double.parseDouble(drop)));
			}
		} catch (IOException | NumberFormatException e) {
			AureliaClient.LOGGER.error("[ATR] Could not read {}", file, e);
		}
	}

	private static void save() {
		final Path file = file();
		try {
			Files.createDirectories(file.getParent());
			try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
				final Properties properties = new Properties();
				properties.setProperty("sit_when_boarding", Boolean.toString(sitWhenBoarding));
				properties.setProperty("sit_drop", Double.toString(sitDrop));
				properties.setProperty("sit_in_seats", Boolean.toString(sitInSeats));
				properties.setProperty("seat_highlight", Boolean.toString(seatHighlight));
				properties.store(writer, "Aurelia Transit Railway riding");
			}
		} catch (IOException e) {
			AureliaClient.LOGGER.error("[ATR] Could not save {}", file, e);
		}
	}
}
