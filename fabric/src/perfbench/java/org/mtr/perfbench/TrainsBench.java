package org.mtr.perfbench;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.tool.Vector;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.data.VehicleExtension;
import org.mtr.mod.resource.VehicleResource;
import org.mtr.mod.render.MtrFrameStats;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * The trains-and-tracks bench (perfbench only, never shipped): {@code ./gradlew :fabric:runPerfbench}. Builds
 * {@link BenchScene} once in its own copy of the bench world, waits until its ten 12-car trains stand at their platforms,
 * then flies the same camera path every run, shader pack on and off, and writes perfbench.txt: frame time (mean and 1% low),
 * MTR render time, and the train cars and rail pieces queued per frame. Closes the game when done.
 * <p>
 * Everything that would change the numbers between runs is fixed here: Minecraft's view distance (12 chunks), no frame cap
 * and no vsync, noon and clear weather at every stop, spectator mode, and the camera positions.
 */
final class TrainsBench {

	private static final Logger LOGGER = LoggerFactory.getLogger("ATR trains bench");
	private static final int SECONDS = 20;
	private static final int VIEW_CHUNKS = 12;
	/** Time for the world to load and the bench world's own trains to show (the first run takes its car type from them). */
	private static final int START_TICKS = 30 * SECONDS;
	private static final int WALL_TICKS = 5 * SECONDS;
	private static final int PARK_TIMEOUT_TICKS = 8 * 60 * SECONDS;
	private static final int PARKED_CHECKS = 5;
	private static final int SETTLE_TICKS = 6 * SECONDS;
	/** A shader pack switch recompiles the pack; give it longer before measuring. */
	private static final int SHADER_SETTLE_TICKS = 15 * SECONDS;
	/** {@code -Datr.perfbench.hands=true} compares holding a rail connector with empty hands instead of a shader pack with none. */
	private static final boolean HANDS = Boolean.getBoolean("atr.perfbench.hands");
	/** {@code -Datr.perfbench.pictures=true} saves a picture at the end of each view, to compare how two builds look. */
	private static final boolean PICTURES = Boolean.getBoolean("atr.perfbench.pictures");
	private static final int SAMPLE_TICKS = (HANDS ? 6 : 10) * SECONDS;
	private static final String MARKER = "atr_bench_scene.txt";

	/** A camera stop: eye and the point it looks at, relative to the scene anchor. */
	private record Stop(String name, double x, double y, double z, double lookX, double lookY, double lookZ) {
	}

	private record Step(boolean shaders, Stop stop) {
	}

	/**
	 * North: the six front lines, the wall and the two lines behind it. South: the two lines behind the first stop, the rest
	 * behind the camera. East: along the tracks. High: the whole scene from above.
	 */
	private static final List<Stop> STOPS = List.of(
			new Stop("north", 0, 6, -24, 40, 2, 30),
			new Stop("south", 0, 6, -24, 40, 2, -80),
			new Stop("east", 0, 6, -24, 300, 2, -24),
			new Stop("high", 0, 80, -60, 60, 0, 20)
	);
	/** Bare track close by, only for pictures: a bend that climbs, from above, from below and along it. */
	private static final List<Stop> TRACK_STOPS = List.of(
			new Stop("track-above", 8, 16, -84, 24, 3, -98),
			new Stop("track-below", 20, -8, -84, 24, 3, -100),
			new Stop("track-along", -6, 3, -90, 20, 2, -92),
			new Stop("track-far", -20, 30, -50, 24, 3, -100)
	);
	/** Eyes above the first node of the one-way rail, looking at it with its other node picked: the flashing preview lies over that rail. Three pictures, for three moments of the flash. */
	private static final List<Stop> PREVIEW_STOPS = List.of(
			new Stop("preview-1", -2, 0.88, -83.5, 0.5, -1.57, -83.5),
			new Stop("preview-2", -2, 0.88, -83.5, 0.5, -1.57, -83.5),
			new Stop("preview-3", -2, 0.88, -83.5, 0.5, -1.57, -83.5)
	);
	/** {@code -Datr.perfbench.stops=preview} keeps only the stops whose name starts so. */
	private static final String ONLY_STOPS = System.getProperty("atr.perfbench.stops", "");

	private enum Phase {START, WALL, BUILD, PARK, STEPS, DONE}

	private final List<Step> steps = new ArrayList<>();
	private final List<String> results = new ArrayList<>();
	private Phase phase = Phase.START;
	private int ticks;
	private int phaseTicks;
	private long anchorX;
	private long anchorZ;
	private double trainLength;
	private volatile String buildResult;
	private volatile boolean built;
	private int parkedChecks;
	private int stepIndex;
	private int stepTicks;
	private int settleTicks;
	private boolean sampling;
	private long lastFrame;
	private final List<Long> frameNanos = new ArrayList<>();
	private double mtrSum;
	private double drawSum;
	private double carSum;
	private double pieceSum;
	private int statCount;

	void register() {
		for (final boolean shaders : new boolean[]{true, false}) {
			for (final Stop stop : STOPS) {
				steps.add(new Step(shaders, stop));
			}
			if (PICTURES) {
				for (final Stop stop : TRACK_STOPS) {
					steps.add(new Step(shaders, stop));
				}
				if (HANDS && shaders) {
					for (final Stop stop : PREVIEW_STOPS) {
						steps.add(new Step(true, stop));
					}
				}
			}
		}
		steps.removeIf(step -> !step.stop().name().startsWith(ONLY_STOPS));
		WorldRenderEvents.END.register(context -> {
			final long now = System.nanoTime();
			if (sampling && lastFrame != 0) {
				frameNanos.add(now - lastFrame);
			}
			lastFrame = now;
		});
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
	}

	private void tick(MinecraftClient client) {
		if (client.player == null || client.world == null || phase == Phase.DONE) {
			return;
		}
		ticks++;
		phaseTicks++;
		switch (phase) {
			case START -> {
				if (ticks >= START_TICKS) {
					start(client);
				}
			}
			case WALL -> {
				if (phaseTicks >= WALL_TICKS) {
					wall(client);
				}
			}
			case BUILD -> {
				if (buildResult != null) {
					results.add("Scene build failed: " + buildResult);
					finish(client);
				} else if (built) {
					next(Phase.PARK);
				}
			}
			case PARK -> park(client);
			case STEPS -> step(client);
			default -> {
			}
		}
	}

	private void next(Phase next) {
		phase = next;
		phaseTicks = 0;
	}

	/** Fixes the settings that move the numbers, picks the anchor and flies to the first stop. */
	private void start(MinecraftClient client) {
		client.options.getViewDistance().setValue(VIEW_CHUNKS);
		client.options.getMaxFps().setValue(260);
		client.options.getEnableVsync().setValue(false);
		final String anchor = System.getProperty("atr.perfbench.anchor");
		if (anchor != null) {
			final String[] parts = anchor.split(",");
			anchorX = Long.parseLong(parts[0].strip());
			anchorZ = Long.parseLong(parts[1].strip());
		} else {
			// 4000 blocks south of spawn: away from the bench world's own city and its trains, the same place every run
			anchorX = client.world.getLevelProperties().getSpawnX();
			anchorZ = client.world.getLevelProperties().getSpawnZ() + 4000L;
		}
		command(client, "gamemode spectator");
		command(client, "clear @s"); // a rail item in the saved player's hand draws every rail in colour
		client.player.getInventory().selectedSlot = 0;
		command(client, "weather clear 1000000");
		command(client, "time set 6000");
		command(client, String.format(Locale.ROOT, "forceload add %d %d %d %d", anchorX + BenchScene.WALL_X1, anchorZ + BenchScene.WALL_Z1, anchorX + BenchScene.WALL_X2, anchorZ + BenchScene.WALL_Z2));
		teleport(client, STOPS.get(0));

		final Path marker = marker(client);
		if (marker != null && Files.exists(marker)) {
			try {
				trainLength = Double.parseDouble(Files.readString(marker, StandardCharsets.UTF_8).strip());
				built = true;
			} catch (IOException | NumberFormatException e) {
				LOGGER.warn("Could not read {}; building the scene again", marker, e);
			}
		}
		results.add(String.format(Locale.ROOT, "Trains and tracks scene at %d %d %d, view distance %d chunks, %s", anchorX, BenchScene.TRACK_Y, anchorZ, VIEW_CHUNKS, built ? "scene already built" : "building the scene"));
		next(Phase.WALL);
	}

	/** The hill, every run (filling stone over stone changes nothing), then the scene the first time. */
	private void wall(MinecraftClient client) {
		final long y = BenchScene.TRACK_Y;
		command(client, String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:stone", anchorX + BenchScene.WALL_X1, y + BenchScene.WALL_Y1, anchorZ + BenchScene.WALL_Z1, anchorX + BenchScene.WALL_X2, y + BenchScene.WALL_Y2, anchorZ + BenchScene.WALL_Z2));
		command(client, String.format(Locale.ROOT, "forceload remove %d %d %d %d", anchorX + BenchScene.WALL_X1, anchorZ + BenchScene.WALL_Z1, anchorX + BenchScene.WALL_X2, anchorZ + BenchScene.WALL_Z2));
		if (built) {
			next(Phase.PARK);
			return;
		}
		final VehicleCar template = template();
		final MinecraftServer server = client.getServer();
		if (template == null || server == null) {
			results.add(template == null ? "No train in the bench world to copy a car type from; nothing measured." : "No integrated server; nothing measured.");
			finish(client);
			return;
		}
		trainLength = template.getLength() * BenchScene.CARS;
		results.add(String.format(Locale.ROOT, "Car type %s, %.1f m long, %d cars per train", template.getVehicleId(), template.getLength(), BenchScene.CARS));
		BenchScene.build(server, anchorX, anchorZ, template, failure -> {
			if (failure == null) {
				final Path marker = marker(client);
				if (marker != null) {
					try {
						Files.writeString(marker, String.valueOf(trainLength), StandardCharsets.UTF_8);
					} catch (IOException e) {
						LOGGER.warn("Could not write {}", marker, e);
					}
				}
				built = true;
			} else {
				buildResult = failure;
			}
		});
		next(Phase.BUILD);
	}

	/**
	 * One car type for the scene: -Datr.perfbench.car names one, else the first car of the first train in view. A world with
	 * no train in view (a fresh copy of ATU Test) takes the car from the loaded resources instead: the named one, else the
	 * first train type.
	 */
	@Nullable
	private static VehicleCar template() {
		final String wanted = System.getProperty("atr.perfbench.car");
		for (final VehicleExtension vehicle : MinecraftClientData.getInstance().vehicles) {
			for (final VehicleCar car : vehicle.vehicleExtraData.immutableVehicleCars) {
				if (wanted == null || wanted.equals(car.getVehicleId())) {
					return car;
				}
			}
		}
		final VehicleResource[] found = new VehicleResource[1];
		if (wanted != null) {
			CustomResourceLoader.getVehicleById(TransportMode.TRAIN, wanted, pair -> found[0] = pair.left());
		} else {
			CustomResourceLoader.iterateVehicles(TransportMode.TRAIN, resource -> {
				if (found[0] == null) {
					found[0] = resource;
				}
			});
		}
		final VehicleResource resource = found[0];
		return resource == null ? null : new VehicleCar(resource.getId(), resource.getLength(), resource.getWidth(), resource.getBogie1Position(),
				resource.getBogie2Position(), resource.getCouplingPadding1(), resource.getCouplingPadding2());
	}

	/** Waits until the ten trains stand at their platforms, checked once a second. */
	private void park(MinecraftClient client) {
		if (phaseTicks % SECONDS != 0) {
			return;
		}
		final int parked = parkedTrains();
		parkedChecks = parked >= BenchScene.LINES ? parkedChecks + 1 : 0;
		final boolean timedOut = phaseTicks >= PARK_TIMEOUT_TICKS;
		if (parkedChecks >= PARKED_CHECKS || timedOut) {
			results.add(String.format(Locale.ROOT, "%d of %d trains standing at their platforms%s", parked, BenchScene.LINES, timedOut ? " (gave up waiting after 8 minutes)" : ""));
			stepIndex = 0;
			startStep(client);
			next(Phase.STEPS);
		}
	}

	/** Scene trains that stand still east of the sidings, so at their platforms. */
	private int parkedTrains() {
		final double sidingEast = anchorX + BenchScene.sidingEast(trainLength);
		int parked = 0;
		for (final VehicleExtension vehicle : MinecraftClientData.getInstance().vehicles) {
			final var cars = vehicle.getVehicleCarsAndPositions();
			if (cars.isEmpty() || cars.get(0).right().isEmpty()) {
				continue;
			}
			final Vector position = cars.get(0).right().get(0).left();
			final boolean inScene = Math.abs(position.y - BenchScene.TRACK_Y) < 4 && position.z > anchorZ - 60 && position.z < anchorZ + 70 && position.x > sidingEast;
			if (inScene && vehicle.getSpeed() == 0) {
				parked++;
			}
		}
		return parked;
	}

	private void startStep(MinecraftClient client) {
		final Step step = steps.get(stepIndex);
		final boolean switching = stepIndex == 0 || steps.get(stepIndex - 1).shaders() != step.shaders();
		if (switching) {
			if (HANDS) {
				command(client, step.shaders() ? "item replace entity @s hotbar.0 with mtr:rail_connector_80" : "clear @s");
			} else {
				PerfBench.shaders(step.shaders());
			}
		}
		if (step.stop().name().startsWith("preview")) {
			for (final long x : new long[]{anchorX, anchorX + 40}) {
				command(client, String.format(Locale.ROOT, "setblock %d %d %d mtr:rail[facing=false,is_connected=true]", x, BenchScene.TRACK_Y, anchorZ - 84));
			}
			command(client, String.format(Locale.ROOT, "item replace entity @s hotbar.0 with mtr:rail_connector_160{pos:%dL,transport_mode:\"TRAIN\"}", net.minecraft.util.math.BlockPos.asLong((int) anchorX + 40, BenchScene.TRACK_Y, (int) anchorZ - 84)));
		}
		settleTicks = switching && !HANDS ? SHADER_SETTLE_TICKS : SETTLE_TICKS;
		stepTicks = 0;
		command(client, "time set 6000");
		teleport(client, step.stop());
	}

	private void step(MinecraftClient client) {
		stepTicks++;
		if (stepTicks == settleTicks) {
			sampling = true;
			frameNanos.clear();
			mtrSum = 0;
			drawSum = 0;
			carSum = 0;
			pieceSum = 0;
			statCount = 0;
		} else if (stepTicks > settleTicks) {
			if ((stepTicks - settleTicks) % SECONDS == 0 && MtrFrameStats.INSTANCE.hasResult()) {
				mtrSum += MtrFrameStats.INSTANCE.mtrMillisPerFrame();
				drawSum += MtrFrameStats.INSTANCE.drawsPerFrame();
				carSum += MtrFrameStats.INSTANCE.carsPerFrame();
				pieceSum += MtrFrameStats.INSTANCE.railPiecesPerFrame();
				statCount++;
			}
			if (stepTicks >= settleTicks + SAMPLE_TICKS) {
				sampling = false;
				results.add(line(steps.get(stepIndex)));
				if (PICTURES) {
					final Step done = steps.get(stepIndex);
					net.minecraft.client.util.ScreenshotRecorder.saveScreenshot(client.runDirectory, "bench-" + (done.shaders() ? "on-" : "off-") + done.stop().name().strip() + ".png", client.getFramebuffer(), message -> {
					});
				}
				stepIndex++;
				if (stepIndex >= steps.size()) {
					finish(client);
				} else {
					startStep(client);
				}
			}
		}
	}

	private String line(Step step) {
		final long[] nanos = frameNanos.stream().mapToLong(Long::longValue).toArray();
		Arrays.sort(nanos);
		double total = 0;
		for (final long frame : nanos) {
			total += frame;
		}
		final double meanMillis = nanos.length == 0 ? 0 : total / nanos.length / 1e6;
		// 1% low: the mean of the slowest 1% of frames, as frames per second
		final int worst = Math.max(1, nanos.length / 100);
		double worstTotal = 0;
		for (int i = Math.max(0, nanos.length - worst); i < nanos.length; i++) {
			worstTotal += nanos[i];
		}
		final double worstMillis = nanos.length == 0 ? 0 : worstTotal / Math.min(worst, nanos.length) / 1e6;
		final int stats = Math.max(1, statCount);
		return String.format(Locale.ROOT, "%-11s %-5s: %6.2f ms/frame (%6.1f fps), 1%% low %6.2f ms (%6.1f fps), MTR %5.2f ms/frame, %5.0f cars/frame, %6.0f rail pieces/frame, %5.0f MTR draws/frame, %d frames",
				HANDS ? step.shaders() ? "holding" : "empty hands" : step.shaders() ? "shaders on" : "shaders off", step.stop().name(), meanMillis, meanMillis == 0 ? 0 : 1000 / meanMillis, worstMillis, worstMillis == 0 ? 0 : 1000 / worstMillis,
				mtrSum / stats, carSum / stats, pieceSum / stats, drawSum / stats, nanos.length);
	}

	private void teleport(MinecraftClient client, Stop stop) {
		final double y = BenchScene.TRACK_Y;
		command(client, String.format(Locale.ROOT, "tp @s %.2f %.2f %.2f facing %.2f %.2f %.2f", anchorX + stop.x(), y + stop.y(), anchorZ + stop.z(), anchorX + stop.lookX(), y + stop.lookY(), anchorZ + stop.lookZ()));
	}

	private static void command(MinecraftClient client, String command) {
		if (client.player != null) {
			client.player.networkHandler.sendCommand(command);
		}
	}

	@Nullable
	private static Path marker(MinecraftClient client) {
		final MinecraftServer server = client.getServer();
		return server == null ? null : server.getSavePath(WorldSavePath.ROOT).resolve(MARKER);
	}

	private void finish(MinecraftClient client) {
		phase = Phase.DONE;
		try {
			Files.write(Path.of("perfbench.txt"), results, StandardCharsets.UTF_8);
		} catch (IOException e) {
			LOGGER.error("Could not write perfbench.txt", e);
		}
		LOGGER.info("Trains bench done: {} lines in perfbench.txt", results.size());
		client.scheduleStop();
	}
}
