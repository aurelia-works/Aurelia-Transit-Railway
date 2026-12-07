package org.mtr.aurelia.track;

import net.minecraft.server.MinecraftServer;
import org.mtr.core.Main;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.simulation.Simulator;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.mtr.mod.Init;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The server's read of the rails the core holds, for the track tools. MTR asks the core for rails by id only, and the
 * tools need the rails joined at a node, so this reads the simulator's own node map on the simulator thread (reached the
 * way {@code CouplingService} and {@code RouteControlRegen} reach it) and hands detached copies back on the server
 * thread. Nothing is changed here: changes still go to the core as MTR's connector sends them.
 */
public final class ServerRails {

	private static Field mainField;
	private static Field simulatorsField;
	private static boolean loggedMissingAccess;

	private ServerRails() {
	}

	/** Copies of every rail joined at {@code position}; null when the core can't be reached. Answered on the server thread. */
	public static void railsAt(MinecraftServer server, String dimension, Position position, Consumer<List<Rail>> callback) {
		withSimulator(server, dimension, simulator -> railsAt(simulator, position), callback);
	}

	/** Runs {@code onSimulator} on the core's thread and hands its answer (null if the core can't be reached) to {@code onServer} on the server thread. */
	public static <T> void withSimulator(MinecraftServer server, String dimension, Function<Simulator, T> onSimulator, Consumer<T> onServer) {
		final Simulator simulator = find(dimension);
		if (simulator == null) {
			server.execute(() -> onServer.accept(null));
			return;
		}
		simulator.run(() -> {
			T answer;
			try {
				answer = onSimulator.apply(simulator);
			} catch (RuntimeException e) {
				Init.LOGGER.error("[ATR] Track tool could not read the rails", e);
				answer = null;
			}
			final T finalAnswer = answer;
			server.execute(() -> onServer.accept(finalAnswer));
		});
	}

	/** Copies of every rail joined at {@code position}. Simulator thread only. */
	public static List<Rail> railsAt(Simulator simulator, Position position) {
		final List<Rail> rails = new ArrayList<>();
		final Object2ObjectOpenHashMap<Position, Rail> connected = simulator.positionsToRail.get(position);
		if (connected != null) {
			connected.values().forEach(rail -> {
				final Rail copy = RailJson.copy(rail);
				if (copy != null) {
					rails.add(copy);
				}
			});
		}
		return rails;
	}

	@SuppressWarnings("unchecked")
	@Nullable
	private static Simulator find(String dimension) {
		try {
			if (mainField == null) {
				mainField = Init.class.getDeclaredField("main");
				mainField.setAccessible(true);
			}
			if (simulatorsField == null) {
				simulatorsField = Main.class.getDeclaredField("simulators");
				simulatorsField.setAccessible(true);
			}
			final Main main = (Main) mainField.get(null);
			final Iterable<Simulator> simulators = main == null ? null : (Iterable<Simulator>) simulatorsField.get(main);
			if (simulators != null) {
				for (final Simulator simulator : simulators) {
					if (dimension.equals(simulator.dimension)) {
						return simulator;
					}
				}
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			if (!loggedMissingAccess) {
				loggedMissingAccess = true;
				Init.LOGGER.error("[ATR] Track tools could not reach the simulator", e);
			}
		}
		return null;
	}
}
