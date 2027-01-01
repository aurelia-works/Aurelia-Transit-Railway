package com.aureliatransit.architecture.gametest;

import com.aureliatransit.architecture.network.ModPackets;
import com.aureliatransit.architecture.station.world.StationActions;
import com.aureliatransit.architecture.station.world.StationHologram;
import com.aureliatransit.architecture.station.world.StationSessions;
import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.PacketCallbacks;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.CustomPayloadS2CPacket;
import net.minecraft.network.packet.s2c.play.GameMessageS2CPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Pending station previews survive a server rejoin and tell the player when a plan is too large to preview. */
public final class StationPreviewGameTests implements FabricGameTest {

	private static final class RecordingConnection extends ClientConnection {
		final List<Integer> hologramTypes = new ArrayList<>();
		final List<String> messages = new ArrayList<>();

		private RecordingConnection() {
			super(NetworkSide.SERVERBOUND);
		}

		@Override
		public void send(Packet<?> packet, @Nullable PacketCallbacks callbacks) {
			if (packet instanceof CustomPayloadS2CPacket custom && ModPackets.STATION_HOLOGRAM.equals(custom.getChannel())) {
				final PacketByteBuf copy = custom.getData();
				try {
					if (copy.isReadable()) {
						hologramTypes.add((int) copy.readUnsignedByte());
					}
				} finally {
					copy.release();
				}
			} else if (packet instanceof GameMessageS2CPacket chat) {
				messages.add(chat.content().getString());
			}
		}
	}

	private static ServerPlayerEntity join(TestContext context, UUID id, RecordingConnection connection, BlockPos at) {
		final MinecraftServer server = context.getWorld().getServer();
		final ServerPlayerEntity player = new ServerPlayerEntity(server, context.getWorld(), new GameProfile(id, "atr-preview-player"));
		server.getPlayerManager().onPlayerConnect(connection, player);
		player.changeGameMode(GameMode.CREATIVE);
		player.refreshPositionAndAngles(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
		return player;
	}

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 400)
	public void pendingPlanSurvivesReconnectAndReshowsHologram(TestContext context) {
		final UUID id = UUID.randomUUID();
		final BlockPos at = context.getAbsolutePos(new BlockPos(2, 2, 2));
		final RecordingConnection firstConn = new RecordingConnection();
		final ServerPlayerEntity first = join(context, id, firstConn, at);

		context.assertTrue(StationActions.plan(first, "2 tracks, 30m", null), "expected station plan to succeed");
		final int[] stage = {0};
		final int[] wait = {0};
		context.runAtEveryTick(() -> {
			if (stage[0] == 0) {
				if (StationSessions.pending(id) == null) {
					return;
				}
				context.assertTrue(firstConn.hologramTypes.contains(StationHologram.TYPE_PLAN),
						"expected hologram packet on initial plan, saw " + firstConn.hologramTypes + ", chat=" + firstConn.messages);
				first.getServer().getPlayerManager().remove(first);
				stage[0] = 1;
				wait[0] = 5;
			} else if (stage[0] == 1) {
				if (wait[0]-- > 0) {
					return;
				}
				stage[0] = 2;
				context.assertTrue(StationSessions.pending(id) != null, "pending plan must survive player disconnect");
				final RecordingConnection secondConn = new RecordingConnection();
				final ServerPlayerEntity rejoined = join(context, id, secondConn, at);
				try {
					context.assertTrue(secondConn.hologramTypes.contains(StationHologram.TYPE_PLAN),
							"expected hologram packet to be sent again on rejoin, saw " + secondConn.hologramTypes);
					context.assertTrue(StationActions.cancel(rejoined), "expected cancel to clear the kept plan");
					context.assertTrue(StationSessions.pending(id) == null, "expected pending plan gone after cancel");
				} finally {
					rejoined.getServer().getPlayerManager().remove(rejoined);
				}
				context.complete();
			}
		});
	}

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 100)
	public void largeHologramSplitsIntoPartsAndOverLimitTellsPlayer(TestContext context) {
		final UUID id = UUID.randomUUID();
		final BlockPos at = context.getAbsolutePos(new BlockPos(2, 2, 2));
		final RecordingConnection conn = new RecordingConnection();
		final ServerPlayerEntity player = join(context, id, conn, at);
		try {
			final boolean splitSent = StationHologram.sendCompressed(player, 1200, 4096, new byte[2500], 1000, 10_000);
			context.assertTrue(splitSent, "expected compressed plan over chunk limit to be split and sent");
			final long partCount = conn.hologramTypes.stream().filter(t -> t == StationHologram.TYPE_PLAN_PART).count();
			context.assertTrue(partCount == 3, "expected 3 TYPE_PLAN_PART packets, saw " + conn.hologramTypes);
			context.assertTrue(!conn.hologramTypes.contains(StationHologram.TYPE_CLEAR), "split transfer must not clear the preview");

			conn.hologramTypes.clear();
			conn.messages.clear();
			final boolean overLimitSent = StationHologram.sendCompressed(player, 99_999, 4096, new byte[2500], 1000, 2000);
			context.assertTrue(!overLimitSent, "expected plan over maxCompressed to be refused");
			context.assertTrue(conn.hologramTypes.contains(StationHologram.TYPE_CLEAR), "refused plan must clear any stale preview");
			context.assertTrue(conn.messages.stream().anyMatch(m -> m.contains("too large") && m.contains("preview")),
					"player must be told in plain words why the preview cannot be shown, saw " + conn.messages);
		} finally {
			player.getServer().getPlayerManager().remove(player);
		}
		context.complete();
	}
}
