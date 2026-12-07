package org.mtr.aurelia.client;

import org.mtr.libraries.com.google.gson.JsonObject;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.Identifier;
import org.mtr.aurelia.config.AureliaSettings;
import org.mtr.aurelia.doors.DoorWarning;
import org.mtr.aurelia.line.LineStyle;
import org.mtr.core.data.PathData;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.tool.Utilities;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.client.VehicleRidingMovement;
import org.mtr.mod.data.VehicleExtension;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The doors-closing warning of trains standing at stops near the player ({@link DoorWarning} says when): "doors closing"
 * for the train the player rides or one at their platform, then the line style's beeps, while the door lights flash
 * ({@link DoorLights}) and boarding passengers hurry ({@link PassengerRenderer}). Read from MTR's dwell time on the client
 * only, so it never holds a train. Worked out once a tick for the few trains in earshot; switched by "Doors closing
 * beeps" and "Door lights" on the panel's Train sound page.
 */
public final class DoorWarnings {

	/** Trains farther than this get no warning, heard or seen. */
	private static final double DISTANCE = 48;
	/** A train within this of the player, who is not riding one, is at their platform. */
	private static final double PLATFORM_DISTANCE = 12;
	/** The beeps are heard this far. */
	private static final float BEEP_VOLUME = 1.5F;
	/** How fast the door lights flash: on for this long, then off for this long. */
	public static final long FLASH_MILLIS = 300;

	private static final Map<Long, DoorWarning.Clock> CLOCKS = new HashMap<>();
	private static final Map<Long, DoorWarning.Phase> PHASES = new HashMap<>();
	/** The stop of each train whose announcement or beeps already played, so each plays once a stop. */
	private static final Map<Long, Long> ANNOUNCED = new HashMap<>();
	private static final Map<Long, Long> BEEPED = new HashMap<>();
	private static final Set<Long> SEEN = new HashSet<>();

	private static boolean loaded;
	private static boolean beeps = true;
	private static boolean lights = true;

	private DoorWarnings() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(DoorWarnings::tick);
	}

	public static boolean beeps() {
		load();
		return beeps;
	}

	public static void setBeeps(boolean value) {
		load();
		beeps = value;
		save();
	}

	public static boolean lights() {
		load();
		return lights;
	}

	public static void setLights(boolean value) {
		load();
		lights = value;
		save();
	}

	/** Where the train's warning is: {@link DoorWarning.Phase#NONE} for a train not at a stop, or too far away. */
	public static DoorWarning.Phase phase(long vehicleId) {
		return PHASES.getOrDefault(vehicleId, DoorWarning.Phase.NONE);
	}

	/** Once the beeps start, people still walking in hurry and those yet to set off wait for the next train. */
	public static boolean hurry(long vehicleId) {
		final DoorWarning.Phase phase = phase(vehicleId);
		return phase == DoorWarning.Phase.BEEPS || phase == DoorWarning.Phase.CLOSING;
	}

	/** Whether the train's door lights are lit at this moment: they flash from the beeps until the doors are shut. */
	public static boolean lit(long vehicleId, long now) {
		return lights() && hurry(vehicleId) && (now / FLASH_MILLIS) % 2 == 0;
	}

	private static void tick(MinecraftClient client) {
		if (client.world == null || client.player == null) {
			CLOCKS.clear();
			PHASES.clear();
			ANNOUNCED.clear();
			BEEPED.clear();
			return;
		}
		final double px = client.player.getX();
		final double py = client.player.getY();
		final double pz = client.player.getZ();
		final long now = System.currentTimeMillis();
		SEEN.clear();
		for (final VehicleExtension vehicle : MinecraftClientData.getInstance().vehicles) {
			if (vehicle.getTransportMode() != TransportMode.TRAIN) {
				continue;
			}
			final Vector head = vehicle.getHeadPosition();
			if (head == null || Math.abs(head.x - px) > DISTANCE * 4 || Math.abs(head.z - pz) > DISTANCE * 4) {
				continue;
			}
			final long id = vehicle.getId();
			final DoorWarning.Phase phase = phase(vehicle, now);
			if (phase == DoorWarning.Phase.NONE) {
				continue;
			}
			final Vector near = nearestCar(vehicle, px, py, pz);
			if (near == null || near.distanceTo(new Vector(px, py, pz)) > DISTANCE) {
				continue;
			}
			SEEN.add(id);
			PHASES.put(id, phase);
			final long stop = stopKey(vehicle);
			final boolean riding = VehicleRidingMovement.isRiding(id);
			final boolean platform = !riding && near.distanceTo(new Vector(px, py, pz)) <= PLATFORM_DISTANCE;
			final LineStyle style = TrainScreens.style(vehicle.vehicleExtraData.getThisRouteName());
			if (phase == DoorWarning.Phase.ANNOUNCE && (riding || platform) && !Long.valueOf(stop).equals(ANNOUNCED.put(id, stop))) {
				Announcer.doorsClosing(client, style, riding);
			}
			if (phase == DoorWarning.Phase.BEEPS && !Long.valueOf(stop).equals(BEEPED.put(id, stop)) && beeps()) {
				beep(client, style, riding ? null : near);
			}
		}
		PHASES.keySet().retainAll(SEEN);
		CLOCKS.keySet().retainAll(SEEN);
		ANNOUNCED.keySet().retainAll(SEEN);
		BEEPED.keySet().retainAll(SEEN);
	}

	/**
	 * Where the train is in its warning. A train counts as at a stop while it stands still on route with its doors open
	 * (MTR's own state), and keeps {@link DoorWarning.Phase#CLOSING} until the doors are shut.
	 */
	private static DoorWarning.Phase phase(VehicleExtension vehicle, long now) {
		if (vehicle.getSpeed() > 0 || !vehicle.getIsOnRoute() || vehicle.vehicleExtraData.getIsCurrentlyManual()
				|| vehicle.persistentVehicleData.getDoorValue() <= 0) {
			return DoorWarning.Phase.NONE;
		}
		final long dwell = dwellMillis(vehicle);
		if (dwell <= 0) {
			return DoorWarning.Phase.NONE;
		}
		final long elapsed = CLOCKS.computeIfAbsent(vehicle.getId(), id -> new DoorWarning.Clock()).elapsed(stopKey(vehicle), vehicle.getElapsedDwellTime(), now);
		return DoorWarning.phase(dwell, elapsed);
	}

	/** The dwell time of the stop the train stands at: MTR's own lookup, the path step it stopped at the end of. */
	private static long dwellMillis(VehicleExtension vehicle) {
		final List<PathData> path = vehicle.vehicleExtraData.immutablePath;
		if (path.isEmpty()) {
			return 0;
		}
		final int index = Utilities.getIndexFromConditionalList(path, vehicle.getRailProgress());
		final PathData previous = Utilities.getElement(path, index - 1);
		return previous == null ? 0 : previous.getDwellTime();
	}

	private static long stopKey(VehicleExtension vehicle) {
		return Utilities.getIndexFromConditionalList(vehicle.vehicleExtraData.immutablePath, vehicle.getRailProgress());
	}

	private static Vector nearestCar(VehicleExtension vehicle, double x, double y, double z) {
		final ObjectArrayList<ObjectObjectImmutablePair<VehicleCar, ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>>>> cars;
		try {
			cars = vehicle.getVehicleCarsAndPositions();
		} catch (Exception e) {
			return null;
		}
		if (cars == null) {
			return null;
		}
		final Vector player = new Vector(x, y, z);
		Vector best = null;
		double bestDistance = Double.MAX_VALUE;
		for (final ObjectObjectImmutablePair<VehicleCar, ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>>> car : cars) {
			for (final ObjectObjectImmutablePair<Vector, Vector> bogie : car.right()) {
				if (bogie.left() == null || bogie.right() == null) {
					continue;
				}
				final Vector middle = new Vector((bogie.left().x + bogie.right().x) / 2, (bogie.left().y + bogie.right().y) / 2, (bogie.left().z + bogie.right().z) / 2);
				final double distance = middle.distanceTo(player);
				if (distance < bestDistance) {
					bestDistance = distance;
					best = middle;
				}
			}
		}
		return best;
	}

	/** The line style's beeps: around the player on board, else from the nearest car. */
	private static void beep(MinecraftClient client, LineStyle style, Vector at) {
		final Identifier id = new Identifier("mtr", "atr_doors_closing_" + style.id);
		if (client.getSoundManager().get(id) == null) {
			return;
		}
		final SoundInstance sound = at == null
				? new PositionedSoundInstance(id, SoundCategory.NEUTRAL, 1, 1, SoundInstance.createRandom(), false, 0, SoundInstance.AttenuationType.NONE, 0, 0, 0, true)
				: new PositionedSoundInstance(id, SoundCategory.NEUTRAL, BEEP_VOLUME, 1, SoundInstance.createRandom(), false, 0, SoundInstance.AttenuationType.LINEAR, at.x, at.y + 2, at.z, false);
		client.getSoundManager().play(sound);
	}

	private static void load() {
		if (loaded) {
			return;
		}
		loaded = true;
		final JsonObject json = AureliaSettings.section(AureliaSettings.DOORS_CLOSING);
		try {
			if (json.has("beeps")) {
				beeps = json.get("beeps").getAsBoolean();
			}
			if (json.has("lights")) {
				lights = json.get("lights").getAsBoolean();
			}
		} catch (RuntimeException e) {
			AureliaClient.LOGGER.warn("[ATR] Ignoring a bad doors_closing setting", e);
		}
	}

	private static void save() {
		final JsonObject json = new JsonObject();
		json.addProperty("beeps", beeps);
		json.addProperty("lights", lights);
		AureliaSettings.put(AureliaSettings.DOORS_CLOSING, json);
	}
}
