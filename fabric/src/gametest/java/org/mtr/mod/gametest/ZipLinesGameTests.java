package org.mtr.mod.gametest;

import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.network.ClientConnection;
import net.minecraft.network.packet.s2c.play.CustomPayloadS2CPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.mtr.mod.zip.ZipContent;
import org.mtr.mod.zip.ZipLines;

import java.lang.reflect.Field;
import java.util.Queue;
import java.util.UUID;

/** A zip line belongs to one world: leaving that world, or dying, ends the ride and changes which cables a player sees. */
public final class ZipLinesGameTests implements FabricGameTest {

	private static final BlockPos TOP = new BlockPos(1, 6, 1);
	private static final BlockPos BOTTOM = new BlockPos(7, 2, 1);

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 100)
	public void aRiderWhoLeavesTheWorldIsNotPulledAlongTheCableThere(TestContext context) {
		final ServerPlayerEntity rider = rider(context);
		final ServerWorld nether = rider.getServer().getWorld(World.NETHER);
		final Vec3d arrival = context.getAbsolute(new Vec3d(500, 40, 500));
		context.runAtTick(3, () -> {
			sentCables(rider); // forget what was sent before
			rider.teleport(nether, arrival.x, arrival.y, arrival.z, 0, 0);
			check(rider.getServerWorld() == nether, "the rider did not reach the Nether");
		});
		context.runAtTick(10, () -> finish(context, rider.getServer(), rider.getUuid(), () -> {
			check(Math.hypot(rider.getX() - arrival.x, rider.getZ() - arrival.z) < 4, "pulled back to the Overworld cable's place, at " + rider.getPos());
			check(sentCables(rider) > 0, "nobody told the player which cables the Nether has");
		}));
	}

	@GameTest(templateName = FabricGameTest.EMPTY_STRUCTURE, tickLimit = 100)
	public void aRiderWhoDiesStaysWhereTheyRespawn(TestContext context) {
		final ServerPlayerEntity rider = rider(context);
		final MinecraftServer server = rider.getServer();
		final ServerPlayerEntity[] back = new ServerPlayerEntity[1];
		final Vec3d[] spawn = new Vec3d[1];
		context.runAtTick(3, () -> {
			rider.kill();
			back[0] = server.getPlayerManager().respawnPlayer(rider, false);
			// the game does this when the player presses Respawn; without it nothing can move them
			back[0].networkHandler.player = back[0];
			spawn[0] = back[0].getPos();
		});
		context.runAtTick(10, () -> finish(context, server, rider.getUuid(), () ->
				check(back[0].getPos().distanceTo(spawn[0]) < 0.1, "pulled from " + spawn[0] + " back to the cable at " + back[0].getPos())));
	}

	/** A player who is on their way down a new cable. */
	private static ServerPlayerEntity rider(TestContext context) {
		context.setBlockState(TOP, ZipContent.POLE);
		context.setBlockState(BOTTOM, ZipContent.POLE);
		final ServerWorld world = context.getWorld();
		final ServerPlayerEntity player = context.createMockCreativeServerPlayerInWorld();
		check(ZipLines.link(player, world, context.getAbsolutePos(TOP)) == ActionResult.SUCCESS, "first pole");
		check(ZipLines.link(player, world, context.getAbsolutePos(BOTTOM)) == ActionResult.SUCCESS, "second pole");
		check(ZipLines.ride(player, world, context.getAbsolutePos(TOP)) == ActionResult.SUCCESS, "the ride did not start");
		return player;
	}

	/** How many cable lists the player was sent since the last call. The mock connection keeps what it can't send. */
	private static int sentCables(ServerPlayerEntity player) {
		try {
			final Field connection = ServerPlayNetworkHandler.class.getDeclaredField("connection");
			connection.setAccessible(true);
			final Field queued = ClientConnection.class.getDeclaredField("packetQueue");
			queued.setAccessible(true);
			final Queue<?> queue = (Queue<?>) queued.get(connection.get(player.networkHandler));
			int found = 0;
			for (Object entry = queue.poll(); entry != null; entry = queue.poll()) {
				final Field packet = entry.getClass().getDeclaredField("packet");
				packet.setAccessible(true);
				if (packet.get(entry) instanceof CustomPayloadS2CPacket payload && payload.getChannel().equals(ZipLines.SYNC)) {
					found++;
				}
			}
			return found;
		} catch (ReflectiveOperationException e) {
			throw new GameTestException("mock connection: " + e);
		}
	}

	private static void finish(TestContext context, MinecraftServer server, UUID player, Runnable checks) {
		try {
			checks.run();
		} finally {
			ZipLines.removePole(context.getWorld(), context.getAbsolutePos(TOP));
			final ServerPlayerEntity left = server.getPlayerManager().getPlayer(player);
			if (left != null) {
				server.getPlayerManager().remove(left);
			}
		}
		context.complete();
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new GameTestException(message);
		}
	}
}
