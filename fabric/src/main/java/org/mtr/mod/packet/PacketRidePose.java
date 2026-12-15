package org.mtr.mod.packet;

import org.mtr.aurelia.client.RideClient;
import org.mtr.aurelia.ride.RidePoseAudience;
import org.mtr.aurelia.ride.SeatClaims;
import org.mtr.mapping.holder.MinecraftServer;
import org.mtr.mapping.holder.ServerPlayerEntity;
import org.mtr.mapping.mapper.MinecraftServerHelper;
import org.mtr.mapping.registry.PacketHandler;
import org.mtr.mapping.tool.PacketBufferReceiver;
import org.mtr.mapping.tool.PacketBufferSender;
import org.mtr.mod.Init;
import org.mtr.mod.engine.ClientSubscriptions;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A player sits or stands while riding. Client to server: the sender's pose (the uuid sent is ignored; the server uses
 * the sender's own). Server to client: one player's pose, for the players in that world who can see them or sit on the same
 * vehicle ({@link RidePoseAudience}).
 * <p>
 * Seats: the fields after the pose name the seat the rider holds (vehicle, car and seat index, or {@link SeatClaims#NONE}).
 * The server keeps one rider per seat; a rider asking for a held seat gets their own pose back with {@link SeatClaims#DENIED}.
 */
public final class PacketRidePose extends PacketHandler {

	// Only the Minecraft server thread accesses this. Remember the last broadcast world:
	// Fabric's AFTER_PLAYER_CHANGE_WORLD runs after the native player has already moved.
	private static final Map<UUID, Sitting> SITTING = new HashMap<>();

	private final UUID uuid;
	private final boolean sitting;
	private final long vehicleId;
	private final int car;
	private final int seat;

	public PacketRidePose(PacketBufferReceiver packetBufferReceiver) {
		uuid = new UUID(packetBufferReceiver.readLong(), packetBufferReceiver.readLong());
		sitting = packetBufferReceiver.readBoolean();
		vehicleId = packetBufferReceiver.readLong();
		car = packetBufferReceiver.readInt();
		seat = packetBufferReceiver.readInt();
	}

	public PacketRidePose(UUID uuid, boolean sitting) {
		this(uuid, sitting, 0, 0, SeatClaims.NONE);
	}

	public PacketRidePose(UUID uuid, boolean sitting, long vehicleId, int car, int seat) {
		this.uuid = uuid;
		this.sitting = sitting;
		this.vehicleId = vehicleId;
		this.car = car;
		this.seat = seat;
	}

	@Override
	public void write(PacketBufferSender packetBufferSender) {
		packetBufferSender.writeLong(uuid.getMostSignificantBits());
		packetBufferSender.writeLong(uuid.getLeastSignificantBits());
		packetBufferSender.writeBoolean(sitting);
		packetBufferSender.writeLong(vehicleId);
		packetBufferSender.writeInt(car);
		packetBufferSender.writeInt(seat);
	}

	@Override
	public void runServer(MinecraftServer minecraftServer, ServerPlayerEntity serverPlayerEntity) {
		if (!ClientSubscriptions.isCurrent(minecraftServer.data, serverPlayerEntity.data)) {
			return;
		}
		final UUID sender = serverPlayerEntity.getUuid();
		if (sitting) {
			SITTING.put(sender, new Sitting(serverPlayerEntity.data, serverPlayerEntity.getServerWorld()));
		} else {
			SITTING.remove(sender);
		}
		final int heldSeat = sitting && seat >= 0 && claimSeat(sender, serverPlayerEntity) ? seat : SeatClaims.NONE;
		// A rider who stands up still tells the seat mates on that vehicle, however far away, that the seat is free
		final long seatVehicleId = heldSeat == SeatClaims.NONE ? SeatClaims.SERVER.release(sender) : vehicleId;
		final PacketRidePose packet = new PacketRidePose(sender, sitting, vehicleId, car, heldSeat);
		final RidePoseAudience audience = new RidePoseAudience(SeatClaims.SERVER, serverPlayerEntity.getX(), serverPlayerEntity.getZ(), minecraftServer.getPlayerManager().getViewDistance(), seatVehicleId);
		final long now = System.currentTimeMillis();
		MinecraftServerHelper.iteratePlayers(serverPlayerEntity.getServerWorld(), otherPlayer -> audience.includes(otherPlayer.getUuid(), otherPlayer.getX(), otherPlayer.getZ(), now), otherPlayer -> Init.REGISTRY.sendPacketToClient(otherPlayer, packet));
	}

	/** End the last observed sitting pose for this actor, not a later actor with the same UUID. */
	public static void retire(net.minecraft.server.network.ServerPlayerEntity departed) {
		final UUID uuid = departed.getUuid();
		final Sitting previous = SITTING.get(uuid);
		if (previous != null && previous.player() == departed) {
			forget(uuid, previous);
		}
	}

	/** A new login precedes any of that connection's seat packets. */
	public static void resetOnJoin(UUID uuid) {
		final Sitting previous = SITTING.get(uuid);
		if (previous != null) {
			forget(uuid, previous);
		}
	}

	public static void resetOnServerStop() {
		SITTING.keySet().forEach(SeatClaims.SERVER::release);
		SITTING.clear();
	}

	private static void forget(UUID uuid, Sitting previous) {
		SITTING.remove(uuid);
		SeatClaims.SERVER.release(uuid);
		final var standing = new PacketRidePose(uuid, false);
		// Only terminal events of players who sent a sitting pose do this, once. Former
		// nearby viewers and distant seat mates can both be in this old dimension.
		MinecraftServerHelper.iteratePlayers(previous.world(), player -> {
			if (player.data != previous.player()) {
				Init.REGISTRY.sendPacketToClient(player, standing);
			}
		});
	}

	private record Sitting(net.minecraft.server.network.ServerPlayerEntity player, org.mtr.mapping.holder.ServerWorld world) {
	}

	@Override
	public void runClient() {
		RideClient.setOther(uuid, sitting, vehicleId, car, seat);
	}

	private boolean claimSeat(UUID sender, ServerPlayerEntity serverPlayerEntity) {
		if (SeatClaims.SERVER.claim(sender, vehicleId, car, seat, System.currentTimeMillis())) {
			return true;
		}
		Init.REGISTRY.sendPacketToClient(serverPlayerEntity, new PacketRidePose(sender, sitting, vehicleId, car, SeatClaims.DENIED));
		return false;
	}
}
