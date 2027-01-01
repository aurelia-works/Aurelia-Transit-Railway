package com.aureliatransit.architecture.gametest;

import com.aureliatransit.architecture.network.ModPackets;
import com.aureliatransit.architecture.station.Heading;
import com.aureliatransit.architecture.station.world.StationActions;
import com.aureliatransit.architecture.station.world.StationHologram;
import com.aureliatransit.architecture.station.world.StationSessions;
import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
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
import org.mtr.aurelia.linebuilder.LineBuilder;

import java.util.Arrays;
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
		final ServerPlayerEntity player = new ServerPlayerEntity(world.getServer(), world, new GameProfile(id, "atr-preview-player"));
		world.getServer().getPlayerManager().onPlayerConnect(screen, player);
		player.changeGameMode(GameMode.CREATIVE);
		player.refreshPositionAndAngles(ground.getX() + 0.5, ground.getY() + 1, ground.getZ() + 0.5, 0, 0);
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
					context.assertTrue(Arrays.equals(screen.last, station[0]), "a late outline must not replace the planned station");
					StationActions.cancel(player);
					context.assertTrue(screen.empty(), "cancelling the plan must clear the preview");
					look(player, ground);
					step[0]++;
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

	private static void keepLoaded(ServerWorld world, BlockPos middle, boolean on) {
		for (int x = -8; x <= 8; x++) {
			for (int z = -8; z <= 8; z++) {
				world.setChunkForced((middle.getX() >> 4) + x, (middle.getZ() >> 4) + z, on);
			}
		}
	}

	private static void look(ServerPlayerEntity player, BlockPos at) {
		final PacketByteBuf buf = PacketByteBufs.create();
		buf.writeBoolean(true);
		buf.writeBlockPos(at);
		buf.writeEnumConstant(Heading.EAST);
		GameTestPlayers.send(player, LineBuilder.LOOK, buf);
	}

	private static void putAway(ServerPlayerEntity player) {
		final PacketByteBuf buf = PacketByteBufs.create();
		buf.writeEnumConstant(LineBuilder.Command.AWAY);
		GameTestPlayers.send(player, LineBuilder.COMMAND, buf);
	}
}
