package com.aureliatransit.architecture.gametest;

import com.aureliatransit.architecture.network.ModPackets;
import com.aureliatransit.architecture.station.Heading;
import com.aureliatransit.architecture.station.world.StationActions;
import com.aureliatransit.architecture.station.world.StationHologram;
import com.aureliatransit.architecture.station.world.StationSessions;
import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.NetworkSide;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.PacketCallbacks;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.CustomPayloadS2CPacket;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;
import net.minecraft.world.Heightmap;
import org.jetbrains.annotations.Nullable;
import org.mtr.aurelia.depot.LineStarter;
import org.mtr.aurelia.linebuilder.LineBuilder;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** Trying the line builder does not cost a player the preview of the station they planned. */
public final class LineBuilderPreviewGameTests implements FabricGameTest {

	/** The outline is worked out in real time, however fast the test server ticks. */
	private static final long PATIENCE_MILLIS = 60_000;

	/** Remembers the last thing the client was told to draw. */
	private static final class Screen extends ClientConnection {
		private byte[] last = {};

		private Screen() {
			super(NetworkSide.SERVERBOUND);
		}

		@Override
		public void send(Packet<?> packet, @Nullable PacketCallbacks callbacks) {
			if (packet instanceof CustomPayloadS2CPacket custom && ModPackets.STATION_HOLOGRAM.equals(custom.getChannel())) {
				final PacketByteBuf copy = custom.getData();
				last = new byte[copy.readableBytes()];
				copy.readBytes(last);
				copy.release();
			}
		}

		private boolean empty() {
			return last.length == 0 || last[0] == StationHologram.TYPE_CLEAR;
		}
	}

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 1_000_000, batchId = "line_builder_preview")
	public void puttingTheLineBuilderAwayBringsTheStationPreviewBack(TestContext context) {
		final ServerWorld world = context.getWorld();
		// far from the other tests' track
		final BlockPos corner = context.getAbsolutePos(BlockPos.ORIGIN).add(-14_000, 0, 14_000);
		// looking only plans over loaded land, which a player without a client does not keep loaded
		keepLoaded(world, corner, true);
		final BlockPos ground = world.getTopPosition(Heightmap.Type.WORLD_SURFACE, corner).down();
		final Screen screen = new Screen();
		final UUID id = UUID.randomUUID();
		final ServerPlayerEntity player = join(world, id, screen, ground);
		context.assertTrue(StationActions.plan(player, "2 tracks, 30m", null), "expected the station plan to succeed");

		final byte[][] station = {null};
		final int[] step = {0};
		final long started = System.currentTimeMillis();
		final long[] waitUntil = {0};
		context.runAtEveryTick(() -> {
			if (System.currentTimeMillis() < waitUntil[0]) {
				return;
			}
			context.assertTrue(System.currentTimeMillis() - started < PATIENCE_MILLIS, "nothing new on the screen in step " + step[0]);
			switch (step[0]) {
				case 0 -> {
					if (StationSessions.pending(id) != null) {
						context.assertTrue(!screen.empty(), "the planned station must be shown");
						station[0] = screen.last;
						look(player, ground);
						step[0]++;
					}
				}
				case 1 -> {
					// the first look may wait for the first station shape of the game
					if (!screen.empty() && !Arrays.equals(screen.last, station[0])) {
						putAway(player);
						context.assertTrue(Arrays.equals(screen.last, station[0]), "putting the tool away must show the planned station again");
						// put away while the outline is still being worked out: it must not come up afterwards
						look(player, ground.add(8, 0, 8));
						putAway(player);
						waitUntil[0] = System.currentTimeMillis() + 2000;
						step[0]++;
					}
				}
				case 2 -> {
					// looking up at the sky calls a search off
					look(player, ground);
					look(player, null);
					waitUntil[0] = System.currentTimeMillis() + 2000;
					step[0] = 20;
				}
				case 20 -> {
					context.assertTrue(Arrays.equals(screen.last, station[0]), "no outline may come up for a place the player looked away from");
					step[0] = 21;
				}
				case 21 -> {
					context.assertTrue(Arrays.equals(screen.last, station[0]), "a late outline must not replace the planned station");
					StationActions.cancel(player);
					context.assertTrue(screen.empty(), "cancelling the plan must clear the preview");
					look(player, ground);
					step[0] = 3;
				}
				case 3 -> {
					if (!screen.empty()) {
						putAway(player);
						context.assertTrue(screen.empty(), "without a planned station, putting the tool away must leave nothing behind");
						GameTestPlayers.leave(player);
						keepLoaded(world, corner, false);
						step[0]++;
						context.complete();
					}
				}
				default -> {
				}
			}
		});
	}

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 1_000_000, batchId = "line_builder_preview_rejoin")
	public void aClickThatIsBuiltAfterARejoinLeavesTheStationPreview(TestContext context) {
		final ServerWorld world = context.getWorld();
		final BlockPos corner = context.getAbsolutePos(BlockPos.ORIGIN).add(-14_000, 0, 18_000);
		keepLoaded(world, corner, true);
		final BlockPos ground = world.getTopPosition(Heightmap.Type.WORLD_SURFACE, corner).down();
		// clear of the planned station: the preview marks blocks that stand where it would be built
		final BlockPos place = ground.add(-70, 0, -70);
		final UUID id = UUID.randomUUID();
		final Screen before = new Screen();
		final Screen after = new Screen();
		final ServerPlayerEntity[] player = {join(world, id, before, ground)};
		context.assertTrue(StationActions.plan(player[0], "2 tracks, 30m", null), "expected the station plan to succeed");

		final byte[][] station = {null};
		final long started = System.currentTimeMillis();
		final long[] waitUntil = {0};
		final int[] step = {0};
		context.runAtEveryTick(() -> {
			if (System.currentTimeMillis() < waitUntil[0]) {
				return;
			}
			context.assertTrue(System.currentTimeMillis() - started < PATIENCE_MILLIS, "stuck in step " + step[0]);
			if (step[0] == 0 && StationSessions.pending(id) != null) {
				station[0] = before.last;
				look(player[0], place);
				step[0]++;
			} else if (step[0] == 1 && !before.empty() && !Arrays.equals(before.last, station[0])) {
				final PacketByteBuf buf = PacketByteBufs.create();
				buf.writeBlockPos(place);
				buf.writeEnumConstant(Heading.EAST);
				LineStarter.writeTrains(buf, List.of());
				GameTestPlayers.send(player[0], LineBuilder.CLICK, buf);
				step[0]++;
			} else if (step[0] == 2 && StationSessions.job(id) != null) {
				ServerPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(player[0].networkHandler, world.getServer());
				GameTestPlayers.leave(player[0]);
				player[0] = join(world, id, after, ground);
				context.assertTrue(Arrays.equals(after.last, station[0]), "the planned station must be shown after the rejoin, got " + after.last.length + " bytes of type " + (after.last.length == 0 ? "none" : after.last[0]) + " instead of " + station[0].length);
				step[0]++;
			} else if (step[0] == 3 && StationSessions.job(id) == null) {
				// MTR lays the line after the last block
				waitUntil[0] = System.currentTimeMillis() + 2000;
				step[0]++;
			} else if (step[0] == 4) {
				context.assertTrue(Arrays.equals(after.last, station[0]), "the finished click must leave the planned station's preview alone");
				LineBuilder.undo(player[0]);
				waitUntil[0] = System.currentTimeMillis() + 2000;
				step[0]++;
			} else if (step[0] == 5 && LineBuilder.idle(player[0]) && StationSessions.job(id) == null) {
				GameTestPlayers.leave(player[0]);
				StationSessions.discard(id);
				keepLoaded(world, corner, false);
				step[0]++;
				context.complete();
			}
		});
	}

	private static ServerPlayerEntity join(ServerWorld world, UUID id, Screen screen, BlockPos ground) {
		final ServerPlayerEntity player = new ServerPlayerEntity(world.getServer(), world, new GameProfile(id, "atr-preview-player"));
		world.getServer().getPlayerManager().onPlayerConnect(screen, player);
		player.changeGameMode(GameMode.CREATIVE);
		player.refreshPositionAndAngles(ground.getX() + 0.5, ground.getY() + 1, ground.getZ() + 0.5, 0, 0);
		return player;
	}

	private static void keepLoaded(ServerWorld world, BlockPos middle, boolean on) {
		for (int x = -8; x <= 8; x++) {
			for (int z = -8; z <= 8; z++) {
				world.setChunkForced((middle.getX() >> 4) + x, (middle.getZ() >> 4) + z, on);
			}
		}
	}

	private static void look(ServerPlayerEntity player, @Nullable BlockPos at) {
		final PacketByteBuf buf = PacketByteBufs.create();
		buf.writeBoolean(at != null);
		if (at != null) {
			buf.writeBlockPos(at);
		}
		buf.writeEnumConstant(Heading.EAST);
		GameTestPlayers.send(player, LineBuilder.LOOK, buf);
	}

	private static void putAway(ServerPlayerEntity player) {
		final PacketByteBuf buf = PacketByteBufs.create();
		buf.writeEnumConstant(LineBuilder.Command.AWAY);
		GameTestPlayers.send(player, LineBuilder.COMMAND, buf);
	}
}
