package com.aureliatransit.architecture.gametest;

import com.aureliatransit.architecture.network.ModPackets;
import com.aureliatransit.architecture.station.world.StationActions;
import com.aureliatransit.architecture.station.world.StationHologram;
import com.aureliatransit.architecture.station.world.StationSessions;
import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.PacketCallbacks;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.CustomPayloadS2CPacket;
import net.minecraft.network.packet.s2c.play.GameMessageS2CPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;

/** Pending station previews survive server rejoins/dimension changes, bound offline plans, and explain oversized plans. */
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

	private static ServerPlayerEntity join(TestContext context, UUID id, RecordingConnection connection, ServerWorld world, BlockPos at) {
		final MinecraftServer server = context.getWorld().getServer();
		final ServerPlayerEntity player = new ServerPlayerEntity(server, world, new GameProfile(id, "atr-preview-player"));
		server.getPlayerManager().onPlayerConnect(connection, player);
		player.changeGameMode(GameMode.CREATIVE);
		player.refreshPositionAndAngles(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
		return player;
	}

	/** Fires Fabric's real DISCONNECT event (which invokes StationSessions.forgetPlayer) before removing the player. */
	private static void disconnect(ServerPlayerEntity player) {
		final MinecraftServer server = player.getServer();
		ServerPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(player.networkHandler, server);
		server.getPlayerManager().remove(player);
	}

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 400)
	public void pendingPlanSurvivesReconnectAndReshowsHologram(TestContext context) {
		final UUID id = UUID.randomUUID();
		final BlockPos at = context.getAbsolutePos(new BlockPos(2, 2, 2));
		final RecordingConnection firstConn = new RecordingConnection();
		final ServerPlayerEntity first = join(context, id, firstConn, context.getWorld(), at);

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
				StationSessions.setParticlePreview(id, true);
				disconnect(first);
				stage[0] = 1;
				wait[0] = 5;
			} else if (stage[0] == 1) {
				if (wait[0]-- > 0) {
					return;
				}
				stage[0] = 2;
				context.assertTrue(StationSessions.pending(id) != null, "pending plan must survive real DISCONNECT");
				context.assertTrue(!StationSessions.particlePreview(id), "particle choice must be forgotten on disconnect");
				final RecordingConnection secondConn = new RecordingConnection();
				final ServerPlayerEntity rejoined = join(context, id, secondConn, context.getWorld(), at);
				try {
					context.assertTrue(secondConn.hologramTypes.contains(StationHologram.TYPE_PLAN),
							"expected hologram packet to be sent again on rejoin, saw " + secondConn.hologramTypes);
				context.assertTrue(secondConn.messages.stream().noneMatch(m -> m.contains("stopped when you left")),
						"nothing was stopped, so nothing must be said, saw " + secondConn.messages);
					context.assertTrue(StationActions.cancel(rejoined), "expected cancel to clear the kept plan");
					context.assertTrue(StationSessions.pending(id) == null, "expected pending plan gone after cancel");
				} finally {
					disconnect(rejoined);
				}
				context.complete();
			}
		});
	}

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 400)
	public void rejoinInOtherDimensionTellsPlayerAndReturningShowsPreview(TestContext context) {
		final UUID id = UUID.randomUUID();
		final ServerWorld overworld = context.getWorld();
		final ServerWorld nether = overworld.getServer().getWorld(World.NETHER);
		context.assertTrue(nether != null, "expected Nether world to be loaded");
		final BlockPos at = context.getAbsolutePos(new BlockPos(2, 2, 2));
		final RecordingConnection firstConn = new RecordingConnection();
		final ServerPlayerEntity first = join(context, id, firstConn, overworld, at);

		context.assertTrue(StationActions.plan(first, "2 tracks, 30m", null), "expected station plan to succeed");
		final int[] stage = {0};
		final int[] wait = {0};
		context.runAtEveryTick(() -> {
			if (stage[0] == 0) {
				if (StationSessions.pending(id) == null) {
					return;
				}
				// Travel to the Nether before disconnecting so playerdata saves the Nether as their rejoin dimension.
				first.setServerWorld(nether);
				disconnect(first);
				stage[0] = 1;
				wait[0] = 5;
			} else if (stage[0] == 1) {
				if (wait[0]-- > 0) {
					return;
				}
				stage[0] = 2;
				final RecordingConnection secondConn = new RecordingConnection();
				final ServerPlayerEntity rejoined = join(context, id, secondConn, nether, at);
				try {
					context.assertTrue(rejoined.getServerWorld() == nether,
							"expected player to rejoin in the Nether, got " + rejoined.getServerWorld().getRegistryKey().getValue());
					context.assertTrue(!secondConn.hologramTypes.contains(StationHologram.TYPE_PLAN),
							"must not send hologram while player is in another dimension");
					context.assertTrue(secondConn.messages.stream().anyMatch(m -> m.contains("minecraft:overworld") && m.contains("preview")),
							"rejoining in another dimension must tell the player where the plan is, saw " + secondConn.messages);

					rejoined.setServerWorld(overworld);
					ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.invoker().afterChangeWorld(rejoined, nether, overworld);
					context.assertTrue(secondConn.hologramTypes.contains(StationHologram.TYPE_PLAN),
							"travelling back to the plan's dimension must reshow the hologram, saw " + secondConn.hologramTypes);

					secondConn.hologramTypes.clear();
					ServerPlayerEvents.AFTER_RESPAWN.invoker().afterRespawn(rejoined, rejoined, false);
					context.assertTrue(secondConn.hologramTypes.contains(StationHologram.TYPE_PLAN),
							"respawning into the plan's dimension must reshow the hologram, saw " + secondConn.hologramTypes);
					StationActions.cancel(rejoined);
				} finally {
					disconnect(rejoined);
				}
				context.complete();
			}
		});
	}

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 400, batchId = "station_preview_bound")
	public void offlinePendingPlansAreBoundedToSixteenOldestFirst(TestContext context) {
		final UUID seedId = UUID.randomUUID();
		final BlockPos at = context.getAbsolutePos(new BlockPos(2, 2, 2));
		final RecordingConnection seedConn = new RecordingConnection();
		final ServerPlayerEntity seed = join(context, seedId, seedConn, context.getWorld(), at);

		context.assertTrue(StationActions.plan(seed, "2 tracks, 30m", null), "expected seed plan to succeed");
		context.runAtEveryTick(() -> {
			final StationSessions.Pending template = StationSessions.pending(seedId);
			if (template == null) {
				return;
			}
			StationSessions.discard(seedId);
			disconnect(seed);

			final List<UUID> ids = new ArrayList<>();
			for (int i = 0; i < StationSessions.MAX_OFFLINE_PENDING + 3; i++) {
				ids.add(UUID.randomUUID());
			}
			try {
				for (int i = 0; i < StationSessions.MAX_OFFLINE_PENDING + 1; i++) {
					StationSessions.setPending(ids.get(i), template);
					StationSessions.forgetPlayer(ids.get(i));
				}
				context.assertTrue(StationSessions.pending(ids.get(0)) == null,
						"oldest offline pending plan must be evicted past the bound of " + StationSessions.MAX_OFFLINE_PENDING);
				context.assertTrue(StationSessions.pending(ids.get(1)) != null, "second oldest offline plan must stay");
				context.assertTrue(StationSessions.pending(ids.get(StationSessions.MAX_OFFLINE_PENDING)) != null, "newest offline plan must stay");

				// Returning removes the player from the offline count, so one more offline player fits without evicting.
				StationSessions.playerReturned(ids.get(1));
				final UUID seventeenth = ids.get(StationSessions.MAX_OFFLINE_PENDING + 1);
				StationSessions.setPending(seventeenth, template);
				StationSessions.forgetPlayer(seventeenth);
				context.assertTrue(StationSessions.pending(ids.get(1)) != null, "returning player's plan must stay");
				context.assertTrue(StationSessions.pending(ids.get(2)) != null, "returning player frees an offline slot");

				// One more offline player now evicts ids[2] (oldest still offline), never ids[1] (returned).
				final UUID eighteenth = ids.get(StationSessions.MAX_OFFLINE_PENDING + 2);
				StationSessions.setPending(eighteenth, template);
				StationSessions.forgetPlayer(eighteenth);
				context.assertTrue(StationSessions.pending(ids.get(1)) != null, "online player's plan must not be evicted");
				context.assertTrue(StationSessions.pending(ids.get(2)) == null, "oldest remaining offline plan must be evicted");
				context.assertTrue(StationSessions.pending(eighteenth) != null, "newest offline plan must stay");
			} finally {
				ids.forEach(StationSessions::discard);
			}
			context.complete();
		});
	}

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 400)
	public void quittingDuringASurveyKeepsThePlanAndSaysSo(TestContext context) {
		// Confirm on a big site surveys it first, as a site task of the same player's
		final int[] cancelled = {0};
		keepsFinishedPlanWhenLeavingStops(context, (player, id) -> StationSessions.startTask(id, new StationSessions.Task() {
			@Override
			public boolean step(long deadline) {
				return false;
			}

			@Override
			public void cancel() {
				cancelled[0]++;
			}
		}), () -> context.assertTrue(cancelled[0] == 1, "leaving must stop the survey once, saw " + cancelled[0]));
	}

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 400)
	public void quittingWhileABigStationIsPlannedKeepsTheFinishedPlanAndSaysSo(TestContext context) {
		// big enough for the planner thread, so it cannot be finished yet when the player leaves in the same tick
		keepsFinishedPlanWhenLeavingStops(context, (player, id) -> {
			context.assertTrue(StationActions.plan(player, "8 tracks, 300m", null), "expected the big plan to start");
			context.assertTrue(StationSessions.task(id) == null && StationSessions.pending(id) != null, "the big plan must still be on the planner thread");
		}, () -> {
		});
	}

	private static void keepsFinishedPlanWhenLeavingStops(TestContext context, BiConsumer<ServerPlayerEntity, UUID> work, Runnable afterLeaving) {
		final UUID id = UUID.randomUUID();
		final BlockPos at = context.getAbsolutePos(new BlockPos(2, 2, 2));
		final ServerPlayerEntity player = join(context, id, new RecordingConnection(), context.getWorld(), at);

		context.assertTrue(StationActions.plan(player, "2 tracks, 30m", null), "expected initial plan to succeed");
		final StationSessions.Pending[] finished = {null};
		final int[] wait = {0};
		context.runAtEveryTick(() -> {
			if (finished[0] == null) {
				finished[0] = StationSessions.pending(id);
				if (finished[0] == null) {
					return;
				}
				work.accept(player, id);
				disconnect(player);
				afterLeaving.run();
				wait[0] = 60;
				return;
			}
			if (wait[0]-- != 0) {
				return;
			}
			context.assertTrue(StationSessions.pending(id) == finished[0], "the finished plan must stay, and the stopped one must not replace it");
			final RecordingConnection secondConn = new RecordingConnection();
			final ServerPlayerEntity rejoined = join(context, id, secondConn, context.getWorld(), at);
			try {
				context.assertTrue(secondConn.hologramTypes.contains(StationHologram.TYPE_PLAN), "expected the kept plan's preview, saw " + secondConn.hologramTypes);
				context.assertTrue(secondConn.messages.stream().filter(m -> m.contains("stopped when you left")).count() == 1,
						"the player must be told once that something was stopped, saw " + secondConn.messages);
				secondConn.messages.clear();
				StationActions.reshowPreview(rejoined, true);
				context.assertTrue(secondConn.messages.isEmpty(), "must not be told again, saw " + secondConn.messages);
				StationActions.cancel(rejoined);
			} finally {
				disconnect(rejoined);
			}
			context.complete();
		});
	}

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 100)
	public void largeHologramSplitsIntoPartsAndOverLimitTellsPlayer(TestContext context) {
		final UUID id = UUID.randomUUID();
		final BlockPos at = context.getAbsolutePos(new BlockPos(2, 2, 2));
		final RecordingConnection conn = new RecordingConnection();
		final ServerPlayerEntity player = join(context, id, conn, context.getWorld(), at);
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
			disconnect(player);
		}
		context.complete();
	}
}
