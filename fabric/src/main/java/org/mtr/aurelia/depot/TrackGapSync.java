package org.mtr.aurelia.depot;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import org.mtr.aurelia.dashboard.DashboardPackets;
import org.mtr.aurelia.track.ServerRails;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Route;
import org.mtr.core.data.SavedRailBase;
import org.mtr.core.data.Siding;
import org.mtr.core.data.TransportMode;
import org.mtr.core.simulation.Simulator;
import org.mtr.mapping.holder.World;
import org.mtr.mod.Init;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Answers "where does the track stop?" for a depot whose last path generation failed. The client only holds the rails
 * near the player, so the server looks, and only when a player who may edit depots asks.
 */
public final class TrackGapSync {

	public static final Identifier ASK = new Identifier("mtr", "atr_track_gap_ask");
	public static final Identifier ANSWER = new Identifier("mtr", "atr_track_gap");

	private TrackGapSync() {
	}

	/** @param siding the siding whose trains are cut off, or empty when it is between two stops of the route */
	public record Answer(long depotId, String siding, TrackGap.Result gap) {
	}

	/** Trains stand still while the simulation thread searches, so a depot with many sidings on a huge railway is given up after this. */
	private static final long MAX_LOOK_NANOS = 250_000_000L;

	public static void registerServer() {
		ServerPlayNetworking.registerGlobalReceiver(ASK, (server, player, handler, buf, response) -> {
			final long depotId = buf.readLong();
			server.execute(() -> answer(player, depotId));
		});
	}

	/** Client: asks about one depot. */
	public static PacketByteBuf request(long depotId) {
		final PacketByteBuf buf = PacketByteBufs.create();
		buf.writeLong(depotId);
		return buf;
	}

	/** Client: reads the server's answer after the depot's id; null when the server does not know the depot or cannot tell. */
	@Nullable
	public static Answer read(PacketByteBuf buf, long depotId) {
		if (!buf.readBoolean()) {
			return null;
		}
		return new Answer(depotId, buf.readString(), readGap(buf));
	}

	private static void write(PacketByteBuf buf, long depotId, @Nullable Answer answer) {
		buf.writeLong(depotId);
		buf.writeBoolean(answer != null);
		if (answer != null) {
			buf.writeString(answer.siding);
			writeGap(buf, answer.gap);
		}
	}

	static void writeGap(PacketByteBuf buf, TrackGap.Result gap) {
		buf.writeEnumConstant(gap.kind());
		writePosition(buf, gap.from());
		writePosition(buf, gap.to());
	}

	static TrackGap.Result readGap(PacketByteBuf buf) {
		return new TrackGap.Result(buf.readEnumConstant(TrackGap.Kind.class), readPosition(buf), readPosition(buf));
	}

	private static void answer(ServerPlayerEntity player, long depotId) {
		if (DashboardPackets.mayEdit(player)) {
			ServerRails.withSimulator(player.getServer(), Init.getWorldId(new World(player.getServerWorld())), simulator -> look(simulator, depotId), answer -> send(player, depotId, answer));
		} else {
			send(player, depotId, null);
		}
	}

	private static void send(ServerPlayerEntity player, long depotId, @Nullable Answer answer) {
		if (!player.isDisconnected()) {
			final PacketByteBuf buf = PacketByteBufs.create();
			write(buf, depotId, answer);
			ServerPlayNetworking.send(player, ANSWER, buf);
		}
	}

	/** The first thing in the way: between the two stops that failed, else between a siding and the route's ends. */
	@Nullable
	private static Answer look(Simulator simulator, long depotId) {
		final Depot depot = simulator.depotIdMap.get(depotId);
		if (depot == null || depot.getTransportMode() == TransportMode.AIRPLANE) {
			return null;
		}
		final long[] failed = new long[2];
		depot.getFailedPlatformIds((start, end) -> {
			failed[0] = start;
			failed[1] = end;
		}, count -> {
		});
		final Platform failedStart = simulator.platformIdMap.get(failed[0]);
		final Platform failedEnd = simulator.platformIdMap.get(failed[1]);
		if (failedStart != null && failedEnd != null) {
			return new Answer(depotId, "", find(simulator, failedStart, failedEnd));
		}
		final List<Platform> stops = new ArrayList<>();
		for (final Route route : depot.routes) {
			route.getRoutePlatforms().forEach(stop -> {
				if (stop.platform != null) {
					stops.add(stop.platform);
				}
			});
		}
		if (stops.isEmpty() || depot.savedRails.isEmpty()) {
			return null;
		}
		TrackGap.Result open = null;
		final long stopAt = System.nanoTime() + MAX_LOOK_NANOS;
		for (final Siding siding : depot.savedRails) {
			if (open != null && System.nanoTime() > stopAt) {
				return null;
			}
			TrackGap.Result gap = find(simulator, siding, stops.get(0));
			if (gap.kind() == TrackGap.Kind.OPEN && !depot.getRepeatInfinitely()) {
				gap = find(simulator, stops.get(stops.size() - 1), siding);
			}
			if (gap.kind() != TrackGap.Kind.OPEN) {
				return new Answer(depotId, siding.getName(), gap);
			}
			open = gap;
		}
		return new Answer(depotId, "", open);
	}

	/** The engine looks for its path between the same two ends of the two rails. */
	private static TrackGap.Result find(Simulator simulator, SavedRailBase<?, ?> start, SavedRailBase<?, ?> end) {
		return TrackGap.find(simulator, start.getRandomPosition(), end.getRandomPosition());
	}

	private static void writePosition(PacketByteBuf buf, Position position) {
		buf.writeVarLong(position.getX());
		buf.writeVarLong(position.getY());
		buf.writeVarLong(position.getZ());
	}

	private static Position readPosition(PacketByteBuf buf) {
		return new Position(buf.readVarLong(), buf.readVarLong(), buf.readVarLong());
	}
}
