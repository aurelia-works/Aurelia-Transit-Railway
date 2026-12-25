package org.mtr.aurelia.client;

import com.aureliatransit.architecture.block.TicketVendingMachineBlock;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.mtr.aurelia.client.ui.AureliaFont;
import org.mtr.aurelia.client.screen.SeatBookingScreen;
import org.mtr.aurelia.ride.SeatBookingSync;
import org.mtr.aurelia.ride.SeatBookings;
import org.mtr.aurelia.ride.SeatNumbers;
import org.mtr.aurelia.ride.SeatSpots;
import org.mtr.core.data.PathData;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Station;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.tool.Utilities;
import org.mtr.core.tool.Vector;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectObjectImmutablePair;
import org.mtr.mod.client.MinecraftClientData;
import org.mtr.mod.client.VehicleRidingMovement;
import org.mtr.mod.data.VehicleExtension;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Seat booking on this client: the lines that take bookings and the booked seats, as the server last sent them
 * ({@link SeatBookingSync}). Drawn passengers leave booked seats free; on a booking line each seat shows its number, a booked
 * seat "Reserved", and each doorway its coach letter, near the player only. Tells the server when this player boards or
 * leaves a train they booked on. Gives the booking screen the trains due at a station.
 */
public final class SeatBookingClient {

	/** Seat numbers and coach letters are drawn for cars this close to the camera. */
	private static final double LABEL_DISTANCE = 16;
	/** Trains due at the station within this long are offered. */
	private static final long OFFER_MILLIS = 15 * 60_000L;
	/** Off a train this long counts as having left it, not a gangway or a stumble. */
	private static final int LEFT_TICKS = 100;
	private static final double CAR_FLOOR = 1;
	private static final float LABEL_SCALE = 0.02F;

	private static Set<String> lines = Set.of();
	private static Map<Seat, Held> booked = Map.of();
	private static long boardedVehicle;
	private static int offTicks;

	private SeatBookingClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(SeatBookingSync.SYNC, (client, handler, buf, response) -> {
			final Set<String> readLines = new HashSet<>();
			final int lineCount = buf.readVarInt();
			for (int i = 0; i < lineCount; i++) {
				readLines.add(buf.readString());
			}
			final Map<Seat, Held> readBooked = new HashMap<>();
			final int count = buf.readVarInt();
			for (int i = 0; i < count; i++) {
				final Seat seat = new Seat(buf.readLong(), buf.readVarInt(), buf.readVarInt());
				readBooked.put(seat, new Held(buf.readUuid(), buf.readBoolean()));
			}
			client.execute(() -> {
				lines = Set.copyOf(readLines);
				booked = Map.copyOf(readBooked);
			});
		});
		ServerLeft.register(() -> {
			lines = Set.of();
			booked = Map.of();
			boardedVehicle = 0;
		});
		ClientTickEvents.END_CLIENT_TICK.register(SeatBookingClient::tick);
		WorldRenderEvents.AFTER_ENTITIES.register(SeatBookingClient::render);
		PassengerSeats.booked = (vehicleId, car, seat) -> booked.containsKey(new Seat(vehicleId, car, seat));
		TicketVendingMachineBlock.seatBookingLines = () -> !lines.isEmpty();
		TicketVendingMachineBlock.openSeatBooking = pos -> MinecraftClient.getInstance().setScreen(new SeatBookingScreen(pos));
	}

	/** Booked by another player: the seat-taken message says reserved instead. */
	public static boolean reservedForOther(long vehicleId, int car, int seat) {
		final Held held = booked.get(new Seat(vehicleId, car, seat));
		final MinecraftClient client = MinecraftClient.getInstance();
		return held != null && client.player != null && !held.holder.equals(client.player.getUuid());
	}

	public static boolean lineOn(String routeName) {
		return lines.contains(SeatBookings.lineKey(routeName));
	}

	/**
	 * Trains on booking lines due at the station around {@code pos}, soonest first.
	 */
	public static List<Train> trainsAt(BlockPos pos) {
		final List<Train> trains = new ArrayList<>();
		final Station station = stationAt(pos);
		if (station == null || lines.isEmpty()) {
			return trains;
		}
		final Set<Long> platforms = new HashSet<>();
		for (final Platform platform : station.savedRails) {
			platforms.add(platform.getId());
		}
		for (final VehicleExtension vehicle : MinecraftClientData.getInstance().vehicles) {
			final String routeName = vehicle.vehicleExtraData.getThisRouteName();
			if (!lineOn(routeName)) {
				continue;
			}
			final long eta = millisTo(vehicle, platforms);
			if (eta >= 0 && eta <= OFFER_MILLIS) {
				trains.add(new Train(vehicle.getId(), SeatBookings.lineKey(routeName), org.mtr.aurelia.announce.StationName.of(org.mtr.aurelia.announce.StationName.routeName(routeName)).english(),
						org.mtr.aurelia.announce.StationName.of(vehicle.vehicleExtraData.getThisRouteDestination()).english(), eta, vehicle.vehicleExtraData.immutableVehicleCars.size()));
			}
		}
		trains.sort(Comparator.comparingLong(Train::etaMillis));
		return trains;
	}

	/**
	 * A coach's seats, by number, or empty while the train is out of sight or its models are loading.
	 */
	public static List<SeatChoice> seats(long vehicleId, int car) {
		final List<SeatChoice> choices = new ArrayList<>();
		final VehicleExtension vehicle = vehicle(vehicleId);
		if (vehicle == null || car < 0 || car >= vehicle.vehicleExtraData.immutableVehicleCars.size()) {
			return choices;
		}
		final List<SeatSpots.Spot> spots = RideSeats.spots(vehicle, vehicle.vehicleExtraData.immutableVehicleCars.get(car), car, vehicle.vehicleExtraData.immutableVehicleCars.size());
		final int[] numbers = SeatNumbers.of(spots);
		final MinecraftClient client = MinecraftClient.getInstance();
		for (int i = 0; i < spots.size(); i++) {
			final SeatSpots.Spot spot = spots.get(i);
			final Held held = booked.get(new Seat(vehicleId, car, spot.index()));
			choices.add(new SeatChoice(spot.index(), numbers[i], held != null, held != null && client.player != null && held.holder.equals(client.player.getUuid()), spot.x(), spot.z(), spot.facingX(), spot.facingZ()));
		}
		choices.sort(Comparator.comparingInt(SeatChoice::number));
		return choices;
	}

	public static void book(Train train, int car, SeatChoice seat) {
		final PacketByteBuf buf = PacketByteBufs.create();
		buf.writeLong(train.vehicleId());
		buf.writeVarInt(car);
		buf.writeVarInt(seat.index());
		buf.writeString(train.lineKey(), SeatBookingSync.TRAIN_MAX);
		buf.writeString(clip(Text.translatable("gui.aurelia.booking.ticket", SeatBookings.coachLetter(car), seat.number()).getString(), SeatBookingSync.LABEL_MAX), SeatBookingSync.LABEL_MAX);
		buf.writeString(clip(Text.translatable("gui.aurelia.booking.train", train.line(), train.destination()).getString(), SeatBookingSync.TRAIN_MAX), SeatBookingSync.TRAIN_MAX);
		ClientPlayNetworking.send(SeatBookingSync.BOOK, buf);
	}

	private static void tick(MinecraftClient client) {
		if (client.player == null || booked.isEmpty() && boardedVehicle == 0) {
			return;
		}
		final long riding = VehicleRidingMovement.aureliaRidingVehicleId();
		if (riding != 0 && riding != boardedVehicle && holdsSeatOn(client.player.getUuid(), riding)) {
			if (boardedVehicle != 0) {
				ride(false, boardedVehicle);
			}
			boardedVehicle = riding;
			offTicks = 0;
			ride(true, riding);
		} else if (boardedVehicle != 0) {
			// A gangway reads as not riding for a moment, so only a while off the train counts as leaving it
			offTicks = VehicleRidingMovement.isRiding(boardedVehicle) ? 0 : offTicks + 1;
			if (offTicks >= LEFT_TICKS) {
				ride(false, boardedVehicle);
				boardedVehicle = 0;
			}
		}
	}

	private static boolean holdsSeatOn(UUID player, long vehicleId) {
		for (final Map.Entry<Seat, Held> entry : booked.entrySet()) {
			if (entry.getKey().vehicleId == vehicleId && entry.getValue().holder.equals(player)) {
				return true;
			}
		}
		return false;
	}

	private static void ride(boolean boarded, long vehicleId) {
		final PacketByteBuf buf = PacketByteBufs.create();
		buf.writeBoolean(boarded);
		buf.writeLong(vehicleId);
		ClientPlayNetworking.send(SeatBookingSync.RIDE, buf);
	}

	/** Seat numbers, "Reserved" and coach letters, as small labels facing the camera, in cars near the player. */
	private static void render(WorldRenderContext context) {
		final VertexConsumerProvider consumers = context.consumers();
		if (lines.isEmpty() || consumers == null || context.matrixStack() == null) {
			return;
		}
		final Vec3d camera = context.camera().getPos();
		final TextRenderer textRenderer = AureliaFont.ui();
		final MatrixStack matrices = context.matrixStack();
		final double[] at = new double[2];
		for (final VehicleExtension vehicle : MinecraftClientData.getInstance().vehicles) {
			if (!lineOn(vehicle.vehicleExtraData.getThisRouteName())) {
				continue;
			}
			final ObjectArrayList<ObjectObjectImmutablePair<VehicleCar, ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>>>> cars = vehicle.getVehicleCarsAndPositions();
			for (int car = 0; car < cars.size(); car++) {
				final PassengerSeats.Car seats = near(vehicle, cars, car, camera);
				if (seats == null) {
					continue;
				}
				final String letter = SeatBookings.coachLetter(car);
				final double[] doorways = seats.doorways();
				for (int i = 0; i + 1 < doorways.length; i += 2) {
					seats.toWorld(doorways[i], doorways[i + 1], at);
					label(matrices, consumers, textRenderer, context, camera, at[0], seats.y() + CAR_FLOOR + 2.1, at[1], Text.literal(letter), 0xFFFFD24A, 1.6F);
				}
				final int[] numbers = SeatNumbers.of(seats.spots());
				for (int i = 0; i < seats.spots().size(); i++) {
					final SeatSpots.Spot spot = seats.spots().get(i);
					// Over the seat's back: the back is behind the way it faces
					seats.toWorld(spot.x() - spot.facingX() * 0.3, spot.z() - spot.facingZ() * 0.3, at);
					final double y = seats.y() + spot.maxY() + 0.2;
					label(matrices, consumers, textRenderer, context, camera, at[0], y, at[1], Text.literal(Integer.toString(numbers[i])), 0xFFFFFFFF, 1);
					if (booked.containsKey(new Seat(vehicle.getId(), car, spot.index()))) {
						label(matrices, consumers, textRenderer, context, camera, at[0], y - 0.2, at[1], Text.translatable("gui.aurelia.booking.reserved"), 0xFFFF8A3D, 0.8F);
					}
				}
			}
		}
	}

	@Nullable
	private static PassengerSeats.Car near(VehicleExtension vehicle, ObjectArrayList<ObjectObjectImmutablePair<VehicleCar, ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>>>> cars, int car, Vec3d camera) {
		final ObjectArrayList<ObjectObjectImmutablePair<Vector, Vector>> bogies = cars.get(car).right();
		if (bogies == null || bogies.isEmpty() || bogies.get(0).left() == null) {
			return null;
		}
		final Vector bogie = bogies.get(0).left();
		final double reach = LABEL_DISTANCE + cars.get(car).left().getLength();
		if (Math.abs(bogie.x - camera.x) > reach || Math.abs(bogie.y - camera.y) > LABEL_DISTANCE || Math.abs(bogie.z - camera.z) > reach) {
			return null;
		}
		return PassengerSeats.car(vehicle, cars, car);
	}

	private static void label(MatrixStack matrices, VertexConsumerProvider consumers, TextRenderer textRenderer, WorldRenderContext context, Vec3d camera, double x, double y, double z, Text text, int color, float size) {
		final double dx = x - camera.x;
		final double dy = y - camera.y;
		final double dz = z - camera.z;
		if (dx * dx + dy * dy + dz * dz > LABEL_DISTANCE * LABEL_DISTANCE) {
			return;
		}
		matrices.push();
		matrices.translate(dx, dy, dz);
		matrices.multiply(context.camera().getRotation());
		final float scale = LABEL_SCALE * size;
		matrices.scale(-scale, -scale, scale);
		textRenderer.draw(text, -textRenderer.getWidth(text) / 2F, 0, color, false, matrices.peek().getPositionMatrix(), consumers, TextRenderer.TextLayerType.NORMAL, 0x60000000, LightmapTextureManager.MAX_LIGHT_COORDINATE);
		matrices.pop();
	}

	@Nullable
	private static Station stationAt(BlockPos pos) {
		final Position position = new Position(pos.getX(), pos.getY(), pos.getZ());
		for (final Station station : MinecraftClientData.getInstance().stations) {
			if (station.inArea(position)) {
				return station;
			}
		}
		return null;
	}

	@Nullable
	private static VehicleExtension vehicle(long vehicleId) {
		for (final VehicleExtension vehicle : MinecraftClientData.getInstance().vehicles) {
			if (vehicle.getId() == vehicleId) {
				return vehicle;
			}
		}
		return null;
	}

	/** Milliseconds until the train's front reaches a stop at one of {@code platforms}, 0 when there, -1 when it does not stop there. */
	private static long millisTo(VehicleExtension vehicle, Set<Long> platforms) {
		final List<PathData> path = vehicle.vehicleExtraData.immutablePath;
		final double head = vehicle.getRailProgress();
		for (int i = Math.max(0, Utilities.getIndexFromConditionalList(path, head)); i < path.size(); i++) {
			final PathData pathData = path.get(i);
			if (pathData.getSavedRailBaseId() != 0 && platforms.contains(pathData.getSavedRailBaseId()) && pathData.getEndDistance() >= head - 2) {
				final double remaining = Math.max(0, pathData.getEndDistance() - head);
				final double speed = vehicle.getSpeed();
				return remaining < 2 ? 0 : speed > 1.0E-4 ? Math.round(remaining / speed) : Long.MAX_VALUE;
			}
		}
		return -1;
	}

	private static String clip(String text, int max) {
		return text.length() <= max ? text : text.substring(0, max);
	}

	/**
	 * A train the booking screen offers.
	 *
	 * @param lineKey the line's switch key, sent with the booking
	 */
	public record Train(long vehicleId, String lineKey, String line, String destination, long etaMillis, int cars) {
	}

	/** A seat with its place in the coach: {@code x} across, {@code z} towards the back, and the way it faces. */
	public record SeatChoice(int index, int number, boolean booked, boolean mine, double x, double z, double facingX, double facingZ) {
	}

	private record Seat(long vehicleId, int car, int seat) {
	}

	private record Held(UUID holder, boolean aboard) {
	}
}
