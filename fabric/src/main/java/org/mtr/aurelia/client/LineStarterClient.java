package org.mtr.aurelia.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import org.mtr.aurelia.depot.LineStarter;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.VehicleCar;
import org.mtr.mod.InitClient;
import org.mtr.mod.client.CustomResourceLoader;
import org.mtr.mod.packet.PacketFetchNetworkData;
import org.mtr.mod.resource.VehicleResource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Asks the server to start a line between the two nearest joined stations, and keeps its last answer. */
public final class LineStarterClient {

	/** Families whose cars are named {@code <family>_cab_1}, {@code _trailer} and {@code _cab_2}: a good first train, then a very short one. */
	private static final List<String> FAMILIES = List.of("sp1900_small", "sp1900_mini");

	private static boolean waiting;
	@Nullable
	private static LineStarter.Answer answer;

	private LineStarterClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(LineStarter.ANSWER, (client, handler, buf, response) -> {
			final LineStarter.Answer read = LineStarter.read(buf);
			client.execute(() -> {
				waiting = false;
				answer = read;
				if (read.outcome() == LineStarter.Outcome.STARTED) {
					// the Dashboard's copy does not know the new line yet
					InitClient.REGISTRY_CLIENT.sendPacketToServer(PacketFetchNetworkData.create());
				}
			});
		});
		ServerLeft.register(LineStarterClient::forget);
	}

	/** False on a server without this feature, and when the train's cars are not in the loaded resources. */
	public static boolean available() {
		return ClientPlayNetworking.canSend(LineStarter.ASK) && !trains().isEmpty();
	}

	public static void start() {
		final List<LineStarter.Train> trains = trains();
		if (ClientPlayNetworking.canSend(LineStarter.ASK) && !trains.isEmpty() && !waiting) {
			waiting = true;
			answer = null;
			ClientPlayNetworking.send(LineStarter.ASK, LineStarter.request(trains));
		}
	}

	public static void forget() {
		waiting = false;
		answer = null;
	}

	public static boolean waiting() {
		return waiting;
	}

	@Nullable
	public static LineStarter.Answer answer() {
		return answer;
	}

	/** The trains a new line may get, best first. */
	public static List<LineStarter.Train> trains() {
		final Map<String, VehicleCar> cars = new HashMap<>();
		CustomResourceLoader.iterateVehicles(TransportMode.TRAIN, vehicle -> cars.put(vehicle.getId(), car(vehicle)));
		final List<LineStarter.Train> trains = new ArrayList<>();
		for (final String family : FAMILIES) {
			final VehicleCar front = cars.get(family + "_cab_1");
			final VehicleCar middle = cars.get(family + "_trailer");
			final VehicleCar rear = cars.get(family + "_cab_2");
			if (front != null && middle != null && rear != null) {
				trains.add(new LineStarter.Train(front, middle, rear));
			}
		}
		return trains;
	}

	private static VehicleCar car(VehicleResource vehicle) {
		return new VehicleCar(vehicle.getId(), vehicle.getLength(), vehicle.getWidth(), vehicle.getBogie1Position(), vehicle.getBogie2Position(), vehicle.getCouplingPadding1(), vehicle.getCouplingPadding2());
	}
}
