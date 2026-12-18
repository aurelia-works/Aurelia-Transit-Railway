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
		final UUID sender = serverPlayerEntity.getUuid();
		final int heldSeat = sitting && seat >= 0 && claimSeat(sender, serverPlayerEntity) ? seat : SeatClaims.NONE;
		// A rider who stands up still tells the seat mates on that vehicle, however far away, that the seat is free
		final long seatVehicleId = heldSeat == SeatClaims.NONE ? SeatClaims.SERVER.release(sender) : vehicleId;
		final PacketRidePose packet = new PacketRidePose(sender, sitting, vehicleId, car, heldSeat);
		final RidePoseAudience audience = new RidePoseAudience(SeatClaims.SERVER, serverPlayerEntity.getX(), serverPlayerEntity.getZ(), minecraftServer.getPlayerManager().getViewDistance(), seatVehicleId);
		final long now = System.currentTimeMillis();
		MinecraftServerHelper.iteratePlayers(serverPlayerEntity.getServerWorld(), otherPlayer -> audience.includes(otherPlayer.getUuid(), otherPlayer.getX(), otherPlayer.getZ(), now), otherPlayer -> Init.REGISTRY.sendPacketToClient(otherPlayer, packet));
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
